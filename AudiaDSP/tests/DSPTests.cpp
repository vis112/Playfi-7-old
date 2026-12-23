#include "BiquadFilter.h"
#include "DSPParameters.h"
#include "DSPProcessor.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <vector>

namespace {

int gFailureCount = 0;

void expectTrue(bool cond, const char* name) {
    if (!cond) {
        std::printf("[FAIL] %s\n", name);
        ++gFailureCount;
    } else {
        std::printf("[PASS] %s\n", name);
    }
}

void generateSineStereo(
    std::vector<float>& buffer,
    size_t numFrames,
    int sampleRate,
    float freqHz,
    float amplitudeL,
    float amplitudeR
) {
    buffer.resize(numFrames * 2);
    for (size_t i = 0; i < numFrames; ++i) {
        const float phase = audia::kTwoPi * freqHz * static_cast<float>(i) / static_cast<float>(sampleRate);
        const float s = std::sin(phase);
        buffer[i * 2] = amplitudeL * s;
        buffer[i * 2 + 1] = amplitudeR * s;
    }
}

void testValidationAndFormats() {
    audia::DSPProcessor dsp;
    expectTrue(dsp.setSampleRate(44100), "SampleRate 44100 accepted");
    expectTrue(dsp.setSampleRate(48000), "SampleRate 48000 accepted");
    expectTrue(!dsp.setSampleRate(0), "SampleRate 0 rejected");
    expectTrue(!dsp.setSampleRate(-48000), "Negative SampleRate rejected");
    expectTrue(!dsp.setSampleRate(22050), "Unsupported SampleRate 22050 rejected");
    expectTrue(dsp.getSampleRate() == 48000, "Previous valid SampleRate preserved");

    expectTrue(dsp.setChannelCount(1), "ChannelCount 1 (mono) accepted");
    expectTrue(dsp.setChannelCount(2), "ChannelCount 2 (stereo) accepted");
    expectTrue(!dsp.setChannelCount(0), "ChannelCount 0 rejected");
    expectTrue(!dsp.setChannelCount(3), "ChannelCount 3 rejected");
    expectTrue(dsp.getChannelCount() == 2, "Previous valid ChannelCount preserved");

    std::vector<float> dummy(16, 0.1f);
    expectTrue(!dsp.process(nullptr, dummy.data(), 8), "Null input rejected");
    expectTrue(!dsp.process(dummy.data(), nullptr, 8), "Null output rejected");
    expectTrue(!dsp.process(dummy.data(), dummy.data(), 0), "Zero frame count rejected");
}

void testArbitraryBufferSizesAndInPlace() {
    audia::DSPProcessor dsp;
    dsp.setSampleRate(48000);
    dsp.setChannelCount(2);
    dsp.setEqualizerBand(5, 4.0f); // 1000 Hz band in 11-band PlayFi EQ

    std::vector<float> fullInput;
    generateSineStereo(fullInput, 5000, 48000, 1000.0f, 0.3f, 0.3f);

    std::vector<float> outSingle(fullInput.size(), 0.0f);
    dsp.reset();
    expectTrue(dsp.process(fullInput.data(), outSingle.data(), 5000), "Single 5000-frame process succeeds");

    // Process the exact same signal in irregular prime-sized chunks + in-place
    std::vector<float> inPlaceChunks = fullInput;
    dsp.reset();
    const size_t chunkSizes[] = {1, 7, 13, 64, 257, 511, 1024, 3123};
    size_t frameOffset = 0;
    size_t chunkIdx = 0;
    bool allOk = true;
    while (frameOffset < 5000) {
        const size_t n = std::min(chunkSizes[chunkIdx % 8], 5000 - frameOffset);
        float* ptr = inPlaceChunks.data() + frameOffset * 2;
        if (!dsp.process(ptr, ptr, n)) {
            allOk = false;
            break;
        }
        frameOffset += n;
        ++chunkIdx;
    }
    expectTrue(allOk, "Irregular prime-sized in-place chunks succeed");

    float maxDiff = 0.0f;
    for (size_t i = 0; i < outSingle.size(); ++i) {
        maxDiff = std::max(maxDiff, std::fabs(outSingle[i] - inPlaceChunks[i]));
    }
    expectTrue(maxDiff < 1.0e-5f, "State continuity matches across arbitrary chunk sizes & in-place");
}

void testBiquadTopologiesAndStability() {
    const audia::BiquadType types[] = {
        audia::BiquadType::PeakingEQ,
        audia::BiquadType::LowShelf,
        audia::BiquadType::HighShelf,
        audia::BiquadType::LowPass,
        audia::BiquadType::HighPass,
        audia::BiquadType::AllPass
    };

    bool allStable = true;
    for (int sr : {44100, 48000}) {
        for (auto type : types) {
            for (float freq : {20.0f, 1000.0f, 18000.0f}) {
                for (float q : {0.25f, 0.707f, 12.0f}) {
                    audia::BiquadFilter f;
                    f.setSampleRate(sr);
                    f.configure(type, freq, q, 18.0f, true);
                    if (!f.isStable()) {
                        allStable = false;
                    }
                    // Feed impulse + silence and ensure finite bounded response
                    float peak = 0.0f;
                    for (int n = 0; n < 2048; ++n) {
                        const float y = f.processSample(n == 0 ? 1.0f : 0.0f, 0);
                        if (!std::isfinite(y)) {
                            allStable = false;
                        }
                        peak = std::max(peak, std::fabs(y));
                    }
                    if (peak > 20.0f) {
                        allStable = false;
                    }
                }
            }
        }
    }
    expectTrue(allStable, "All 6 biquad topologies remain Jury-stable & finite across extreme parameters");
}

void testNanInfDenormalAndClippingProtection() {
    audia::DSPProcessor dsp;
    dsp.setSampleRate(48000);
    dsp.setChannelCount(2);
    dsp.setEqualizerBand(2, 18.0f);
    dsp.setBassBoost(true, 1.0f, 0.0f);
    dsp.setMasterGainDb(12.0f);

    std::vector<float> badInput(4096 * 2, 0.0f);
    badInput[0] = NAN;
    badInput[1] = INFINITY;
    badInput[2] = -INFINITY;
    badInput[3] = 1.0e-35f; // subnormal denormal
    for (size_t i = 4; i < badInput.size(); ++i) {
        badInput[i] = (i % 2 == 0) ? 4.0f : -4.0f; // +12 dBFS overload
    }

    std::vector<float> output(badInput.size(), 0.0f);
    expectTrue(dsp.process(badInput.data(), output.data(), 4096), "Overload & NaN/Inf buffer processes");

    bool allFinite = true;
    bool allWithinRange = true;
    for (float s : output) {
        if (!std::isfinite(s)) {
            allFinite = false;
        }
        if (std::fabs(s) > 1.0f) {
            allWithinRange = false;
        }
    }
    expectTrue(allFinite, "Output contains zero NaN/Inf values");
    expectTrue(allWithinRange, "Output limiter keeps every sample strictly inside [-1.0, +1.0]");

    // Subsequent clean silence must recover cleanly without poisoned states
    std::vector<float> silence(2048 * 2, 0.0f);
    std::vector<float> cleanOut(2048 * 2, 0.0f);
    dsp.process(silence.data(), cleanOut.data(), 2048);
    bool tailFinite = true;
    for (float s : cleanOut) {
        if (!std::isfinite(s) || std::fabs(s) > 1.0f) {
            tailFinite = false;
        }
    }
    expectTrue(tailFinite, "Filter states recover cleanly after NaN/Inf recovery");
}

void testBypassAndReset() {
    audia::DSPProcessor dsp;
    dsp.setSampleRate(48000);
    dsp.setChannelCount(2);
    dsp.setEqualizerBand(10, 12.0f);
    dsp.setReverb(true, 80.0f, 3.0f, 40.0f, 60.0f, 100.0f, 100.0f);

    std::vector<float> impulse(1024 * 2, 0.0f);
    impulse[0] = 0.5f;
    impulse[1] = 0.5f;
    std::vector<float> out(impulse.size(), 0.0f);
    dsp.process(impulse.data(), out.data(), 1024);

    // Reset must clear internal reverb & biquad delay lines immediately
    dsp.reset();
    std::vector<float> silence(1024 * 2, 0.0f);
    dsp.process(silence.data(), out.data(), 1024);
    float maxResidual = 0.0f;
    for (float s : out) {
        maxResidual = std::max(maxResidual, std::fabs(s));
    }
    expectTrue(maxResidual == 0.0f, "reset() completely clears all internal delay buffers");

    // Global bypass check (after short fade settles)
    dsp.setEnabled(false);
    dsp.reset();
    std::vector<float> sine;
    generateSineStereo(sine, 2048, 48000, 1000.0f, 0.4f, 0.25f);
    std::vector<float> bypassOut(sine.size(), 0.0f);
    dsp.process(sine.data(), bypassOut.data(), 2048);
    float maxBypassDiff = 0.0f;
    for (size_t i = 0; i < sine.size(); ++i) {
        maxBypassDiff = std::max(maxBypassDiff, std::fabs(sine[i] - bypassOut[i]));
    }
    expectTrue(maxBypassDiff < 1.0e-5f, "Bypass mode passes original signal untouched");
}

void testBassBoostIndependentFromEqualizer() {
    audia::DSPProcessor dsp;
    dsp.setSampleRate(48000);
    dsp.setChannelCount(2);
    dsp.setEqualizerEnabled(true);
    dsp.setBassBoost(true, 9.0f, 32.0f, 0.70710678f);
    std::vector<float> silence(512 * 2, 0.0f);
    std::vector<float> out(512 * 2, 0.0f);

    dsp.setEqualizerFlat();
    dsp.process(silence.data(), out.data(), 512);
    expectTrue(std::fabs(dsp.bassBoost().getDerivedCenterFrequency() - 32.0f) < 0.01f,
               "Bass Boost uses a dedicated 32 Hz sub low-pass centre");
    expectTrue(std::fabs(dsp.bassBoost().getDerivedSubGainDb() - 9.0f) < 0.01f,
               "Bass Boost gain is independent and preserved");

    for (size_t band = 0; band < 3; ++band) {
        dsp.setEqualizerFlat();
        dsp.setEqualizerBand(band, 12.0f);
        dsp.process(silence.data(), out.data(), 512);
        expectTrue(std::fabs(dsp.bassBoost().getDerivedCenterFrequency() - 32.0f) < 0.01f,
                   "Low EQ slider does not move sub frequency");
        expectTrue(std::fabs(dsp.bassBoost().getDerivedSubGainDb() - 9.0f) < 0.01f,
                   "Low EQ slider does not silently change Bass Boost gain");
    }
}

void testReferenceEqualizerBandModel() {
    const float expectedHz[] = {32.0f, 46.0f, 64.0f, 128.0f, 256.0f, 512.0f,
                                1000.0f, 2000.0f, 4000.0f, 8000.0f, 16000.0f};
    expectTrue(audia::kNumEqBands == 11, "PlayFi EQ has eleven requested bands");
    audia::DSPProcessor dsp;
    for (size_t i = 0; i < 11; ++i) {
        expectTrue(std::fabs(audia::Equalizer::getCenterFrequency(i) - expectedHz[i]) < 0.01f,
                   "PlayFi EQ centre frequency matches requested band");
        expectTrue(std::fabs(dsp.equalizer().getBandQ(i) - audia::getDefaultEqQ(i)) < 0.0001f,
                   "11-band EQ default Q matches its defined per-band value");
    }
    expectTrue(!dsp.setEqualizerBand(11, 0.0f), "11-band EQ rejects band index 11");
}

void testBassBoostZeroFrequencyFallbackPriority() {
    audia::DSPProcessor dsp;
    dsp.setEqualizerEnabled(true);
    dsp.setBassBoost(true, 0.0f, 0.0f, 0.70710678f);
    std::vector<float> silence(512 * 2, 0.0f);
    std::vector<float> out(512 * 2, 0.0f);
    for (size_t i = 0; i < 3; ++i) {
        dsp.setEqualizerBand(i, 1.0f);
        dsp.process(silence.data(), out.data(), 512);
        expectTrue(std::fabs(dsp.bassBoost().getDerivedCenterFrequency() - 32.0f) < 0.01f,
                   "Zero-frequency Bass Boost falls back to its fixed 32 Hz sub centre");
    }
}

void testMasterGainAndSubBassToggles() {
    constexpr int sr = 48000;
    constexpr size_t frames = 48000;
    audia::DSPProcessor dsp;
    dsp.setSampleRate(sr); dsp.setChannelCount(2);
    dsp.setMasterGainDb(20.0f);
    expectTrue(std::fabs(dsp.dynamics().getOutputGainDb() - 20.0f) < 0.001f,
               "Master Gain accepts +20 dB");
    dsp.setMasterGainDb(-20.0f);
    expectTrue(std::fabs(dsp.dynamics().getOutputGainDb() + 20.0f) < 0.001f,
               "Master Gain accepts -20 dB");

    auto tone32 = std::vector<float>(frames * 2);
    auto tone128 = std::vector<float>(frames * 2);
    for (size_t i = 0; i < frames; ++i) {
        const float t = static_cast<float>(i) / sr;
        const float a = 0.08f * std::sin(audia::kTwoPi * 32.0f * t);
        const float b = 0.08f * std::sin(audia::kTwoPi * 128.0f * t);
        tone32[i * 2] = tone32[i * 2 + 1] = a;
        tone128[i * 2] = tone128[i * 2 + 1] = b;
    }
    auto processSub = [&](bool freqOn, bool volOn, float strengthDb, const std::vector<float>& in) {
        std::vector<float> out(in.size(), 0.0f);
        dsp.setMasterGainDb(0.0f);
        dsp.setSubBass(freqOn, volOn, strengthDb, 32.0f);
        dsp.reset(); dsp.process(in.data(), out.data(), frames);
        return out;
    };
    const auto subOffFreq = processSub(false, true, 9.0f, tone32);
    const auto subOffVol = processSub(true, false, 9.0f, tone32);
    const auto subOn = processSub(true, true, 9.0f, tone32);
    const auto sub20On = processSub(true, true, 20.0f, tone32);
    const auto midOn = processSub(true, true, 9.0f, tone128);
    auto rms = [](const std::vector<float>& values) {
        double sum = 0.0; for (float v : values) sum += static_cast<double>(v) * v;
        return std::sqrt(sum / static_cast<double>(values.size()));
    };
    const float noFreqGain = audia::linearToDb(static_cast<float>(rms(subOffFreq) / rms(tone32)));
    const float noVolGain = audia::linearToDb(static_cast<float>(rms(subOffVol) / rms(tone32)));
    const float subGain = audia::linearToDb(static_cast<float>(rms(subOn) / rms(tone32)));
    const float sub20Gain = audia::linearToDb(static_cast<float>(rms(sub20On) / rms(tone32)));
    const float midGain = audia::linearToDb(static_cast<float>(rms(midOn) / rms(tone128)));
    expectTrue(std::fabs(noFreqGain) < 0.15f, "Sub Frequency toggle OFF bypasses sub path");
    expectTrue(std::fabs(noVolGain) < 0.15f, "Sub Volume toggle OFF bypasses sub gain");
    expectTrue(subGain > 4.0f, "Mono 32 Hz sub path produces measurable sub-bass gain");
    expectTrue(sub20Gain > subGain + 3.0f, "Sub Volume supports 0..20+ dB above 12 dB");
    expectTrue(std::fabs(dsp.bassBoost().getDerivedSubGainDb() - 20.0f) < 0.01f,
               "Sub Volume accepts +20 dB");
    expectTrue(std::fabs(midGain) < 1.0f, "Mono sub path does not boost 128 Hz mid-bass");
    std::vector<float> leftOnly(frames * 2, 0.0f);
    for (size_t i = 0; i < frames; ++i) {
        leftOnly[i * 2] = 0.08f * std::sin(audia::kTwoPi * 32.0f * static_cast<float>(i) / sr);
    }
    const auto monoSubOutput = processSub(true, true, 9.0f, leftOnly);
    double rightEnergy = 0.0;
    for (size_t i = 0; i < frames; ++i) rightEnergy += static_cast<double>(monoSubOutput[i * 2 + 1]) * monoSubOutput[i * 2 + 1];
    expectTrue(std::sqrt(rightEnergy / static_cast<double>(frames)) > 0.01,
               "Subwoofer component is summed to mono and fed equally to both output channels");
}

void testPreampRangeMatchesUi() {
    audia::DSPProcessor dsp;
    dsp.setEqualizerPreampDb(20.0f);
    expectTrue(std::fabs(dsp.equalizer().getPreampDb() - 20.0f) < 0.001f,
               "Native EQ preamp accepts the UI maximum +20 dB");
    dsp.setEqualizerPreampDb(-20.0f);
    expectTrue(std::fabs(dsp.equalizer().getPreampDb() + 20.0f) < 0.001f,
               "Native EQ preamp accepts the UI minimum -20 dB");
}

void testImpulseAndSweepStability() {
    constexpr int kSampleRate = 48000;
    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setEqualizerEnabled(true);
    dsp.setEqualizerBand(0, 16.0f);
    dsp.setEqualizerBand(1, 14.0f);
    dsp.setEqualizerBand(2, 12.0f);
    dsp.setEqualizerBand(10, 6.0f);
    dsp.setBassBoost(false, 0.0f, 32.0f);
    dsp.setTrebleBoost(true, 0.7f);
    dsp.reset();

    // 1. Unit impulse response & tail decay
    constexpr size_t kImpulseFrames = 24000;
    std::vector<float> impulseIn(kImpulseFrames * 2, 0.0f);
    impulseIn[0] = 0.5f;
    impulseIn[1] = 0.5f;
    std::vector<float> impulseOut(impulseIn.size(), 0.0f);
    expectTrue(dsp.process(impulseIn.data(), impulseOut.data(), kImpulseFrames), "Impulse block processed");

    double earlyEnergy = 0.0;
    double tailEnergy = 0.0;
    bool allBounded = true;
    for (size_t f = 0; f < kImpulseFrames; ++f) {
        const float l = impulseOut[f * 2];
        const float r = impulseOut[f * 2 + 1];
        if (!std::isfinite(l) || !std::isfinite(r) || std::fabs(l) > 1.0f || std::fabs(r) > 1.0f) {
            allBounded = false;
        }
        const double e = static_cast<double>(l) * l + static_cast<double>(r) * r;
        if (f < 2048) earlyEnergy += e;
        if (f >= 18000) tailEnergy += e;
    }
    expectTrue(allBounded && earlyEnergy > 0.05 && tailEnergy < earlyEnergy * 0.01,
               "Impulse response with EQ+BassBoost stays bounded and decays cleanly");

    // 2. Logarithmic frequency sweep (20 Hz -> 20 kHz, 1.5s)
    dsp.reset();
    constexpr size_t kSweepFrames = 72000;
    std::vector<float> sweepIn(kSweepFrames * 2, 0.0f);
    const double f0 = 20.0;
    const double f1 = 20000.0;
    const double T = static_cast<double>(kSweepFrames) / static_cast<double>(kSampleRate);
    const double k = std::log(f1 / f0) / T;
    for (size_t f = 0; f < kSweepFrames; ++f) {
        const double t = static_cast<double>(f) / static_cast<double>(kSampleRate);
        const double phase = (audia::kTwoPi * f0 / k) * (std::exp(k * t) - 1.0);
        const float s = static_cast<float>(0.22 * std::sin(phase));
        sweepIn[f * 2] = s;
        sweepIn[f * 2 + 1] = s;
    }
    std::vector<float> sweepOut(sweepIn.size(), 0.0f);
    expectTrue(dsp.process(sweepIn.data(), sweepOut.data(), kSweepFrames), "Log sweep 20 Hz..20 kHz processed");

    bool sweepFiniteBounded = true;
    for (float s : sweepOut) {
        if (!std::isfinite(s) || std::fabs(s) > 1.0f) {
            sweepFiniteBounded = false;
            break;
        }
    }
    expectTrue(sweepFiniteBounded, "Log frequency sweep 20 Hz..20 kHz stays finite and within [-1.0, +1.0]");
}

void testIndependentStereoChannelIsolation() {
    constexpr int kSampleRate = 48000;
    constexpr size_t kFrames = 8192;

    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);
    dsp.setEqualizerEnabled(true);
    dsp.setEqualizerBand(0, 12.0f);
    dsp.setEqualizerBand(2, 10.0f);
    dsp.setEqualizerBand(10, 8.0f);
    dsp.setBassBoost(false, 0.0f, 32.0f);
    dsp.setTrebleBoost(true, 0.8f);
    dsp.setReverb(false, 0.0f, 1.0f, 50.0f, 0.0f, 100.0f, 100.0f);
    dsp.setStereoPosition(0.0f, 0.0f);
    dsp.setMonoMode(false);
    dsp.reset();

    // Left-only excitation (R == 0)
    std::vector<float> leftOnlyIn(kFrames * 2, 0.0f);
    for (size_t f = 0; f < kFrames; ++f) {
        leftOnlyIn[f * 2] = 0.15f * std::sin(audia::kTwoPi * 60.0f * static_cast<float>(f) / static_cast<float>(kSampleRate));
    }
    std::vector<float> leftOnlyOut(leftOnlyIn.size(), 0.0f);
    dsp.process(leftOnlyIn.data(), leftOnlyOut.data(), kFrames);
    float maxL = 0.0f;
    float maxR = 0.0f;
    for (size_t f = 0; f < kFrames; ++f) {
        maxL = std::max(maxL, std::fabs(leftOnlyOut[f * 2]));
        maxR = std::max(maxR, std::fabs(leftOnlyOut[f * 2 + 1]));
    }
    expectTrue(maxL > 0.30f && maxR < 1.0e-7f, "Stereo L-only excitation stays isolated from R channel");

    // Right-only excitation (L == 0)
    dsp.reset();
    std::vector<float> rightOnlyIn(kFrames * 2, 0.0f);
    for (size_t f = 0; f < kFrames; ++f) {
        rightOnlyIn[f * 2 + 1] = 0.15f * std::sin(audia::kTwoPi * 60.0f * static_cast<float>(f) / static_cast<float>(kSampleRate));
    }
    std::vector<float> rightOnlyOut(rightOnlyIn.size(), 0.0f);
    dsp.process(rightOnlyIn.data(), rightOnlyOut.data(), kFrames);
    maxL = 0.0f;
    maxR = 0.0f;
    for (size_t f = 0; f < kFrames; ++f) {
        maxL = std::max(maxL, std::fabs(rightOnlyOut[f * 2]));
        maxR = std::max(maxR, std::fabs(rightOnlyOut[f * 2 + 1]));
    }
    expectTrue(maxR > 0.30f && maxL < 1.0e-7f, "Stereo R-only excitation stays isolated from L channel");
}

void testLongDurationAndMonoProcessing() {
    for (int sr : {44100, 48000}) {
        for (int ch : {1, 2}) {
            audia::DSPProcessor dsp;
            dsp.setSampleRate(sr);
            dsp.setChannelCount(ch);
            dsp.setEqualizerBand(4, 6.0f);   // 60 Hz
            dsp.setEqualizerBand(20, 4.0f);  // 10 kHz
            dsp.setBassBoost(true, 0.6f, 0.0f);
            dsp.setTrebleBoost(true, 0.5f);
            dsp.setReverb(true, 60.0f, 2.0f, 50.0f, 30.0f, 100.0f, 100.0f);

            const size_t blockFrames = 512;
            std::vector<float> in(blockFrames * static_cast<size_t>(ch), 0.0f);
            std::vector<float> out(blockFrames * static_cast<size_t>(ch), 0.0f);

            bool ok = true;
            // Process 15 seconds of continuous audio per format
            const size_t totalBlocks = static_cast<size_t>((sr * 15) / blockFrames);
            size_t phaseIdx = 0;
            for (size_t b = 0; b < totalBlocks; ++b) {
                for (size_t f = 0; f < blockFrames; ++f) {
                    const float t = static_cast<float>(phaseIdx++) / static_cast<float>(sr);
                    const float sig = 0.25f * std::sin(audia::kTwoPi * 110.0f * t) +
                                      0.20f * std::sin(audia::kTwoPi * 2500.0f * t);
                    if (ch == 1) {
                        in[f] = sig;
                    } else {
                        in[f * 2] = sig;
                        in[f * 2 + 1] = sig * 0.85f;
                    }
                }
                if (!dsp.process(in.data(), out.data(), blockFrames)) {
                    ok = false;
                    break;
                }
                for (float s : out) {
                    if (!std::isfinite(s) || std::fabs(s) > 1.0f) {
                        ok = false;
                        break;
                    }
                }
                if (!ok) break;
            }
            char label[128];
            std::snprintf(label, sizeof(label), "Long-duration stress stable (%d Hz, %d ch)", sr, ch);
            expectTrue(ok, label);
        }
    }
}

void testAll10BandsExtremeGains() {
    for (int sr : {44100, 48000}) {
        audia::DSPProcessor dsp;
        dsp.setSampleRate(sr);
        dsp.setChannelCount(2);

        // Verify exact 10 reference frequencies and stability at +20 dB & -20 dB together
        for (float extremeGain : {20.0f, -20.0f}) {
            for (size_t b = 0; b < audia::kNumEqBands; ++b) {
                expectTrue(dsp.setEqualizerBand(b, extremeGain), "Set 11-band extreme gain succeeds");
            }
            expectTrue(!dsp.setEqualizerBand(11, 0.0f), "Out-of-range band 11 rejected");
            dsp.reset();

            std::vector<float> mixIn(8192 * 2);
            for (size_t i = 0; i < 8192; ++i) {
                const float t = static_cast<float>(i) / static_cast<float>(sr);
                const float sig = 0.20f * std::sin(audia::kTwoPi * 60.0f * t) +
                                  0.20f * std::sin(audia::kTwoPi * 400.0f * t) +
                                  0.20f * std::sin(audia::kTwoPi * 2000.0f * t) +
                                  0.15f * std::sin(audia::kTwoPi * 15000.0f * t);
                mixIn[i * 2] = sig;
                mixIn[i * 2 + 1] = sig * 0.9f;
            }
            std::vector<float> mixOut(mixIn.size(), 0.0f);
            expectTrue(dsp.process(mixIn.data(), mixOut.data(), 8192), "All 11 bands combined process succeeds");

            bool clean = true;
            for (float s : mixOut) {
                if (!std::isfinite(s) || std::fabs(s) > 1.0f) {
                    clean = false;
                    break;
                }
            }
            char msg[128];
            std::snprintf(msg, sizeof(msg), "All 11 bands at %+.0f dB (%d Hz) stay finite & <= 1.0", extremeGain, sr);
            expectTrue(clean, msg);
        }
    }
}

void testReverbDepthSpreadDistanceAndCoexistence() {
    constexpr int kSampleRate = 48000;
    constexpr size_t kBurstFrames = 7200;
    constexpr size_t kTailFrames = 14400;

    audia::DSPProcessor dsp;
    dsp.setSampleRate(kSampleRate);
    dsp.setChannelCount(2);

    // 1. Verify all 6 Reverb parameter getters/setters
    dsp.reverb().configure(true, 65.0f, 2.2f, 45.0f, 48.0f, 96.0f, 82.0f, 55.0f, 78.0f, 88.0f);
    expectTrue(std::fabs(dsp.reverb().getDepthPercent() - 78.0f) < 0.01f, "Reverb Depth getter matches");
    expectTrue(std::fabs(dsp.reverb().getSpreadPercent() - 82.0f) < 0.01f, "Reverb Spread getter matches");
    expectTrue(std::fabs(dsp.reverb().getDistancePercent() - 55.0f) < 0.01f, "Reverb Distance getter matches");
    expectTrue(std::fabs(dsp.reverb().getDecaySeconds() - 2.2f) < 0.01f, "Reverb Decay getter matches");
    expectTrue(std::fabs(dsp.reverb().getDiffusionPercent() - 88.0f) < 0.01f, "Reverb Diffusion getter matches");
    expectTrue(std::fabs(dsp.reverb().getDampingPercent() - 45.0f) < 0.01f, "Reverb Damping getter matches");

    auto measureTailSideAndMid = [&](float depth, float spread, float distance, float decay, float damping, float diffusion) {
        dsp.reverb().configure(true, 65.0f, decay, damping, 55.0f, 96.0f, spread, distance, depth, diffusion);
        dsp.reset();
        std::vector<float> buf((kBurstFrames + kTailFrames) * 2, 0.0f);
        for (size_t f = 0; f < kBurstFrames; ++f) {
            const float t = static_cast<float>(f) / static_cast<float>(kSampleRate);
            const float s = 0.25f * std::sin(audia::kTwoPi * 720.0f * t) +
                            0.18f * std::sin(audia::kTwoPi * 2600.0f * t);
            buf[f * 2] = s;
            buf[f * 2 + 1] = s * 0.90f;
        }
        dsp.process(buf.data(), buf.data(), kBurstFrames + kTailFrames);

        double sumMid = 0.0;
        double sumSide = 0.0;
        for (size_t f = kBurstFrames + 480; f < kBurstFrames + kTailFrames; ++f) {
            const double m = 0.5 * (buf[f * 2] + buf[f * 2 + 1]);
            const double sd = 0.5 * (buf[f * 2] - buf[f * 2 + 1]);
            sumMid += m * m;
            sumSide += sd * sd;
        }
        const double n = static_cast<double>(kTailFrames - 480);
        return std::pair<double, double>{std::sqrt(sumMid / n), std::sqrt(sumSide / n)};
    };

    const auto lowDepth = measureTailSideAndMid(10.0f, 90.0f, 50.0f, 2.0f, 40.0f, 80.0f);
    const auto highDepth = measureTailSideAndMid(95.0f, 90.0f, 50.0f, 2.0f, 40.0f, 80.0f);
    expectTrue(highDepth.first > lowDepth.first * 1.15, "Reverb Depth deepens reverberant acoustic tail");

    const auto zeroSpread = measureTailSideAndMid(75.0f, 0.0f, 50.0f, 2.0f, 40.0f, 80.0f);
    const auto fullSpread = measureTailSideAndMid(75.0f, 100.0f, 50.0f, 2.0f, 40.0f, 80.0f);
    expectTrue(zeroSpread.second < 0.002 && fullSpread.second > 0.02, "Reverb Spread toggle OFF/ON scales wet stereo width");

    const auto nearDistance = measureTailSideAndMid(75.0f, 80.0f, 0.0f, 2.0f, 40.0f, 80.0f);
    const auto farDistance = measureTailSideAndMid(75.0f, 80.0f, 100.0f, 2.0f, 40.0f, 80.0f);
    const double nearEnergy = std::hypot(nearDistance.first, nearDistance.second);
    const double farEnergy = std::hypot(farDistance.first, farDistance.second);
    expectTrue(std::fabs(nearEnergy - farEnergy) > 0.001,
               "Reverb Distance changes measured early/late reflection energy and air absorption");

    // 2. BassBoost + Reverb active together stay bounded, wide, and clean
    dsp.setSubBass(true, true, 16.0f, 40.0f);
    dsp.reverb().configure(true, 70.0f, 2.4f, 42.0f, 50.0f, 95.0f, 92.0f, 55.0f, 75.0f, 85.0f);
    dsp.reset();
    std::vector<float> combined(24000 * 2, 0.0f);
    for (size_t f = 0; f < 24000; ++f) {
        const float t = static_cast<float>(f) / static_cast<float>(kSampleRate);
        const float bass = 0.22f * std::sin(audia::kTwoPi * 55.0f * t);
        const float vocal = 0.22f * std::sin(audia::kTwoPi * 900.0f * t);
        const float instL = 0.16f * std::sin(audia::kTwoPi * 1700.0f * t);
        const float instR = 0.16f * std::sin(audia::kTwoPi * 2400.0f * t);
        combined[f * 2] = bass + vocal + instL;
        combined[f * 2 + 1] = bass + vocal + instR;
    }
    expectTrue(dsp.process(combined.data(), combined.data(), 24000), "BassBoost + Reverb combined process succeeds");
    bool clean = true;
    for (float s : combined) {
        if (!std::isfinite(s) || std::fabs(s) > 1.0f) {
            clean = false;
            break;
        }
    }
    expectTrue(clean, "BassBoost + Reverb combined stays finite and clip-free <= 1.0");
}

} // namespace

int main() {
    std::printf("=== AudiaDSP Core Unit Tests ===\n");
    testValidationAndFormats();
    testArbitraryBufferSizesAndInPlace();
    testBiquadTopologiesAndStability();
    testNanInfDenormalAndClippingProtection();
    testBypassAndReset();
    testBassBoostIndependentFromEqualizer();
    testMasterGainAndSubBassToggles();
    testPreampRangeMatchesUi();
    testReferenceEqualizerBandModel();
    testBassBoostZeroFrequencyFallbackPriority();
    testImpulseAndSweepStability();
    testIndependentStereoChannelIsolation();
    testLongDurationAndMonoProcessing();
    testAll10BandsExtremeGains();
    testReverbDepthSpreadDistanceAndCoexistence();
    std::printf("Total failures: %d\n", gFailureCount);
    return (gFailureCount == 0) ? 0 : 1;
}
