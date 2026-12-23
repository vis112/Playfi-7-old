#pragma once

#include "BiquadFilter.h"
#include "DSPParameters.h"
#include <atomic>

namespace audia {

class TrebleBoost {
public:
    TrebleBoost() noexcept;

    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;

    void setEnabled(bool enabled) noexcept;
    bool isEnabled() const noexcept;

    // strength: 0.0f .. 1.0f (maps to 0 dB .. +12 dB high-shelf boost)
    void setStrength(float strength) noexcept;
    float getStrength() const noexcept;

    void setCenterFrequency(float freqHz) noexcept;
    float getCenterFrequency() const noexcept;

    void setQ(float q) noexcept;
    float getQ() const noexcept;

    void configure(bool enabled, float strength, float centerFreqHz, float q) noexcept;

    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;

private:
    void syncParameters(bool immediate) noexcept;

    int mSampleRate = kDefaultSampleRate;

    std::atomic<bool> mTargetEnabled{false};
    std::atomic<float> mTargetStrength{0.0f};
    std::atomic<float> mTargetFreqHz{kDefaultTrebleCenterFreqHz};
    std::atomic<float> mTargetQ{kDefaultTrebleQ};
    std::atomic<uint32_t> mParamVersion{1};
    uint32_t mLastAppliedVersion = 0;

    BiquadFilter mPresenceBell;
    BiquadFilter mHighShelf;
};

} // namespace audia
