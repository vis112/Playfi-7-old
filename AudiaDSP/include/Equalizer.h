#pragma once

#include "BiquadFilter.h"
#include "DSPParameters.h"
#include <array>
#include <atomic>

namespace audia {

class Equalizer {
public:
    Equalizer() noexcept;

    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;

    void setEnabled(bool enabled) noexcept;
    bool isEnabled() const noexcept;

    void setPreampDb(float preampDb) noexcept;
    float getPreampDb() const noexcept;

    bool setBandGainDb(size_t bandIndex, float gainDb) noexcept;
    float getBandGainDb(size_t bandIndex) const noexcept;

    bool setBandQ(size_t bandIndex, float q) noexcept;
    float getBandQ(size_t bandIndex) const noexcept;

    bool setBand(size_t bandIndex, float gainDb, float q) noexcept;
    void setFlat() noexcept;

    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;

    static float getCenterFrequency(size_t bandIndex) noexcept;

private:
    void syncParameters(bool immediate) noexcept;
    void computeCompensatedBandGains(
        std::array<float, kNumEqBands>& outEffectiveGainsDb,
        const std::array<float, kNumEqBands>& qs
    ) const noexcept;
    float computeAutoHeadroomLinear(
        const std::array<float, kNumEqBands>& requestedGainsDb,
        const std::array<float, kNumEqBands>& effectiveGainsDb
    ) const noexcept;

    int mSampleRate = kDefaultSampleRate;

    std::atomic<bool> mTargetEnabled{true};
    std::atomic<float> mTargetPreampDb{0.0f};
    std::array<std::atomic<float>, kNumEqBands> mTargetGainsDb{};
    std::array<std::atomic<float>, kNumEqBands> mTargetQs{};
    std::atomic<uint32_t> mParamVersion{1};
    uint32_t mLastAppliedVersion = 0;

    std::array<BiquadFilter, kNumEqBands> mBands{};
    float mCurrentPreampLinear = 1.0f;
    float mTargetPreampLinear = 1.0f;
    float mCurrentAutoHeadroom = 1.0f;
    float mTargetAutoHeadroom = 1.0f;
    float mCurrentMix = 1.0f;
    float mTargetMix = 1.0f;
    float mSmoothCoeff = 0.002f;
    bool mWasActive = false;
};

} // namespace audia
