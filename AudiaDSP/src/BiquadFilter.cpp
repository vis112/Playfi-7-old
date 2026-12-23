#include "BiquadFilter.h"
#include <cmath>

namespace audia {

namespace {
constexpr double kTwoPiD = 6.28318530717958647692;
constexpr int kSmoothingControlInterval = 4;
} // namespace

BiquadFilter::BiquadFilter() noexcept {
    setSampleRate(kDefaultSampleRate);
    configure(BiquadType::Bypass, 1000.0f, kInvSqrt2, 0.0f, true);
}

void BiquadFilter::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return;
    }
    mSampleRate = sampleRate;
    mSmoothCoeff = computeSmoothingCoeff(mSampleRate, 18.0f);
    mBlockSmoothCoeff = 1.0f - std::pow(1.0f - mSmoothCoeff, static_cast<float>(kSmoothingControlInterval));
    // Re-clamp frequency safely below Nyquist and recompute current coefficients
    const float maxFreq = 0.48f * static_cast<float>(mSampleRate);
    mTargetFreqHz = clampf(mTargetFreqHz, 5.0f, maxFreq);
    mCurrentFreqHz = clampf(mCurrentFreqHz, 5.0f, maxFreq);
    mCoeffs = calculateCoefficients(mType, mCurrentFreqHz, mCurrentQ, mCurrentGainDb);
}

void BiquadFilter::reset() noexcept {
    mZ1.fill(0.0);
    mZ2.fill(0.0);
    mCurrentFreqHz = mTargetFreqHz;
    mCurrentQ = mTargetQ;
    mCurrentGainDb = mTargetGainDb;
    mIsRamping = false;
    mControlCounter = 0;
    mCoeffs = calculateCoefficients(mType, mCurrentFreqHz, mCurrentQ, mCurrentGainDb);
}

void BiquadFilter::configure(
    BiquadType type,
    float frequencyHz,
    float q,
    float gainDb,
    bool immediate
) noexcept {
    const float maxFreq = 0.48f * static_cast<float>(mSampleRate);
    const float safeFreq = isFiniteFast(frequencyHz) ? clampf(frequencyHz, 5.0f, maxFreq) : 1000.0f;
    const float safeQ = isFiniteFast(q) ? clampf(q, 0.1f, 24.0f) : kInvSqrt2;
    const float safeGain = isFiniteFast(gainDb) ? clampf(gainDb, -30.0f, 60.0f) : 0.0f;

    if (!immediate &&
        mType == type &&
        std::fabs(mTargetFreqHz - safeFreq) <= 1.0e-3f &&
        std::fabs(mTargetQ - safeQ) <= 1.0e-4f &&
        std::fabs(mTargetGainDb - safeGain) <= 1.0e-4f) {
        return;
    }

    const bool wasBypass = (mType == BiquadType::Bypass);
    const bool isGainFilter = (type == BiquadType::PeakingEQ ||
                               type == BiquadType::LowShelf ||
                               type == BiquadType::HighShelf);
    const bool typeChanged = (mType != type);
    mType = type;
    mTargetFreqHz = safeFreq;
    mTargetQ = safeQ;
    mTargetGainDb = safeGain;

    if (immediate || (typeChanged && !(wasBypass && isGainFilter))) {
        mCurrentFreqHz = mTargetFreqHz;
        mCurrentQ = mTargetQ;
        mCurrentGainDb = mTargetGainDb;
        mIsRamping = false;
        mControlCounter = 0;
        mCoeffs = calculateCoefficients(mType, mCurrentFreqHz, mCurrentQ, mCurrentGainDb);
    } else {
        if (typeChanged && wasBypass && isGainFilter) {
            mCurrentFreqHz = mTargetFreqHz;
            mCurrentQ = mTargetQ;
            mCurrentGainDb = 0.0f;
            mCoeffs = Coefficients{};
        }
        mIsRamping = (std::fabs(mTargetFreqHz - mCurrentFreqHz) > 1.0e-3f) ||
                     (std::fabs(mTargetQ - mCurrentQ) > 1.0e-4f) ||
                     (std::fabs(mTargetGainDb - mCurrentGainDb) > 1.0e-4f);
        if (mIsRamping) {
            mIsUnity = false;
        }
    }

    if (!mIsRamping) {
        mIsUnity = (mType == BiquadType::Bypass) ||
                   (isGainFilter && std::fabs(mTargetGainDb) < 1.0e-4f);
    }
}

void BiquadFilter::setType(BiquadType type, bool immediate) noexcept {
    configure(type, mTargetFreqHz, mTargetQ, mTargetGainDb, immediate);
}

void BiquadFilter::setFrequency(float frequencyHz, bool immediate) noexcept {
    configure(mType, frequencyHz, mTargetQ, mTargetGainDb, immediate);
}

void BiquadFilter::setQ(float q, bool immediate) noexcept {
    configure(mType, mTargetFreqHz, q, mTargetGainDb, immediate);
}

void BiquadFilter::setGainDb(float gainDb, bool immediate) noexcept {
    configure(mType, mTargetFreqHz, mTargetQ, gainDb, immediate);
}

bool BiquadFilter::checkStability(const Coefficients& c) noexcept {
    if (!isFiniteFastD(c.b0) || !isFiniteFastD(c.b1) || !isFiniteFastD(c.b2) ||
        !isFiniteFastD(c.a1) || !isFiniteFastD(c.a2)) {
        return false;
    }
    // Jury stability criterion for 2nd-order polynomial 1 + a1*z^-1 + a2*z^-2:
    // |a2| < 1 and |a1| < 1 + a2
    constexpr double kMargin = 1.0e-7;
    if (std::fabs(c.a2) >= (1.0 - kMargin)) {
        return false;
    }
    if (std::fabs(c.a1) >= (1.0 + c.a2 - kMargin)) {
        return false;
    }
    return true;
}

BiquadFilter::Coefficients BiquadFilter::calculateCoefficients(
    BiquadType type,
    double freqHz,
    double q,
    double gainDb
) const noexcept {
    Coefficients unity{};

    if (type == BiquadType::Bypass) {
        return unity;
    }
    if ((type == BiquadType::PeakingEQ ||
         type == BiquadType::LowShelf ||
         type == BiquadType::HighShelf) &&
        std::fabs(gainDb) < 1.0e-5) {
        return unity;
    }

    const double fs = static_cast<double>(mSampleRate);
    const double safeFreq = clampd(freqHz, 5.0, 0.48 * fs);
    const double safeQ = clampd(q, 0.1, 24.0);
    const double safeGain = clampd(gainDb, -30.0, 60.0);

    // Bilinear transform pre-warped angular frequency
    const double omega0 = kTwoPiD * safeFreq / fs;
    const double sinW0 = std::sin(omega0);
    const double cosW0 = std::cos(omega0);
    const double alpha = sinW0 / (2.0 * safeQ);
    const double A = std::pow(10.0, safeGain / 40.0);

    double b0 = 1.0;
    double b1 = 0.0;
    double b2 = 0.0;
    double a0 = 1.0;
    double a1 = 0.0;
    double a2 = 0.0;

    switch (type) {
        case BiquadType::PeakingEQ: {
            const double alphaMulA = alpha * A;
            const double alphaDivA = alpha / A;
            b0 = 1.0 + alphaMulA;
            b1 = -2.0 * cosW0;
            b2 = 1.0 - alphaMulA;
            a0 = 1.0 + alphaDivA;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alphaDivA;
            break;
        }
        case BiquadType::LowShelf: {
            // RBJ low-shelf slope form. Q=1.0 maps to the reference Bass Boost
            // shelf slope of 1.0; the old 0.35..0.75 clamp altered that control.
            const double shelfSlope = clampd(safeQ, 0.1, 1.0);
            const double shelfAlpha = (sinW0 * 0.5) * std::sqrt(
                (A + 1.0 / A) * (1.0 / shelfSlope - 1.0) + 2.0
            );
            const double sqrtA = std::sqrt(A);
            const double twoSqrtAAlpha = 2.0 * sqrtA * shelfAlpha;
            const double aPlus1 = A + 1.0;
            const double aMinus1 = A - 1.0;
            b0 = A * (aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha);
            b1 = 2.0 * A * (aMinus1 - aPlus1 * cosW0);
            b2 = A * (aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha);
            a0 = aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha;
            a1 = -2.0 * (aMinus1 + aPlus1 * cosW0);
            a2 = aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha;
            break;
        }
        case BiquadType::HighShelf: {
            const double shelfQ = clampd(safeQ, 0.35, 0.75);
            const double shelfAlpha = sinW0 / (2.0 * shelfQ);
            const double sqrtA = std::sqrt(A);
            const double twoSqrtAAlpha = 2.0 * sqrtA * shelfAlpha;
            const double aPlus1 = A + 1.0;
            const double aMinus1 = A - 1.0;
            b0 = A * (aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha);
            b1 = -2.0 * A * (aMinus1 + aPlus1 * cosW0);
            b2 = A * (aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha);
            a0 = aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha;
            a1 = 2.0 * (aMinus1 - aPlus1 * cosW0);
            a2 = aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha;
            break;
        }
        case BiquadType::LowPass: {
            const double oneMinusCos = 1.0 - cosW0;
            b0 = oneMinusCos * 0.5;
            b1 = oneMinusCos;
            b2 = oneMinusCos * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::HighPass: {
            const double onePlusCos = 1.0 + cosW0;
            b0 = onePlusCos * 0.5;
            b1 = -onePlusCos;
            b2 = onePlusCos * 0.5;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::AllPass: {
            b0 = 1.0 - alpha;
            b1 = -2.0 * cosW0;
            b2 = 1.0 + alpha;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW0;
            a2 = 1.0 - alpha;
            break;
        }
        case BiquadType::Bypass:
        default:
            return unity;
    }

    if (std::fabs(a0) < 1.0e-15 || !isFiniteFastD(a0)) {
        return unity;
    }

    const double invA0 = 1.0 / a0;
    Coefficients result{
        b0 * invA0,
        b1 * invA0,
        b2 * invA0,
        a1 * invA0,
        a2 * invA0
    };

    if (!checkStability(result)) {
        return unity;
    }
    return result;
}

void BiquadFilter::updateSmoothingStep() noexcept {
    if (!mIsRamping) {
        return;
    }

    // Exponentially approach target parameters across kSmoothingControlInterval samples
    mCurrentFreqHz += (mTargetFreqHz - mCurrentFreqHz) * mBlockSmoothCoeff;
    mCurrentQ += (mTargetQ - mCurrentQ) * mBlockSmoothCoeff;
    mCurrentGainDb += (mTargetGainDb - mCurrentGainDb) * mBlockSmoothCoeff;

    const bool freqDone = std::fabs(mTargetFreqHz - mCurrentFreqHz) <= 5.0e-3f;
    const bool qDone = std::fabs(mTargetQ - mCurrentQ) <= 5.0e-4f;
    const bool gainDone = std::fabs(mTargetGainDb - mCurrentGainDb) <= 5.0e-4f;

    if (freqDone && qDone && gainDone) {
        mCurrentFreqHz = mTargetFreqHz;
        mCurrentQ = mTargetQ;
        mCurrentGainDb = mTargetGainDb;
        mIsRamping = false;
        mIsUnity = (mType == BiquadType::Bypass) ||
                   ((mType == BiquadType::PeakingEQ ||
                     mType == BiquadType::LowShelf ||
                     mType == BiquadType::HighShelf) &&
                    std::fabs(mTargetGainDb) < 1.0e-4f);
    }

    mCoeffs = calculateCoefficients(mType, mCurrentFreqHz, mCurrentQ, mCurrentGainDb);
}

float BiquadFilter::processSample(float input, int channel) noexcept {
    if (channel < 0 || channel >= kMaxChannels) {
        return sanitizeSample(input);
    }

    if (mIsRamping) {
        if (mControlCounter == 0) {
            updateSmoothingStep();
        }
        mControlCounter = (mControlCounter + 1) & (kSmoothingControlInterval - 1);
    }

    const double x = static_cast<double>(sanitizeSample(input));
    if (mIsUnity && !mIsRamping) {
        // Maintain clean zeroed state when filter is flat/bypassed
        mZ1[channel] = 0.0;
        mZ2[channel] = 0.0;
        return static_cast<float>(x);
    }

    const double y = mCoeffs.b0 * x + mZ1[channel];
    mZ1[channel] = flushDenormalD(mCoeffs.b1 * x - mCoeffs.a1 * y + mZ2[channel]);
    mZ2[channel] = flushDenormalD(mCoeffs.b2 * x - mCoeffs.a2 * y);

    if (!isFiniteFastD(y)) {
        mZ1[channel] = 0.0;
        mZ2[channel] = 0.0;
        return static_cast<float>(x);
    }

    return flushDenormal(static_cast<float>(y));
}

void BiquadFilter::processMonoBlock(float* buffer, size_t numFrames) noexcept {
    if (buffer == nullptr || numFrames == 0) {
        return;
    }
    if (mIsUnity && !mIsRamping) {
        mZ1[0] = 0.0;
        mZ2[0] = 0.0;
        return;
    }

    for (size_t i = 0; i < numFrames; ++i) {
        if (mIsRamping) {
            if (mControlCounter == 0) {
                updateSmoothingStep();
            }
            mControlCounter = (mControlCounter + 1) & (kSmoothingControlInterval - 1);
        }
        const double x = static_cast<double>(sanitizeSample(buffer[i]));
        const double y = mCoeffs.b0 * x + mZ1[0];
        mZ1[0] = flushDenormalD(mCoeffs.b1 * x - mCoeffs.a1 * y + mZ2[0]);
        mZ2[0] = flushDenormalD(mCoeffs.b2 * x - mCoeffs.a2 * y);
        if (!isFiniteFastD(y)) {
            mZ1[0] = 0.0;
            mZ2[0] = 0.0;
            buffer[i] = static_cast<float>(x);
        } else {
            buffer[i] = flushDenormal(static_cast<float>(y));
        }
    }
}

void BiquadFilter::processStereoBlock(float* interleavedBuffer, size_t numFrames) noexcept {
    if (interleavedBuffer == nullptr || numFrames == 0) {
        return;
    }
    if (mIsUnity && !mIsRamping) {
        mZ1[0] = 0.0;
        mZ2[0] = 0.0;
        mZ1[1] = 0.0;
        mZ2[1] = 0.0;
        return;
    }

    for (size_t i = 0; i < numFrames; ++i) {
        if (mIsRamping) {
            if (mControlCounter == 0) {
                updateSmoothingStep();
            }
            mControlCounter = (mControlCounter + 1) & (kSmoothingControlInterval - 1);
        }

        const size_t idx = i * 2;
        const double xL = static_cast<double>(sanitizeSample(interleavedBuffer[idx]));
        const double yL = mCoeffs.b0 * xL + mZ1[0];
        mZ1[0] = flushDenormalD(mCoeffs.b1 * xL - mCoeffs.a1 * yL + mZ2[0]);
        mZ2[0] = flushDenormalD(mCoeffs.b2 * xL - mCoeffs.a2 * yL);
        if (!isFiniteFastD(yL)) {
            mZ1[0] = 0.0;
            mZ2[0] = 0.0;
            interleavedBuffer[idx] = static_cast<float>(xL);
        } else {
            interleavedBuffer[idx] = flushDenormal(static_cast<float>(yL));
        }

        const double xR = static_cast<double>(sanitizeSample(interleavedBuffer[idx + 1]));
        const double yR = mCoeffs.b0 * xR + mZ1[1];
        mZ1[1] = flushDenormalD(mCoeffs.b1 * xR - mCoeffs.a1 * yR + mZ2[1]);
        mZ2[1] = flushDenormalD(mCoeffs.b2 * xR - mCoeffs.a2 * yR);
        if (!isFiniteFastD(yR)) {
            mZ1[1] = 0.0;
            mZ2[1] = 0.0;
            interleavedBuffer[idx + 1] = static_cast<float>(xR);
        } else {
            interleavedBuffer[idx + 1] = flushDenormal(static_cast<float>(yR));
        }
    }
}

void BiquadFilter::processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept {
    if (channels == 1) {
        processMonoBlock(interleavedBuffer, numFrames);
    } else if (channels == 2) {
        processStereoBlock(interleavedBuffer, numFrames);
    }
}

bool BiquadFilter::isBypassOrUnity() const noexcept {
    return mIsUnity && !mIsRamping;
}

bool BiquadFilter::isStable() const noexcept {
    return checkStability(mCoeffs);
}

} // namespace audia
