#pragma once

#include "DSPParameters.h"
#include <atomic>

namespace audia {

class StereoControl {
public:
    StereoControl() noexcept;

    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;

    void setPositionLeft() noexcept;
    void setPositionCenter() noexcept;
    void setPositionRight() noexcept;

    // pan: -1.0f (left) .. 0.0f (center) .. +1.0f (right)
    void setPan(float pan) noexcept;
    float getPan() const noexcept;

    // balance: -1.0f (attenuates right) .. 0.0f (equal) .. +1.0f (attenuates left)
    void setBalance(float balance) noexcept;
    float getBalance() const noexcept;

    void setMonoMode(bool monoEnabled) noexcept;
    bool isMonoMode() const noexcept;

    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;

private:
    int mSampleRate = kDefaultSampleRate;

    std::atomic<float> mTargetPan{0.0f};
    std::atomic<float> mTargetBalance{0.0f};
    std::atomic<bool> mTargetMonoMode{false};

    float mCurrentPan = 0.0f;
    float mCurrentBalance = 0.0f;
    float mCurrentMonoMix = 0.0f;
    float mSmoothCoeff = 0.002f;
};

} // namespace audia
