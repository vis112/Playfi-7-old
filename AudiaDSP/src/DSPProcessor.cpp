#include "DSPProcessor.h"
#include <algorithm>
#include <cmath>

namespace audia {

DSPProcessor::DSPProcessor() noexcept {
    setSampleRate(kDefaultSampleRate);
    setChannelCount(kDefaultChannelCount);
    reset();
}

bool DSPProcessor::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return false;
    }
    mSampleRate.store(sampleRate, std::memory_order_relaxed);
    mActiveSampleRate = sampleRate;
    mBypassSmoothCoeff = computeSmoothingCoeff(sampleRate, 5.0f);

    mDynamics.setSampleRate(sampleRate);
    mEqualizer.setSampleRate(sampleRate);
    mBassBoost.setSampleRate(sampleRate);
    mTrebleBoost.setSampleRate(sampleRate);
    mStereoControl.setSampleRate(sampleRate);
    mReverb.setSampleRate(sampleRate);
    return true;
}

bool DSPProcessor::setChannelCount(int channelCount) noexcept {
    if (!isSupportedChannelCount(channelCount)) {
        return false;
    }
    mChannelCount.store(channelCount, std::memory_order_relaxed);
    return true;
}

void DSPProcessor::reset() noexcept {
    mWorkBuffer.fill(0.0f);
    mDryBypassBuffer.fill(0.0f);
    mCurrentBypassMix = mEnabled.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    mDynamics.reset();
    mEqualizer.reset();
    mBassBoost.reset();
    mTrebleBoost.reset();
    mStereoControl.reset();
    mReverb.reset();
}

void DSPProcessor::setEnabled(bool enabled) noexcept {
    mEnabled.store(enabled, std::memory_order_relaxed);
}

bool DSPProcessor::isEnabled() const noexcept {
    return mEnabled.load(std::memory_order_relaxed);
}

void DSPProcessor::setInputHeadroomDb(float headroomDb) noexcept {
    mDynamics.setInputHeadroomDb(headroomDb);
}

void DSPProcessor::setMasterGainDb(float gainDb) noexcept {
    mDynamics.setOutputGainDb(gainDb);
}


void DSPProcessor::setEqualizerEnabled(bool enabled) noexcept {
    mEqualizer.setEnabled(enabled);
}

void DSPProcessor::setEqualizerPreampDb(float preampDb) noexcept {
    mEqualizer.setPreampDb(preampDb);
}

bool DSPProcessor::setEqualizerBand(size_t bandIndex, float gainDb, float q) noexcept {
    const float resolvedQ = (q <= 0.0f) ? getDefaultEqQ(bandIndex) : q;
    return mEqualizer.setBand(bandIndex, gainDb, resolvedQ);
}

void DSPProcessor::setEqualizerFlat() noexcept {
    mEqualizer.setFlat();
}

void DSPProcessor::setBassBoost(
    bool enabled,
    float strength,
    float centerFreqHz,
    float q
) noexcept {
    mBassBoost.configure(enabled, strength, centerFreqHz, q);
}

void DSPProcessor::setSubBass(bool frequencyEnabled, bool volumeEnabled, float strengthDb, float cutoffHz) noexcept {
    mBassBoost.configureSubBass(frequencyEnabled, volumeEnabled, strengthDb, cutoffHz);
}

void DSPProcessor::setTrebleBoost(
    bool enabled,
    float strength,
    float centerFreqHz,
    float q
) noexcept {
    mTrebleBoost.configure(enabled, strength, centerFreqHz, q);
}

void DSPProcessor::setReverb(
    bool enabled,
    float roomSizePercent,
    float decaySeconds,
    float dampingPercent,
    float wetPercent,
    float dryPercent,
    float spreadPercent,
    float distancePercent,
    float depthPercent,
    float diffusionPercent
) noexcept {
    mReverb.configure(
        enabled,
        roomSizePercent,
        decaySeconds,
        dampingPercent,
        wetPercent,
        dryPercent,
        spreadPercent,
        distancePercent,
        depthPercent,
        diffusionPercent
    );
}

void DSPProcessor::setReverbAlgorithm(int algorithm) noexcept {
    mReverb.setAlgorithm(algorithm);
}

void DSPProcessor::setStereoPosition(float pan, float balance) noexcept {
    mStereoControl.setPan(pan);
    mStereoControl.setBalance(balance);
}

void DSPProcessor::setMonoMode(bool monoEnabled) noexcept {
    mStereoControl.setMonoMode(monoEnabled);
}

bool DSPProcessor::process(const float* input, float* output, size_t numFrames) noexcept {
    if (input == nullptr || output == nullptr || numFrames == 0) {
        return false;
    }

    const int sampleRate = mSampleRate.load(std::memory_order_relaxed);
    const int channels = mChannelCount.load(std::memory_order_relaxed);
    if (!isSupportedSampleRate(sampleRate) || !isSupportedChannelCount(channels)) {
        return false;
    }

    if (sampleRate != mActiveSampleRate) {
        setSampleRate(sampleRate);
    }

    const float targetBypassMix = mEnabled.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    size_t frameOffset = 0;
    while (frameOffset < numFrames) {
        const size_t chunkFrames = std::min(kProcessBlockFrames, numFrames - frameOffset);
        const size_t sampleOffset = frameOffset * static_cast<size_t>(channels);
        const size_t chunkSamples = chunkFrames * static_cast<size_t>(channels);

        // Input sanitization (guards NaN, Inf, denormals) into pre-allocated scratch buffers
        for (size_t s = 0; s < chunkSamples; ++s) {
            const float clean = sanitizeSample(input[sampleOffset + s]);
            mWorkBuffer[s] = clean;
            mDryBypassBuffer[s] = clampf(clean, -1.0f, 1.0f);
        }

        const bool fullyBypassed = (mCurrentBypassMix < 1.0e-5f) && (targetBypassMix < 1.0e-5f);
        if (fullyBypassed) {
            for (size_t s = 0; s < chunkSamples; ++s) {
                output[sampleOffset + s] = mDryBypassBuffer[s];
            }
            frameOffset += chunkFrames;
            continue;
        }

        float* blockPtr = mWorkBuffer.data();

        // Required order: input Gain -> EQ -> Reverb -> Bass.
        mDynamics.processInputHeadroom(blockPtr, chunkFrames, channels);
        mEqualizer.processBlock(blockPtr, chunkFrames, channels);
        mReverb.processBlock(blockPtr, chunkFrames, channels);
        mBassBoost.processBlock(blockPtr, chunkFrames, channels);
        mTrebleBoost.processBlock(blockPtr, chunkFrames, channels);
        mStereoControl.processBlock(blockPtr, chunkFrames, channels);
        mDynamics.processOutputLimiter(blockPtr, chunkFrames, channels);

        const bool fullyActive = (mCurrentBypassMix > 0.99999f) && (targetBypassMix > 0.99999f);
        if (fullyActive) {
            for (size_t s = 0; s < chunkSamples; ++s) {
                output[sampleOffset + s] = flushDenormal(blockPtr[s]);
            }
        } else {
            for (size_t f = 0; f < chunkFrames; ++f) {
                mCurrentBypassMix += (targetBypassMix - mCurrentBypassMix) * mBypassSmoothCoeff;
                if (channels == 1) {
                    const float dry = mDryBypassBuffer[f];
                    const float wet = blockPtr[f];
                    output[sampleOffset + f] = flushDenormal(dry + (wet - dry) * mCurrentBypassMix);
                } else {
                    const size_t idx = f * 2;
                    const float dryL = mDryBypassBuffer[idx];
                    const float wetL = blockPtr[idx];
                    const float dryR = mDryBypassBuffer[idx + 1];
                    const float wetR = blockPtr[idx + 1];
                    output[sampleOffset + idx] = flushDenormal(dryL + (wetL - dryL) * mCurrentBypassMix);
                    output[sampleOffset + idx + 1] = flushDenormal(dryR + (wetR - dryR) * mCurrentBypassMix);
                }
            }
        }

        frameOffset += chunkFrames;
    }

    return true;
}

} // namespace audia
