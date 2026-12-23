#include "Equalizer.h"
#include <algorithm>
#include <cmath>

namespace audia {

Equalizer::Equalizer() noexcept {
    for (size_t i = 0; i < kNumEqBands; ++i) {
        const float defaultQ = getDefaultEqQ(i);
        mTargetGainsDb[i].store(0.0f, std::memory_order_relaxed);
        mTargetQs[i].store(defaultQ, std::memory_order_relaxed);
        mBands[i].configure(
            BiquadType::PeakingEQ,
            kEqCenterFrequencies[i],
            defaultQ,
            0.0f,
            true
        );
    }
    setSampleRate(kDefaultSampleRate);
    syncParameters(true);
}

float Equalizer::getCenterFrequency(size_t bandIndex) noexcept {
    if (bandIndex >= kNumEqBands) {
        return 0.0f;
    }
    return kEqCenterFrequencies[bandIndex];
}

void Equalizer::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return;
    }
    mSampleRate = sampleRate;
    mSmoothCoeff = computeSmoothingCoeff(mSampleRate, 16.0f);
    for (size_t i = 0; i < kNumEqBands; ++i) {
        mBands[i].setSampleRate(mSampleRate);
    }
}

void Equalizer::reset() noexcept {
    syncParameters(true);
    for (auto& band : mBands) {
        band.reset();
    }
    mCurrentPreampLinear = mTargetPreampLinear;
    mCurrentAutoHeadroom = mTargetAutoHeadroom;
    mCurrentMix = mTargetMix;
    mWasActive = false;
}

void Equalizer::setEnabled(bool enabled) noexcept {
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

bool Equalizer::isEnabled() const noexcept {
    return mTargetEnabled.load(std::memory_order_relaxed);
}

void Equalizer::setPreampDb(float preampDb) noexcept {
    const float safe = isFiniteFast(preampDb) ? clampf(preampDb, -20.0f, 20.0f) : 0.0f;
    mTargetPreampDb.store(safe, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Equalizer::getPreampDb() const noexcept {
    return mTargetPreampDb.load(std::memory_order_relaxed);
}

bool Equalizer::setBandGainDb(size_t bandIndex, float gainDb) noexcept {
    if (bandIndex >= kNumEqBands || !isFiniteFast(gainDb)) {
        return false;
    }
    const float clamped = clampf(gainDb, kEqMinGainDb, kEqMaxGainDb);
    mTargetGainsDb[bandIndex].store(clamped, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
    return true;
}

float Equalizer::getBandGainDb(size_t bandIndex) const noexcept {
    if (bandIndex >= kNumEqBands) {
        return 0.0f;
    }
    return mTargetGainsDb[bandIndex].load(std::memory_order_relaxed);
}

bool Equalizer::setBandQ(size_t bandIndex, float q) noexcept {
    if (bandIndex >= kNumEqBands || !isFiniteFast(q)) {
        return false;
    }
    const float clamped = clampf(q, kEqMinQ, kEqMaxQ);
    mTargetQs[bandIndex].store(clamped, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
    return true;
}

float Equalizer::getBandQ(size_t bandIndex) const noexcept {
    if (bandIndex >= kNumEqBands) {
        return kEqDefaultQ;
    }
    return mTargetQs[bandIndex].load(std::memory_order_relaxed);
}

bool Equalizer::setBand(size_t bandIndex, float gainDb, float q) noexcept {
    if (bandIndex >= kNumEqBands || !isFiniteFast(gainDb) || !isFiniteFast(q)) {
        return false;
    }
    mTargetGainsDb[bandIndex].store(clampf(gainDb, kEqMinGainDb, kEqMaxGainDb), std::memory_order_relaxed);
    mTargetQs[bandIndex].store(clampf(q, kEqMinQ, kEqMaxQ), std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
    return true;
}

void Equalizer::setFlat() noexcept {
    for (size_t i = 0; i < kNumEqBands; ++i) {
        mTargetGainsDb[i].store(0.0f, std::memory_order_relaxed);
        mTargetQs[i].store(getDefaultEqQ(i), std::memory_order_relaxed);
    }
    mTargetPreampDb.store(0.0f, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

void Equalizer::computeCompensatedBandGains(
    std::array<float, kNumEqBands>& outEffectiveGainsDb,
    const std::array<float, kNumEqBands>& /*qs*/
) const noexcept {
    // Each EQ slider maps directly to its own peaking-filter gain. Do not
    // counter-adjust neighbouring bands: that makes slider response unpredictable.
    for (size_t i = 0; i < kNumEqBands; ++i) {
        outEffectiveGainsDb[i] = mTargetGainsDb[i].load(std::memory_order_relaxed);
    }
}

float Equalizer::computeAutoHeadroomLinear(
    const std::array<float, kNumEqBands>& /*requestedGainsDb*/,
    const std::array<float, kNumEqBands>& /*effectiveGainsDb*/
) const noexcept {
    // Preserve full original audio dynamics and loudness without hidden broadband volume cuts.
    // Peak safety and anti-clipping are handled transparently per-band by DynamicsProcessor.
    return 1.0f;
}

void Equalizer::syncParameters(bool immediate) noexcept {
    const uint32_t ver = mParamVersion.load(std::memory_order_acquire);
    if (!immediate && ver == mLastAppliedVersion) {
        return;
    }
    mLastAppliedVersion = ver;

    const bool enabled = mTargetEnabled.load(std::memory_order_relaxed);
    mTargetMix = enabled ? 1.0f : 0.0f;
    mTargetPreampLinear = dbToLinear(mTargetPreampDb.load(std::memory_order_relaxed));

    std::array<float, kNumEqBands> requestedGains{};
    std::array<float, kNumEqBands> qs{};
    for (size_t i = 0; i < kNumEqBands; ++i) {
        requestedGains[i] = mTargetGainsDb[i].load(std::memory_order_relaxed);
        qs[i] = mTargetQs[i].load(std::memory_order_relaxed);
    }

    std::array<float, kNumEqBands> effectiveGains{};
    computeCompensatedBandGains(effectiveGains, qs);
    mTargetAutoHeadroom = enabled ? computeAutoHeadroomLinear(requestedGains, effectiveGains) : 1.0f;

    for (size_t i = 0; i < kNumEqBands; ++i) {
        const float targetGain = enabled ? effectiveGains[i] : 0.0f;
        mBands[i].configure(
            BiquadType::PeakingEQ,
            kEqCenterFrequencies[i],
            qs[i],
            targetGain,
            immediate
        );
    }
}

void Equalizer::processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept {
    if (interleavedBuffer == nullptr || numFrames == 0 || !isSupportedChannelCount(channels)) {
        return;
    }

    syncParameters(false);

    const bool allIdle = (mCurrentMix < 1.0e-5f) &&
                         (mTargetMix < 1.0e-5f) &&
                         std::fabs(mCurrentPreampLinear - 1.0f) < 1.0e-5f &&
                         std::fabs(mTargetPreampLinear - 1.0f) < 1.0e-5f;
    if (allIdle) {
        if (mWasActive) {
            for (auto& band : mBands) {
                band.reset();
            }
            mCurrentMix = 0.0f;
            mCurrentPreampLinear = mTargetPreampLinear;
            mCurrentAutoHeadroom = mTargetAutoHeadroom;
            mWasActive = false;
        }
        return;
    }
    mWasActive = true;

    // Apply only the explicit preamp. No automatic EQ headroom or low-frequency
    // high-pass is inserted when an individual band is adjusted.
    const bool needsGainRamp =
        std::fabs(mCurrentPreampLinear - mTargetPreampLinear) > 1.0e-5f ||
        std::fabs(mCurrentAutoHeadroom - mTargetAutoHeadroom) > 1.0e-5f ||
        std::fabs(mCurrentMix - mTargetMix) > 1.0e-5f;

    if (needsGainRamp || std::fabs(mCurrentPreampLinear * mCurrentAutoHeadroom - 1.0f) > 1.0e-5f) {
        for (size_t frame = 0; frame < numFrames; ++frame) {
            mCurrentPreampLinear += (mTargetPreampLinear - mCurrentPreampLinear) * mSmoothCoeff;
            mCurrentAutoHeadroom += (mTargetAutoHeadroom - mCurrentAutoHeadroom) * mSmoothCoeff;
            mCurrentMix += (mTargetMix - mCurrentMix) * mSmoothCoeff;
            const float gain = mCurrentPreampLinear * mCurrentAutoHeadroom;
            if (channels == 1) {
                interleavedBuffer[frame] = sanitizeSample(interleavedBuffer[frame]) * gain;
            } else {
                const size_t idx = frame * 2;
                interleavedBuffer[idx] = sanitizeSample(interleavedBuffer[idx]) * gain;
                interleavedBuffer[idx + 1] = sanitizeSample(interleavedBuffer[idx + 1]) * gain;
            }
        }
    }

    // Run each non-unity peaking EQ band across the block
    for (size_t i = 0; i < kNumEqBands; ++i) {
        if (!mBands[i].isBypassOrUnity()) {
            mBands[i].processBlock(interleavedBuffer, numFrames, channels);
        }
    }

    const size_t totalSamples = numFrames * static_cast<size_t>(channels);
    for (size_t s = 0; s < totalSamples; ++s) {
        interleavedBuffer[s] = sanitizeSample(interleavedBuffer[s]);
    }
}

} // namespace audia
