#pragma once

#include "BiquadFilter.h"
#include "DSPParameters.h"
#include <array>
#include <atomic>

namespace audia {

enum class ReverbAlgorithm : int {
    StudioChamber = 0,     // Tight, hyper-natural acoustic room with tactile diffused early reflections
    AcousticWood = 1,      // Warm wooden recital / scoring room with rich low-mid body & natural wood air damping
    ConcertSanctuary = 2,  // Spacious natural concert hall with realistic side-wall/ceiling reflections
    CathedralAir = 3,      // Vast stone & glass sanctuary with airy high-frequency bloom and soaring tail
    CinematicHorizon = 4,  // Wide-screen scoring reverb with progressive soft-attack bloom & tight low end
    VelvetBloom = 5        // Ultra-dense cinematic cloud with zero discrete slapback & evolving stereo swirl
};

class Reverb {
public:
    Reverb() noexcept;

    void setSampleRate(int sampleRate) noexcept;
    void reset() noexcept;

    void setEnabled(bool enabled) noexcept;
    bool isEnabled() const noexcept;

    void setAlgorithm(int algorithmId) noexcept;
    void setAlgorithm(ReverbAlgorithm algorithm) noexcept;
    ReverbAlgorithm getAlgorithm() const noexcept;

    // roomSizePercent: 0..100, decaySeconds: 0.1..6.0, dampingPercent: 0..100,
    // wetPercent: 0..100, dryPercent: 0..100, spreadPercent: 0..100,
    // distancePercent: 0..100, depthPercent: 0..100 (<0 uses algorithm default),
    // diffusionPercent: 0..100 (<0 uses algorithm default)
    void configure(
        bool enabled,
        float roomSizePercent,
        float decaySeconds,
        float dampingPercent,
        float wetPercent,
        float dryPercent,
        float spreadPercent,
        float distancePercent = 35.0f,
        float depthPercent = -1.0f,
        float diffusionPercent = -1.0f
    ) noexcept;

    void setDepthPercent(float depthPercent) noexcept;
    float getDepthPercent() const noexcept;

    void setSpreadPercent(float spreadPercent) noexcept;
    float getSpreadPercent() const noexcept;

    void setDistancePercent(float distancePercent) noexcept;
    float getDistancePercent() const noexcept;

    void setDecaySeconds(float decaySeconds) noexcept;
    float getDecaySeconds() const noexcept;

    void setDiffusionPercent(float diffusionPercent) noexcept;
    float getDiffusionPercent() const noexcept;

    void setDampingPercent(float dampingPercent) noexcept;
    float getDampingPercent() const noexcept;

    void processBlock(float* interleavedBuffer, size_t numFrames, int channels) noexcept;

private:
    static constexpr size_t kFdnOrder = 8;
    static constexpr size_t kFdnCapacity = 4096;
    static constexpr size_t kFdnMask = kFdnCapacity - 1;
    static constexpr size_t kNumInputDiffusers = 4;
    static constexpr size_t kNumEarlyDiffusers = 2;
    static constexpr size_t kDiffuserCapacity = 512;
    static constexpr size_t kEarlyDiffuserCapacity = 256;
    static constexpr size_t kTankDiffuserCapacity = 512;
    static constexpr size_t kEarlyCapacity = 8192;
    static constexpr size_t kEarlyMask = kEarlyCapacity - 1;
    static constexpr size_t kNumEarlyTaps = 8;

    template <size_t Capacity>
    struct AllPassDiffuser {
        std::array<float, Capacity> buffer{};
        size_t delaySamples = 64;
        size_t index = 0;

        void clear() noexcept {
            buffer.fill(0.0f);
            index = 0;
        }

        void setDelay(size_t newDelay) noexcept {
            delaySamples = (newDelay < 4) ? 4 : ((newDelay >= Capacity - 2) ? (Capacity - 2) : newDelay);
            if (index >= delaySamples) {
                index = 0;
            }
        }

        float process(float input, float coeff) noexcept {
            const float delayed = buffer[index];
            const float vn = flushDenormal(input + delayed * coeff);
            buffer[index] = vn;
            index = (index + 1 >= delaySamples) ? 0 : (index + 1);
            return flushDenormal(delayed - vn * coeff);
        }
    };

    struct BandPassTap {
        double b0 = 0.0;
        double b2 = 0.0;
        double a1 = 0.0;
        double a2 = 0.0;
        std::array<double, kMaxChannels> z1{};
        std::array<double, kMaxChannels> z2{};

        void configure(int sampleRate, float centerHz, float q) noexcept;
        void reset() noexcept;
        float processSample(float input, int channel) noexcept;
    };

    void updateAlgorithmGeometry() noexcept;
    void syncParameters() noexcept;
    void computeFdnFeedbacks() noexcept;
    void resetDelayStates() noexcept;
    void renormLfoOscillators() noexcept;
    float readEarlyLinear(const std::array<float, kEarlyCapacity>& buffer, float delaySamples) const noexcept;

    int mSampleRate = kDefaultSampleRate;

    std::atomic<bool> mTargetEnabled{false};
    std::atomic<int> mTargetAlgorithm{static_cast<int>(ReverbAlgorithm::ConcertSanctuary)};
    std::atomic<float> mTargetRoomSizePercent{50.0f};
    std::atomic<float> mTargetDecaySeconds{1.5f};
    std::atomic<float> mTargetDampingPercent{50.0f};
    std::atomic<float> mTargetWetPercent{25.0f};
    std::atomic<float> mTargetDryPercent{100.0f};
    std::atomic<float> mTargetSpreadPercent{100.0f};
    std::atomic<float> mTargetDistancePercent{35.0f};
    std::atomic<float> mTargetDepthPercent{-1.0f};
    std::atomic<float> mTargetDiffusionPercent{-1.0f};
    std::atomic<uint32_t> mParamVersion{1};
    uint32_t mLastAppliedVersion = 0;

    ReverbAlgorithm mActiveAlgorithm = ReverbAlgorithm::ConcertSanctuary;
    ReverbAlgorithm mPendingAlgorithm = ReverbAlgorithm::ConcertSanctuary;

    float mCurrentEnabledMix = 0.0f;
    float mTargetEnabledMix = 0.0f;
    float mCurrentWet = 0.25f;
    float mTargetWet = 0.25f;
    float mCurrentDry = 1.0f;
    float mTargetDry = 1.0f;
    float mCurrentSpread = 1.0f;
    float mTargetSpread = 1.0f;
    float mCurrentDamping = 0.5f;
    float mTargetDamping = 0.5f;
    float mCurrentDistance = 0.35f;
    float mTargetDistance = 0.35f;
    float mCurrentDepth = 0.55f;
    float mTargetDepth = 0.55f;
    float mCurrentDiffusion = 0.78f;
    float mTargetDiffusion = 0.78f;

    float mRoomSize = 0.5f;
    float mPendingRoomSize = 0.5f;
    float mDecaySeconds = 1.5f;
    float mSmoothCoeff = 0.002f;
    float mPreDelaySmoothCoeff = 0.0005f;

    // Click-free wet fade-swap state for live algorithm/room-size changes (dry stays 100% continuous)
    bool mPendingGeometrySwap = false;
    float mGeometrySwapGain = 1.0f;
    float mSwapRampStep = 0.0018f;

    // Passive HF shelving damping LPF pole & smoothed algorithm tuning
    float mTankDampAlpha = 0.62f;
    float mCurrentHfDampScale = 1.0f;
    float mTargetHfDampScale = 1.0f;
    float mCurrentInputDiffCoeff = 0.58f;
    float mTargetInputDiffCoeff = 0.58f;
    float mCurrentTankDiffCoeff = 0.44f;
    float mTargetTankDiffCoeff = 0.44f;
    float mCurrentEarlyDiffCoeff = 0.48f;
    float mTargetEarlyDiffCoeff = 0.48f;
    float mCurrentGivensAngle = 0.26f;
    float mTargetGivensAngle = 0.26f;
    float mCachedGivensAngle = -1.0f;
    float mCachedGivensCos = 1.0f;
    float mCachedGivensSin = 0.0f;
    float mCurrentBloomMix = 0.15f;
    float mTargetBloomMix = 0.15f;
    float mCurrentEarlyLevel = 0.50f;
    float mTargetEarlyLevel = 0.50f;
    float mCurrentLateLevel = 0.72f;
    float mTargetLateLevel = 0.72f;
    float mCurrentCrossInject = 0.14f;
    float mTargetCrossInject = 0.14f;
    bool mWasActive = false;

    // Input tone-shaping:
    // - 12 dB/oct 220 Hz HPF controls low-frequency build-up on the wet send; dry path is untouched
    // - 2.05 kHz constant-Q presence pocket (wet only) keeps foreground vocals crystal-clear
    // - 1-pole distance/damping air LPF softens far-field reflections
    BiquadFilter mInputHpf;
    BandPassTap mVocalPresenceTap;
    std::array<float, kMaxChannels> mInputLpState{};

    // Pre-delay & 8-tap diffused stereo early reflections
    std::array<float, kEarlyCapacity> mEarlyBufferL{};
    std::array<float, kEarlyCapacity> mEarlyBufferR{};
    size_t mEarlyWriteIdx = 0;
    float mCurrentPreDelaySamples = 480.0f;
    float mTargetPreDelaySamples = 480.0f;
    std::array<float, kNumEarlyTaps> mCurrentEarlyTapsL{};
    std::array<float, kNumEarlyTaps> mTargetEarlyTapsL{};
    std::array<float, kNumEarlyTaps> mCurrentEarlyTapsR{};
    std::array<float, kNumEarlyTaps> mTargetEarlyTapsR{};
    std::array<float, kNumEarlyTaps> mCurrentEarlyGains{};
    std::array<float, kNumEarlyTaps> mTargetEarlyGains{};
    std::array<AllPassDiffuser<kEarlyDiffuserCapacity>, kNumEarlyDiffusers> mEarlyDiffusersL{};
    std::array<AllPassDiffuser<kEarlyDiffuserCapacity>, kNumEarlyDiffusers> mEarlyDiffusersR{};

    // 4-stage cascaded stereo input allpass diffusers + cross-bloom stage
    std::array<AllPassDiffuser<kDiffuserCapacity>, kNumInputDiffusers> mInputDiffusersL{};
    std::array<AllPassDiffuser<kDiffuserCapacity>, kNumInputDiffusers> mInputDiffusersR{};
    std::array<AllPassDiffuser<kDiffuserCapacity>, 2> mBloomDiffusersL{};
    std::array<AllPassDiffuser<kDiffuserCapacity>, 2> mBloomDiffusersR{};
    float mBloomStateL = 0.0f;
    float mBloomStateR = 0.0f;

    // 8-channel Modulated FDN tank with nested in-tank allpass diffusers & passive shelving damping
    std::array<std::array<float, kFdnCapacity>, kFdnOrder> mFdnLines{};
    std::array<AllPassDiffuser<kTankDiffuserCapacity>, kFdnOrder> mTankDiffusers{};
    std::array<float, kFdnOrder> mCurrentFdnLengths{};
    std::array<float, kFdnOrder> mTargetFdnLengths{};
    std::array<size_t, kFdnOrder> mFdnWriteIdx{};
    std::array<float, kFdnOrder> mCurrentFdnFeedback{};
    std::array<float, kFdnOrder> mTargetFdnFeedback{};
    std::array<float, kFdnOrder> mFdnDampState{};
    std::array<float, kFdnOrder> mFdnDcStateX{};
    std::array<float, kFdnOrder> mFdnDcStateY{};
    std::array<float, kFdnOrder> mFdnLfoCos{};
    std::array<float, kFdnOrder> mFdnLfoSin{};
    std::array<float, kFdnOrder> mFdnLfoStepCos{};
    std::array<float, kFdnOrder> mFdnLfoStepSin{};
    float mCurrentFdnModDepth = 4.0f;
    float mTargetFdnModDepth = 4.0f;
    float mCurrentTankDrive = 0.32f;
    float mTargetTankDrive = 0.32f;
};

} // namespace audia
