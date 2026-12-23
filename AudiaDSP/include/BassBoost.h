#pragma once

#include "BiquadFilter.h"
#include "DSPParameters.h"
#include <atomic>

namespace audia {

// Mono subwoofer-style enhancer. It extracts a mono low-frequency component,
// boosts only that component, then adds it equally to L/R. It never boosts
// upper-bass or mid-bass through a broad low-shelf.
class BassBoost {
public:
    BassBoost() noexcept;
    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;
    void setEnabled(bool enabled) noexcept;
    bool isEnabled() const noexcept;
    void setStrength(float strengthDb) noexcept;
    float getStrength() const noexcept;
    void setCenterFrequency(float cutoffHz) noexcept;
    float getCenterFrequency() const noexcept;
    void setQ(float q) noexcept;
    float getQ() const noexcept;
    void configure(bool enabled, float strengthDb, float cutoffHz, float q) noexcept;
    void configureSubBass(bool frequencyEnabled, bool volumeEnabled,
                          float strengthDb, float cutoffHz) noexcept;
    float getDerivedCenterFrequency() const noexcept;
    float getDerivedSubGainDb() const noexcept;
    bool isFrequencyEnabled() const noexcept { return mFrequencyEnabled.load(std::memory_order_relaxed); }
    bool isVolumeEnabled() const noexcept { return mVolumeEnabled.load(std::memory_order_relaxed); }
    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;

private:
    void syncParameters(bool immediate) noexcept;
    int mSampleRate = kDefaultSampleRate;
    std::atomic<bool> mTargetEnabled{false};
    std::atomic<bool> mFrequencyEnabled{false};
    std::atomic<bool> mVolumeEnabled{false};
    std::atomic<float> mTargetStrength{0.0f};
    std::atomic<float> mTargetFreqHz{32.0f};
    std::atomic<float> mTargetQ{0.70710678f};
    std::atomic<uint32_t> mParamVersion{1};
    uint32_t mLastAppliedVersion = 0;
    std::atomic<float> mDerivedCenterFreqHz{32.0f};
    std::atomic<float> mDerivedSubGainDb{0.0f};
    float mCurrentBoostLinear = 0.0f;
    float mTargetBoostLinear = 0.0f;
    float mSmoothCoeff = 0.002f;
    bool mWasActive = false;
    BiquadFilter mSubLowPass;
};

} // namespace audia
