#include "BassBoost.h"
#include <algorithm>
#include <cmath>

namespace audia {

BassBoost::BassBoost() noexcept {
    setSampleRate(kDefaultSampleRate);
    syncParameters(true);
}

void BassBoost::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) return;
    mSampleRate = sampleRate;
    mSubLowPass.setSampleRate(sampleRate);
    mSmoothCoeff = computeSmoothingCoeff(sampleRate, 25.0f);
    syncParameters(true);
}

void BassBoost::reset() noexcept {
    syncParameters(true);
    mSubLowPass.reset();
    mCurrentBoostLinear = mTargetBoostLinear;
    mWasActive = false;
}

void BassBoost::setEnabled(bool enabled) noexcept {
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mFrequencyEnabled.store(enabled, std::memory_order_relaxed);
    mVolumeEnabled.store(enabled, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

bool BassBoost::isEnabled() const noexcept {
    return mTargetEnabled.load(std::memory_order_relaxed);
}

void BassBoost::setStrength(float strengthDb) noexcept {
    mTargetStrength.store(isFiniteFast(strengthDb) ? clampf(strengthDb, 0.0f, 20.0f) : 0.0f,
                          std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}
float BassBoost::getStrength() const noexcept { return mTargetStrength.load(std::memory_order_relaxed); }

void BassBoost::setCenterFrequency(float cutoffHz) noexcept {
    mTargetFreqHz.store(isFiniteFast(cutoffHz) && cutoffHz > 0.0f ? clampf(cutoffHz, 20.0f, 60.0f) : 32.0f,
                        std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}
float BassBoost::getCenterFrequency() const noexcept { return mTargetFreqHz.load(std::memory_order_relaxed); }
void BassBoost::setQ(float q) noexcept {
    mTargetQ.store(isFiniteFast(q) ? clampf(q, 0.5f, 1.0f) : 0.70710678f, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}
float BassBoost::getQ() const noexcept { return mTargetQ.load(std::memory_order_relaxed); }

void BassBoost::configure(bool enabled, float strengthDb, float cutoffHz, float q) noexcept {
    configureSubBass(enabled, enabled, strengthDb, cutoffHz);
    mTargetQ.store(isFiniteFast(q) ? clampf(q, 0.5f, 1.0f) : 0.70710678f,
                   std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

void BassBoost::configureSubBass(bool frequencyEnabled, bool volumeEnabled,
                                 float strengthDb, float cutoffHz) noexcept {
    mTargetEnabled.store(frequencyEnabled || volumeEnabled, std::memory_order_relaxed);
    mFrequencyEnabled.store(frequencyEnabled, std::memory_order_relaxed);
    mVolumeEnabled.store(volumeEnabled, std::memory_order_relaxed);
    mTargetStrength.store(isFiniteFast(strengthDb) ? clampf(strengthDb, 0.0f, 20.0f) : 0.0f,
                          std::memory_order_relaxed);
    mTargetFreqHz.store(isFiniteFast(cutoffHz) && cutoffHz > 0.0f ? clampf(cutoffHz, 20.0f, 60.0f) : 32.0f,
                        std::memory_order_relaxed);
    mTargetQ.store(0.70710678f, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}


float BassBoost::getDerivedCenterFrequency() const noexcept {
    return mDerivedCenterFreqHz.load(std::memory_order_relaxed);
}
float BassBoost::getDerivedSubGainDb() const noexcept {
    return mDerivedSubGainDb.load(std::memory_order_relaxed);
}

void BassBoost::syncParameters(bool immediate) noexcept {
    const uint32_t version = mParamVersion.load(std::memory_order_acquire);
    if (!immediate && version == mLastAppliedVersion) return;
    mLastAppliedVersion = version;

    const bool active = mTargetEnabled.load(std::memory_order_relaxed) &&
                        mFrequencyEnabled.load(std::memory_order_relaxed) &&
                        mVolumeEnabled.load(std::memory_order_relaxed);
    const float cutoff = clampf(mTargetFreqHz.load(std::memory_order_relaxed), 20.0f, 60.0f);
    const float gainDb = active ? clampf(mTargetStrength.load(std::memory_order_relaxed), 0.0f, 20.0f) : 0.0f;
    mDerivedCenterFreqHz.store(cutoff, std::memory_order_relaxed);
    mDerivedSubGainDb.store(gainDb, std::memory_order_relaxed);
    mTargetBoostLinear = active ? dbToLinear(gainDb) - 1.0f : 0.0f;
    mSubLowPass.configure(BiquadType::LowPass, cutoff, 0.70710678f, 0.0f, immediate);
}

void BassBoost::processBlock(float* buffer, size_t frames, int channels) noexcept {
    if (buffer == nullptr || frames == 0 || !isSupportedChannelCount(channels)) return;
    syncParameters(false);
    if (mTargetBoostLinear <= 1.0e-6f) {
        if (mWasActive) {
            mSubLowPass.reset();
            mCurrentBoostLinear = 0.0f;
            mWasActive = false;
        }
        return;
    }
    mWasActive = true;
    for (size_t frame = 0; frame < frames; ++frame) {
        mCurrentBoostLinear += (mTargetBoostLinear - mCurrentBoostLinear) * mSmoothCoeff;
        const size_t index = frame * static_cast<size_t>(channels);
        const float mono = channels == 1
            ? sanitizeSample(buffer[index])
            : 0.5f * (sanitizeSample(buffer[index]) + sanitizeSample(buffer[index + 1]));
        const float sub = mSubLowPass.processSample(mono, 0);
        const float added = sub * mCurrentBoostLinear;
        if (channels == 1) {
            buffer[index] = flushDenormal(buffer[index] + added);
        } else {
            // Mono LFE/sub component is identical in both channels.
            buffer[index] = flushDenormal(buffer[index] + added);
            buffer[index + 1] = flushDenormal(buffer[index + 1] + added);
        }
    }
}

} // namespace audia
