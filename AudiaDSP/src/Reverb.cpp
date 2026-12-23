#include "Reverb.h"
#include <algorithm>
#include <cmath>

namespace audia {

namespace {

constexpr float kFdnNorm = 0.35355339f; // 1 / sqrt(8) for unitary 8x8 Fast Walsh-Hadamard mixing
constexpr float kMaxSafeFeedback = 0.962f;
constexpr float kEarlyNormScale = 0.56f;
constexpr float kReverbSendHpfHz = 220.0f;
constexpr float kVocalPocketHz = 2050.0f;
constexpr float kVocalPocketQ = 1.05f;
constexpr float kTankDampFilterHz = 3600.0f;

// Walsh-flat 8-channel bent sign vector (|WHT| == 1.0 uniformly across all 8 lines)
constexpr std::array<float, 8> kWalshFlatSigns = {
    1.0f, 1.0f, 1.0f, -1.0f,
    1.0f, 1.0f, -1.0f, 1.0f
};

// 4-stage cascaded stereo input diffuser prime delays @ 48 kHz
constexpr std::array<float, 4> kInputDiffuserLengthsL48k = {89.0f, 137.0f, 211.0f, 317.0f};
constexpr std::array<float, 4> kInputDiffuserLengthsR48k = {97.0f, 149.0f, 227.0f, 331.0f};
constexpr std::array<float, 4> kInputDiffuserWeights = {1.05f, 1.00f, 0.94f, 0.86f};

// 2-stage early reflection stereo scatterers @ 48 kHz (dissolves discrete slapback & flutter)
constexpr std::array<float, 2> kEarlyDiffuserLengthsL48k = {37.0f, 83.0f};
constexpr std::array<float, 2> kEarlyDiffuserLengthsR48k = {43.0f, 97.0f};

// 2-stage bloom cross-cloud diffusers @ 48 kHz
constexpr std::array<float, 2> kBloomDiffuserLengthsL48k = {263.0f, 397.0f};
constexpr std::array<float, 2> kBloomDiffuserLengthsR48k = {281.0f, 419.0f};

// 8 nested in-tank allpass diffuser lengths @ 48 kHz (smooth exponential echo density)
constexpr std::array<float, 8> kTankDiffuserLengths48k = {
    59.0f, 79.0f, 101.0f, 127.0f, 151.0f, 181.0f, 211.0f, 241.0f
};

// 8 non-harmonic LFO rates (Hz) dissolve metallic eigenmodes across stereo tank
constexpr std::array<float, 8> kLfoRatesHz = {
    0.31f, 0.41f, 0.53f, 0.67f, 0.79f, 0.94f, 1.09f, 1.27f
};

struct AlgorithmProfile {
    std::array<float, 8> fdnLengths48k;
    std::array<float, 8> earlyTimesMsL;
    std::array<float, 8> earlyTimesMsR;
    std::array<float, 8> earlyGains;
    float preDelayBaseMs;
    float preDelaySpanMs;
    float inputDiffCoeff;
    float tankDiffCoeff;
    float earlyDiffCoeff;
    float givensAngle;
    float hfDampScale;
    float modDepthBase;
    float bloomMix;
    float earlyLevel;
    float lateLevel;
    float crossInject;
    float defaultDepth;
    float defaultDiffusion;
};

constexpr std::array<AlgorithmProfile, 6> kAlgorithmProfiles = {{
    // 0: StudioChamber - Tight, natural acoustic room with tactile diffused early reflections
    {
        {673.0f, 797.0f, 929.0f, 1061.0f, 1201.0f, 1361.0f, 1511.0f, 1699.0f},
        {4.7f, 8.1f, 11.9f, 15.8f, 19.7f, 23.9f, 28.1f, 32.7f},
        {5.3f, 9.1f, 13.1f, 17.2f, 21.1f, 25.4f, 29.7f, 34.9f},
        {0.34f, -0.28f, 0.24f, -0.21f, 0.18f, -0.15f, 0.12f, -0.09f},
        5.5f, 18.0f, 0.54f, 0.36f, 0.40f, 0.18f, 1.00f, 1.8f, 0.08f, 0.64f, 0.60f, 0.12f, 0.38f, 0.66f
    },
    // 1: AcousticWood - Warm wooden recital / scoring room with rich body & wood air damping
    {
        {821.0f, 967.0f, 1123.0f, 1297.0f, 1471.0f, 1663.0f, 1861.0f, 2179.0f},
        {5.9f, 10.3f, 15.1f, 20.1f, 25.1f, 30.2f, 35.4f, 42.1f},
        {6.7f, 11.5f, 16.3f, 21.6f, 26.8f, 31.9f, 37.3f, 44.5f},
        {0.32f, -0.27f, 0.23f, -0.20f, 0.17f, -0.14f, 0.11f, -0.08f},
        7.0f, 24.0f, 0.58f, 0.42f, 0.44f, 0.26f, 1.12f, 3.2f, 0.16f, 0.58f, 0.70f, 0.16f, 0.50f, 0.74f
    },
    // 2: ConcertSanctuary - Spacious natural concert hall with realistic side-wall/ceiling depth
    {
        {1031.0f, 1217.0f, 1409.0f, 1627.0f, 1867.0f, 2111.0f, 2357.0f, 2741.0f},
        {7.1f, 12.9f, 19.3f, 26.0f, 32.8f, 39.4f, 46.1f, 55.1f},
        {8.3f, 14.4f, 21.0f, 27.8f, 34.6f, 41.5f, 48.3f, 57.7f},
        {0.30f, -0.26f, 0.22f, -0.19f, 0.17f, -0.14f, 0.12f, -0.09f},
        9.0f, 30.0f, 0.61f, 0.46f, 0.48f, 0.30f, 0.92f, 4.4f, 0.24f, 0.52f, 0.78f, 0.20f, 0.64f, 0.80f
    },
    // 3: CathedralAir - Vast stone & glass sanctuary with airy upper extension and soaring tail
    {
        {1279.0f, 1511.0f, 1777.0f, 2039.0f, 2293.0f, 2557.0f, 2833.0f, 3251.0f},
        {9.1f, 16.3f, 24.1f, 31.8f, 39.7f, 47.9f, 55.7f, 66.3f},
        {10.3f, 18.0f, 26.0f, 34.1f, 42.3f, 50.4f, 58.3f, 69.5f},
        {0.25f, -0.23f, 0.20f, -0.18f, 0.16f, -0.14f, 0.11f, -0.09f},
        12.0f, 36.0f, 0.64f, 0.50f, 0.52f, 0.34f, 0.72f, 5.6f, 0.38f, 0.42f, 0.86f, 0.26f, 0.76f, 0.86f
    },
    // 4: CinematicHorizon - Wide-screen scoring space with soft progressive bloom & tight low end
    {
        {1151.0f, 1409.0f, 1693.0f, 1951.0f, 2221.0f, 2503.0f, 2791.0f, 3229.0f},
        {7.9f, 14.3f, 21.5f, 28.7f, 36.1f, 43.4f, 50.8f, 60.1f},
        {9.1f, 15.8f, 23.2f, 30.5f, 37.9f, 45.3f, 52.6f, 62.5f},
        {0.20f, -0.19f, 0.18f, -0.17f, 0.15f, -0.14f, 0.12f, -0.10f},
        14.0f, 38.0f, 0.65f, 0.52f, 0.55f, 0.40f, 0.78f, 6.8f, 0.58f, 0.34f, 0.92f, 0.32f, 0.84f, 0.90f
    },
    // 5: VelvetBloom - Ultra-dense cinematic cloud with zero discrete slapback & evolving stereo swirl
    {
        {977.0f, 1213.0f, 1453.0f, 1721.0f, 1999.0f, 2287.0f, 2593.0f, 3089.0f},
        {6.7f, 12.1f, 18.5f, 25.2f, 32.3f, 39.5f, 46.9f, 57.1f},
        {7.7f, 13.3f, 20.0f, 26.9f, 34.1f, 41.4f, 49.0f, 59.3f},
        {0.15f, -0.15f, 0.15f, -0.15f, 0.14f, -0.13f, 0.12f, -0.10f},
        10.0f, 32.0f, 0.68f, 0.54f, 0.58f, 0.44f, 0.80f, 8.2f, 0.78f, 0.24f, 0.96f, 0.38f, 0.90f, 0.94f
    }
}};

inline size_t clampAlgorithmIndex(int algorithmId) noexcept {
    return static_cast<size_t>(std::clamp(algorithmId, 0, static_cast<int>(kAlgorithmProfiles.size()) - 1));
}

} // namespace

void Reverb::BandPassTap::configure(int sampleRate, float centerHz, float q) noexcept {
    const double fs = static_cast<double>(std::max(8000, sampleRate));
    const double w0 = 6.28318530717958647692 * clampd(centerHz, 40.0, 0.45 * fs) / fs;
    const double alpha = std::sin(w0) / (2.0 * clampd(q, 0.2, 8.0));
    const double cosW0 = std::cos(w0);
    const double a0 = 1.0 + alpha;
    const double invA0 = 1.0 / a0;
    // Constant 0 dB peak gain bandpass transfer function
    b0 = alpha * invA0;
    b2 = -alpha * invA0;
    a1 = (-2.0 * cosW0) * invA0;
    a2 = (1.0 - alpha) * invA0;
}

void Reverb::BandPassTap::reset() noexcept {
    z1.fill(0.0);
    z2.fill(0.0);
}

float Reverb::BandPassTap::processSample(float input, int channel) noexcept {
    if (channel < 0 || channel >= kMaxChannels) {
        return 0.0f;
    }
    const double x = static_cast<double>(sanitizeSample(input));
    const double y = b0 * x + z1[channel];
    z1[channel] = flushDenormalD(-a1 * y + z2[channel]);
    z2[channel] = flushDenormalD(b2 * x - a2 * y);
    if (!isFiniteFastD(y)) {
        z1[channel] = 0.0;
        z2[channel] = 0.0;
        return 0.0f;
    }
    return flushDenormal(static_cast<float>(y));
}

Reverb::Reverb() noexcept {
    setSampleRate(kDefaultSampleRate);
    reset();
}

void Reverb::setSampleRate(int sampleRate) noexcept {
    if (!isSupportedSampleRate(sampleRate)) {
        return;
    }
    mSampleRate = sampleRate;
    mSmoothCoeff = computeSmoothingCoeff(mSampleRate, 18.0f);
    mPreDelaySmoothCoeff = computeSmoothingCoeff(mSampleRate, 45.0f);
    mSwapRampStep = 1.0f / std::max(1.0f, 0.012f * static_cast<float>(mSampleRate));

    // 12 dB/oct 220 Hz HPF controls low-end build-up on the wet send; dry path is untouched
    mInputHpf.setSampleRate(mSampleRate);
    mInputHpf.configure(BiquadType::HighPass, kReverbSendHpfHz, kInvSqrt2, 0.0f, true);
    mVocalPresenceTap.configure(mSampleRate, kVocalPocketHz, kVocalPocketQ);

    const float fs = static_cast<float>(mSampleRate);
    const float rateScale = fs / 48000.0f;
    mTankDampAlpha = std::exp(-kTwoPi * kTankDampFilterHz / fs);

    for (size_t c = 0; c < kFdnOrder; ++c) {
        const float inc = kTwoPi * kLfoRatesHz[c] / fs;
        mFdnLfoStepCos[c] = std::cos(inc);
        mFdnLfoStepSin[c] = std::sin(inc);
    }

    // Allpass prime delay lengths are fixed per sample rate so live slider/preset changes
    // NEVER jump buffer lengths or reset circular write/read indices mid-stream.
    for (size_t d = 0; d < kNumEarlyDiffusers; ++d) {
        mEarlyDiffusersL[d].setDelay(static_cast<size_t>(std::lround(kEarlyDiffuserLengthsL48k[d] * rateScale)));
        mEarlyDiffusersR[d].setDelay(static_cast<size_t>(std::lround(kEarlyDiffuserLengthsR48k[d] * rateScale)));
    }
    for (size_t d = 0; d < kNumInputDiffusers; ++d) {
        mInputDiffusersL[d].setDelay(static_cast<size_t>(std::lround(kInputDiffuserLengthsL48k[d] * rateScale)));
        mInputDiffusersR[d].setDelay(static_cast<size_t>(std::lround(kInputDiffuserLengthsR48k[d] * rateScale)));
    }
    for (size_t d = 0; d < 2; ++d) {
        mBloomDiffusersL[d].setDelay(static_cast<size_t>(std::lround(kBloomDiffuserLengthsL48k[d] * rateScale)));
        mBloomDiffusersR[d].setDelay(static_cast<size_t>(std::lround(kBloomDiffuserLengthsR48k[d] * rateScale)));
    }
    for (size_t c = 0; c < kFdnOrder; ++c) {
        mTankDiffusers[c].setDelay(static_cast<size_t>(std::lround(kTankDiffuserLengths48k[c] * rateScale)));
    }

    updateAlgorithmGeometry();
    computeFdnFeedbacks();

    mCurrentPreDelaySamples = mTargetPreDelaySamples;
    mCurrentEarlyTapsL = mTargetEarlyTapsL;
    mCurrentEarlyTapsR = mTargetEarlyTapsR;
    mCurrentEarlyGains = mTargetEarlyGains;
    mCurrentFdnLengths = mTargetFdnLengths;
    mCurrentFdnFeedback = mTargetFdnFeedback;
    mCurrentFdnModDepth = mTargetFdnModDepth;
    mCurrentTankDrive = mTargetTankDrive;
}

void Reverb::updateAlgorithmGeometry() noexcept {
    const float fs = static_cast<float>(mSampleRate);
    const float rateScale = fs / 48000.0f;
    const float roomScale = 0.62f + 0.63f * mRoomSize; // [0.62 .. 1.25]

    const auto& profile = kAlgorithmProfiles[clampAlgorithmIndex(static_cast<int>(mActiveAlgorithm))];

    const float rawDepth = mTargetDepthPercent.load(std::memory_order_relaxed);
    const float resolvedDepth = (rawDepth >= 0.0f)
        ? clampf(rawDepth * 0.01f, 0.0f, 1.0f)
        : clampf(profile.defaultDepth + (mRoomSize - 0.5f) * 0.16f, 0.15f, 0.95f);
    mTargetDepth = resolvedDepth;

    const float rawDiffusion = mTargetDiffusionPercent.load(std::memory_order_relaxed);
    const float resolvedDiffusion = (rawDiffusion >= 0.0f)
        ? clampf(rawDiffusion * 0.01f, 0.0f, 1.0f)
        : profile.defaultDiffusion;
    mTargetDiffusion = resolvedDiffusion;

    const float preDelayMs = profile.preDelayBaseMs +
                             profile.preDelaySpanMs * (0.18f + 0.42f * mRoomSize + 0.48f * mTargetDistance);
    mTargetPreDelaySamples = clampf(preDelayMs * 0.001f * fs, 16.0f, static_cast<float>(kEarlyCapacity - 16));

    const float erScale = 0.55f + 0.75f * mRoomSize;
    for (size_t t = 0; t < kNumEarlyTaps; ++t) {
        mTargetEarlyTapsL[t] = clampf(
            profile.earlyTimesMsL[t] * erScale * 0.001f * fs,
            8.0f,
            static_cast<float>(kEarlyCapacity - 8)
        );
        mTargetEarlyTapsR[t] = clampf(
            profile.earlyTimesMsR[t] * erScale * 0.001f * fs,
            8.0f,
            static_cast<float>(kEarlyCapacity - 8)
        );
        mTargetEarlyGains[t] = profile.earlyGains[t];
    }

    for (size_t c = 0; c < kFdnOrder; ++c) {
        mTargetFdnLengths[c] = clampf(
            profile.fdnLengths48k[c] * rateScale * roomScale,
            128.0f,
            static_cast<float>(kFdnCapacity - 16)
        );
    }

    mTargetFdnModDepth = profile.modDepthBase * (0.65f + 0.55f * mRoomSize) * rateScale;

    // Diffusion dynamically governs echo density across input, early, and tank diffusers + FDN Givens angle
    const float diffScale = 0.25f + 0.95f * resolvedDiffusion;
    mTargetInputDiffCoeff = clampf(profile.inputDiffCoeff * diffScale, 0.12f, 0.70f);
    mTargetTankDiffCoeff = clampf(profile.tankDiffCoeff * diffScale, 0.12f, 0.66f);
    mTargetEarlyDiffCoeff = clampf(profile.earlyDiffCoeff * diffScale, 0.12f, 0.68f);
    mTargetGivensAngle = clampf(profile.givensAngle * (0.35f + 0.85f * resolvedDiffusion), 0.06f, 0.60f);

    mTargetHfDampScale = profile.hfDampScale;
    mTargetBloomMix = profile.bloomMix;
    mTargetEarlyLevel = profile.earlyLevel;
    mTargetLateLevel = profile.lateLevel;
    mTargetCrossInject = profile.crossInject;
}

void Reverb::computeFdnFeedbacks() noexcept {
    // RT60 attenuation per FDN delay line: g_i = 10^(-3 * L_i / (T60 * fs))
    const float effectiveT60 = clampf(mDecaySeconds * (0.72f + 0.30f * mRoomSize), 0.1f, 6.5f);
    const float fs = static_cast<float>(mSampleRate);

    for (size_t c = 0; c < kFdnOrder; ++c) {
        const float lenSamples = mTargetFdnLengths[c];
        const float g = std::pow(10.0f, -3.0f * lenSamples / (effectiveT60 * fs));
        mTargetFdnFeedback[c] = clampf(g, 0.0f, kMaxSafeFeedback);
    }

    // Calibrated tank drive keeps 8-ch FDN energy lush and audible across short rooms & long halls
    mTargetTankDrive = clampf(0.62f / std::sqrt(0.45f + 0.55f * mDecaySeconds), 0.30f, 0.65f);
}

void Reverb::resetDelayStates() noexcept {
    mInputHpf.reset();
    mVocalPresenceTap.reset();
    mInputLpState.fill(0.0f);

    mEarlyBufferL.fill(0.0f);
    mEarlyBufferR.fill(0.0f);
    mEarlyWriteIdx = 0;

    for (auto& d : mEarlyDiffusersL) {
        d.clear();
    }
    for (auto& d : mEarlyDiffusersR) {
        d.clear();
    }
    for (auto& d : mInputDiffusersL) {
        d.clear();
    }
    for (auto& d : mInputDiffusersR) {
        d.clear();
    }
    for (auto& d : mBloomDiffusersL) {
        d.clear();
    }
    for (auto& d : mBloomDiffusersR) {
        d.clear();
    }
    mBloomStateL = 0.0f;
    mBloomStateR = 0.0f;

    for (size_t c = 0; c < kFdnOrder; ++c) {
        mFdnLines[c].fill(0.0f);
        mTankDiffusers[c].clear();
        mFdnWriteIdx[c] = 0;
        mFdnDampState[c] = 0.0f;
        mFdnDcStateX[c] = 0.0f;
        mFdnDcStateY[c] = 0.0f;
        const float phase = kTwoPi * (static_cast<float>(c) / static_cast<float>(kFdnOrder));
        mFdnLfoCos[c] = std::cos(phase);
        mFdnLfoSin[c] = std::sin(phase);
    }
}

void Reverb::renormLfoOscillators() noexcept {
    for (size_t c = 0; c < kFdnOrder; ++c) {
        const float n2 = mFdnLfoCos[c] * mFdnLfoCos[c] + mFdnLfoSin[c] * mFdnLfoSin[c];
        if (n2 > 1.0e-6f) {
            const float inv = 1.0f / std::sqrt(n2);
            mFdnLfoCos[c] *= inv;
            mFdnLfoSin[c] *= inv;
        } else {
            mFdnLfoCos[c] = 1.0f;
            mFdnLfoSin[c] = 0.0f;
        }
    }
}

void Reverb::reset() noexcept {
    resetDelayStates();

    mWasActive = false;
    mPendingGeometrySwap = false;
    mGeometrySwapGain = 1.0f;
    mLastAppliedVersion = 0;
    syncParameters();

    if (mPendingGeometrySwap) {
        mActiveAlgorithm = mPendingAlgorithm;
        mRoomSize = mPendingRoomSize;
        mPendingGeometrySwap = false;
        updateAlgorithmGeometry();
        computeFdnFeedbacks();
    }

    mCurrentEnabledMix = mTargetEnabledMix;
    mCurrentWet = mTargetWet;
    mCurrentDry = mTargetDry;
    mCurrentSpread = mTargetSpread;
    mCurrentDamping = mTargetDamping;
    mCurrentDistance = mTargetDistance;
    mCurrentDepth = mTargetDepth;
    mCurrentDiffusion = mTargetDiffusion;

    mCurrentHfDampScale = mTargetHfDampScale;
    mCurrentInputDiffCoeff = mTargetInputDiffCoeff;
    mCurrentTankDiffCoeff = mTargetTankDiffCoeff;
    mCurrentEarlyDiffCoeff = mTargetEarlyDiffCoeff;
    mCurrentGivensAngle = mTargetGivensAngle;
    mCachedGivensAngle = mCurrentGivensAngle;
    mCachedGivensCos = std::cos(mCurrentGivensAngle);
    mCachedGivensSin = std::sin(mCurrentGivensAngle);
    mCurrentBloomMix = mTargetBloomMix;
    mCurrentEarlyLevel = mTargetEarlyLevel;
    mCurrentLateLevel = mTargetLateLevel;
    mCurrentCrossInject = mTargetCrossInject;

    mCurrentPreDelaySamples = mTargetPreDelaySamples;
    mCurrentEarlyTapsL = mTargetEarlyTapsL;
    mCurrentEarlyTapsR = mTargetEarlyTapsR;
    mCurrentEarlyGains = mTargetEarlyGains;
    mCurrentFdnLengths = mTargetFdnLengths;
    mCurrentFdnFeedback = mTargetFdnFeedback;
    mCurrentFdnModDepth = mTargetFdnModDepth;
    mCurrentTankDrive = mTargetTankDrive;
}

void Reverb::setEnabled(bool enabled) noexcept {
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

bool Reverb::isEnabled() const noexcept {
    return mTargetEnabled.load(std::memory_order_relaxed);
}

void Reverb::setAlgorithm(int algorithmId) noexcept {
    const int clamped = static_cast<int>(clampAlgorithmIndex(algorithmId));
    mTargetAlgorithm.store(clamped, std::memory_order_relaxed);
    mParamVersion.fetch_add(1, std::memory_order_release);
}

void Reverb::setAlgorithm(ReverbAlgorithm algorithm) noexcept {
    setAlgorithm(static_cast<int>(algorithm));
}

ReverbAlgorithm Reverb::getAlgorithm() const noexcept {
    return static_cast<ReverbAlgorithm>(mTargetAlgorithm.load(std::memory_order_relaxed));
}

void Reverb::configure(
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
    mTargetEnabled.store(enabled, std::memory_order_relaxed);
    mTargetRoomSizePercent.store(
        isFiniteFast(roomSizePercent) ? clampf(roomSizePercent, 0.0f, 100.0f) : 50.0f,
        std::memory_order_relaxed
    );
    mTargetDecaySeconds.store(
        isFiniteFast(decaySeconds) ? clampf(decaySeconds, 0.1f, 6.0f) : 1.5f,
        std::memory_order_relaxed
    );
    mTargetDampingPercent.store(
        isFiniteFast(dampingPercent) ? clampf(dampingPercent, 0.0f, 100.0f) : 50.0f,
        std::memory_order_relaxed
    );
    mTargetWetPercent.store(
        isFiniteFast(wetPercent) ? clampf(wetPercent, 0.0f, 100.0f) : 25.0f,
        std::memory_order_relaxed
    );
    mTargetDryPercent.store(
        isFiniteFast(dryPercent) ? clampf(dryPercent, 0.0f, 100.0f) : 100.0f,
        std::memory_order_relaxed
    );
    mTargetSpreadPercent.store(
        isFiniteFast(spreadPercent) ? clampf(spreadPercent, 0.0f, 100.0f) : 100.0f,
        std::memory_order_relaxed
    );
    mTargetDistancePercent.store(
        isFiniteFast(distancePercent) ? clampf(distancePercent, 0.0f, 100.0f) : 35.0f,
        std::memory_order_relaxed
    );
    mTargetDepthPercent.store(
        (!isFiniteFast(depthPercent) || depthPercent < 0.0f) ? -1.0f : clampf(depthPercent, 0.0f, 100.0f),
        std::memory_order_relaxed
    );
    mTargetDiffusionPercent.store(
        (!isFiniteFast(diffusionPercent) || diffusionPercent < 0.0f) ? -1.0f : clampf(diffusionPercent, 0.0f, 100.0f),
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

void Reverb::setDepthPercent(float depthPercent) noexcept {
    mTargetDepthPercent.store(
        (!isFiniteFast(depthPercent) || depthPercent < 0.0f) ? -1.0f : clampf(depthPercent, 0.0f, 100.0f),
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getDepthPercent() const noexcept {
    const float raw = mTargetDepthPercent.load(std::memory_order_relaxed);
    if (raw >= 0.0f) {
        return raw;
    }
    const auto& profile = kAlgorithmProfiles[clampAlgorithmIndex(mTargetAlgorithm.load(std::memory_order_relaxed))];
    const float room = mTargetRoomSizePercent.load(std::memory_order_relaxed) * 0.01f;
    return clampf(profile.defaultDepth + (room - 0.5f) * 0.16f, 0.15f, 0.95f) * 100.0f;
}

void Reverb::setSpreadPercent(float spreadPercent) noexcept {
    mTargetSpreadPercent.store(
        isFiniteFast(spreadPercent) ? clampf(spreadPercent, 0.0f, 100.0f) : 100.0f,
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getSpreadPercent() const noexcept {
    return mTargetSpreadPercent.load(std::memory_order_relaxed);
}

void Reverb::setDistancePercent(float distancePercent) noexcept {
    mTargetDistancePercent.store(
        isFiniteFast(distancePercent) ? clampf(distancePercent, 0.0f, 100.0f) : 35.0f,
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getDistancePercent() const noexcept {
    return mTargetDistancePercent.load(std::memory_order_relaxed);
}

void Reverb::setDecaySeconds(float decaySeconds) noexcept {
    mTargetDecaySeconds.store(
        isFiniteFast(decaySeconds) ? clampf(decaySeconds, 0.1f, 6.0f) : 1.5f,
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getDecaySeconds() const noexcept {
    return mTargetDecaySeconds.load(std::memory_order_relaxed);
}

void Reverb::setDiffusionPercent(float diffusionPercent) noexcept {
    mTargetDiffusionPercent.store(
        (!isFiniteFast(diffusionPercent) || diffusionPercent < 0.0f) ? -1.0f : clampf(diffusionPercent, 0.0f, 100.0f),
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getDiffusionPercent() const noexcept {
    const float raw = mTargetDiffusionPercent.load(std::memory_order_relaxed);
    if (raw >= 0.0f) {
        return raw;
    }
    const auto& profile = kAlgorithmProfiles[clampAlgorithmIndex(mTargetAlgorithm.load(std::memory_order_relaxed))];
    return profile.defaultDiffusion * 100.0f;
}

void Reverb::setDampingPercent(float dampingPercent) noexcept {
    mTargetDampingPercent.store(
        isFiniteFast(dampingPercent) ? clampf(dampingPercent, 0.0f, 100.0f) : 50.0f,
        std::memory_order_relaxed
    );
    mParamVersion.fetch_add(1, std::memory_order_release);
}

float Reverb::getDampingPercent() const noexcept {
    return mTargetDampingPercent.load(std::memory_order_relaxed);
}

void Reverb::syncParameters() noexcept {
    const uint32_t ver = mParamVersion.load(std::memory_order_acquire);
    if (ver == mLastAppliedVersion) {
        return;
    }
    mLastAppliedVersion = ver;

    const bool enabled = mTargetEnabled.load(std::memory_order_relaxed);
    mTargetEnabledMix = enabled ? 1.0f : 0.0f;

    const auto newAlgorithm = static_cast<ReverbAlgorithm>(
        clampAlgorithmIndex(mTargetAlgorithm.load(std::memory_order_relaxed))
    );
    const float newRoomSize = mTargetRoomSizePercent.load(std::memory_order_relaxed) * 0.01f;
    const float newDecay = mTargetDecaySeconds.load(std::memory_order_relaxed);
    const float newDistance = mTargetDistancePercent.load(std::memory_order_relaxed) * 0.01f;

    const bool algorithmChanged = (newAlgorithm != mActiveAlgorithm);
    const bool roomChanged = (std::fabs(newRoomSize - mRoomSize) > 0.005f);
    const bool decayChanged = algorithmChanged || roomChanged ||
                              (std::fabs(newDecay - mDecaySeconds) > 1.0e-3f);

    mDecaySeconds = newDecay;
    mTargetDistance = newDistance;

    if (algorithmChanged || roomChanged) {
        if (!mWasActive || mCurrentEnabledMix < 1.0e-4f) {
            mActiveAlgorithm = newAlgorithm;
            mRoomSize = newRoomSize;
            mPendingAlgorithm = newAlgorithm;
            mPendingRoomSize = newRoomSize;
            mPendingGeometrySwap = false;
            mGeometrySwapGain = 1.0f;
            updateAlgorithmGeometry();
            computeFdnFeedbacks();
            mCurrentPreDelaySamples = mTargetPreDelaySamples;
            mCurrentEarlyTapsL = mTargetEarlyTapsL;
            mCurrentEarlyTapsR = mTargetEarlyTapsR;
            mCurrentEarlyGains = mTargetEarlyGains;
            mCurrentFdnLengths = mTargetFdnLengths;
            mCurrentFdnFeedback = mTargetFdnFeedback;
        } else {
            // Schedule click-free, zero-Doppler 12 ms wet fade-swap while dry audio passes untouched
            mPendingAlgorithm = newAlgorithm;
            mPendingRoomSize = newRoomSize;
            mPendingGeometrySwap = true;
        }
    } else {
        // Update live Depth, Diffusion, Distance, Decay without any wet swap mute or click
        updateAlgorithmGeometry();
        if (decayChanged) {
            computeFdnFeedbacks();
        }
    }

    mTargetDamping = clampf(mTargetDampingPercent.load(std::memory_order_relaxed) * 0.0088f, 0.02f, 0.88f);
    mTargetWet = mTargetWetPercent.load(std::memory_order_relaxed) * 0.01f;
    mTargetDry = mTargetDryPercent.load(std::memory_order_relaxed) * 0.01f;
    mTargetSpread = mTargetSpreadPercent.load(std::memory_order_relaxed) * 0.01f;
}

float Reverb::readEarlyLinear(
    const std::array<float, kEarlyCapacity>& buffer,
    float delaySamples
) const noexcept {
    const float safeDelay = clampf(delaySamples, 2.0f, static_cast<float>(kEarlyCapacity - 4));
    const size_t d0 = static_cast<size_t>(safeDelay);
    const float frac = safeDelay - static_cast<float>(d0);
    const size_t idx0 = (mEarlyWriteIdx + kEarlyCapacity - d0) & kEarlyMask;
    const size_t idx1 = (idx0 + kEarlyCapacity - 1) & kEarlyMask;
    return buffer[idx0] * (1.0f - frac) + buffer[idx1] * frac;
}

void Reverb::processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept {
    if (interleavedBuffer == nullptr || numFrames == 0 || !isSupportedChannelCount(channels)) {
        return;
    }

    syncParameters();

    const bool fullyOff = (mCurrentEnabledMix < 1.0e-5f) && (mTargetEnabledMix < 1.0e-5f);
    if (fullyOff) {
        if (mWasActive) {
            reset();
        }
        return;
    }
    mWasActive = true;

    // Passivity-normalized DC blocker: |H(z)| <= 1.0 across entire [0, Nyquist] spectrum
    constexpr float kDcBlockCoeff = 0.995f;
    constexpr float kDcBlockNorm = 0.5f * (1.0f + kDcBlockCoeff);
    const float oneMinusDampAlpha = 1.0f - mTankDampAlpha;

    for (size_t i = 0; i < numFrames; ++i) {
        if ((i & 255u) == 0u) {
            renormLfoOscillators();
        }

        mCurrentEnabledMix += (mTargetEnabledMix - mCurrentEnabledMix) * mSmoothCoeff;
        mCurrentWet += (mTargetWet - mCurrentWet) * mSmoothCoeff;
        mCurrentDry += (mTargetDry - mCurrentDry) * mSmoothCoeff;
        mCurrentSpread += (mTargetSpread - mCurrentSpread) * mSmoothCoeff;
        mCurrentDamping += (mTargetDamping - mCurrentDamping) * mSmoothCoeff;
        mCurrentDistance += (mTargetDistance - mCurrentDistance) * mSmoothCoeff;
        mCurrentDepth += (mTargetDepth - mCurrentDepth) * mSmoothCoeff;
        mCurrentDiffusion += (mTargetDiffusion - mCurrentDiffusion) * mSmoothCoeff;
        mCurrentPreDelaySamples += (mTargetPreDelaySamples - mCurrentPreDelaySamples) * mPreDelaySmoothCoeff;

        // Smooth algorithm character transitions without sweeping FDN delay lengths
        mCurrentHfDampScale += (mTargetHfDampScale - mCurrentHfDampScale) * mSmoothCoeff;
        mCurrentInputDiffCoeff += (mTargetInputDiffCoeff - mCurrentInputDiffCoeff) * mSmoothCoeff;
        mCurrentTankDiffCoeff += (mTargetTankDiffCoeff - mCurrentTankDiffCoeff) * mSmoothCoeff;
        mCurrentEarlyDiffCoeff += (mTargetEarlyDiffCoeff - mCurrentEarlyDiffCoeff) * mSmoothCoeff;
        mCurrentGivensAngle += (mTargetGivensAngle - mCurrentGivensAngle) * mSmoothCoeff;
        mCurrentBloomMix += (mTargetBloomMix - mCurrentBloomMix) * mSmoothCoeff;
        mCurrentEarlyLevel += (mTargetEarlyLevel - mCurrentEarlyLevel) * mSmoothCoeff;
        mCurrentLateLevel += (mTargetLateLevel - mCurrentLateLevel) * mSmoothCoeff;
        mCurrentCrossInject += (mTargetCrossInject - mCurrentCrossInject) * mSmoothCoeff;
        mCurrentFdnModDepth += (mTargetFdnModDepth - mCurrentFdnModDepth) * mSmoothCoeff;
        mCurrentTankDrive += (mTargetTankDrive - mCurrentTankDrive) * mSmoothCoeff;

        if (std::fabs(mCurrentGivensAngle - mCachedGivensAngle) > 5.0e-4f) {
            mCachedGivensAngle = mCurrentGivensAngle;
            mCachedGivensCos = std::cos(mCurrentGivensAngle);
            mCachedGivensSin = std::sin(mCurrentGivensAngle);
        }

        // Handle smooth wet crossfade-swap when switching reverb space or room size
        if (mPendingGeometrySwap) {
            mGeometrySwapGain = std::max(0.0f, mGeometrySwapGain - mSwapRampStep);
            if (mGeometrySwapGain <= 1.0e-4f) {
                mGeometrySwapGain = 0.0f;
                resetDelayStates();
                mActiveAlgorithm = mPendingAlgorithm;
                mRoomSize = mPendingRoomSize;
                mPendingGeometrySwap = false;
                updateAlgorithmGeometry();
                computeFdnFeedbacks();
                mCurrentPreDelaySamples = mTargetPreDelaySamples;
                mCurrentEarlyTapsL = mTargetEarlyTapsL;
                mCurrentEarlyTapsR = mTargetEarlyTapsR;
                mCurrentEarlyGains = mTargetEarlyGains;
                mCurrentFdnLengths = mTargetFdnLengths;
                mCurrentFdnFeedback = mTargetFdnFeedback;
            }
        } else if (mGeometrySwapGain < 1.0f) {
            mGeometrySwapGain = std::min(1.0f, mGeometrySwapGain + mSwapRampStep);
        }

        const float dryL = sanitizeSample(interleavedBuffer[channels == 1 ? i : (i * 2)]);
        const float dryR = (channels == 1) ? dryL : sanitizeSample(interleavedBuffer[i * 2 + 1]);

        // 1. Pre-condition wet send:
        //    - 220 Hz 12 dB/oct HPF controls low-end build-up on wet send only
        //    - Subtle 2.05 kHz vocal clarity pocket keeps foreground voices in front as Depth increases
        //    - Soft send containment + distance-driven air absorption LPF
        const float hpL = mInputHpf.processSample(dryL, 0);
        const float hpR = mInputHpf.processSample(dryR, 1);

        const float pocketDip = 0.28f * mCurrentDepth;
        const float bpL = mVocalPresenceTap.processSample(hpL, 0);
        const float bpR = mVocalPresenceTap.processSample(hpR, 1);

        const float safeHpL = fastSoftBound(hpL - bpL * pocketDip, 0.85f, 1.20f);
        const float safeHpR = fastSoftBound(hpR - bpR * pocketDip, 0.85f, 1.20f);

        const float inputLpAlpha = clampf(
            0.08f + 0.44f * mCurrentDistance + 0.20f * mCurrentDamping * mCurrentHfDampScale,
            0.06f,
            0.78f
        );
        mInputLpState[0] = flushDenormal(safeHpL * (1.0f - inputLpAlpha) + mInputLpState[0] * inputLpAlpha);
        mInputLpState[1] = flushDenormal(safeHpR * (1.0f - inputLpAlpha) + mInputLpState[1] * inputLpAlpha);

        const float monoSend = 0.5f * (mInputLpState[0] + mInputLpState[1]);
        const float sendWidth = 0.15f + 0.85f * mCurrentSpread;
        const float sendL = monoSend + (mInputLpState[0] - monoSend) * sendWidth;
        const float sendR = monoSend + (mInputLpState[1] - monoSend) * sendWidth;

        // 2. Write into early reflection / pre-delay buffers
        mEarlyBufferL[mEarlyWriteIdx] = flushDenormal(sendL);
        mEarlyBufferR[mEarlyWriteIdx] = flushDenormal(sendR);

        // 3. 8-tap Stereo Early Reflections -> 2-stage stereo early allpass scatterer
        float erRawL = 0.0f;
        float erRawR = 0.0f;
        for (size_t t = 0; t < kNumEarlyTaps; ++t) {
            erRawL += readEarlyLinear(mEarlyBufferL, mCurrentEarlyTapsL[t]) * mCurrentEarlyGains[t];
            erRawR += readEarlyLinear(mEarlyBufferR, mCurrentEarlyTapsR[t]) * mCurrentEarlyGains[t];
        }
        float erL = erRawL * kEarlyNormScale;
        float erR = erRawR * kEarlyNormScale;
        for (size_t d = 0; d < kNumEarlyDiffusers; ++d) {
            erL = mEarlyDiffusersL[d].process(erL, mCurrentEarlyDiffCoeff);
            erR = mEarlyDiffusersR[d].process(erR, mCurrentEarlyDiffCoeff);
        }

        // 4. Pre-delayed feed into 4-stage cascaded stereo Input Allpass Diffusers
        float diffL = readEarlyLinear(mEarlyBufferL, mCurrentPreDelaySamples) * mCurrentTankDrive;
        float diffR = readEarlyLinear(mEarlyBufferR, mCurrentPreDelaySamples) * mCurrentTankDrive;
        for (size_t d = 0; d < kNumInputDiffusers; ++d) {
            const float c = clampf(mCurrentInputDiffCoeff * kInputDiffuserWeights[d], 0.12f, 0.72f);
            diffL = mInputDiffusersL[d].process(diffL, c);
            diffR = mInputDiffusersR[d].process(diffR, c);
        }

        // Cross-coupled bloom diffuser driven dynamically by Depth
        const float bloomDiffCoeff0 = clampf(0.38f + 0.24f * mCurrentDiffusion, 0.30f, 0.64f);
        const float bloomDiffCoeff1 = clampf(0.34f + 0.22f * mCurrentDiffusion, 0.26f, 0.58f);
        float bloomL = mBloomDiffusersL[0].process(diffL + 0.30f * mBloomStateR, bloomDiffCoeff0);
        bloomL = mBloomDiffusersL[1].process(bloomL, bloomDiffCoeff1);
        float bloomR = mBloomDiffusersR[0].process(diffR - 0.30f * mBloomStateL, bloomDiffCoeff0);
        bloomR = mBloomDiffusersR[1].process(bloomR, bloomDiffCoeff1);
        mBloomStateL = flushDenormal(bloomL * 0.28f + mBloomStateL * 0.72f);
        mBloomStateR = flushDenormal(bloomR * 0.28f + mBloomStateR * 0.72f);

        const float bloomMix = clampf(mCurrentBloomMix * (0.30f + 1.05f * mCurrentDepth), 0.0f, 0.92f);
        const float tankInL = diffL + (mBloomStateL - diffL) * bloomMix;
        const float tankInR = diffR + (mBloomStateR - diffR) * bloomMix;

        mEarlyWriteIdx = (mEarlyWriteIdx + 1) & kEarlyMask;

        // 5. Read 8 Modulated FDN Lines -> Nested In-Tank Allpass -> Passive HF Shelving Damper -> DC Block
        std::array<float, kFdnOrder> tapOut{};
        const float baseDampMix = mCurrentDamping * mCurrentHfDampScale;

        for (size_t c = 0; c < kFdnOrder; ++c) {
            mCurrentFdnFeedback[c] += (mTargetFdnFeedback[c] - mCurrentFdnFeedback[c]) * mSmoothCoeff;

            const float curCos = mFdnLfoCos[c];
            const float curSin = mFdnLfoSin[c];
            const float nextCos = curCos * mFdnLfoStepCos[c] - curSin * mFdnLfoStepSin[c];
            const float nextSin = curSin * mFdnLfoStepCos[c] + curCos * mFdnLfoStepSin[c];
            mFdnLfoCos[c] = nextCos;
            mFdnLfoSin[c] = nextSin;

            const float modOffset = nextSin * mCurrentFdnModDepth;
            const float exactDelay = clampf(
                mCurrentFdnLengths[c] + modOffset,
                32.0f,
                static_cast<float>(kFdnCapacity - 4)
            );
            const size_t intDelay = static_cast<size_t>(exactDelay);
            const float frac = exactDelay - static_cast<float>(intDelay);

            const size_t r0 = (mFdnWriteIdx[c] + kFdnCapacity - intDelay) & kFdnMask;
            const size_t r1 = (r0 + kFdnCapacity - 1) & kFdnMask;
            const float rawTap = mFdnLines[c][r0] * (1.0f - frac) + mFdnLines[c][r1] * frac;

            // Nested allpass diffusion inside every FDN channel (unitary |H| == 1 across spectrum)
            const float diffusedTap = mTankDiffusers[c].process(rawTap, mCurrentTankDiffCoeff);

            // Unconditionally passive 1-pole shelving damping filter:
            // damped = (1 - dampMix) * x + dampMix * lp(x)  =>  |H(w)| <= 1.0 everywhere!
            const float lp = flushDenormal(diffusedTap * oneMinusDampAlpha + mFdnDampState[c] * mTankDampAlpha);
            mFdnDampState[c] = lp;
            const float lineDampMix = clampf(baseDampMix * (0.82f + 0.045f * static_cast<float>(c)), 0.02f, 0.90f);
            const float damped = diffusedTap + (lp - diffusedTap) * lineDampMix;

            const float dcIn = damped * mCurrentFdnFeedback[c];
            const float dcOut = kDcBlockNorm * (dcIn - mFdnDcStateX[c]) + kDcBlockCoeff * mFdnDcStateY[c];
            mFdnDcStateX[c] = dcIn;
            mFdnDcStateY[c] = flushDenormal(dcOut);

            tapOut[c] = dcOut;
        }

        // 6. Unitary 8x8 Fast Walsh-Hadamard Matrix + Orthogonal Pairwise Givens Rotation
        std::array<float, kFdnOrder> s1{};
        for (size_t k = 0; k < kFdnOrder; k += 2) {
            s1[k] = tapOut[k] + tapOut[k + 1];
            s1[k + 1] = tapOut[k] - tapOut[k + 1];
        }
        std::array<float, kFdnOrder> s2{};
        for (size_t k = 0; k < kFdnOrder; k += 4) {
            s2[k] = s1[k] + s1[k + 2];
            s2[k + 1] = s1[k + 1] + s1[k + 3];
            s2[k + 2] = s1[k] - s1[k + 2];
            s2[k + 3] = s1[k + 1] - s1[k + 3];
        }
        std::array<float, kFdnOrder> hadamard{};
        for (size_t k = 0; k < 4; ++k) {
            hadamard[k] = (s2[k] + s2[k + 4]) * kFdnNorm;
            hadamard[k + 4] = (s2[k] - s2[k + 4]) * kFdnNorm;
        }

        const float cosG = mCachedGivensCos;
        const float sinG = mCachedGivensSin;
        std::array<float, kFdnOrder> mixed{};
        for (size_t k = 0; k < kFdnOrder; k += 2) {
            const float a = hadamard[k];
            const float b = hadamard[k + 1];
            mixed[k] = a * cosG - b * sinG;
            mixed[k + 1] = a * sinG + b * cosG;
        }

        const float effCrossInject = clampf(mCurrentCrossInject * (0.55f + 0.65f * mCurrentDepth), 0.0f, 0.55f);
        const float injL = tankInL + effCrossInject * tankInR;
        const float injR = tankInR + effCrossInject * tankInL;
        for (size_t c = 0; c < kFdnOrder; ++c) {
            const float stereoFeed = ((c & 1u) == 0u) ? injL : injR;
            const float nextVal = mixed[c] + kWalshFlatSigns[c] * stereoFeed;
            mFdnLines[c][mFdnWriteIdx[c]] = flushDenormal(fastSoftBound(nextVal, 1.50f, 2.20f));
            mFdnWriteIdx[c] = (mFdnWriteIdx[c] + 1) & kFdnMask;
        }

        // 7. Decorrelated 8-channel stereo readout + Depth/Distance Early/Late balance + Stereo Spread
        const float sumL = tapOut[0] - tapOut[2] + tapOut[4] - tapOut[6];
        const float sumR = tapOut[1] - tapOut[3] + tapOut[5] - tapOut[7];
        const float fdnL = 0.55f * (sumL + 0.25f * (tapOut[1] - tapOut[5]));
        const float fdnR = 0.55f * (sumR + 0.25f * (tapOut[0] - tapOut[4]));

        const float depthErScale = 1.08f - 0.24f * mCurrentDepth;
        const float depthLateScale = 0.56f + 0.74f * mCurrentDepth;
        const float depthGain = 0.76f + 0.44f * mCurrentDepth;

        const float erWeight = mCurrentEarlyLevel * (1.26f - 0.60f * mCurrentDistance) * depthErScale;
        const float lateWeight = mCurrentLateLevel * (0.68f + 0.62f * mCurrentDistance) * depthLateScale;

        const float rawWetL = fastSoftBound((erL * erWeight + fdnL * lateWeight) * depthGain, 0.90f, 1.20f) * mGeometrySwapGain;
        const float rawWetR = fastSoftBound((erR * erWeight + fdnR * lateWeight) * depthGain, 0.90f, 1.20f) * mGeometrySwapGain;

        if (channels == 1) {
            const float wetMono = 0.5f * (rawWetL + rawWetR) * mCurrentWet;
            const float outMono = dryL * mCurrentDry + wetMono;
            interleavedBuffer[i] = flushDenormal(dryL + (outMono - dryL) * mCurrentEnabledMix);
        } else {
            // Stereo Spread scales wetSide symmetrically around mono-compatible wetMid
            const float wetMid = 0.5f * (rawWetL + rawWetR);
            const float wetSide = 0.5f * (rawWetL - rawWetR) * (1.28f * mCurrentSpread);
            const float spreadWetL = (wetMid + wetSide) * mCurrentWet;
            const float spreadWetR = (wetMid - wetSide) * mCurrentWet;

            const float outL = dryL * mCurrentDry + spreadWetL;
            const float outR = dryR * mCurrentDry + spreadWetR;

            const size_t idx = i * 2;
            interleavedBuffer[idx] = flushDenormal(dryL + (outL - dryL) * mCurrentEnabledMix);
            interleavedBuffer[idx + 1] = flushDenormal(dryR + (outR - dryR) * mCurrentEnabledMix);
        }
    }
}

} // namespace audia
