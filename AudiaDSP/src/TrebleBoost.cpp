#include "TrebleBoost.h"
#include <cmath>

namespace audia {

namespace {
constexpr float kMaxTrebleShelfDb = 12.0f;
constexpr float kMaxPresenceBellDb = 4.2f;
} // namespace

TrebleBoost::TrebleBoost() noexcept {
    setSampleRate(kDefaultSampleRate);
    syncParameters(true);
}

void TrebleBoost::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return;
    }
    mSampleRate = sampleRate;
    mPresenceBell.setSampleRate(mSampleRate);
    mHighShelf.setSampleRate(mSampleRate);
    syncParameters(true);
}

void TrebleBoost::reset() noexcept {
    syncParameters(true);
    mPresenceBell.reset();
    mHighShelf.reset();
}

void TrebleBoost::setEnabled(bool enabled) noexcept {
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

bool TrebleBoost::isEnabled() const noexcept {
    return mTargetEnabled.load(std::memory_order_relaxed);
}

void TrebleBoost::setStrength(float strength) noexcept {
    const float safe = isFiniteFast(strength) ? clampf(strength, 0.0f, 1.0f) : 0.0f;
    mTargetStrength.store(safe, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float TrebleBoost::getStrength() const noexcept {
    return mTargetStrength.load(std::memory_order_relaxed);
}

void TrebleBoost::setCenterFrequency(float freqHz) noexcept {
    const float maxFreq = 0.42f * static_cast<float>(mSampleRate);
    const float safe = isFiniteFast(freqHz) ? clampf(freqHz, 2500.0f, maxFreq) : kDefaultTrebleCenterFreqHz;
    mTargetFreqHz.store(safe, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float TrebleBoost::getCenterFrequency() const noexcept {
    return mTargetFreqHz.load(std::memory_order_relaxed);
}

void TrebleBoost::setQ(float q) noexcept {
    const float safe = isFiniteFast(q) ? clampf(q, 0.3f, 2.5f) : kDefaultTrebleQ;
    mTargetQ.store(safe, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float TrebleBoost::getQ() const noexcept {
    return mTargetQ.load(std::memory_order_relaxed);
}

void TrebleBoost::configure(bool enabled, float strength, float centerFreqHz, float q) noexcept {
    const float maxFreq = 0.42f * static_cast<float>(mSampleRate);
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mTargetStrength.store(isFiniteFast(strength) ? clampf(strength, 0.0f, 1.0f) : 0.0f, std::memory_order_relaxed);
    mTargetFreqHz.store(isFiniteFast(centerFreqHz) ? clampf(centerFreqHz, 2500.0f, maxFreq) : kDefaultTrebleCenterFreqHz, std::memory_order_relaxed);
    mTargetQ.store(isFiniteFast(q) ? clampf(q, 0.3f, 2.5f) : kDefaultTrebleQ, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

void TrebleBoost::syncParameters(bool immediate) noexcept {
    const uint32_t ver = mParamVersion.load(std::memory_order_acquire);
    if (!immediate && ver == mLastAppliedVersion) {
        return;
    }
    mLastAppliedVersion = ver;

    const bool enabled = mTargetEnabled.load(std::memory_order_relaxed);
    const float rawStrength = enabled ? mTargetStrength.load(std::memory_order_relaxed) : 0.0f;
    const float curved = (rawStrength <= 0.0f) ? 0.0f : std::pow(rawStrength, 0.78f);
    const float freq = mTargetFreqHz.load(std::memory_order_relaxed);
    const float q = mTargetQ.load(std::memory_order_relaxed);

    const float presenceFreq = clampf(freq * 0.56f, 2800.0f, 5200.0f);
    mPresenceBell.configure(BiquadType::PeakingEQ, presenceFreq, 0.78f, curved * kMaxPresenceBellDb, immediate);
    mHighShelf.configure(BiquadType::HighShelf, freq, clampf(q, 0.45f, 0.75f), rawStrength * kMaxTrebleShelfDb, immediate);
}

void TrebleBoost::processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept {
    if (interleavedBuffer == nullptr || numFrames == 0 || !isSupportedChannelCount(channels)) {
        return;
    }

    syncParameters(false);

    if (mPresenceBell.isBypassOrUnity() && mHighShelf.isBypassOrUnity()) {
        return;
    }

    mPresenceBell.processBlock(interleavedBuffer, numFrames, channels);
    mHighShelf.processBlock(interleavedBuffer, numFrames, channels);

    const size_t totalSamples = numFrames * static_cast<size_t>(channels);
    for (size_t i = 0; i < totalSamples; ++i) {
        interleavedBuffer[i] = sanitizeSample(interleavedBuffer[i]);
    }
}

} // namespace audia
