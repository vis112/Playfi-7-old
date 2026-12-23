#include "DynamicsProcessor.h"
#include <algorithm>
#include <cmath>

namespace audia {

namespace {
constexpr float kBandCeiling = 0.62f;
constexpr float kFinalCeiling = 0.995f;
}

DynamicsProcessor::DynamicsProcessor() noexcept {
    setSampleRate(kDefaultSampleRate);
    reset();
}

void DynamicsProcessor::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) return;
    mSampleRate = sampleRate;
    mParamSmoothCoeff = computeSmoothingCoeff(sampleRate, 12.0f);
    mReleaseCoeff = computeSmoothingCoeff(sampleRate, 55.0f);
    mLowCoeff = 1.0f - std::exp(-kTwoPi * 160.0f / static_cast<float>(sampleRate));
    mHighCoeff = 1.0f - std::exp(-kTwoPi * 4200.0f / static_cast<float>(sampleRate));
}

void DynamicsProcessor::reset() noexcept {
    mCurrentInputGain = dbToLinear(mTargetInputHeadroomDb.load(std::memory_order_relaxed));
    mCurrentOutputGain = dbToLinear(mTargetOutputGainDb.load(std::memory_order_relaxed));
    mLowpassL = mLowpassR = mHighpassL = mHighpassR = 0.0f;
    mLowGain = mMidGain = mHighGain = 1.0f;
    mLastPeakLinear.store(0.0f, std::memory_order_relaxed);
    mLastGainReductionDb.store(0.0f, std::memory_order_relaxed);
}

void DynamicsProcessor::setInputHeadroomDb(float db) noexcept {
    mTargetInputHeadroomDb.store(isFiniteFast(db) ? clampf(db, -24.0f, 0.0f) : 0.0f,
                                 std::memory_order_relaxed);
}
float DynamicsProcessor::getInputHeadroomDb() const noexcept {
    return mTargetInputHeadroomDb.load(std::memory_order_relaxed);
}
void DynamicsProcessor::setOutputGainDb(float db) noexcept {
    mTargetOutputGainDb.store(isFiniteFast(db) ? clampf(db, -20.0f, 20.0f) : 0.0f,
                              std::memory_order_relaxed);
}
float DynamicsProcessor::getOutputGainDb() const noexcept {
    return mTargetOutputGainDb.load(std::memory_order_relaxed);
}
void DynamicsProcessor::setLimiterEnabled(bool enabled) noexcept {
    mLimiterEnabled.store(enabled, std::memory_order_relaxed);
}
bool DynamicsProcessor::isLimiterEnabled() const noexcept {
    return mLimiterEnabled.load(std::memory_order_relaxed);
}
float DynamicsProcessor::getLastPeakLinear() const noexcept {
    return mLastPeakLinear.load(std::memory_order_relaxed);
}
float DynamicsProcessor::getLastGainReductionDb() const noexcept {
    return mLastGainReductionDb.load(std::memory_order_relaxed);
}

void DynamicsProcessor::processInputHeadroom(float* buffer, size_t frames, int channels) noexcept {
    if (!buffer || frames == 0 || !isSupportedChannelCount(channels)) return;
    const float target = dbToLinear(mTargetInputHeadroomDb.load(std::memory_order_relaxed));
    for (size_t f = 0; f < frames; ++f) {
        mCurrentInputGain += (target - mCurrentInputGain) * mParamSmoothCoeff;
        const size_t i = f * static_cast<size_t>(channels);
        buffer[i] = flushDenormal(sanitizeSample(buffer[i]) * mCurrentInputGain);
        if (channels == 2) buffer[i + 1] = flushDenormal(sanitizeSample(buffer[i + 1]) * mCurrentInputGain);
    }
}

float DynamicsProcessor::antiClipCeiling(float sample) noexcept {
    const float x = sanitizeSample(sample);
    const float a = std::fabs(x);
    if (a <= kFinalCeiling) return x;
    const float excess = a - kFinalCeiling;
    const float limited = kFinalCeiling + 0.004f * fastTanh(excess / 0.004f);
    return (x >= 0.0f ? 1.0f : -1.0f) * std::min(limited, 0.999f);
}

void DynamicsProcessor::processOutputLimiter(float* buffer, size_t frames, int channels) noexcept {
    if (!buffer || frames == 0 || !isSupportedChannelCount(channels)) return;
    const float targetOutputGain = dbToLinear(mTargetOutputGainDb.load(std::memory_order_relaxed));
    const bool limiterOn = mLimiterEnabled.load(std::memory_order_relaxed);
    float blockPeak = 0.0f;
    float minGain = 1.0f;

    for (size_t f = 0; f < frames; ++f) {
        const size_t i = f * static_cast<size_t>(channels);
        mCurrentOutputGain += (targetOutputGain - mCurrentOutputGain) * mParamSmoothCoeff;
        const float l = sanitizeSample(buffer[i]) * mCurrentOutputGain;
        const float r = channels == 2 ? sanitizeSample(buffer[i + 1]) * mCurrentOutputGain : l;

        mLowpassL += (l - mLowpassL) * mLowCoeff;
        mLowpassR += (r - mLowpassR) * mLowCoeff;
        mHighpassL += (l - mHighpassL) * mHighCoeff;
        mHighpassR += (r - mHighpassR) * mHighCoeff;

        const float lowL = mLowpassL;
        const float lowR = mLowpassR;
        const float midL = mHighpassL - mLowpassL;
        const float midR = mHighpassR - mLowpassR;
        const float highL = l - mHighpassL;
        const float highR = r - mHighpassR;

        const float lowPeak = std::max(std::fabs(lowL), std::fabs(lowR));
        const float midPeak = std::max(std::fabs(midL), std::fabs(midR));
        const float highPeak = std::max(std::fabs(highL), std::fabs(highR));
        const float lowTarget = limiterOn && lowPeak > kBandCeiling ? kBandCeiling / lowPeak : 1.0f;
        const float midTarget = limiterOn && midPeak > kBandCeiling ? kBandCeiling / midPeak : 1.0f;
        const float highTarget = limiterOn && highPeak > kBandCeiling ? kBandCeiling / highPeak : 1.0f;

        auto smoothGain = [this](float current, float target) noexcept {
            return target < current ? target : current + (target - current) * mReleaseCoeff;
        };
        mLowGain = smoothGain(mLowGain, lowTarget);
        mMidGain = smoothGain(mMidGain, midTarget);
        mHighGain = smoothGain(mHighGain, highTarget);
        minGain = std::min(minGain, std::min(mLowGain, std::min(mMidGain, mHighGain)));

        const float outL = lowL * mLowGain + midL * mMidGain + highL * mHighGain;
        const float outR = lowR * mLowGain + midR * mMidGain + highR * mHighGain;
        buffer[i] = flushDenormal(antiClipCeiling(outL));
        if (channels == 2) buffer[i + 1] = flushDenormal(antiClipCeiling(outR));
        blockPeak = std::max(blockPeak, std::max(std::fabs(buffer[i]), channels == 2 ? std::fabs(buffer[i + 1]) : 0.0f));
    }

    mLastPeakLinear.store(blockPeak, std::memory_order_relaxed);
    mLastGainReductionDb.store(minGain < 1.0f ? linearToDb(minGain) : 0.0f, std::memory_order_relaxed);
}

} // namespace audia
