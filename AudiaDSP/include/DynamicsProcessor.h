#pragma once

#include "DSPParameters.h"
#include <atomic>

namespace audia {

class DynamicsProcessor {
public:
    DynamicsProcessor() noexcept;
    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;
    void setInputHeadroomDb(float headroomDb) noexcept;
    float getInputHeadroomDb() const noexcept;
    void setOutputGainDb(float gainDb) noexcept;
    float getOutputGainDb() const noexcept;
    void setLimiterEnabled(bool enabled) noexcept;
    bool isLimiterEnabled() const noexcept;
    void processInputHeadroom(float* interleavedBuffer, size_t numFrames, int channels) noexcept;
    void processOutputLimiter(float* interleavedBuffer, size_t numFrames, int channels) noexcept;
    float getLastPeakLinear() const noexcept;
    float getLastGainReductionDb() const noexcept;

private:
    static float antiClipCeiling(float sample) noexcept;
    int mSampleRate = kDefaultSampleRate;
    std::atomic<float> mTargetInputHeadroomDb{0.0f};
    std::atomic<float> mTargetOutputGainDb{0.0f};
    std::atomic<bool> mLimiterEnabled{true};
    std::atomic<float> mLastPeakLinear{0.0f};
    std::atomic<float> mLastGainReductionDb{0.0f};
    float mCurrentInputGain = 1.0f;
    float mCurrentOutputGain = 1.0f;
    float mParamSmoothCoeff = 0.002f;
    float mReleaseCoeff = 0.001f;
    float mLowCoeff = 0.0f;
    float mHighCoeff = 0.0f;
    float mLowpassL = 0.0f, mLowpassR = 0.0f;
    float mHighpassL = 0.0f, mHighpassR = 0.0f;
    float mLowGain = 1.0f, mMidGain = 1.0f, mHighGain = 1.0f;
};

} // namespace audia
