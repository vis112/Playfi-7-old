#pragma once

#include "BassBoost.h"
#include "DSPParameters.h"
#include "DynamicsProcessor.h"
#include "Equalizer.h"
#include "Reverb.h"
#include "StereoControl.h"
#include "TrebleBoost.h"
#include <array>
#include <atomic>
#include <cstddef>

namespace audia {

class DSPProcessor {
public:
    DSPProcessor() noexcept;
    ~DSPProcessor() noexcept = default;

    DSPProcessor(const DSPProcessor&) = delete;
    DSPProcessor& operator=(const DSPProcessor&) = delete;

    bool setSampleRate(int sampleRate) noexcept;
    int getSampleRate() const noexcept { return mSampleRate.load(std::memory_order_relaxed); }

    bool setChannelCount(int channelCount) noexcept;
    int getChannelCount() const noexcept { return mChannelCount.load(std::memory_order_relaxed); }

    void reset() noexcept;

    void setEnabled(bool enabled) noexcept;
    bool isEnabled() const noexcept;

    void setInputHeadroomDb(float headroomDb) noexcept;
    void setMasterGainDb(float gainDb) noexcept;

    void setEqualizerEnabled(bool enabled) noexcept;
    void setEqualizerPreampDb(float preampDb) noexcept;
    bool setEqualizerBand(size_t bandIndex, float gainDb, float q = 0.0f) noexcept;
    void setEqualizerFlat() noexcept;

    void setBassBoost(bool enabled, float strength, float centerFreqHz = kDefaultBassCenterFreqHz, float q = kDefaultBassQ) noexcept;
    void setSubBass(bool frequencyEnabled, bool volumeEnabled, float strengthDb, float cutoffHz) noexcept;
    void setTrebleBoost(bool enabled, float strength, float centerFreqHz = kDefaultTrebleCenterFreqHz, float q = kDefaultTrebleQ) noexcept;
    void setReverb(bool enabled, float roomSizePercent, float decaySeconds, float dampingPercent, float wetPercent, float dryPercent, float spreadPercent, float distancePercent = 35.0f, float depthPercent = -1.0f, float diffusionPercent = -1.0f) noexcept;
    void setReverbAlgorithm(int algorithm) noexcept;

    void setStereoPosition(float pan, float balance = 0.0f) noexcept;
    void setMonoMode(bool monoEnabled) noexcept;

    /**
     * Real-time audio processing callback.
     * Supports in-place (input == output) or separate buffers of arbitrary frame count.
     * Performs ZERO heap allocation, ZERO locks, ZERO logging, and ZERO file I/O.
     */
    bool process(const float* input, float* output, size_t numFrames) noexcept;

    Equalizer& equalizer() noexcept { return mEqualizer; }
    BassBoost& bassBoost() noexcept { return mBassBoost; }
    TrebleBoost& trebleBoost() noexcept { return mTrebleBoost; }
    StereoControl& stereoControl() noexcept { return mStereoControl; }
    Reverb& reverb() noexcept { return mReverb; }
    DynamicsProcessor& dynamics() noexcept { return mDynamics; }

private:

    std::atomic<int> mSampleRate{kDefaultSampleRate};
    std::atomic<int> mChannelCount{kDefaultChannelCount};
    std::atomic<bool> mEnabled{true};

    int mActiveSampleRate = kDefaultSampleRate;
    float mCurrentBypassMix = 1.0f;
    float mBypassSmoothCoeff = 0.004f;

    // Fixed stack/member scratch buffers to process arbitrary buffer sizes with 0 heap allocations
    std::array<float, kProcessBlockFrames * kMaxChannels> mWorkBuffer{};
    std::array<float, kProcessBlockFrames * kMaxChannels> mDryBypassBuffer{};

    DynamicsProcessor mDynamics;
    Equalizer mEqualizer;
    BassBoost mBassBoost;
    TrebleBoost mTrebleBoost;
    StereoControl mStereoControl;
    Reverb mReverb;
};

} // namespace audia
