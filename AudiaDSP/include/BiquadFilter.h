#pragma once

#include "DSPParameters.h"
#include <array>

namespace audia {

enum class BiquadType {
    Bypass = 0,
    PeakingEQ,
    LowShelf,
    HighShelf,
    LowPass,
    HighPass,
    AllPass
};

class BiquadFilter {
public:
    BiquadFilter() noexcept;

    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;

    void configure(
        BiquadType type,
        float frequencyHz,
        float q,
        float gainDb = 0.0f,
        bool immediate = false
    ) noexcept;

    void setType(BiquadType type, bool immediate = false) noexcept;
    void setFrequency(float frequencyHz, bool immediate = false) noexcept;
    void setQ(float q, bool immediate = false) noexcept;
    void setGainDb(float gainDb, bool immediate = false) noexcept;

    float processSample(float input, int channel) noexcept;
    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;
    void processMonoBlock(float* buffer, size_t numFrames) noexcept;
    void processStereoBlock(float* interleavedBuffer, size_t numFrames) noexcept;

    bool isBypassOrUnity() const noexcept;
    bool isStable() const noexcept;
    float getFrequency() const noexcept { return mTargetFreqHz; }
    float getQ() const noexcept { return mTargetQ; }
    float getGainDb() const noexcept { return mTargetGainDb; }
    BiquadType getType() const noexcept { return mType; }

private:
    struct Coefficients {
        double b0 = 1.0;
        double b1 = 0.0;
        double b2 = 0.0;
        double a1 = 0.0;
        double a2 = 0.0;
    };

    static bool checkStability(const Coefficients& c) noexcept;
    Coefficients calculateCoefficients(
        BiquadType type,
        double freqHz,
        double q,
        double gainDb
    ) const noexcept;
    void updateSmoothingStep() noexcept;

    int mSampleRate = kDefaultSampleRate;
    BiquadType mType = BiquadType::Bypass;

    float mTargetFreqHz = 1000.0f;
    float mTargetQ = kInvSqrt2;
    float mTargetGainDb = 0.0f;

    float mCurrentFreqHz = 1000.0f;
    float mCurrentQ = kInvSqrt2;
    float mCurrentGainDb = 0.0f;

    float mSmoothCoeff = 0.002f;
    float mBlockSmoothCoeff = 0.008f;
    int mControlCounter = 0;
    bool mIsRamping = false;
    bool mIsUnity = true;

    Coefficients mCoeffs{};
    std::array<double, kMaxChannels> mZ1{0.0, 0.0};
    std::array<double, kMaxChannels> mZ2{0.0, 0.0};
};

} // namespace audia
