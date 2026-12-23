package com.example.core.playback

import com.audia.dsp.AudiaDSP
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private class CompiledDspSnapshot(
    val settings: AudioFxSettings,
    val bandGainsDb: FloatArray,
)

/**
 * Pure-Kotlin real-time implementation of the AudiaDSP pipeline
 * (11-band EQ, Stereo Spatial Reverb, Bass Boost, Treble Boost, Stereo Control, and 3-band limiter).
 * Zero allocations and zero heavy math in [processBlock]; lock-free parameter sync via [AtomicInteger].
 */
internal class KotlinAudiaDspProcessor(
    sampleRate: Int = 48_000,
    channelCount: Int = 2,
) {
    private val compileLock = Any()
    private var cachedEqEnabled: Boolean = true
    private var cachedEqBands: List<Int> = emptyList()
    private var cachedEqBandGainsDb: FloatArray = FloatArray(AudiaDSP.EQ_BAND_COUNT)

    @Volatile
    private var pendingSnapshot: CompiledDspSnapshot
    private val paramVersion = AtomicInteger(1)
    private var appliedVersion = 0
    private var appliedSnapshot: CompiledDspSnapshot? = null
    private var currentMasterGain = 1.0f
    private var targetMasterGain = 1.0f
    private var masterGainSmooth = DspMath.smoothingCoeff(sampleRate, 12.0f)

    @Volatile
    private var sampleRate: Int = 48_000
    private var channelCount: Int = 2

    private val equalizer = KotlinEqualizerStage()
    private val bassBoost = KotlinBassBoostStage()
    private val trebleBoost = KotlinTrebleBoostStage()
    private val reverb = KotlinReverbStage()
    private val stereoControl = KotlinStereoControlStage()
    private val outputLimiter = KotlinBandLimiter()

    init {
        pendingSnapshot = compileSnapshotLocked(AudioFxSettings(), forceRecomputeEq = true)
        configureFormat(sampleRate, channelCount)
        reset()
    }

    fun configureFormat(sr: Int, channels: Int) {
        val normalizedSr = if (sr == 44_100 || sr == 48_000) sr else 48_000
        val normalizedCh = if (channels == 1) 1 else 2
        val srChanged = normalizedSr != sampleRate
        sampleRate = normalizedSr
        channelCount = normalizedCh
        masterGainSmooth = DspMath.smoothingCoeff(normalizedSr, 12.0f)

        equalizer.setSampleRate(normalizedSr)
        bassBoost.setSampleRate(normalizedSr)
        trebleBoost.setSampleRate(normalizedSr)
        reverb.setSampleRate(normalizedSr)
        stereoControl.setSampleRate(normalizedSr)
        outputLimiter.configure(normalizedSr)

        if (srChanged) {
            synchronized(compileLock) {
                pendingSnapshot = compileSnapshotLocked(pendingSnapshot.settings, forceRecomputeEq = true)
                paramVersion.incrementAndGet()
            }
        }
    }

    fun reset() {
        syncIfDirty(immediate = true)
        equalizer.reset()
        bassBoost.reset()
        currentMasterGain = targetMasterGain
        trebleBoost.reset()
        reverb.reset()
        stereoControl.reset()
        outputLimiter.reset()
    }

    @Volatile
    private var hasReverbOverride: Boolean = false

    fun updateSettings(settings: AudioFxSettings) {
        hasReverbOverride = false
        synchronized(compileLock) {
            pendingSnapshot = compileSnapshotLocked(settings, forceRecomputeEq = false)
            paramVersion.incrementAndGet()
        }
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int) {
        if (numFrames <= 0 || interleaved.isEmpty()) return
        val maxFrames = min(numFrames, interleaved.size / channelCount)
        if (maxFrames <= 0) return

        syncIfDirty(immediate = false)

        // Required signal order: EQ -> Reverb -> Bass -> Treble -> Stereo -> Gain/Limiter.
        equalizer.processBlock(interleaved, maxFrames, channelCount)
        reverb.processBlock(interleaved, maxFrames, channelCount)
        bassBoost.processBlock(interleaved, maxFrames, channelCount)
        trebleBoost.processBlock(interleaved, maxFrames, channelCount)
        stereoControl.processBlock(interleaved, maxFrames, channelCount)
        for (frame in 0 until maxFrames) {
            currentMasterGain += (targetMasterGain - currentMasterGain) * masterGainSmooth
            val base = frame * channelCount
            interleaved[base] = DspMath.flushDenormal(interleaved[base] * currentMasterGain)
            if (channelCount == 2) interleaved[base + 1] = DspMath.flushDenormal(interleaved[base + 1] * currentMasterGain)
        }
        outputLimiter.processBlock(interleaved, maxFrames, channelCount)
    }

    internal fun derivedBassCenterFreqHz(): Float {
        syncIfDirty(immediate = false)
        return bassBoost.derivedCenterFreqHz
    }

    internal fun derivedBassShelfGainDb(): Float {
        syncIfDirty(immediate = false)
        return bassBoost.derivedSubGainDb
    }

    internal fun eqBassSumDb(): Float {
        syncIfDirty(immediate = false)
        return bassBoost.lastEqBassSumDb
    }

    internal fun configureReverbParameters(
        enabled: Boolean,
        preset: AudioFxReverbPreset = AudioFxReverbPreset.MEDIUM_ROOM,
        wetPercent: Float = 48.0f,
        dryPercent: Float = 96.0f,
        decaySeconds: Float = -1.0f,
        dampingPercent: Float = -1.0f,
        spreadPercent: Float = -1.0f,
        distancePercent: Float = -1.0f,
        depthPercent: Float = -1.0f,
        diffusionPercent: Float = -1.0f,
    ) {
        hasReverbOverride = true
        reverb.configureParameters(
            enabled = enabled,
            preset = preset,
            wetPercent = wetPercent,
            dryPercent = dryPercent,
            decaySeconds = decaySeconds,
            dampingPercent = dampingPercent,
            spreadPercent = spreadPercent,
            distancePercent = distancePercent,
            depthPercent = depthPercent,
            diffusionPercent = diffusionPercent,
        )
    }

    internal fun currentReverbDepthPercent(): Float = reverb.depthPercent
    internal fun currentReverbSpreadPercent(): Float = reverb.spreadPercent
    internal fun currentReverbDistancePercent(): Float = reverb.distancePercent
    internal fun currentReverbDecaySeconds(): Float = reverb.decaySecondsPublic
    internal fun currentReverbDiffusionPercent(): Float = reverb.diffusionPercent
    internal fun currentReverbDampingPercent(): Float = reverb.dampingPercent

    private fun syncIfDirty(immediate: Boolean) {
        val ver = paramVersion.get()
        if (!immediate && ver == appliedVersion) return
        appliedVersion = ver
        val snap = pendingSnapshot
        val prev = appliedSnapshot
        val s = snap.settings
        val prevS = prev?.settings
        if (immediate || prevS == null || s.inputGainDb != prevS.inputGainDb) {
            targetMasterGain = DspMath.dbToLinear(s.inputGainDb.coerceIn(-20f, 20f))
        }

        if (immediate || prev == null || snap.bandGainsDb !== prev.bandGainsDb) {
            equalizer.applyPrepared(snap.bandGainsDb, immediate)
        }
        if (immediate || prevS == null || s.inputGainDb != prevS.inputGainDb) equalizer.setPreampDb(0.0f)
        if (immediate ||
            prevS == null ||
            s.bassBoostEnabled != prevS.bassBoostEnabled ||
            s.bassBoostStrength != prevS.bassBoostStrength ||
            s.bassSubFrequencyEnabled != prevS.bassSubFrequencyEnabled ||
            s.bassSubVolumeEnabled != prevS.bassSubVolumeEnabled ||
            s.bassSubFrequencyHz != prevS.bassSubFrequencyHz ||
            s.equalizerEnabled != prevS.equalizerEnabled ||
            snap.bandGainsDb !== prev.bandGainsDb
        ) {
            bassBoost.applySettings(s, immediate)
        }
        if (immediate || prevS == null || s.trebleBoostEnabled != prevS.trebleBoostEnabled || s.trebleBoostStrength != prevS.trebleBoostStrength) {
            trebleBoost.applySettings(s, immediate)
        }
        if (!hasReverbOverride &&
            (immediate || prevS == null || s.reverbEnabled != prevS.reverbEnabled || s.reverbPreset != prevS.reverbPreset || s.reverbSendLevel != prevS.reverbSendLevel || s.reverbDistancePercent != prevS.reverbDistancePercent || s.reverbSpreadPercent != prevS.reverbSpreadPercent || s.reverbSpreadEnabled != prevS.reverbSpreadEnabled)
        ) {
            reverb.applySettings(s)
        }
        if (immediate || prevS == null || s.stereoControlEnabled != prevS.stereoControlEnabled || s.stereoBalance != prevS.stereoBalance || s.stereoMonoMode != prevS.stereoMonoMode || s.stereoVolumeScale != prevS.stereoVolumeScale) {
            stereoControl.applySettings(s)
        }
        appliedSnapshot = snap
    }

    private fun compileSnapshotLocked(
        settings: AudioFxSettings,
        forceRecomputeEq: Boolean,
    ): CompiledDspSnapshot {
        val eqChanged = forceRecomputeEq ||
            settings.equalizerEnabled != cachedEqEnabled ||
            settings.eqBandLevelsMb != cachedEqBands

        if (eqChanged) {
            val directGains = FloatArray(AudiaDSP.EQ_BAND_COUNT)
            for (i in 0 until AudiaDSP.EQ_BAND_COUNT) {
                directGains[i] = if (settings.equalizerEnabled) {
                    settings.eqBandLevelsMb.getOrElse(i) { 0 }
                        .coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB) / 100.0f
                } else {
                    0.0f
                }
            }
            cachedEqEnabled = settings.equalizerEnabled
            cachedEqBands = settings.eqBandLevelsMb
            cachedEqBandGainsDb = directGains
        }

        return CompiledDspSnapshot(
            settings = settings,
            bandGainsDb = cachedEqBandGainsDb,
        )
    }

}

private class KotlinEqualizerStage {
    private val bands = Array(AudiaDSP.EQ_BAND_COUNT) { KotlinBiquadFilter() }
    @Volatile private var targetPreampLinear = 1f
    private var currentPreampLinear = 1f
    private var preampSmooth = 0.002f

    fun setPreampDb(db: Float) {
        val safe = if (db.isFinite()) db.coerceIn(-20f, 20f) else 0f
        targetPreampLinear = 10f.pow(safe / 20f)
    }

    fun setSampleRate(sr: Int) {
        preampSmooth = DspMath.smoothingCoeff(sr, 12f)
        for (i in 0 until AudiaDSP.EQ_BAND_COUNT) {
            bands[i].setSampleRate(sr)
            bands[i].configure(
                KotlinBiquadType.PEAKING_EQ,
                AudiaDSP.EQ_CENTER_FREQUENCIES_HZ[i],
                AudiaDSP.getDefaultQForBand(i),
                0f,
                true,
            )
        }
    }

    fun reset() {
        for (band in bands) band.reset()
        currentPreampLinear = targetPreampLinear
    }

    fun applyPrepared(bandGainsDb: FloatArray, immediate: Boolean) {
        for (i in 0 until AudiaDSP.EQ_BAND_COUNT) {
            bands[i].configure(
                KotlinBiquadType.PEAKING_EQ,
                AudiaDSP.EQ_CENTER_FREQUENCIES_HZ[i],
                AudiaDSP.getDefaultQForBand(i),
                bandGainsDb[i],
                immediate,
            )
        }
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        // Input gain is smoothed before the serial peaking filters.
        val frames = min(numFrames, interleaved.size / channels)
        for (frame in 0 until frames) {
            currentPreampLinear += (targetPreampLinear - currentPreampLinear) * preampSmooth
            val base = frame * channels
            for (ch in 0 until channels) interleaved[base + ch] = DspMath.sanitize(interleaved[base + ch]) * currentPreampLinear
        }
        for (i in 0 until AudiaDSP.EQ_BAND_COUNT) {
            if (!bands[i].isBypassOrUnity()) {
                bands[i].processBlock(interleaved, numFrames, channels)
            }
        }
    }
}

/** Stereo-linked look-ahead peak limiter matching the native PCM safety stage. */
private class KotlinBandLimiter {
    private var sampleRate = 48_000
    private var lowCoeff = 0.02f
    private var highCoeff = 0.3f
    private var releaseCoeff = 0.001f
    private var lowL = 0f; private var lowR = 0f
    private var highL = 0f; private var highR = 0f
    private var lowGain = 1f; private var midGain = 1f; private var highGain = 1f

    fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate.coerceIn(8_000, 192_000)
        lowCoeff = (1f - exp((-DspMath.TWO_PI * 160f / this.sampleRate).toDouble()).toFloat()).coerceIn(0.0001f, 1f)
        highCoeff = (1f - exp((-DspMath.TWO_PI * 4200f / this.sampleRate).toDouble()).toFloat()).coerceIn(0.0001f, 1f)
        releaseCoeff = DspMath.smoothingCoeff(this.sampleRate, 55f)
        reset()
    }

    fun reset() {
        lowL = 0f; lowR = 0f; highL = 0f; highR = 0f
        lowGain = 1f; midGain = 1f; highGain = 1f
    }

    fun processBlock(buffer: FloatArray, frames: Int, channels: Int) {
        if (frames <= 0 || channels !in 1..2) return
        val n = min(frames, buffer.size / channels)
        for (frame in 0 until n) {
            val i = frame * channels
            val l = DspMath.sanitize(buffer[i])
            val r = if (channels == 2) DspMath.sanitize(buffer[i + 1]) else l
            lowL += (l - lowL) * lowCoeff; lowR += (r - lowR) * lowCoeff
            highL += (l - highL) * highCoeff; highR += (r - highR) * highCoeff
            val lowPeak = max(abs(lowL), abs(lowR))
            val midPeak = max(abs(highL - lowL), abs(highR - lowR))
            val hiPeak = max(abs(l - highL), abs(r - highR))
            val lowTarget = if (lowPeak > 0.62f) 0.62f / lowPeak else 1f
            val midTarget = if (midPeak > 0.62f) 0.62f / midPeak else 1f
            val highTarget = if (hiPeak > 0.62f) 0.62f / hiPeak else 1f
            lowGain = if (lowTarget < lowGain) lowTarget else lowGain + (lowTarget - lowGain) * releaseCoeff
            midGain = if (midTarget < midGain) midTarget else midGain + (midTarget - midGain) * releaseCoeff
            highGain = if (highTarget < highGain) highTarget else highGain + (highTarget - highGain) * releaseCoeff
            val outL = lowL * lowGain + (highL - lowL) * midGain + (l - highL) * highGain
            val outR = lowR * lowGain + (highR - lowR) * midGain + (r - highR) * highGain
            buffer[i] = softCeiling(outL)
            if (channels == 2) buffer[i + 1] = softCeiling(outR)
        }
    }

    private fun softCeiling(value: Float): Float {
        val x = DspMath.sanitize(value)
        val a = abs(x)
        if (a <= 0.995f) return x
        val y = 0.995f + 0.004f * DspMath.fastTanh((a - 0.995f) / 0.004f)
        return (if (x >= 0f) 1f else -1f) * min(y, 0.999f)
    }
}

private class KotlinBassBoostStage {
    private val subLowPass = KotlinBiquadFilter()
    private var wasActive = false
    private var currentBoostDelta = 0f
    private var targetBoostDelta = 0f
    private var smoothCoeff = 0.001f

    @Volatile var derivedCenterFreqHz: Float = 32f
        private set
    @Volatile var derivedSubGainDb: Float = 0f
        private set
    @Volatile var lastEqBassSumDb: Float = 0f
        private set

    fun setSampleRate(sr: Int) {
        subLowPass.setSampleRate(sr)
        smoothCoeff = DspMath.smoothingCoeff(sr, 25f)
    }

    fun reset() {
        subLowPass.reset()
        currentBoostDelta = targetBoostDelta
        wasActive = false
    }

    fun applySettings(settings: AudioFxSettings, immediate: Boolean) {
        val enabled = settings.bassBoostEnabled && settings.bassSubFrequencyEnabled && settings.bassSubVolumeEnabled
        val gainDb = if (enabled) settings.bassBoostStrength.coerceIn(0, 1000) * 20f / 1000f else 0f
        // Dedicated mono subwoofer path: 20-60 Hz low-pass, never a broad mid-bass shelf.
        val cutoffHz = settings.bassSubFrequencyHz.coerceIn(20f, 60f)
        derivedCenterFreqHz = cutoffHz
        derivedSubGainDb = gainDb
        lastEqBassSumDb = 0f
        val active = enabled && gainDb > 0f
        targetBoostDelta = if (active) DspMath.dbToLinear(gainDb) - 1f else 0f
        subLowPass.configure(KotlinBiquadType.LOW_PASS, cutoffHz, DspMath.INV_SQRT_2, 0f, immediate)
        if (immediate) currentBoostDelta = targetBoostDelta
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        if (targetBoostDelta <= 1.0e-6f || channels !in 1..2) {
            if (wasActive) { subLowPass.reset(); currentBoostDelta = targetBoostDelta; wasActive = false }
            return
        }
        wasActive = true
        val frames = min(numFrames, interleaved.size / channels)
        for (frame in 0 until frames) {
            currentBoostDelta += (targetBoostDelta - currentBoostDelta) * smoothCoeff
            val base = frame * channels
            val mono = if (channels == 1) interleaved[base] else 0.5f * (interleaved[base] + interleaved[base + 1])
            val sub = subLowPass.processSampleChannel0(mono)
            val added = sub * currentBoostDelta
            interleaved[base] = DspMath.flushDenormal(interleaved[base] + added)
            if (channels == 2) interleaved[base + 1] = DspMath.flushDenormal(interleaved[base + 1] + added)
        }
    }
}

private class KotlinTrebleBoostStage {
    private val presenceBell = KotlinBiquadFilter()
    private val highShelf = KotlinBiquadFilter()

    fun setSampleRate(sr: Int) {
        presenceBell.setSampleRate(sr)
        highShelf.setSampleRate(sr)
    }

    fun reset() {
        presenceBell.reset()
        highShelf.reset()
    }

    fun applySettings(settings: AudioFxSettings, immediate: Boolean) {
        val raw = if (settings.trebleBoostEnabled) {
            settings.trebleBoostStrength.coerceIn(0, 1000) / 1000.0f
        } else {
            0f
        }
        val curved = if (raw <= 0f) 0f else raw.pow(0.78f)
        val shelfFreq = 5600.0f
        val presenceFreq = (shelfFreq * 0.56f).coerceIn(2800.0f, 5200.0f)
        presenceBell.configure(KotlinBiquadType.PEAKING_EQ, presenceFreq, 0.78f, curved * 4.2f, immediate)
        highShelf.configure(KotlinBiquadType.HIGH_SHELF, shelfFreq, DspMath.INV_SQRT_2, raw * 12.0f, immediate)
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        if (presenceBell.isBypassOrUnity() && highShelf.isBypassOrUnity()) return
        presenceBell.processBlock(interleaved, numFrames, channels)
        highShelf.processBlock(interleaved, numFrames, channels)
    }
}

private class KotlinReverbStage {
    private var sampleRate: Int = 48_000
    private var smoothCoeff: Float = 0.0012f
    private var preDelaySmoothCoeff: Float = 0.0005f
    private var swapRampStep: Float = 0.0017f
    private var tankDampAlpha: Float = 0.62f

    // 2nd-order 220 Hz Butterworth HPF controls low-frequency build-up on the wet send only
    private var hpfB0: Float = 1f
    private var hpfB1: Float = 0f
    private var hpfB2: Float = 0f
    private var hpfA1: Float = 0f
    private var hpfA2: Float = 0f
    private var hpfZ1L: Float = 0f
    private var hpfZ2L: Float = 0f
    private var hpfZ1R: Float = 0f
    private var hpfZ2R: Float = 0f

    // 2.05 kHz constant-Q presence tap (carves a subtle vocal pocket on wet send as Depth rises)
    private var bpB0: Float = 0f
    private var bpB2: Float = 0f
    private var bpA1: Float = 0f
    private var bpA2: Float = 0f
    private var bpZ1L: Float = 0f
    private var bpZ2L: Float = 0f
    private var bpZ1R: Float = 0f
    private var bpZ2R: Float = 0f

    private var inputLpL: Float = 0f
    private var inputLpR: Float = 0f

    private val earlyBufL = FloatArray(EARLY_CAP)
    private val earlyBufR = FloatArray(EARLY_CAP)
    private var earlyWriteIdx: Int = 0

    // Early reflection 1-stage prime scatterer per channel (eliminates discrete slapback echoes)
    private val erDiffBufL = FloatArray(ER_DIFF_CAP)
    private val erDiffBufR = FloatArray(ER_DIFF_CAP)
    private var erDiffIdxL: Int = 0
    private var erDiffIdxR: Int = 0
    private var erDiffLenL: Int = 53
    private var erDiffLenR: Int = 67

    // 3 flat primitive input allpass diffusers per channel + cross-coupled bloom
    private val diffBufL0 = FloatArray(DIFF_CAP)
    private val diffBufL1 = FloatArray(DIFF_CAP)
    private val diffBufL2 = FloatArray(DIFF_CAP)
    private val diffBufR0 = FloatArray(DIFF_CAP)
    private val diffBufR1 = FloatArray(DIFF_CAP)
    private val diffBufR2 = FloatArray(DIFF_CAP)
    private var diffIdxL0: Int = 0
    private var diffIdxL1: Int = 0
    private var diffIdxL2: Int = 0
    private var diffIdxR0: Int = 0
    private var diffIdxR1: Int = 0
    private var diffIdxR2: Int = 0
    private var diffLenL0: Int = 89
    private var diffLenL1: Int = 149
    private var diffLenL2: Int = 223
    private var diffLenR0: Int = 97
    private var diffLenR1: Int = 163
    private var diffLenR2: Int = 239
    private var bloomStateL: Float = 0f
    private var bloomStateR: Float = 0f

    // 4-channel Hadamard+Givens FDN with nested per-channel allpass diffusers & primitive buffers
    private val fdnLine0 = FloatArray(FDN_CAP)
    private val fdnLine1 = FloatArray(FDN_CAP)
    private val fdnLine2 = FloatArray(FDN_CAP)
    private val fdnLine3 = FloatArray(FDN_CAP)
    private val tankDiff0 = FloatArray(TANK_DIFF_CAP)
    private val tankDiff1 = FloatArray(TANK_DIFF_CAP)
    private val tankDiff2 = FloatArray(TANK_DIFF_CAP)
    private val tankDiff3 = FloatArray(TANK_DIFF_CAP)
    private var tankDiffIdx0: Int = 0
    private var tankDiffIdx1: Int = 0
    private var tankDiffIdx2: Int = 0
    private var tankDiffIdx3: Int = 0
    private var tankDiffLen0: Int = 67
    private var tankDiffLen1: Int = 89
    private var tankDiffLen2: Int = 113
    private var tankDiffLen3: Int = 139

    private val fdnWriteIdx = IntArray(FDN_ORDER)
    private val fdnDampState = FloatArray(FDN_ORDER)
    private val fdnDcX = FloatArray(FDN_ORDER)
    private val fdnDcY = FloatArray(FDN_ORDER)

    private var lfoCos0: Float = 1f
    private var lfoSin0: Float = 0f
    private var lfoStepCos0: Float = 1f
    private var lfoStepSin0: Float = 0f
    private var lfoCos1: Float = 0f
    private var lfoSin1: Float = 1f
    private var lfoStepCos1: Float = 1f
    private var lfoStepSin1: Float = 0f

    private val fdnLengths = FloatArray(FDN_ORDER)
    private val curFdnFeedback = FloatArray(FDN_ORDER)
    private val tgtFdnFeedback = FloatArray(FDN_ORDER)
    private val earlyDelayL = IntArray(EARLY_TAPS)
    private val earlyDelayR = IntArray(EARLY_TAPS)

    private var activePreset: AudioFxReverbPreset = AudioFxReverbPreset.MEDIUM_ROOM
    private var pendingPreset: AudioFxReverbPreset = AudioFxReverbPreset.MEDIUM_ROOM
    private var pendingSwap: Boolean = false
    private var swapGain: Float = 1f
    private var wasActive: Boolean = false

    private var curPreDelaySamples: Float = 480f
    private var tgtPreDelaySamples: Float = 480f
    private var curEnabledMix: Float = 0f
    private var tgtEnabledMix: Float = 0f
    private var curWet: Float = 0.25f
    private var tgtWet: Float = 0.25f
    private var curDry: Float = 1f
    private var tgtDry: Float = 1f
    private var curSpread: Float = 0.86f
    private var tgtSpread: Float = 0.86f
    private var curDamping: Float = 0.45f
    private var tgtDamping: Float = 0.45f
    private var curDistance: Float = 0.35f
    private var tgtDistance: Float = 0.35f
    private var curDepth: Float = 0.50f
    private var tgtDepth: Float = 0.50f
    private var curDiffusion: Float = 0.74f
    private var tgtDiffusion: Float = 0.74f

    private var curInputDiffCoeff: Float = 0.54f
    private var tgtInputDiffCoeff: Float = 0.54f
    private var curEarlyDiffCoeff: Float = 0.44f
    private var tgtEarlyDiffCoeff: Float = 0.44f
    private var curTankDiffCoeff: Float = 0.40f
    private var tgtTankDiffCoeff: Float = 0.40f
    private var curGivensCos: Float = 0.96f
    private var tgtGivensCos: Float = 0.96f
    private var curGivensSin: Float = 0.26f
    private var tgtGivensSin: Float = 0.26f
    private var curBloomMix: Float = 0.16f
    private var tgtBloomMix: Float = 0.16f
    private var curCrossInject: Float = 0.16f
    private var tgtCrossInject: Float = 0.16f
    private var curTankDrive: Float = 0.48f
    private var tgtTankDrive: Float = 0.48f

    private var decaySeconds: Float = 1.40f
    private var roomSize: Float = 0.54f
    private var modDepth: Float = 2.8f
    private var earlyLevel: Float = 0.60f
    private var lateLevel: Float = 0.78f

    var depthPercent: Float = 50f
        private set
    var spreadPercent: Float = 86f
        private set
    var distancePercent: Float = 34f
        private set
    var decaySecondsPublic: Float = 1.40f
        private set
    var diffusionPercent: Float = 74f
        private set
    var dampingPercent: Float = 45f
        private set

    fun setSampleRate(sr: Int) {
        sampleRate = sr
        smoothCoeff = DspMath.smoothingCoeff(sr, 18.0f)
        preDelaySmoothCoeff = DspMath.smoothingCoeff(sr, 45.0f)
        swapRampStep = 1.0f / max(1.0f, 0.012f * sr)

        val fs = sr.toDouble()
        val scale = (fs / 48000.0).toFloat()

        // 220 Hz 2nd-order Butterworth HPF on the wet send only
        run {
            val w0 = 2.0 * PI * 220.0 / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * 0.7071067811865476)
            val invA0 = 1.0 / (1.0 + alpha)
            val onePlusCos = 1.0 + cosW0
            hpfB0 = (onePlusCos * 0.5 * invA0).toFloat()
            hpfB1 = (-onePlusCos * invA0).toFloat()
            hpfB2 = hpfB0
            hpfA1 = (-2.0 * cosW0 * invA0).toFloat()
            hpfA2 = ((1.0 - alpha) * invA0).toFloat()
        }

        // 2.05 kHz constant-Q bandpass tap for vocal clarity pocket
        run {
            val w0 = 2.0 * PI * 2050.0 / fs
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * 1.05)
            val invA0 = 1.0 / (1.0 + alpha)
            bpB0 = (alpha * invA0).toFloat()
            bpB2 = (-alpha * invA0).toFloat()
            bpA1 = (-2.0 * cosW0 * invA0).toFloat()
            bpA2 = ((1.0 - alpha) * invA0).toFloat()
        }

        tankDampAlpha = exp(-DspMath.TWO_PI * 3600.0f / fs.toFloat())

        erDiffLenL = (53f * scale).roundToInt().coerceIn(8, ER_DIFF_CAP - 4)
        erDiffLenR = (67f * scale).roundToInt().coerceIn(8, ER_DIFF_CAP - 4)

        diffLenL0 = (89f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)
        diffLenL1 = (149f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)
        diffLenL2 = (223f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)
        diffLenR0 = (97f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)
        diffLenR1 = (163f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)
        diffLenR2 = (239f * scale).roundToInt().coerceIn(8, DIFF_CAP - 4)

        tankDiffLen0 = (67f * scale).roundToInt().coerceIn(8, TANK_DIFF_CAP - 4)
        tankDiffLen1 = (89f * scale).roundToInt().coerceIn(8, TANK_DIFF_CAP - 4)
        tankDiffLen2 = (113f * scale).roundToInt().coerceIn(8, TANK_DIFF_CAP - 4)
        tankDiffLen3 = (139f * scale).roundToInt().coerceIn(8, TANK_DIFF_CAP - 4)

        val inc0 = DspMath.TWO_PI * 0.43f / fs.toFloat()
        lfoStepCos0 = cos(inc0)
        lfoStepSin0 = sin(inc0)
        val inc1 = DspMath.TWO_PI * 0.71f / fs.toFloat()
        lfoStepCos1 = cos(inc1)
        lfoStepSin1 = sin(inc1)

        updateGeometry(activePreset)
        snapGeometry()
    }

    fun reset() {
        clearDelayStates()
        if (pendingSwap || activePreset != pendingPreset) {
            activePreset = pendingPreset
            pendingSwap = false
            updateGeometry(activePreset)
        }
        wasActive = false
        pendingSwap = false
        swapGain = 1f
        curEnabledMix = tgtEnabledMix
        curWet = tgtWet
        curDry = tgtDry
        curSpread = tgtSpread
        curDamping = tgtDamping
        curDistance = tgtDistance
        curDepth = tgtDepth
        curDiffusion = tgtDiffusion
        curInputDiffCoeff = tgtInputDiffCoeff
        curEarlyDiffCoeff = tgtEarlyDiffCoeff
        curTankDiffCoeff = tgtTankDiffCoeff
        curGivensCos = tgtGivensCos
        curGivensSin = tgtGivensSin
        curBloomMix = tgtBloomMix
        curCrossInject = tgtCrossInject
        curTankDrive = tgtTankDrive
        curPreDelaySamples = tgtPreDelaySamples
        snapGeometry()
    }

    private fun clearDelayStates() {
        hpfZ1L = 0f; hpfZ2L = 0f
        hpfZ1R = 0f; hpfZ2R = 0f
        bpZ1L = 0f; bpZ2L = 0f
        bpZ1R = 0f; bpZ2R = 0f
        inputLpL = 0f; inputLpR = 0f

        earlyBufL.fill(0f)
        earlyBufR.fill(0f)
        earlyWriteIdx = 0

        erDiffBufL.fill(0f); erDiffBufR.fill(0f)
        erDiffIdxL = 0; erDiffIdxR = 0

        diffBufL0.fill(0f); diffBufL1.fill(0f); diffBufL2.fill(0f)
        diffBufR0.fill(0f); diffBufR1.fill(0f); diffBufR2.fill(0f)
        diffIdxL0 = 0; diffIdxL1 = 0; diffIdxL2 = 0
        diffIdxR0 = 0; diffIdxR1 = 0; diffIdxR2 = 0
        bloomStateL = 0f; bloomStateR = 0f

        fdnLine0.fill(0f); fdnLine1.fill(0f)
        fdnLine2.fill(0f); fdnLine3.fill(0f)
        tankDiff0.fill(0f); tankDiff1.fill(0f)
        tankDiff2.fill(0f); tankDiff3.fill(0f)
        tankDiffIdx0 = 0; tankDiffIdx1 = 0
        tankDiffIdx2 = 0; tankDiffIdx3 = 0
        fdnWriteIdx.fill(0)
        fdnDampState.fill(0f)
        fdnDcX.fill(0f)
        fdnDcY.fill(0f)

        lfoCos0 = 1f; lfoSin0 = 0f
        lfoCos1 = 0f; lfoSin1 = 1f
    }

    fun applySettings(settings: AudioFxSettings) {
        val enabled = settings.reverbEnabled
        val sendNorm = settings.reverbSendLevel.coerceIn(0f, 1f)
        tgtEnabledMix = if (enabled) 1f else 0f
        tgtWet = if (enabled) sendNorm else 0f
        // Keep the complete direct signal unchanged; Reverb adds ambience in parallel.
        tgtDry = 1.0f

        val preset = settings.reverbPreset
        val effDist = settings.reverbDistancePercent.coerceIn(0f, 100f) / 100f
        applyResolvedGeometry(
            preset = preset,
            decaySecOverride = -1f,
            dampingPctOverride = -1f,
            spreadPctOverride = settings.reverbSpreadPercent,
            distanceNorm = effDist,
            depthPctOverride = -1f,
            diffusionPctOverride = -1f,
        )
    }

    fun configureParameters(
        enabled: Boolean,
        preset: AudioFxReverbPreset,
        wetPercent: Float,
        dryPercent: Float,
        decaySeconds: Float,
        dampingPercent: Float,
        spreadPercent: Float,
        distancePercent: Float,
        depthPercent: Float,
        diffusionPercent: Float,
    ) {
        val safeWet = ((if (wetPercent.isFinite()) wetPercent.coerceIn(0f, 100f) else 45f) * 0.01f).coerceAtMost(0.60f)
        val safeDry = (if (dryPercent.isFinite()) dryPercent.coerceIn(0f, 100f) else 96f) * 0.01f
        tgtEnabledMix = if (enabled) 1f else 0f
        tgtWet = if (enabled) safeWet else 0f
        tgtDry = if (enabled) safeDry.coerceAtLeast(0.96f) else 1f

        val p = profileFor(preset)
        val distNorm = if (distancePercent >= 0f && distancePercent.isFinite()) {
            (distancePercent.coerceIn(0f, 100f)) * 0.01f
        } else {
            p.distance
        }
        applyResolvedGeometry(
            preset = preset,
            decaySecOverride = decaySeconds,
            dampingPctOverride = dampingPercent,
            spreadPctOverride = spreadPercent,
            distanceNorm = distNorm,
            depthPctOverride = depthPercent,
            diffusionPctOverride = diffusionPercent,
        )
    }

    private fun applyResolvedGeometry(
        preset: AudioFxReverbPreset,
        decaySecOverride: Float,
        dampingPctOverride: Float,
        spreadPctOverride: Float,
        distanceNorm: Float,
        depthPctOverride: Float,
        diffusionPctOverride: Float,
    ) {
        val p = profileFor(preset)
        tgtDistance = distanceNorm.coerceIn(0f, 1f)
        distancePercent = tgtDistance * 100f

        val resolvedDecay = if (decaySecOverride > 0f && decaySecOverride.isFinite()) {
            decaySecOverride.coerceIn(0.1f, 6.0f)
        } else {
            p.decaySec
        }
        decaySeconds = resolvedDecay
        decaySecondsPublic = resolvedDecay

        val resolvedDamp = if (dampingPctOverride >= 0f && dampingPctOverride.isFinite()) {
            dampingPctOverride.coerceIn(0f, 100f)
        } else {
            p.damping * 100f
        }
        dampingPercent = resolvedDamp
        tgtDamping = (resolvedDamp * 0.0088f).coerceIn(0.02f, 0.88f)

        val resolvedSpread = if (spreadPctOverride >= 0f && spreadPctOverride.isFinite()) {
            spreadPctOverride.coerceIn(0f, 100f)
        } else {
            p.spread * 100f
        }
        spreadPercent = resolvedSpread
        tgtSpread = resolvedSpread * 0.01f

        val resolvedDepth = if (depthPctOverride >= 0f && depthPctOverride.isFinite()) {
            depthPctOverride.coerceIn(0f, 100f)
        } else {
            p.defaultDepth * 100f
        }
        depthPercent = resolvedDepth
        tgtDepth = resolvedDepth * 0.01f

        val resolvedDiffusion = if (diffusionPctOverride >= 0f && diffusionPctOverride.isFinite()) {
            diffusionPctOverride.coerceIn(0f, 100f)
        } else {
            p.defaultDiffusion * 100f
        }
        diffusionPercent = resolvedDiffusion
        tgtDiffusion = resolvedDiffusion * 0.01f

        if (preset != activePreset && (!wasActive || curEnabledMix < 1.0e-4f)) {
            activePreset = preset
            pendingPreset = preset
            pendingSwap = false
            swapGain = 1f
            updateGeometry(preset)
            snapGeometry()
            curDistance = tgtDistance
            curDepth = tgtDepth
            curDiffusion = tgtDiffusion
            curPreDelaySamples = tgtPreDelaySamples
        } else if (preset != activePreset) {
            pendingPreset = preset
            pendingSwap = true
        } else {
            pendingPreset = preset
            pendingSwap = false
            updateDynamicParams(preset)
        }
    }

    private fun updateDynamicParams(preset: AudioFxReverbPreset) {
        val p = profileFor(preset)
        val fs = sampleRate.toFloat()
        val preDelayMs = p.preDelayMs + p.preDelaySpanMs * (0.25f * roomSize + 0.75f * tgtDistance)
        tgtPreDelaySamples = (preDelayMs * 0.001f * fs).coerceIn(16f, (EARLY_CAP - 16).toFloat())

        val diffScale = 0.25f + 0.95f * tgtDiffusion
        tgtInputDiffCoeff = (p.inputDiffCoeff * diffScale).coerceIn(0.12f, 0.70f)
        tgtEarlyDiffCoeff = (p.earlyDiffCoeff * diffScale).coerceIn(0.12f, 0.68f)
        tgtTankDiffCoeff = (p.tankDiffCoeff * diffScale).coerceIn(0.12f, 0.66f)
        val angle = (p.givensAngle * (0.35f + 0.85f * tgtDiffusion)).coerceIn(0.06f, 0.60f)
        tgtGivensCos = cos(angle)
        tgtGivensSin = sin(angle)

        val effectiveT60 = (decaySeconds * (0.76f + 0.24f * roomSize)).coerceIn(0.12f, 6.2f)
        for (c in 0 until FDN_ORDER) {
            val len = fdnLengths[c]
            tgtFdnFeedback[c] = (10.0f.pow(-3.0f * len / (effectiveT60 * fs))).coerceIn(0f, 0.955f)
        }
        tgtTankDrive = (0.64f / sqrt(0.42f + 0.58f * decaySeconds)).coerceIn(0.32f, 0.76f)
    }

    private fun updateGeometry(preset: AudioFxReverbPreset) {
        val p = profileFor(preset)
        roomSize = p.roomSize
        earlyLevel = p.earlyLevel
        lateLevel = p.lateLevel
        tgtBloomMix = p.bloomMix
        tgtCrossInject = p.crossInject
        modDepth = p.modDepth * (sampleRate / 48000f)

        val fs = sampleRate.toFloat()
        val rateScale = fs / 48000f
        val roomScale = 0.65f + 0.55f * roomSize

        val erScale = 0.55f + 0.72f * roomSize
        for (t in 0 until EARLY_TAPS) {
            earlyDelayL[t] = (EARLY_TIMES_L[t] * erScale * p.tapScale * 0.001f * fs)
                .roundToInt().coerceIn(8, EARLY_CAP - 8)
            earlyDelayR[t] = (EARLY_TIMES_R[t] * erScale * p.tapScale * 0.001f * fs)
                .roundToInt().coerceIn(8, EARLY_CAP - 8)
        }
        for (c in 0 until FDN_ORDER) {
            fdnLengths[c] = (FDN_BASE_48K[c] * rateScale * roomScale * p.fdnScale)
                .coerceIn(128f, (FDN_CAP - 16).toFloat())
        }
        updateDynamicParams(preset)
    }

    private fun snapGeometry() {
        tgtFdnFeedback.copyInto(curFdnFeedback)
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        if (curEnabledMix < 1.0e-5f && tgtEnabledMix < 1.0e-5f) {
            if (wasActive) reset()
            return
        }
        wasActive = true

        val oneMinusDamp = 1.0f - tankDampAlpha
        val dampAlpha = tankDampAlpha
        val dcCoeff = 0.995f
        val dcNorm = 0.5f * (1f + dcCoeff)

        val erDL = erDiffLenL; val erDR = erDiffLenR
        val dLenL0 = diffLenL0; val dLenL1 = diffLenL1; val dLenL2 = diffLenL2
        val dLenR0 = diffLenR0; val dLenR1 = diffLenR1; val dLenR2 = diffLenR2
        val tdLen0 = tankDiffLen0; val tdLen1 = tankDiffLen1
        val tdLen2 = tankDiffLen2; val tdLen3 = tankDiffLen3

        var erDelayL0 = earlyDelayL[0]; var erDelayL1 = earlyDelayL[1]
        var erDelayL2 = earlyDelayL[2]; var erDelayL3 = earlyDelayL[3]
        var erDelayL4 = earlyDelayL[4]; var erDelayL5 = earlyDelayL[5]
        var erDelayR0 = earlyDelayR[0]; var erDelayR1 = earlyDelayR[1]
        var erDelayR2 = earlyDelayR[2]; var erDelayR3 = earlyDelayR[3]
        var erDelayR4 = earlyDelayR[4]; var erDelayR5 = earlyDelayR[5]

        var len0 = fdnLengths[0]; var len1 = fdnLengths[1]
        var len2 = fdnLengths[2]; var len3 = fdnLengths[3]
        var w0 = fdnWriteIdx[0]; var w1 = fdnWriteIdx[1]
        var w2 = fdnWriteIdx[2]; var w3 = fdnWriteIdx[3]
        var damp0 = fdnDampState[0]; var damp1 = fdnDampState[1]
        var damp2 = fdnDampState[2]; var damp3 = fdnDampState[3]
        var dcX0 = fdnDcX[0]; var dcY0 = fdnDcY[0]
        var dcX1 = fdnDcX[1]; var dcY1 = fdnDcY[1]
        var dcX2 = fdnDcX[2]; var dcY2 = fdnDcY[2]
        var dcX3 = fdnDcX[3]; var dcY3 = fdnDcY[3]
        var fb0 = curFdnFeedback[0]; var fb1 = curFdnFeedback[1]
        var fb2 = curFdnFeedback[2]; var fb3 = curFdnFeedback[3]
        var tgtFb0 = tgtFdnFeedback[0]; var tgtFb1 = tgtFdnFeedback[1]
        var tgtFb2 = tgtFdnFeedback[2]; var tgtFb3 = tgtFdnFeedback[3]

        for (i in 0 until numFrames) {
            if ((i and 255) == 0) {
                renormLfos()
            }
            curEnabledMix += (tgtEnabledMix - curEnabledMix) * smoothCoeff
            curWet += (tgtWet - curWet) * smoothCoeff
            curDry += (tgtDry - curDry) * smoothCoeff
            curSpread += (tgtSpread - curSpread) * smoothCoeff
            curDamping += (tgtDamping - curDamping) * smoothCoeff
            curDistance += (tgtDistance - curDistance) * smoothCoeff
            curDepth += (tgtDepth - curDepth) * smoothCoeff
            curDiffusion += (tgtDiffusion - curDiffusion) * smoothCoeff
            curInputDiffCoeff += (tgtInputDiffCoeff - curInputDiffCoeff) * smoothCoeff
            curEarlyDiffCoeff += (tgtEarlyDiffCoeff - curEarlyDiffCoeff) * smoothCoeff
            curTankDiffCoeff += (tgtTankDiffCoeff - curTankDiffCoeff) * smoothCoeff
            curGivensCos += (tgtGivensCos - curGivensCos) * smoothCoeff
            curGivensSin += (tgtGivensSin - curGivensSin) * smoothCoeff
            curBloomMix += (tgtBloomMix - curBloomMix) * smoothCoeff
            curCrossInject += (tgtCrossInject - curCrossInject) * smoothCoeff
            curTankDrive += (tgtTankDrive - curTankDrive) * smoothCoeff
            curPreDelaySamples += (tgtPreDelaySamples - curPreDelaySamples) * preDelaySmoothCoeff

            fb0 += (tgtFb0 - fb0) * smoothCoeff
            fb1 += (tgtFb1 - fb1) * smoothCoeff
            fb2 += (tgtFb2 - fb2) * smoothCoeff
            fb3 += (tgtFb3 - fb3) * smoothCoeff

            if (pendingSwap) {
                swapGain = max(0f, swapGain - swapRampStep)
                if (swapGain <= 1.0e-4f) {
                    swapGain = 0f
                    clearDelayStates()
                    activePreset = pendingPreset
                    pendingSwap = false
                    updateGeometry(activePreset)
                    snapGeometry()
                    erDelayL0 = earlyDelayL[0]; erDelayL1 = earlyDelayL[1]
                    erDelayL2 = earlyDelayL[2]; erDelayL3 = earlyDelayL[3]
                    erDelayL4 = earlyDelayL[4]; erDelayL5 = earlyDelayL[5]
                    erDelayR0 = earlyDelayR[0]; erDelayR1 = earlyDelayR[1]
                    erDelayR2 = earlyDelayR[2]; erDelayR3 = earlyDelayR[3]
                    erDelayR4 = earlyDelayR[4]; erDelayR5 = earlyDelayR[5]
                    len0 = fdnLengths[0]; len1 = fdnLengths[1]
                    len2 = fdnLengths[2]; len3 = fdnLengths[3]
                    w0 = 0; w1 = 0; w2 = 0; w3 = 0
                    damp0 = 0f; damp1 = 0f; damp2 = 0f; damp3 = 0f
                    dcX0 = 0f; dcY0 = 0f; dcX1 = 0f; dcY1 = 0f
                    dcX2 = 0f; dcY2 = 0f; dcX3 = 0f; dcY3 = 0f
                    fb0 = tgtFdnFeedback[0]; fb1 = tgtFdnFeedback[1]
                    fb2 = tgtFdnFeedback[2]; fb3 = tgtFdnFeedback[3]
                    tgtFb0 = fb0; tgtFb1 = fb1; tgtFb2 = fb2; tgtFb3 = fb3
                    curPreDelaySamples = tgtPreDelaySamples
                }
            } else if (swapGain < 1f) {
                swapGain = min(1f, swapGain + swapRampStep)
            }

            val dryL = DspMath.sanitize(interleaved[if (channels == 1) i else i * 2])
            val dryR = if (channels == 1) dryL else DspMath.sanitize(interleaved[i * 2 + 1])

            // 1. 220 Hz 12 dB/oct HPF controls low-frequency build-up in the wet send only.
            val hpL = hpfB0 * dryL + hpfZ1L
            hpfZ1L = DspMath.flushDenormal(hpfB1 * dryL - hpfA1 * hpL + hpfZ2L)
            hpfZ2L = DspMath.flushDenormal(hpfB2 * dryL - hpfA2 * hpL)

            val hpR = hpfB0 * dryR + hpfZ1R
            hpfZ1R = DspMath.flushDenormal(hpfB1 * dryR - hpfA1 * hpR + hpfZ2R)
            hpfZ2R = DspMath.flushDenormal(hpfB2 * dryR - hpfA2 * hpR)

            // Subtle 2.05 kHz presence pocket on wet send scales smoothly with Depth to keep foreground vocals forward
            val bpL = bpB0 * hpL + bpZ1L
            bpZ1L = DspMath.flushDenormal(-bpA1 * bpL + bpZ2L)
            bpZ2L = DspMath.flushDenormal(bpB2 * hpL - bpA2 * bpL)

            val bpR = bpB0 * hpR + bpZ1R
            bpZ1R = DspMath.flushDenormal(-bpA1 * bpR + bpZ2R)
            bpZ2R = DspMath.flushDenormal(bpB2 * hpR - bpA2 * bpR)

            val pocketDip = 0.28f * curDepth
            val shapedL = hpL - bpL * pocketDip
            val shapedR = hpR - bpR * pocketDip

            val lpAlpha = (0.06f + 0.44f * curDistance + 0.20f * curDamping).coerceIn(0.05f, 0.76f)
            inputLpL = DspMath.flushDenormal(shapedL * (1f - lpAlpha) + inputLpL * lpAlpha)
            inputLpR = DspMath.flushDenormal(shapedR * (1f - lpAlpha) + inputLpR * lpAlpha)

            val monoSend = 0.5f * (inputLpL + inputLpR)
            val sendWidth = 0.15f + 0.85f * curSpread
            val sendL = monoSend + (inputLpL - monoSend) * sendWidth
            val sendR = monoSend + (inputLpR - monoSend) * sendWidth

            earlyBufL[earlyWriteIdx] = sendL
            earlyBufR[earlyWriteIdx] = sendR

            // 2. 6 prime-spaced early reflection taps -> 1-stage allpass scatterer
            var erL = 0.56f * (
                earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL0) and EARLY_MASK] * 0.36f -
                    earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL1) and EARLY_MASK] * 0.30f +
                    earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL2) and EARLY_MASK] * 0.25f -
                    earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL3) and EARLY_MASK] * 0.21f +
                    earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL4) and EARLY_MASK] * 0.17f -
                    earlyBufL[(earlyWriteIdx + EARLY_CAP - erDelayL5) and EARLY_MASK] * 0.13f
                )
            var erR = 0.56f * (
                earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR0) and EARLY_MASK] * 0.36f -
                    earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR1) and EARLY_MASK] * 0.30f +
                    earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR2) and EARLY_MASK] * 0.25f -
                    earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR3) and EARLY_MASK] * 0.21f +
                    earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR4) and EARLY_MASK] * 0.17f -
                    earlyBufR[(earlyWriteIdx + EARLY_CAP - erDelayR5) and EARLY_MASK] * 0.13f
                )
            run {
                val rL = (erDiffIdxL + ER_DIFF_CAP - erDL) and ER_DIFF_MASK
                val delL = erDiffBufL[rL]
                val vL = erL + delL * curEarlyDiffCoeff
                erDiffBufL[erDiffIdxL] = DspMath.flushDenormal(vL)
                erDiffIdxL = (erDiffIdxL + 1) and ER_DIFF_MASK
                erL = delL - vL * curEarlyDiffCoeff

                val rR = (erDiffIdxR + ER_DIFF_CAP - erDR) and ER_DIFF_MASK
                val delR = erDiffBufR[rR]
                val vR = erR + delR * curEarlyDiffCoeff
                erDiffBufR[erDiffIdxR] = DspMath.flushDenormal(vR)
                erDiffIdxR = (erDiffIdxR + 1) and ER_DIFF_MASK
                erR = delR - vR * curEarlyDiffCoeff
            }

            // 3. Linearly interpolated smooth pre-delay feed -> 3-stage cascaded input allpass diffusers
            val pd0 = curPreDelaySamples.toInt().coerceIn(2, EARLY_CAP - 4)
            val pdFrac = curPreDelaySamples - pd0
            val pIdx0 = (earlyWriteIdx + EARLY_CAP - pd0) and EARLY_MASK
            val pIdx1 = (pIdx0 + EARLY_CAP - 1) and EARLY_MASK
            var diffL = (earlyBufL[pIdx0] * (1f - pdFrac) + earlyBufL[pIdx1] * pdFrac) * curTankDrive
            var diffR = (earlyBufR[pIdx0] * (1f - pdFrac) + earlyBufR[pIdx1] * pdFrac) * curTankDrive
            earlyWriteIdx = (earlyWriteIdx + 1) and EARLY_MASK

            val inDiff0 = (curInputDiffCoeff * 1.04f).coerceIn(0.12f, 0.72f)
            val inDiff1 = curInputDiffCoeff
            val inDiff2 = (curInputDiffCoeff * 0.92f).coerceIn(0.12f, 0.68f)

            run {
                val r = (diffIdxL0 + DIFF_CAP - dLenL0) and DIFF_MASK
                val del = diffBufL0[r]
                val v = diffL + del * inDiff0
                diffBufL0[diffIdxL0] = DspMath.flushDenormal(v)
                diffIdxL0 = (diffIdxL0 + 1) and DIFF_MASK
                diffL = del - v * inDiff0
            }
            run {
                val r = (diffIdxL1 + DIFF_CAP - dLenL1) and DIFF_MASK
                val del = diffBufL1[r]
                val v = diffL + del * inDiff1
                diffBufL1[diffIdxL1] = DspMath.flushDenormal(v)
                diffIdxL1 = (diffIdxL1 + 1) and DIFF_MASK
                diffL = del - v * inDiff1
            }
            run {
                val r = (diffIdxL2 + DIFF_CAP - dLenL2) and DIFF_MASK
                val del = diffBufL2[r]
                val v = diffL + del * inDiff2
                diffBufL2[diffIdxL2] = DspMath.flushDenormal(v)
                diffIdxL2 = (diffIdxL2 + 1) and DIFF_MASK
                diffL = del - v * inDiff2
            }
            run {
                val r = (diffIdxR0 + DIFF_CAP - dLenR0) and DIFF_MASK
                val del = diffBufR0[r]
                val v = diffR + del * inDiff0
                diffBufR0[diffIdxR0] = DspMath.flushDenormal(v)
                diffIdxR0 = (diffIdxR0 + 1) and DIFF_MASK
                diffR = del - v * inDiff0
            }
            run {
                val r = (diffIdxR1 + DIFF_CAP - dLenR1) and DIFF_MASK
                val del = diffBufR1[r]
                val v = diffR + del * inDiff1
                diffBufR1[diffIdxR1] = DspMath.flushDenormal(v)
                diffIdxR1 = (diffIdxR1 + 1) and DIFF_MASK
                diffR = del - v * inDiff1
            }
            run {
                val r = (diffIdxR2 + DIFF_CAP - dLenR2) and DIFF_MASK
                val del = diffBufR2[r]
                val v = diffR + del * inDiff2
                diffBufR2[diffIdxR2] = DspMath.flushDenormal(v)
                diffIdxR2 = (diffIdxR2 + 1) and DIFF_MASK
                diffR = del - v * inDiff2
            }

            // Cross-coupled smooth bloom filter scaled by Depth
            bloomStateL = DspMath.flushDenormal((diffL + 0.25f * bloomStateR) * 0.28f + bloomStateL * 0.72f)
            bloomStateR = DspMath.flushDenormal((diffR - 0.25f * bloomStateL) * 0.28f + bloomStateR * 0.72f)
            val bloomMix = (curBloomMix * (0.30f + 1.05f * curDepth)).coerceIn(0f, 0.90f)
            val tankInL = diffL + (bloomStateL - diffL) * bloomMix
            val tankInR = diffR + (bloomStateR - diffR) * bloomMix

            // 4. Advance 2 quadrature LFOs -> 4 modulated read taps
            val nCos0 = lfoCos0 * lfoStepCos0 - lfoSin0 * lfoStepSin0
            val nSin0 = lfoSin0 * lfoStepCos0 + lfoCos0 * lfoStepSin0
            lfoCos0 = nCos0; lfoSin0 = nSin0

            val nCos1 = lfoCos1 * lfoStepCos1 - lfoSin1 * lfoStepSin1
            val nSin1 = lfoSin1 * lfoStepCos1 + lfoCos1 * lfoStepSin1
            lfoCos1 = nCos1; lfoSin1 = nSin1

            val d0 = (len0 + nSin0 * modDepth).coerceIn(32f, (FDN_CAP - 4).toFloat())
            val d1 = (len1 + nCos0 * modDepth).coerceIn(32f, (FDN_CAP - 4).toFloat())
            val d2 = (len2 + nSin1 * modDepth).coerceIn(32f, (FDN_CAP - 4).toFloat())
            val d3 = (len3 + nCos1 * modDepth).coerceIn(32f, (FDN_CAP - 4).toFloat())

            val i0 = d0.toInt(); val f0 = d0 - i0; val r0a = (w0 + FDN_CAP - i0) and FDN_MASK
            val raw0 = fdnLine0[r0a] * (1f - f0) + fdnLine0[(r0a + FDN_CAP - 1) and FDN_MASK] * f0

            val i1 = d1.toInt(); val f1 = d1 - i1; val r1a = (w1 + FDN_CAP - i1) and FDN_MASK
            val raw1 = fdnLine1[r1a] * (1f - f1) + fdnLine1[(r1a + FDN_CAP - 1) and FDN_MASK] * f1

            val i2 = d2.toInt(); val f2 = d2 - i2; val r2a = (w2 + FDN_CAP - i2) and FDN_MASK
            val raw2 = fdnLine2[r2a] * (1f - f2) + fdnLine2[(r2a + FDN_CAP - 1) and FDN_MASK] * f2

            val i3 = d3.toInt(); val f3 = d3 - i3; val r3a = (w3 + FDN_CAP - i3) and FDN_MASK
            val raw3 = fdnLine3[r3a] * (1f - f3) + fdnLine3[(r3a + FDN_CAP - 1) and FDN_MASK] * f3

            // Nested per-channel allpass diffusers inside tank (smooth high-density tail without metallic ringing)
            val tdCoeff = curTankDiffCoeff
            val dt0 = run {
                val r = (tankDiffIdx0 + TANK_DIFF_CAP - tdLen0) and TANK_DIFF_MASK
                val del = tankDiff0[r]
                val v = raw0 + del * tdCoeff
                tankDiff0[tankDiffIdx0] = DspMath.flushDenormal(v)
                tankDiffIdx0 = (tankDiffIdx0 + 1) and TANK_DIFF_MASK
                del - v * tdCoeff
            }
            val dt1 = run {
                val r = (tankDiffIdx1 + TANK_DIFF_CAP - tdLen1) and TANK_DIFF_MASK
                val del = tankDiff1[r]
                val v = raw1 + del * tdCoeff
                tankDiff1[tankDiffIdx1] = DspMath.flushDenormal(v)
                tankDiffIdx1 = (tankDiffIdx1 + 1) and TANK_DIFF_MASK
                del - v * tdCoeff
            }
            val dt2 = run {
                val r = (tankDiffIdx2 + TANK_DIFF_CAP - tdLen2) and TANK_DIFF_MASK
                val del = tankDiff2[r]
                val v = raw2 + del * tdCoeff
                tankDiff2[tankDiffIdx2] = DspMath.flushDenormal(v)
                tankDiffIdx2 = (tankDiffIdx2 + 1) and TANK_DIFF_MASK
                del - v * tdCoeff
            }
            val dt3 = run {
                val r = (tankDiffIdx3 + TANK_DIFF_CAP - tdLen3) and TANK_DIFF_MASK
                val del = tankDiff3[r]
                val v = raw3 + del * tdCoeff
                tankDiff3[tankDiffIdx3] = DspMath.flushDenormal(v)
                tankDiffIdx3 = (tankDiffIdx3 + 1) and TANK_DIFF_MASK
                del - v * tdCoeff
            }

            // Passive 3600 Hz shelving damping & DC blocking
            val lp0 = DspMath.flushDenormal(dt0 * oneMinusDamp + damp0 * dampAlpha); damp0 = lp0
            val lp1 = DspMath.flushDenormal(dt1 * oneMinusDamp + damp1 * dampAlpha); damp1 = lp1
            val lp2 = DspMath.flushDenormal(dt2 * oneMinusDamp + damp2 * dampAlpha); damp2 = lp2
            val lp3 = DspMath.flushDenormal(dt3 * oneMinusDamp + damp3 * dampAlpha); damp3 = lp3

            val dm = curDamping
            val dmp0 = (dt0 + (lp0 - dt0) * (dm * 0.88f).coerceIn(0.02f, 0.90f)) * fb0
            val dmp1 = (dt1 + (lp1 - dt1) * (dm * 0.94f).coerceIn(0.02f, 0.90f)) * fb1
            val dmp2 = (dt2 + (lp2 - dt2) * (dm * 1.00f).coerceIn(0.02f, 0.90f)) * fb2
            val dmp3 = (dt3 + (lp3 - dt3) * (dm * 1.06f).coerceIn(0.02f, 0.90f)) * fb3

            val tap0 = dcNorm * (dmp0 - dcX0) + dcCoeff * dcY0; dcX0 = dmp0; dcY0 = DspMath.flushDenormal(tap0)
            val tap1 = dcNorm * (dmp1 - dcX1) + dcCoeff * dcY1; dcX1 = dmp1; dcY1 = DspMath.flushDenormal(tap1)
            val tap2 = dcNorm * (dmp2 - dcX2) + dcCoeff * dcY2; dcX2 = dmp2; dcY2 = DspMath.flushDenormal(tap2)
            val tap3 = dcNorm * (dmp3 - dcX3) + dcCoeff * dcY3; dcX3 = dmp3; dcY3 = DspMath.flushDenormal(tap3)

            // 4x4 Unitary Hadamard + Orthogonal Pairwise Givens Rotation (scaled by Diffusion)
            val a0 = tap0 + tap1
            val a1 = tap0 - tap1
            val a2 = tap2 + tap3
            val a3 = tap2 - tap3
            val h0 = (a0 + a2) * 0.5f
            val h1 = (a1 + a3) * 0.5f
            val h2 = (a0 - a2) * 0.5f
            val h3 = (a1 - a3) * 0.5f

            val m0 = h0 * curGivensCos - h1 * curGivensSin
            val m1 = h0 * curGivensSin + h1 * curGivensCos
            val m2 = h2 * curGivensCos - h3 * curGivensSin
            val m3 = h2 * curGivensSin + h3 * curGivensCos

            val effCross = (curCrossInject * (0.55f + 0.65f * curDepth)).coerceIn(0f, 0.52f)
            val injL = tankInL + effCross * tankInR
            val injR = tankInR + effCross * tankInL
            fdnLine0[w0] = DspMath.flushDenormal(m0 + injL); w0 = (w0 + 1) and FDN_MASK
            fdnLine1[w1] = DspMath.flushDenormal(m1 + injR); w1 = (w1 + 1) and FDN_MASK
            fdnLine2[w2] = DspMath.flushDenormal(m2 - injL); w2 = (w2 + 1) and FDN_MASK
            fdnLine3[w3] = DspMath.flushDenormal(m3 - injR); w3 = (w3 + 1) and FDN_MASK

            val fdnL = 0.80f * (tap0 - tap2 + 0.28f * (tap1 - tap3))
            val fdnR = 0.80f * (tap1 - tap3 + 0.28f * (tap0 - tap2))

            val depthErScale = 1.10f - 0.22f * curDepth
            val depthLateScale = 0.72f + 0.58f * curDepth
            val depthGain = 0.84f + 0.38f * curDepth

            val erW = earlyLevel * (1.26f - 0.60f * curDistance) * depthErScale
            val lateW = lateLevel * (0.72f + 0.56f * curDistance) * depthLateScale
            val wetMixL = (erL * erW + fdnL * lateW) * depthGain
            val wetMixR = (erR * erW + fdnR * lateW) * depthGain
            val rawWetL = (if (abs(wetMixL) <= 1.05f) wetMixL else DspMath.softBound(wetMixL, 1.05f, 1.35f)) * swapGain
            val rawWetR = (if (abs(wetMixR) <= 1.05f) wetMixR else DspMath.softBound(wetMixR, 1.05f, 1.35f)) * swapGain

            if (channels == 1) {
                val outMono = dryL * curDry + 0.5f * (rawWetL + rawWetR) * curWet
                interleaved[i] = dryL + (outMono - dryL) * curEnabledMix
            } else {
                val wetMid = 0.5f * (rawWetL + rawWetR)
                val wetSide = 0.5f * (rawWetL - rawWetR) * (1.28f * curSpread)
                val outL = dryL * curDry + (wetMid + wetSide) * curWet
                val outR = dryR * curDry + (wetMid - wetSide) * curWet
                val idx = i * 2
                interleaved[idx] = dryL + (outL - dryL) * curEnabledMix
                interleaved[idx + 1] = dryR + (outR - dryR) * curEnabledMix
            }
        }

        fdnWriteIdx[0] = w0; fdnWriteIdx[1] = w1; fdnWriteIdx[2] = w2; fdnWriteIdx[3] = w3
        fdnDampState[0] = damp0; fdnDampState[1] = damp1; fdnDampState[2] = damp2; fdnDampState[3] = damp3
        fdnDcX[0] = dcX0; fdnDcY[0] = dcY0
        fdnDcX[1] = dcX1; fdnDcY[1] = dcY1
        fdnDcX[2] = dcX2; fdnDcY[2] = dcY2
        fdnDcX[3] = dcX3; fdnDcY[3] = dcY3
        curFdnFeedback[0] = fb0; curFdnFeedback[1] = fb1
        curFdnFeedback[2] = fb2; curFdnFeedback[3] = fb3
    }

    private fun renormLfos() {
        val n0 = lfoCos0 * lfoCos0 + lfoSin0 * lfoSin0
        if (n0 > 1.0e-6f) {
            val inv = 1f / sqrt(n0)
            lfoCos0 *= inv; lfoSin0 *= inv
        } else {
            lfoCos0 = 1f; lfoSin0 = 0f
        }
        val n1 = lfoCos1 * lfoCos1 + lfoSin1 * lfoSin1
        if (n1 > 1.0e-6f) {
            val inv = 1f / sqrt(n1)
            lfoCos1 *= inv; lfoSin1 *= inv
        } else {
            lfoCos1 = 0f; lfoSin1 = 1f
        }
    }

    private data class ReverbProfile(
        val roomSize: Float,
        val decaySec: Float,
        val damping: Float,
        val spread: Float,
        val distance: Float,
        val preDelayMs: Float,
        val preDelaySpanMs: Float,
        val tapScale: Float,
        val fdnScale: Float,
        val earlyLevel: Float,
        val lateLevel: Float,
        val modDepth: Float,
        val inputDiffCoeff: Float,
        val earlyDiffCoeff: Float,
        val tankDiffCoeff: Float,
        val givensAngle: Float,
        val bloomMix: Float,
        val crossInject: Float,
        val defaultDepth: Float,
        val defaultDiffusion: Float,
    )

    private fun profileFor(preset: AudioFxReverbPreset): ReverbProfile = when (preset) {
        AudioFxReverbPreset.SMALL_ROOM -> ReverbProfile(0.36f, 0.90f, 0.46f, 0.78f, 0.20f, 5.5f, 18f, 0.72f, 0.80f, 0.72f, 0.78f, 1.8f, 0.54f, 0.40f, 0.36f, 0.18f, 0.08f, 0.12f, 0.38f, 0.66f)
        AudioFxReverbPreset.MEDIUM_ROOM -> ReverbProfile(0.54f, 1.45f, 0.48f, 0.86f, 0.34f, 7.0f, 24f, 0.88f, 0.94f, 0.64f, 0.84f, 2.8f, 0.58f, 0.44f, 0.42f, 0.26f, 0.16f, 0.16f, 0.50f, 0.74f)
        AudioFxReverbPreset.LARGE_ROOM -> ReverbProfile(0.72f, 2.25f, 0.36f, 0.94f, 0.48f, 9.0f, 30f, 1.08f, 1.08f, 0.56f, 0.92f, 3.8f, 0.61f, 0.48f, 0.46f, 0.30f, 0.24f, 0.20f, 0.64f, 0.80f)
        AudioFxReverbPreset.MEDIUM_HALL -> ReverbProfile(0.88f, 3.20f, 0.28f, 0.98f, 0.68f, 12.0f, 36f, 1.25f, 1.22f, 0.46f, 1.00f, 4.6f, 0.64f, 0.52f, 0.50f, 0.34f, 0.38f, 0.26f, 0.76f, 0.86f)
        AudioFxReverbPreset.LARGE_HALL -> ReverbProfile(0.94f, 4.05f, 0.30f, 1.00f, 0.76f, 14.0f, 38f, 1.36f, 1.30f, 0.38f, 1.06f, 5.4f, 0.65f, 0.55f, 0.52f, 0.40f, 0.58f, 0.32f, 0.84f, 0.90f)
        AudioFxReverbPreset.PLATE -> ReverbProfile(0.76f, 2.90f, 0.26f, 1.00f, 0.58f, 10.0f, 32f, 1.02f, 1.12f, 0.30f, 1.08f, 6.4f, 0.68f, 0.58f, 0.54f, 0.44f, 0.76f, 0.38f, 0.90f, 0.94f)
    }

    private companion object {
        const val FDN_ORDER = 4
        const val FDN_CAP = 4096
        const val FDN_MASK = FDN_CAP - 1
        const val TANK_DIFF_CAP = 256
        const val TANK_DIFF_MASK = TANK_DIFF_CAP - 1
        const val DIFF_CAP = 512
        const val DIFF_MASK = DIFF_CAP - 1
        const val ER_DIFF_CAP = 128
        const val ER_DIFF_MASK = ER_DIFF_CAP - 1
        const val EARLY_CAP = 8192
        const val EARLY_MASK = EARLY_CAP - 1
        const val EARLY_TAPS = 6

        val FDN_BASE_48K = floatArrayOf(1031f, 1409f, 1867f, 2357f)
        val EARLY_TIMES_L = floatArrayOf(5.7f, 11.3f, 17.9f, 25.1f, 33.4f, 42.1f)
        val EARLY_TIMES_R = floatArrayOf(6.8f, 12.9f, 19.6f, 27.3f, 35.8f, 44.7f)
    }
}

private class KotlinStereoControlStage {
    private var smoothCoeff: Float = 0.0017f
    private var targetBalance: Float = 0f
    private var currentBalance: Float = 0f
    private var targetMonoMix: Float = 0f
    private var currentMonoMix: Float = 0f
    private var targetMasterGain: Float = 1f
    private var currentMasterGain: Float = 1f

    fun setSampleRate(sr: Int) {
        smoothCoeff = DspMath.smoothingCoeff(sr, 12.0f)
    }

    fun reset() {
        currentBalance = targetBalance
        currentMonoMix = targetMonoMix
        currentMasterGain = targetMasterGain
    }

    fun applySettings(settings: AudioFxSettings) {
        if (settings.stereoControlEnabled) {
            targetBalance = settings.stereoBalance.coerceIn(-1f, 1f)
            targetMonoMix = if (settings.stereoMonoMode) 1f else 0f
            targetMasterGain = settings.stereoVolumeScale.coerceIn(0.2f, 1.0f)
        } else {
            targetBalance = 0f
            targetMonoMix = 0f
            targetMasterGain = 1.0f
        }
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        val tBal = targetBalance
        val tMono = targetMonoMix
        val tGain = targetMasterGain
        var cBal = currentBalance
        var cMono = currentMonoMix
        var cGain = currentMasterGain

        val settled = abs(cBal - tBal) < 1.0e-5f &&
            abs(cMono - tMono) < 1.0e-5f &&
            abs(cGain - tGain) < 1.0e-5f

        if (settled) {
            cBal = tBal
            cMono = tMono
            cGain = tGain
            currentBalance = tBal
            currentMonoMix = tMono
            currentMasterGain = tGain

            val idle = abs(tBal) < 1.0e-5f && tMono < 1.0e-5f && abs(tGain - 1f) < 1.0e-5f
            if (idle) return

            if (channels == 1) {
                for (i in 0 until numFrames) {
                    interleaved[i] = DspMath.sanitize(interleaved[i]) * cGain
                }
                return
            }

            val balGainL = (if (cBal > 0f) 1f - cBal else 1f) * cGain
            val balGainR = (if (cBal < 0f) 1f + cBal else 1f) * cGain
            if (cMono < 1.0e-5f) {
                for (i in 0 until numFrames) {
                    val idx = i * 2
                    interleaved[idx] = DspMath.sanitize(interleaved[idx]) * balGainL
                    interleaved[idx + 1] = DspMath.sanitize(interleaved[idx + 1]) * balGainR
                }
            } else {
                for (i in 0 until numFrames) {
                    val idx = i * 2
                    val inL = DspMath.sanitize(interleaved[idx])
                    val inR = DspMath.sanitize(interleaved[idx + 1])
                    val mono = 0.5f * (inL + inR)
                    val srcL = inL + (mono - inL) * cMono
                    val srcR = inR + (mono - inR) * cMono
                    interleaved[idx] = srcL * balGainL
                    interleaved[idx + 1] = srcR * balGainR
                }
            }
            return
        }

        val sc = smoothCoeff
        if (channels == 1) {
            for (i in 0 until numFrames) {
                cBal += (tBal - cBal) * sc
                cMono += (tMono - cMono) * sc
                cGain += (tGain - cGain) * sc
                interleaved[i] = DspMath.sanitize(interleaved[i]) * cGain
            }
        } else {
            for (i in 0 until numFrames) {
                cBal += (tBal - cBal) * sc
                cMono += (tMono - cMono) * sc
                cGain += (tGain - cGain) * sc

                val idx = i * 2
                val inL = DspMath.sanitize(interleaved[idx])
                val inR = DspMath.sanitize(interleaved[idx + 1])

                val mono = 0.5f * (inL + inR)
                val srcL = inL + (mono - inL) * cMono
                val srcR = inR + (mono - inR) * cMono

                val balGainL = if (cBal > 0f) 1f - cBal else 1f
                val balGainR = if (cBal < 0f) 1f + cBal else 1f

                interleaved[idx] = srcL * balGainL * cGain
                interleaved[idx + 1] = srcR * balGainR * cGain
            }
        }

        currentBalance = DspMath.flushDenormal(cBal)
        currentMonoMix = DspMath.flushDenormal(cMono)
        currentMasterGain = cGain
    }
}
