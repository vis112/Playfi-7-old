#include "DSPParameters.h"
#include "DSPProcessor.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <vector>

namespace {

int gFailureCount = 0;

void expect(bool cond, const char* msg) {
    if (!cond) {
        std::printf("[FAIL] %s\n", msg);
        ++gFailureCount;
    } else {
        std::printf("[PASS] %s\n", msg);
    }
}

std::vector<float> makeSineStereo(int sampleRate, float freqHz, float amp, size_t numFrames) {
    std::vector<float> buf(numFrames * 2);
    for (size_t i = 0; i < numFrames; ++i) {
        const float s = amp * std::sin(audia::kTwoPi * freqHz * static_cast<float>(i) / static_cast<float>(sampleRate));
        buf[i * 2] = s;
        buf[i * 2 + 1] = s;
    }
    return buf;
}

float measureChannelRms(const std::vector<float>& stereoBuf, int channel, size_t startFrame) {
    double sumSq = 0.0;
    size_t count = 0;
    const size_t totalFrames = stereoBuf.size() / 2;
    for (size_t i = startFrame; i < totalFrames; ++i) {
        const double v = static_cast<double>(stereoBuf[i * 2 + static_cast<size_t>(channel)]);
        sumSq += v * v;
        ++count;
    }
    if (count == 0) return 0.0f;
    return static_cast<float>(std::sqrt(sumSq / static_cast<double>(count)));
}


float measureToneMagnitude(const std::vector<float>& stereoBuf, int sampleRate, float targetFreqHz, size_t startFrame) {
    double sumCos = 0.0;
    double sumSin = 0.0;
    size_t count = 0;
    const size_t totalFrames = stereoBuf.size() / 2;
    const double omega = static_cast<double>(audia::kTwoPi) * targetFreqHz / static_cast<double>(sampleRate);
    for (size_t i = startFrame; i < totalFrames; ++i) {
        const double x = static_cast<double>(stereoBuf[i * 2]);
        const double angle = omega * static_cast<double>(i);
        sumCos += x * std::cos(angle);
        sumSin += x * std::sin(angle);
        ++count;
    }
    if (count == 0) return 0.0f;
    return static_cast<float>(2.0 * std::sqrt(sumCos * sumCos + sumSin * sumSin) / static_cast<double>(count));
}

void measureEqualizerAll10Bands() {
    std::printf("\n--- 11-Band Equalizer Measurement Tests ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 48000; // 1.0 second to ensure 20 Hz settles cleanly
    constexpr size_t kMeasureStart = 24000;

    expect(audia::kNumEqBands == 11, "kNumEqBands equals requested 11");

    // 1. Verify flat response when all gains are 0 dB across all 11 center frequencies
    {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.setEqualizerFlat();

        for (size_t b = 0; b < audia::kNumEqBands; ++b) {
            const float freq = audia::kEqCenterFrequencies[b];
            auto in = makeSineStereo(kSampleRate, freq, 0.20f, kFrames);
            std::vector<float> out(in.size(), 0.0f);
            dsp.reset();
            dsp.process(in.data(), out.data(), kFrames);
            const float inRms = measureChannelRms(in, 0, kMeasureStart);
            const float outRms = measureChannelRms(out, 0, kMeasureStart);
            const float deltaDb = audia::linearToDb(outRms / inRms);
            char msg[128];
            std::snprintf(msg, sizeof(msg), "Flat EQ band %zu (%.0f Hz) delta = %.4f dB", b, freq, deltaDb);
            expect(std::fabs(deltaDb) < 0.02f, msg);
        }
    }

    // 2. Verify every single one of the 10 reference bands individually at +6 dB, +20 dB (max), and -20 dB (min)
    for (size_t b = 0; b < audia::kNumEqBands; ++b) {
        const float targetFreq = audia::kEqCenterFrequencies[b];
        const size_t distantIdx = (b < 5) ? 9 : 0; // opposite end of the 32 Hz–16 kHz range
        const float distantFreq = audia::kEqCenterFrequencies[distantIdx];

        // +6 dB precision check (stays strictly below limiter knee)
        {
            audia::DSPProcessor dsp;
            dsp.setSampleRate(kSampleRate);
            dsp.setChannelCount(2);
            dsp.setEqualizerFlat();
            dsp.setEqualizerBand(b, 6.0f);

            auto inTarget = makeSineStereo(kSampleRate, targetFreq, 0.18f, kFrames);
            std::vector<float> outTarget(inTarget.size(), 0.0f);
            dsp.reset();
            dsp.process(inTarget.data(), outTarget.data(), kFrames);
            const float targetDeltaDb = audia::linearToDb(
                measureChannelRms(outTarget, 0, kMeasureStart) /
                measureChannelRms(inTarget, 0, kMeasureStart)
            );

            auto inDistant = makeSineStereo(kSampleRate, distantFreq, 0.18f, kFrames);
            std::vector<float> outDistant(inDistant.size(), 0.0f);
            dsp.reset();
            dsp.process(inDistant.data(), outDistant.data(), kFrames);
            const float distantDeltaDb = audia::linearToDb(
                measureChannelRms(outDistant, 0, kMeasureStart) /
                measureChannelRms(inDistant, 0, kMeasureStart)
            );

            char msg[160];
            std::snprintf(
                msg, sizeof(msg),
                "EQ band %zu (%.0f Hz) +6 dB -> %.2f dB, distant %.0f Hz -> %.2f dB",
                b, targetFreq, targetDeltaDb, distantFreq, distantDeltaDb
            );
            expect(std::fabs(targetDeltaDb - 6.0f) < 1.0f && std::fabs(distantDeltaDb) < 0.75f, msg);
        }

        // +20 dB max boost individual test (moderate 0.05f input so linear gain ~+20 dB = 0.50f peak, zero clipping)
        {
            audia::DSPProcessor dsp;
            dsp.setSampleRate(kSampleRate);
            dsp.setChannelCount(2);
            dsp.setEqualizerFlat();
            dsp.setEqualizerBand(b, 20.0f);

            auto inMax = makeSineStereo(kSampleRate, targetFreq, 0.05f, kFrames);
            std::vector<float> outMax(inMax.size(), 0.0f);
            dsp.reset();
            dsp.process(inMax.data(), outMax.data(), kFrames);
            const float maxDeltaDb = audia::linearToDb(
                measureChannelRms(outMax, 0, kMeasureStart) /
                measureChannelRms(inMax, 0, kMeasureStart)
            );

            char msg[128];
            std::snprintf(msg, sizeof(msg), "EQ band %zu (%.0f Hz) +20 dB max -> %+.2f dB", b, targetFreq, maxDeltaDb);
            expect(maxDeltaDb > 18.0f && maxDeltaDb < 21.0f, msg);
        }

        // -20 dB min cut individual test
        {
            audia::DSPProcessor dsp;
            dsp.setSampleRate(kSampleRate);
            dsp.setChannelCount(2);
            dsp.setEqualizerFlat();
            dsp.setEqualizerBand(b, -20.0f);

            auto inMin = makeSineStereo(kSampleRate, targetFreq, 0.30f, kFrames);
            std::vector<float> outMin(inMin.size(), 0.0f);
            dsp.reset();
            dsp.process(inMin.data(), outMin.data(), kFrames);
            const float minDeltaDb = audia::linearToDb(
                measureChannelRms(outMin, 0, kMeasureStart) /
                measureChannelRms(inMin, 0, kMeasureStart)
            );

            char msg[128];
            std::snprintf(msg, sizeof(msg), "EQ band %zu (%.0f Hz) -20 dB min -> %+.2f dB", b, targetFreq, minDeltaDb);
            expect(minDeltaDb < -18.0f && minDeltaDb > -21.0f, msg);
        }
    }

    // 3. Verify all 11 bands together at +20 dB and -20 dB without clipping or NaN
    for (float combinedGain : {20.0f, -20.0f}) {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        for (size_t b = 0; b < audia::kNumEqBands; ++b) {
            dsp.setEqualizerBand(b, combinedGain);
        }
        std::vector<float> mixIn(kFrames * 2);
        for (size_t i = 0; i < kFrames; ++i) {
            const float t = static_cast<float>(i) / static_cast<float>(kSampleRate);
            mixIn[i * 2] = 0.25f * std::sin(audia::kTwoPi * 60.0f * t) +
                           0.25f * std::sin(audia::kTwoPi * 1000.0f * t) +
                           0.20f * std::sin(audia::kTwoPi * 10000.0f * t);
            mixIn[i * 2 + 1] = mixIn[i * 2];
        }
        std::vector<float> mixOut(mixIn.size(), 0.0f);
        dsp.reset();
        dsp.process(mixIn.data(), mixOut.data(), kFrames);

        float maxPeak = 0.0f;
        bool allFinite = true;
        for (float s : mixOut) {
            if (!std::isfinite(s)) allFinite = false;
            maxPeak = std::max(maxPeak, std::fabs(s));
        }
        char msg[128];
        std::snprintf(msg, sizeof(msg), "All 11 bands combined %+.0f dB peak=%.4f finite=%d", combinedGain, maxPeak, allFinite ? 1 : 0);
        expect(allFinite && maxPeak <= 1.0f && (combinedGain > 0.0f ? maxPeak > 0.2f : maxPeak < 0.15f), msg);
    }
}

void measureEqBands012ToBassInteraction() {
    std::printf("\n--- EQ / Bass Boost Independence Measurement Tests ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 48000;
    constexpr size_t kStart = 24000;

    for (size_t band = 0; band < 3; ++band) {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.setEqualizerEnabled(true);
        dsp.setBassBoost(true, 9.0f, 32.0f, 0.70710678f);
        dsp.setEqualizerBand(band, 12.0f);
        auto in = makeSineStereo(kSampleRate, 64.0f, 0.08f, kFrames);
        std::vector<float> out(in.size(), 0.0f);
        dsp.process(in.data(), out.data(), kFrames);
        const float gainDb = audia::linearToDb(
            measureChannelRms(out, 0, kStart) / measureChannelRms(in, 0, kStart));
        char msg[180];
        std::snprintf(msg, sizeof(msg),
                      "EQ index %zu leaves Bass Boost at %.0f Hz / %.2f dB; output %.2f dB",
                      band, dsp.bassBoost().getDerivedCenterFrequency(),
                      dsp.bassBoost().getDerivedSubGainDb(), gainDb);
        expect(std::fabs(dsp.bassBoost().getDerivedCenterFrequency() - 32.0f) < 0.01f &&
               std::fabs(dsp.bassBoost().getDerivedSubGainDb() - 9.0f) < 0.01f &&
               std::isfinite(gainDb), msg);
    }
}

void measureInputGainPreampBeforeEqualizer() {
    std::printf("\n--- Input Gain / EQ Preamp Measurement Test ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 48000;
    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setEqualizerEnabled(false);
    dsp.setEqualizerPreampDb(6.0f);
    auto in = makeSineStereo(kSampleRate, 1000.0f, 0.08f, kFrames);
    std::vector<float> out(in.size(), 0.0f);
    expect(dsp.process(in.data(), out.data(), kFrames), "Input Gain preamp PCM process succeeds");
    const float gainDb = audia::linearToDb(
        measureChannelRms(out, 0, 24000) / measureChannelRms(in, 0, 24000));
    char msg[128];
    std::snprintf(msg, sizeof(msg), "Input Gain with EQ disabled measures %.2f dB", gainDb);
    expect(gainDb > 5.8f && gainDb < 6.2f, msg);
}

void measureMasterGainRange() {
    std::printf("\n--- Master Gain Range Measurements ---\n");
    constexpr int sr = 48000;
    constexpr size_t frames = 48000;
    constexpr size_t start = 24000;
    auto input = makeSineStereo(sr, 1000.0f, 0.01f, frames);
    audia::DSPProcessor dsp;
    dsp.setSampleRate(sr); dsp.setChannelCount(2);
    for (float gainDb : {-20.0f, 0.0f, 20.0f}) {
        dsp.setMasterGainDb(gainDb);
        dsp.reset();
        std::vector<float> output(input.size(), 0.0f);
        dsp.process(input.data(), output.data(), frames);
        const float measured = audia::linearToDb(measureChannelRms(output, 0, start) / measureChannelRms(input, 0, start));
        char msg[128];
        std::snprintf(msg, sizeof(msg), "Master Gain requested %+.0f dB, measured %+.2f dB", gainDb, measured);
        expect(std::fabs(measured - gainDb) < 0.25f, msg);
    }
}

void measureBassBoostLoudnessAndVocalPreservation() {
    std::printf("\n--- Critical Bass Loudness & Vocal/Treble Preservation Test ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 48000;
    constexpr size_t kStart = 24000;

    // Mixed track with substantial headroom so the test measures filter response, not limiter overload.
    std::vector<float> mixIn(kFrames * 2);
    for (size_t i = 0; i < kFrames; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kSampleRate);
        const float s = 0.015f * std::sin(audia::kTwoPi * 32.0f * t) +
                        0.012f * std::sin(audia::kTwoPi * 1000.0f * t) +
                        0.009f * std::sin(audia::kTwoPi * 8000.0f * t);
        mixIn[i * 2] = s;
        mixIn[i * 2 + 1] = s;
    }

    const float baseBass = measureToneMagnitude(mixIn, kSampleRate, 32.0f, kStart);
    const float baseVocal = measureToneMagnitude(mixIn, kSampleRate, 1000.0f, kStart);
    const float baseTreble = measureToneMagnitude(mixIn, kSampleRate, 8000.0f, kStart);

    // Apply strong Bass Boost + multi-band sub/bass EQ boost
    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setEqualizerEnabled(true);
    for (size_t b = 0; b <= 2; ++b) { // 25, 40 and 63 Hz boosted strongly
        dsp.setEqualizerBand(b, 10.0f);
    }
    dsp.setBassBoost(true, 9.0f, 32.0f, 0.70710678f);

    std::vector<float> mixOut(mixIn.size(), 0.0f);
    dsp.reset();
    dsp.process(mixIn.data(), mixOut.data(), kFrames);

    float maxPeak = 0.0f;
    for (float s : mixOut) {
        maxPeak = std::max(maxPeak, std::fabs(s));
    }

    const float outBass = measureToneMagnitude(mixOut, kSampleRate, 32.0f, kStart);
    const float outVocal = measureToneMagnitude(mixOut, kSampleRate, 1000.0f, kStart);
    const float outTreble = measureToneMagnitude(mixOut, kSampleRate, 8000.0f, kStart);

    const float bassDeltaDb = audia::linearToDb(outBass / baseBass);
    const float vocalDeltaDb = audia::linearToDb(outVocal / baseVocal);
    const float trebleDeltaDb = audia::linearToDb(outTreble / baseTreble);

    char msg[200];
    std::snprintf(
        msg, sizeof(msg),
        "Mono Sub Boost: 32Hz=%+.2fdB, Vocal(1kHz)=%+.2fdB, Treble(8kHz)=%+.2fdB, Peak=%.4f",
        bassDeltaDb, vocalDeltaDb, trebleDeltaDb, maxPeak
    );
    expect(
        maxPeak <= 1.0f &&
        bassDeltaDb > 4.0f &&
        vocalDeltaDb > -2.0f && vocalDeltaDb < 2.0f &&
        trebleDeltaDb > -1.5f && trebleDeltaDb < 1.5f,
        msg
    );
}

void measureBassBurstDoesNotDuckMidHigh() {
    std::printf("\n--- Bass Transient / Vocal & Treble Stability Test ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 96000;
    constexpr size_t kHalf = kFrames / 2;
    constexpr size_t kSkip = 6000;
    std::vector<float> input(kFrames * 2, 0.0f);
    for (size_t i = 0; i < kFrames; ++i) {
        const float t = static_cast<float>(i) / static_cast<float>(kSampleRate);
        const float bass = (i < kHalf)
            ? 0.78f * std::sin(audia::kTwoPi * 32.0f * t) : 0.0f;
        const float vocal = 0.10f * std::sin(audia::kTwoPi * 1000.0f * t);
        const float treble = 0.07f * std::sin(audia::kTwoPi * 8000.0f * t);
        input[i * 2] = bass + vocal + treble;
        input[i * 2 + 1] = bass + vocal + treble;
    }
    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setBassBoost(true, 9.0f, 32.0f, 0.70710678f);
    dsp.reset();
    std::vector<float> output(input.size(), 0.0f);
    dsp.process(input.data(), output.data(), kFrames);

    auto magnitudeRange = [&](float freq, size_t begin, size_t end) {
        double c = 0.0, s = 0.0;
        const double omega = static_cast<double>(audia::kTwoPi) * freq / kSampleRate;
        for (size_t i = begin; i < end; ++i) {
            const double x = output[i * 2];
            const double a = omega * static_cast<double>(i);
            c += x * std::cos(a);
            s += x * std::sin(a);
        }
        return static_cast<float>(2.0 * std::sqrt(c * c + s * s) / static_cast<double>(end - begin));
    };
    const size_t activeBegin = kSkip;
    const size_t activeEnd = kHalf - kSkip;
    const size_t quietBegin = kHalf + kSkip;
    const size_t quietEnd = kFrames - kSkip;
    const float vocalActive = magnitudeRange(1000.0f, activeBegin, activeEnd);
    const float vocalQuiet = magnitudeRange(1000.0f, quietBegin, quietEnd);
    const float trebleActive = magnitudeRange(8000.0f, activeBegin, activeEnd);
    const float trebleQuiet = magnitudeRange(8000.0f, quietBegin, quietEnd);
    const float vocalDelta = audia::linearToDb(vocalActive / vocalQuiet);
    const float trebleDelta = audia::linearToDb(trebleActive / trebleQuiet);
    float peak = 0.0f;
    for (float v : output) peak = std::max(peak, std::fabs(v));
    char msg[200];
    std::snprintf(msg, sizeof(msg),
        "Bass burst changes vocal %.2f dB, treble %.2f dB, peak %.3f",
        vocalDelta, trebleDelta, peak);
    expect(std::fabs(vocalDelta) < 0.5f && std::fabs(trebleDelta) < 0.5f && peak <= 1.0f, msg);
}

void measureMultiBandBassCleanlinessAndParameterSweep() {
    std::printf("\n--- Multi-Band Sub/Bass Cleanliness & Smooth Parameter Sweep Test ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 48000;
    constexpr size_t kStart = 24000;

    // 1. Stacked sub-bass bands (20, 30, 40, 50, 60 Hz at +14 dB) + BassBoost at 80% on clean 60 Hz tone
    // Verifies zero waveshaper buzz / low harmonic distortion and bounded output.
    {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.setEqualizerEnabled(true);
        for (size_t b = 0; b <= 2; ++b) {
            dsp.setEqualizerBand(b, 14.0f);
        }
        dsp.setBassBoost(true, 0.80f, 32.0f, 0.70710678f);
        dsp.reset();

        auto in = makeSineStereo(kSampleRate, 60.0f, 0.12f, kFrames);
        std::vector<float> out(in.size(), 0.0f);
        dsp.process(in.data(), out.data(), kFrames);

        const float f1 = measureToneMagnitude(out, kSampleRate, 60.0f, kStart);
        const float f2 = measureToneMagnitude(out, kSampleRate, 120.0f, kStart);
        const float f3 = measureToneMagnitude(out, kSampleRate, 180.0f, kStart);
        const float thdRatio = std::sqrt(f2 * f2 + f3 * f3) / std::max(f1, 1.0e-6f);

        float maxStep = 0.0f;
        float maxPeak = 0.0f;
        for (size_t i = kStart + 1; i < kFrames; ++i) {
            const float cur = out[i * 2];
            const float prev = out[(i - 1) * 2];
            maxStep = std::max(maxStep, std::fabs(cur - prev));
            maxPeak = std::max(maxPeak, std::fabs(cur));
        }

        char msg[192];
        std::snprintf(
            msg, sizeof(msg),
            "Multi-band bass stack: 60Hz fund=%.3f, THD=%.2f%%, maxStep=%.4f, peak=%.4f",
            f1, thdRatio * 100.0f, maxStep, maxPeak
        );
        expect(maxPeak <= 1.0f && f1 > 0.35f && thdRatio < 0.05f && maxStep < 0.05f, msg);
    }

    // 2. Real-time slider sweep across 20..60 Hz and BassBoost produces zero sample discontinuities
    {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.reset();

        constexpr size_t kBlock = 128;
        constexpr size_t kBlocks = 100;
        std::vector<float> in(kBlock * 2);
        std::vector<float> out(kBlock * 2);
        float prevOut = 0.0f;
        float maxDiscontinuity = 0.0f;
        size_t frameIdx = 0;

        for (size_t b = 0; b < kBlocks; ++b) {
            const float frac = static_cast<float>(b) / static_cast<float>(kBlocks - 1);
            dsp.setEqualizerBand(0, frac * 15.0f);
            dsp.setEqualizerBand(1, frac * 18.0f);
            dsp.setEqualizerBand(2, frac * 20.0f);
            dsp.setBassBoost(true, frac, 0.0f, 0.70710678f);
            for (size_t f = 0; f < kBlock; ++f) {
                const float s = 0.25f * std::sin(audia::kTwoPi * 55.0f * static_cast<float>(frameIdx++) / static_cast<float>(kSampleRate));
                in[f * 2] = s;
                in[f * 2 + 1] = s;
            }
            dsp.process(in.data(), out.data(), kBlock);
            for (size_t f = 0; f < kBlock; ++f) {
                const float cur = out[f * 2];
                maxDiscontinuity = std::max(maxDiscontinuity, std::fabs(cur - prevOut));
                prevOut = cur;
            }
        }
        char msg[160];
        std::snprintf(msg, sizeof(msg), "Live bass EQ + BassBoost sweep max sample delta = %.4f", maxDiscontinuity);
        expect(maxDiscontinuity < 0.06f, msg);
    }
}

void measureBassAndTrebleBoost() {
    std::printf("\n--- Bass & Treble Boost Measurement Tests ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 24000;
    constexpr size_t kMeasureStart = 8000;

    // Bass Boost: 60 Hz boosted vs 1000 Hz unaffected
    {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.setBassBoost(true, 9.0f, 32.0f, 0.70710678f);

        auto lowIn = makeSineStereo(kSampleRate, 32.0f, 0.20f, kFrames);
        std::vector<float> lowOut(lowIn.size(), 0.0f);
        dsp.reset();
        dsp.process(lowIn.data(), lowOut.data(), kFrames);
        const float lowDeltaDb = audia::linearToDb(
            measureChannelRms(lowOut, 0, kMeasureStart) /
            measureChannelRms(lowIn, 0, kMeasureStart)
        );

        auto midIn = makeSineStereo(kSampleRate, 1000.0f, 0.20f, kFrames);
        std::vector<float> midOut(midIn.size(), 0.0f);
        dsp.reset();
        dsp.process(midIn.data(), midOut.data(), kFrames);
        const float midDeltaDb = audia::linearToDb(
            measureChannelRms(midOut, 0, kMeasureStart) /
            measureChannelRms(midIn, 0, kMeasureStart)
        );

        char msg[160];
        std::snprintf(
            msg,
            sizeof(msg),
            "Mono sub boost (32 Hz low-pass): 32 Hz = %+.2f dB, 1000 Hz = %+.2f dB",
            lowDeltaDb,
            midDeltaDb
        );
        expect(lowDeltaDb > 4.0f && std::fabs(midDeltaDb) < 0.5f, msg);
    }

    // Treble Boost: 10000 Hz boosted vs 200 Hz unaffected
    {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(kSampleRate);
        dsp.setChannelCount(2);
        dsp.setTrebleBoost(true, 0.75f, 5600.0f, 0.70710678f);

        auto highIn = makeSineStereo(kSampleRate, 10000.0f, 0.20f, kFrames);
        std::vector<float> highOut(highIn.size(), 0.0f);
        dsp.reset();
        dsp.process(highIn.data(), highOut.data(), kFrames);
        const float highDeltaDb = audia::linearToDb(
            measureChannelRms(highOut, 0, kMeasureStart) /
            measureChannelRms(highIn, 0, kMeasureStart)
        );

        auto lowIn = makeSineStereo(kSampleRate, 200.0f, 0.20f, kFrames);
        std::vector<float> lowOut(lowIn.size(), 0.0f);
        dsp.reset();
        dsp.process(lowIn.data(), lowOut.data(), kFrames);
        const float lowDeltaDb = audia::linearToDb(
            measureChannelRms(lowOut, 0, kMeasureStart) /
            measureChannelRms(lowIn, 0, kMeasureStart)
        );

        char msg[160];
        std::snprintf(
            msg,
            sizeof(msg),
            "TrebleBoost (5600 Hz): 10 kHz = %+.2f dB, 200 Hz = %+.2f dB",
            highDeltaDb,
            lowDeltaDb
        );
        expect(highDeltaDb > 4.0f && std::fabs(lowDeltaDb) < 0.5f, msg);
    }
}

void measureReverbImpulseAndDecay() {
    std::printf("\n--- Reverb Impulse & Decay Measurement Tests ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kTotalFrames = 48000 * 5; // 5 seconds

    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setReverb(true, 75.0f, 1.5f, 45.0f, 60.0f, 100.0f, 100.0f);
    dsp.reset();

    std::vector<float> impulseIn(kTotalFrames * 2, 0.0f);
    impulseIn[0] = 0.8f;
    impulseIn[1] = 0.8f;

    std::vector<float> out(impulseIn.size(), 0.0f);
    dsp.process(impulseIn.data(), out.data(), kTotalFrames);

    // Measure early tail (50ms..350ms), mid tail (1.0s..1.5s), and late tail (4.0s..5.0s)
    double earlySum = 0.0;
    double midSum = 0.0;
    double lateSum = 0.0;
    float maxAbs = 0.0f;
    bool allFinite = true;

    for (size_t i = 0; i < kTotalFrames; ++i) {
        const float l = out[i * 2];
        const float r = out[i * 2 + 1];
        if (!std::isfinite(l) || !std::isfinite(r)) {
            allFinite = false;
        }
        maxAbs = std::max(maxAbs, std::max(std::fabs(l), std::fabs(r)));
        const double e = 0.5 * (static_cast<double>(l) * l + static_cast<double>(r) * r);
        if (i >= 2400 && i < 16800) {
            earlySum += e;
        } else if (i >= 48000 && i < 72000) {
            midSum += e;
        } else if (i >= 192000) {
            lateSum += e;
        }
    }

    const float earlyRms = static_cast<float>(std::sqrt(earlySum / 14400.0));
    const float midRms = static_cast<float>(std::sqrt(midSum / 24000.0));
    const float lateRms = static_cast<float>(std::sqrt(lateSum / 48000.0));

    char msg[192];
    std::snprintf(
        msg,
        sizeof(msg),
        "Reverb decay RMS: early=%.5f, mid=%.5f, late=%.6f, peak=%.3f",
        earlyRms,
        midRms,
        lateRms,
        maxAbs
    );
    expect(
        allFinite && maxAbs <= 1.0f && earlyRms > 1.0e-4f && midRms < earlyRms && lateRms < midRms,
        msg
    );

    // Sub-bass tail containment (55 Hz burst vs 650 Hz burst -> 220 Hz wet-send HPF limits low-frequency tail build-up)
    auto measureBurstTail = [&](float freqHz, float depth, float spread, float distance, float decay, float damping, float diffusion) {
        dsp.reverb().configure(true, 70.0f, decay, damping, 55.0f, 96.0f, spread, distance, depth, diffusion);
        dsp.reset();
        constexpr size_t kFrames = 24000;
        constexpr size_t kBurst = 7200;
        std::vector<float> buf(kFrames * 2, 0.0f);
        for (size_t f = 0; f < kBurst; ++f) {
            const float s = 0.35f * std::sin(audia::kTwoPi * freqHz * static_cast<float>(f) / static_cast<float>(kSampleRate));
            buf[f * 2] = s;
            buf[f * 2 + 1] = s;
        }
        dsp.process(buf.data(), buf.data(), kFrames);
        double sum = 0.0;
        for (size_t f = kBurst + 1200; f < kFrames; ++f) {
            const float m = 0.5f * (buf[f * 2] + buf[f * 2 + 1]);
            sum += static_cast<double>(m) * m;
        }
        return static_cast<float>(std::sqrt(sum / static_cast<double>(kFrames - kBurst - 1200)));
    };

    const float subBassTail = measureBurstTail(55.0f, 80.0f, 90.0f, 55.0f, 2.2f, 35.0f, 85.0f);
    const float midVocalTail = measureBurstTail(650.0f, 80.0f, 90.0f, 55.0f, 2.2f, 35.0f, 85.0f);
    const float brightAirTail = measureBurstTail(6500.0f, 70.0f, 90.0f, 40.0f, 2.2f, 5.0f, 85.0f);
    const float dampedAirTail = measureBurstTail(6500.0f, 70.0f, 90.0f, 40.0f, 2.2f, 95.0f, 85.0f);
    expect(subBassTail < midVocalTail * 0.25f, "Reverb 220 Hz wet-send HPF attenuates sub-bass in the reverb tail");
    expect(dampedAirTail < brightAirTail * 0.65f, "Reverb Damping reduces 6.5 kHz HF tail naturally");
}

void measureStereoPositioningAndMono() {
    std::printf("\n--- Stereo Positioning & Mono Measurement Tests ---\n");
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 12000;
    constexpr size_t kStart = 4000;

    auto equalIn = makeSineStereo(kSampleRate, 1000.0f, 0.3f, kFrames);
    std::vector<float> out(equalIn.size(), 0.0f);

    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);

    // Center
    dsp.setStereoPosition(0.0f, 0.0f);
    dsp.setMonoMode(false);
    dsp.reset();
    dsp.process(equalIn.data(), out.data(), kFrames);
    const float cL = measureChannelRms(out, 0, kStart);
    const float cR = measureChannelRms(out, 1, kStart);
    expect(std::fabs(cL - cR) < 1.0e-4f && cL > 0.15f, "Stereo Center preserves equal L/R output");

    // Left position
    dsp.setStereoPosition(-1.0f, 0.0f);
    dsp.reset();
    dsp.process(equalIn.data(), out.data(), kFrames);
    const float lPosL = measureChannelRms(out, 0, kStart);
    const float lPosR = measureChannelRms(out, 1, kStart);
    expect(lPosL > 0.20f && lPosR < 1.0e-5f, "Stereo Left position isolates Left channel");

    // Right position
    dsp.setStereoPosition(1.0f, 0.0f);
    dsp.reset();
    dsp.process(equalIn.data(), out.data(), kFrames);
    const float rPosL = measureChannelRms(out, 0, kStart);
    const float rPosR = measureChannelRms(out, 1, kStart);
    expect(rPosR > 0.20f && rPosL < 1.0e-5f, "Stereo Right position isolates Right channel");

    // Asymmetric input: L=0.4, R=0.0
    std::vector<float> asymIn(kFrames * 2, 0.0f);
    for (size_t i = 0; i < kFrames; ++i) {
        asymIn[i * 2] = 0.4f * std::sin(audia::kTwoPi * 1000.0f * static_cast<float>(i) / static_cast<float>(kSampleRate));
        asymIn[i * 2 + 1] = 0.0f;
    }

    // Stereo mode keeps channels separate
    dsp.setStereoPosition(0.0f, 0.0f);
    dsp.setMonoMode(false);
    dsp.reset();
    dsp.process(asymIn.data(), out.data(), kFrames);
    expect(
        measureChannelRms(out, 0, kStart) > 0.20f && measureChannelRms(out, 1, kStart) < 1.0e-5f,
        "Stereo mode preserves independent channel separation"
    );

    // Mono mode produces identical mono sum on L and R
    dsp.setMonoMode(true);
    dsp.reset();
    dsp.process(asymIn.data(), out.data(), kFrames);
    const float mL = measureChannelRms(out, 0, kStart);
    const float mR = measureChannelRms(out, 1, kStart);
    expect(mL > 0.10f && std::fabs(mL - mR) < 1.0e-5f, "Mono mode produces true equal mono L/R signal");
}

} // namespace

int main() {
    std::printf("=== AudiaDSP Acoustic Measurement Tests ===\n");
    measureEqualizerAll10Bands();
    measureEqBands012ToBassInteraction();
    measureInputGainPreampBeforeEqualizer();
    measureMasterGainRange();
    measureBassBoostLoudnessAndVocalPreservation();
    measureBassBurstDoesNotDuckMidHigh();
    measureMultiBandBassCleanlinessAndParameterSweep();
    measureBassAndTrebleBoost();
    measureReverbImpulseAndDecay();
    measureStereoPositioningAndMono();
    std::printf("\nTotal measurement failures: %d\n", gFailureCount);
    return (gFailureCount == 0) ? 0 : 1;
}
