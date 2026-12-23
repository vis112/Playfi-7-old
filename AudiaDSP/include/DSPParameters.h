#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace audia {

constexpr int kMinSupportedSampleRate = 44100;
constexpr int kMaxSupportedSampleRate = 48000;
constexpr int kDefaultSampleRate = 48000;
constexpr int kDefaultChannelCount = 2;
constexpr int kMaxChannels = 2;
constexpr size_t kProcessBlockFrames = 256;

constexpr size_t kNumEqBands = 11;
constexpr float kEqMinGainDb = -20.0f;
constexpr float kEqMaxGainDb = 20.0f;
constexpr float kEqDefaultQ = 1.4f;
constexpr float kEqMinQ = 0.1f;
constexpr float kEqMaxQ = 24.0f;

// PlayFi custom 11-band peaking EQ frequency grid.
constexpr std::array<float, kNumEqBands> kEqCenterFrequencies = {
    32.0f, 46.0f, 64.0f, 128.0f, 256.0f, 512.0f,
    1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f
};

constexpr std::array<float, kNumEqBands> kEqDefaultQs = {
    0.90f, 0.95f, 1.00f, 1.05f, 1.10f, 1.15f,
    1.20f, 1.20f, 1.20f, 1.10f, 0.90f
};

inline float getDefaultEqQ(size_t bandIndex) noexcept {
    return (bandIndex < kNumEqBands) ? kEqDefaultQs[bandIndex] : kEqDefaultQ;
}

constexpr float kDefaultBassCenterFreqHz = 32.0f;
constexpr float kDefaultBassQ = 1.0f;
constexpr float kDefaultTrebleCenterFreqHz = 7500.0f;
constexpr float kDefaultTrebleQ = 1.0f;

constexpr float kPi = 3.14159265358979323846f;
constexpr float kTwoPi = 6.28318530717958647692f;
constexpr float kSqrt2 = 1.41421356237309504880f;
constexpr float kInvSqrt2 = 0.70710678118654752440f;
constexpr float kDenormalThreshold = 1.0e-20f;
constexpr double kDenormalThresholdD = 1.0e-24;

inline bool isSupportedSampleRate(int sampleRate) noexcept {
    return sampleRate == 44100 || sampleRate == 48000;
}

inline bool isSupportedChannelCount(int channelCount) noexcept {
    return channelCount == 1 || channelCount == 2;
}

inline float clampf(float value, float minVal, float maxVal) noexcept {
    return std::max(minVal, std::min(maxVal, value));
}

inline double clampd(double value, double minVal, double maxVal) noexcept {
    return std::max(minVal, std::min(maxVal, value));
}

inline float flushDenormal(float value) noexcept {
    return (std::fabs(value) < kDenormalThreshold) ? 0.0f : value;
}

inline double flushDenormalD(double value) noexcept {
    return (std::fabs(value) < kDenormalThresholdD) ? 0.0 : value;
}

inline bool isFiniteFast(float value) noexcept {
    uint32_t bits = 0;
    std::memcpy(&bits, &value, sizeof(bits));
    return (bits & 0x7F800000u) != 0x7F800000u;
}

inline bool isFiniteFastD(double value) noexcept {
    uint64_t bits = 0;
    std::memcpy(&bits, &value, sizeof(bits));
    return (bits & 0x7FF0000000000000ULL) != 0x7FF0000000000000ULL;
}

inline float sanitizeSample(float value) noexcept {
    if (!isFiniteFast(value)) {
        return 0.0f;
    }
    return flushDenormal(value);
}

inline float fastTanh(float x) noexcept {
    if (x >= 3.0f) return 1.0f;
    if (x <= -3.0f) return -1.0f;
    const float x2 = x * x;
    return x * (27.0f + x2) / (27.0f + 9.0f * x2);
}

inline float fastSoftBound(float x, float knee, float ceiling) noexcept {
    const float absVal = std::fabs(x);
    if (absVal <= knee) {
        return x;
    }
    const float sign = (x >= 0.0f) ? 1.0f : -1.0f;
    const float span = std::max(ceiling - knee, 0.05f);
    const float excess = absVal - knee;
    return sign * (knee + span * (excess / (span + excess)));
}

inline float dbToLinear(float db) noexcept {
    return std::pow(10.0f, db * 0.05f);
}

inline float linearToDb(float linear) noexcept {
    const float safe = std::max(std::fabs(linear), 1.0e-9f);
    return 20.0f * std::log10(safe);
}

inline float computeSmoothingCoeff(int sampleRate, float timeMs) noexcept {
    const float safeRate = static_cast<float>(std::max(sampleRate, 1));
    const float safeMs = std::max(timeMs, 0.1f);
    const float samples = (safeMs * 0.001f) * safeRate;
    return 1.0f - std::exp(-1.0f / samples);
}

struct DSPConfigSnapshot {
    bool enabled = true;
    int sampleRate = kDefaultSampleRate;
    int channelCount = kDefaultChannelCount;
    float inputHeadroomDb = -1.0f;
    float masterGainDb = 0.0f;
    bool eqEnabled = true;
    float eqPreampDb = 0.0f;
    bool bassEnabled = false;
    float bassStrength = 0.0f;
    float bassFreqHz = kDefaultBassCenterFreqHz;
    float bassQ = kDefaultBassQ;
    bool trebleEnabled = false;
    float trebleStrength = 0.0f;
    float trebleFreqHz = kDefaultTrebleCenterFreqHz;
    float trebleQ = kDefaultTrebleQ;
    float stereoPan = 0.0f;
    float stereoBalance = 0.0f;
    bool monoMode = false;
    bool reverbEnabled = false;
    float reverbRoomSizePercent = 50.0f;
    float reverbDecaySeconds = 1.5f;
    float reverbDampingPercent = 50.0f;
    float reverbWetPercent = 25.0f;
    float reverbDryPercent = 100.0f;
    float reverbSpreadPercent = 100.0f;
};

} // namespace audia
