#include "StereoControl.h"
#include <cmath>

namespace audia {

StereoControl::StereoControl() noexcept {
    setSampleRate(kDefaultSampleRate);
    reset();
}

void StereoControl::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return;
    }
    mSampleRate = sampleRate;
    mSmoothCoeff = computeSmoothingCoeff(mSampleRate, 12.0f);
}

void StereoControl::reset() noexcept {
    mCurrentPan = mTargetPan.load(std::memory_order_relaxed);
    mCurrentBalance = mTargetBalance.load(std::memory_order_relaxed);
    mCurrentMonoMix = mTargetMonoMode.load(std::memory_order_relaxed) ? 1.0f : 0.0f;
}

void StereoControl::setPositionLeft() noexcept {
    setPan(-1.0f);
}

void StereoControl::setPositionCenter() noexcept {
    setPan(0.0f);
}

void StereoControl::setPositionRight() noexcept {
    setPan(1.0f);
}

void StereoControl::setPan(float pan) noexcept {
    const float safe = std::isfinite(pan) ? clampf(pan, -1.0f, 1.0f) : 0.0f;
    mTargetPan.store(safe, std::memory_order_relaxed);
}

float StereoControl::getPan() const noexcept {
    return mTargetPan.load(std::memory_order_relaxed);
}

void StereoControl::setBalance(float balance) noexcept {
    const float safe = std::isfinite(balance) ? clampf(balance, -1.0f, 1.0f) : 0.0f;
    mTargetBalance.store(safe, std::memory_order_relaxed);
}

float StereoControl::getBalance() const noexcept {
    return mTargetBalance.load(std::memory_order_relaxed);
}

void StereoControl::setMonoMode(bool monoEnabled) noexcept {
    mTargetMonoMode.store(monoEnabled, std::memory_order_relaxed);
}

bool StereoControl::isMonoMode() const noexcept {
    return mTargetMonoMode.load(std::memory_order_relaxed);
}

void StereoControl::processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept {
    if (interleavedBuffer == nullptr || numFrames == 0 || !isSupportedChannelCount(channels)) {
        return;
    }

    if (channels == 1) {
        // Mono stream already has a single centered channel; keep clean without invalid indexing.
        return;
    }

    const float targetPan = mTargetPan.load(std::memory_order_relaxed);
    const float targetBalance = mTargetBalance.load(std::memory_order_relaxed);
    const float targetMonoMix = mTargetMonoMode.load(std::memory_order_relaxed) ? 1.0f : 0.0f;

    const bool isIdleCenterStereo =
        std::fabs(mCurrentPan) < 1.0e-5f &&
        std::fabs(targetPan) < 1.0e-5f &&
        std::fabs(mCurrentBalance) < 1.0e-5f &&
        std::fabs(targetBalance) < 1.0e-5f &&
        mCurrentMonoMix < 1.0e-5f &&
        targetMonoMix < 1.0e-5f;

    if (isIdleCenterStereo) {
        return;
    }

    for (size_t i = 0; i < numFrames; ++i) {
        mCurrentPan += (targetPan - mCurrentPan) * mSmoothCoeff;
        mCurrentBalance += (targetBalance - mCurrentBalance) * mSmoothCoeff;
        mCurrentMonoMix += (targetMonoMix - mCurrentMonoMix) * mSmoothCoeff;

        const size_t idx = i * 2;
        const float inL = sanitizeSample(interleavedBuffer[idx]);
        const float inR = sanitizeSample(interleavedBuffer[idx + 1]);

        // Mono fold-down blend (0.0 = pure stereo, 1.0 = true equal-weight mono sum)
        const float monoSignal = 0.5f * (inL + inR);
        const float srcL = inL + (monoSignal - inL) * mCurrentMonoMix;
        const float srcR = inR + (monoSignal - inR) * mCurrentMonoMix;

        // Equal-power panning law normalized so center (pan = 0) yields exact 1.0 / 1.0 unity
        const float theta = (mCurrentPan + 1.0f) * (kPi * 0.25f);
        const float panGainL = std::cos(theta) * kSqrt2;
        const float panGainR = std::sin(theta) * kSqrt2;

        // Independent channel balance attenuation
        const float balGainL = (mCurrentBalance > 0.0f) ? (1.0f - mCurrentBalance) : 1.0f;
        const float balGainR = (mCurrentBalance < 0.0f) ? (1.0f + mCurrentBalance) : 1.0f;

        interleavedBuffer[idx] = flushDenormal(srcL * panGainL * balGainL);
        interleavedBuffer[idx + 1] = flushDenormal(srcR * panGainR * balGainR);
    }
}

} // namespace audia
