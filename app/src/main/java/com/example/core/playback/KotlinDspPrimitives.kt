package com.example.core.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal object DspMath {
    const val TWO_PI: Float = (2.0 * PI).toFloat()
    const val TWO_PI_D: Double = 2.0 * PI
    const val SQRT_2: Float = 1.4142135f
    const val INV_SQRT_2: Float = 0.70710677f
    internal const val DENORMAL_F: Float = 1.0e-18f
    internal const val DENORMAL_D: Double = 1.0e-22

    @Suppress("NOTHING_TO_INLINE")
    inline fun sanitize(v: Float): Float =
        if (!v.isFinite() || abs(v) < DENORMAL_F) 0f else v

    @Suppress("NOTHING_TO_INLINE")
    inline fun flushDenormal(v: Float): Float =
        if (!v.isFinite() || abs(v) < DENORMAL_F) 0f else v

    @Suppress("NOTHING_TO_INLINE")
    inline fun flushDenormalD(v: Double): Double =
        if (!v.isFinite() || abs(v) < DENORMAL_D) 0.0 else v

    fun smoothingCoeff(sampleRate: Int, timeMs: Float): Float {
        val sr = max(sampleRate, 1).toFloat()
        val ms = max(timeMs, 0.1f)
        return 1.0f - exp(-1.0f / (ms * 0.001f * sr))
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun fastTanh(x: Float): Float {
        if (x >= 3.0f) return 1.0f
        if (x <= -3.0f) return -1.0f
        val x2 = x * x
        return x * (27.0f + x2) / (27.0f + 9.0f * x2)
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun softBound(x: Float, knee: Float, ceiling: Float): Float {
        val a = abs(x)
        if (a <= knee) return x
        val span = max(ceiling - knee, 0.05f)
        val excess = a - knee
        val bound = knee + span * (excess / (span + excess))
        return if (x >= 0f) bound else -bound
    }

    fun dbToLinear(db: Float): Float = 10.0f.pow(db * 0.05f)
}

internal enum class KotlinBiquadType {
    BYPASS,
    PEAKING_EQ,
    LOW_SHELF,
    HIGH_SHELF,
    LOW_PASS,
    HIGH_PASS,
    ALL_PASS,
}

/**
 * Double-precision Direct Form II Transposed Biquad with 32-frame control interval,
 * per-sample linear coefficient interpolation (convex Jury-stable), and block-level denormal flush.
 */
internal class KotlinBiquadFilter {
    private var sampleRate: Int = 48_000
    private var type: KotlinBiquadType = KotlinBiquadType.BYPASS

    private var targetFreqHz: Float = 1000f
    private var targetQ: Float = DspMath.INV_SQRT_2
    private var targetGainDb: Float = 0f

    private var currentFreqHz: Float = 1000f
    private var currentQ: Float = DspMath.INV_SQRT_2
    private var currentGainDb: Float = 0f

    private var blockSmoothCoeff: Float = 0.05f
    private var isRamping: Boolean = false
    private var isUnity: Boolean = true

    private var b0: Double = 1.0
    private var b1: Double = 0.0
    private var b2: Double = 0.0
    private var a1: Double = 0.0
    private var a2: Double = 0.0

    private var stepB0: Double = 0.0
    private var stepB1: Double = 0.0
    private var stepB2: Double = 0.0
    private var stepA1: Double = 0.0
    private var stepA2: Double = 0.0

    private var segEndB0: Double = 1.0
    private var segEndB1: Double = 0.0
    private var segEndB2: Double = 0.0
    private var segEndA1: Double = 0.0
    private var segEndA2: Double = 0.0

    private var segStepsRemaining: Int = 0
    private var rampCompletesAtSegEnd: Boolean = false

    // Scratch output of computeCoeffs()
    private var calcB0: Double = 1.0
    private var calcB1: Double = 0.0
    private var calcB2: Double = 0.0
    private var calcA1: Double = 0.0
    private var calcA2: Double = 0.0

    private var z1L: Double = 0.0
    private var z2L: Double = 0.0
    private var z1R: Double = 0.0
    private var z2R: Double = 0.0

    fun setSampleRate(sr: Int) {
        sampleRate = sr.coerceIn(8_000, 192_000)
        val singleCoeff = DspMath.smoothingCoeff(sampleRate, 12.0f)
        blockSmoothCoeff = 1.0f - (1.0f - singleCoeff).pow(CONTROL_INTERVAL)
        val maxFreq = 0.48f * sampleRate
        targetFreqHz = targetFreqHz.coerceIn(5f, maxFreq)
        currentFreqHz = currentFreqHz.coerceIn(5f, maxFreq)
        computeCoeffs(currentFreqHz.toDouble(), currentQ.toDouble(), currentGainDb.toDouble())
        b0 = calcB0
        b1 = calcB1
        b2 = calcB2
        a1 = calcA1
        a2 = calcA2
        segStepsRemaining = 0
        rampCompletesAtSegEnd = false
    }

    fun reset() {
        z1L = 0.0
        z2L = 0.0
        z1R = 0.0
        z2R = 0.0
        currentFreqHz = targetFreqHz
        currentQ = targetQ
        currentGainDb = targetGainDb
        isRamping = false
        segStepsRemaining = 0
        rampCompletesAtSegEnd = false
        updateUnityFlag()
        computeCoeffs(currentFreqHz.toDouble(), currentQ.toDouble(), currentGainDb.toDouble())
        b0 = calcB0
        b1 = calcB1
        b2 = calcB2
        a1 = calcA1
        a2 = calcA2
    }

    fun configure(
        newType: KotlinBiquadType,
        frequencyHz: Float,
        q: Float,
        gainDb: Float,
        immediate: Boolean,
    ) {
        val maxFreq = 0.48f * sampleRate
        val safeFreq = if (frequencyHz.isFinite()) frequencyHz.coerceIn(5f, maxFreq) else 1000f
        val safeQ = if (q.isFinite()) q.coerceIn(0.1f, 24f) else DspMath.INV_SQRT_2
        val safeGain = if (gainDb.isFinite()) gainDb.coerceIn(-30f, 60f) else 0f

        if (!immediate &&
            type == newType &&
            abs(targetFreqHz - safeFreq) <= 1.0e-3f &&
            abs(targetQ - safeQ) <= 1.0e-4f &&
            abs(targetGainDb - safeGain) <= 1.0e-4f
        ) {
            return
        }

        val wasBypass = (type == KotlinBiquadType.BYPASS)
        val isGainFilter = isGainFilterType(newType)
        val typeChanged = (type != newType)

        type = newType
        targetFreqHz = safeFreq
        targetQ = safeQ
        targetGainDb = safeGain

        if (immediate || (typeChanged && !(wasBypass && isGainFilter))) {
            currentFreqHz = targetFreqHz
            currentQ = targetQ
            currentGainDb = targetGainDb
            isRamping = false
            segStepsRemaining = 0
            rampCompletesAtSegEnd = false
            computeCoeffs(currentFreqHz.toDouble(), currentQ.toDouble(), currentGainDb.toDouble())
            b0 = calcB0
            b1 = calcB1
            b2 = calcB2
            a1 = calcA1
            a2 = calcA2
            updateUnityFlag()
        } else {
            if (typeChanged && wasBypass && isGainFilter) {
                currentFreqHz = targetFreqHz
                currentQ = targetQ
                currentGainDb = 0f
                setUnityCoeffs()
            }
            isRamping = abs(targetFreqHz - currentFreqHz) > 1.0e-3f ||
                abs(targetQ - currentQ) > 1.0e-4f ||
                abs(targetGainDb - currentGainDb) > 1.0e-4f
            segStepsRemaining = 0
            rampCompletesAtSegEnd = false
            if (isRamping) {
                isUnity = false
            } else {
                updateUnityFlag()
            }
        }
    }

    fun isBypassOrUnity(): Boolean = isUnity && !isRamping

    fun processSampleChannel0(input: Float): Float {
        if (isRamping) {
            advanceCoeffStep()
        }
        val x = DspMath.sanitize(input).toDouble()
        if (isUnity && !isRamping) {
            z1L = 0.0
            z2L = 0.0
            return x.toFloat()
        }
        val y = b0 * x + z1L
        z1L = DspMath.flushDenormalD(b1 * x - a1 * y + z2L)
        z2L = DspMath.flushDenormalD(b2 * x - a2 * y)
        if (!y.isFinite()) {
            z1L = 0.0
            z2L = 0.0
            return x.toFloat()
        }
        return DspMath.flushDenormal(y.toFloat())
    }

    fun processSampleChannel1(input: Float): Float {
        // Channel 1 shares coefficients interpolated by Channel 0 on stereo frames
        val x = DspMath.sanitize(input).toDouble()
        if (isUnity && !isRamping) {
            z1R = 0.0
            z2R = 0.0
            return x.toFloat()
        }
        val y = b0 * x + z1R
        z1R = DspMath.flushDenormalD(b1 * x - a1 * y + z2R)
        z2R = DspMath.flushDenormalD(b2 * x - a2 * y)
        if (!y.isFinite()) {
            z1R = 0.0
            z2R = 0.0
            return x.toFloat()
        }
        return DspMath.flushDenormal(y.toFloat())
    }

    fun processBlock(interleaved: FloatArray, numFrames: Int, channels: Int) {
        if (numFrames <= 0) return
        if (isUnity && !isRamping) {
            z1L = 0.0
            z2L = 0.0
            z1R = 0.0
            z2R = 0.0
            return
        }

        if (!isRamping) {
            val lb0 = b0
            val lb1 = b1
            val lb2 = b2
            val la1 = a1
            val la2 = a2
            if (channels == 1) {
                var lz1 = z1L
                var lz2 = z2L
                for (i in 0 until numFrames) {
                    val raw = interleaved[i]
                    val x = if (raw.isFinite()) raw.toDouble() else 0.0
                    val y = lb0 * x + lz1
                    lz1 = lb1 * x - la1 * y + lz2
                    lz2 = lb2 * x - la2 * y
                    if (!y.isFinite()) {
                        lz1 = 0.0
                        lz2 = 0.0
                        interleaved[i] = 0f
                    } else {
                        interleaved[i] = y.toFloat()
                    }
                }
                z1L = DspMath.flushDenormalD(lz1)
                z2L = DspMath.flushDenormalD(lz2)
            } else {
                var lz1 = z1L
                var lz2 = z2L
                var rz1 = z1R
                var rz2 = z2R
                for (i in 0 until numFrames) {
                    val idx = i * 2
                    val rawL = interleaved[idx]
                    val rawR = interleaved[idx + 1]
                    val xL = if (rawL.isFinite()) rawL.toDouble() else 0.0
                    val xR = if (rawR.isFinite()) rawR.toDouble() else 0.0

                    val yL = lb0 * xL + lz1
                    lz1 = lb1 * xL - la1 * yL + lz2
                    lz2 = lb2 * xL - la2 * yL

                    val yR = lb0 * xR + rz1
                    rz1 = lb1 * xR - la1 * yR + rz2
                    rz2 = lb2 * xR - la2 * yR

                    if (!yL.isFinite()) {
                        lz1 = 0.0
                        lz2 = 0.0
                        interleaved[idx] = 0f
                    } else {
                        interleaved[idx] = yL.toFloat()
                    }
                    if (!yR.isFinite()) {
                        rz1 = 0.0
                        rz2 = 0.0
                        interleaved[idx + 1] = 0f
                    } else {
                        interleaved[idx + 1] = yR.toFloat()
                    }
                }
                z1L = DspMath.flushDenormalD(lz1)
                z2L = DspMath.flushDenormalD(lz2)
                z1R = DspMath.flushDenormalD(rz1)
                z2R = DspMath.flushDenormalD(rz2)
            }
            return
        }

        if (channels == 1) {
            var lz1 = z1L
            var lz2 = z2L
            for (i in 0 until numFrames) {
                if (isRamping) advanceCoeffStep()
                val raw = interleaved[i]
                val x = if (raw.isFinite()) raw.toDouble() else 0.0
                val y = b0 * x + lz1
                lz1 = b1 * x - a1 * y + lz2
                lz2 = b2 * x - a2 * y
                if (!y.isFinite()) {
                    lz1 = 0.0
                    lz2 = 0.0
                    interleaved[i] = 0f
                } else {
                    interleaved[i] = y.toFloat()
                }
            }
            z1L = DspMath.flushDenormalD(lz1)
            z2L = DspMath.flushDenormalD(lz2)
        } else {
            var lz1 = z1L
            var lz2 = z2L
            var rz1 = z1R
            var rz2 = z2R
            for (i in 0 until numFrames) {
                if (isRamping) advanceCoeffStep()
                val idx = i * 2
                val rawL = interleaved[idx]
                val rawR = interleaved[idx + 1]
                val xL = if (rawL.isFinite()) rawL.toDouble() else 0.0
                val xR = if (rawR.isFinite()) rawR.toDouble() else 0.0

                val cb0 = b0
                val cb1 = b1
                val cb2 = b2
                val ca1 = a1
                val ca2 = a2

                val yL = cb0 * xL + lz1
                lz1 = cb1 * xL - ca1 * yL + lz2
                lz2 = cb2 * xL - ca2 * yL

                val yR = cb0 * xR + rz1
                rz1 = cb1 * xR - ca1 * yR + rz2
                rz2 = cb2 * xR - ca2 * yR

                if (!yL.isFinite()) {
                    lz1 = 0.0
                    lz2 = 0.0
                    interleaved[idx] = 0f
                } else {
                    interleaved[idx] = yL.toFloat()
                }
                if (!yR.isFinite()) {
                    rz1 = 0.0
                    rz2 = 0.0
                    interleaved[idx + 1] = 0f
                } else {
                    interleaved[idx + 1] = yR.toFloat()
                }
            }
            z1L = DspMath.flushDenormalD(lz1)
            z2L = DspMath.flushDenormalD(lz2)
            z1R = DspMath.flushDenormalD(rz1)
            z2R = DspMath.flushDenormalD(rz2)
        }
    }

    private fun advanceCoeffStep() {
        if (segStepsRemaining <= 0) {
            prepareNextSegment()
        }
        b0 += stepB0
        b1 += stepB1
        b2 += stepB2
        a1 += stepA1
        a2 += stepA2
        segStepsRemaining--
        if (segStepsRemaining == 0 && rampCompletesAtSegEnd) {
            b0 = segEndB0
            b1 = segEndB1
            b2 = segEndB2
            a1 = segEndA1
            a2 = segEndA2
            isRamping = false
            updateUnityFlag()
        }
    }

    private fun prepareNextSegment() {
        currentFreqHz += (targetFreqHz - currentFreqHz) * blockSmoothCoeff
        currentQ += (targetQ - currentQ) * blockSmoothCoeff
        currentGainDb += (targetGainDb - currentGainDb) * blockSmoothCoeff

        val freqDone = abs(targetFreqHz - currentFreqHz) <= 5.0e-3f
        val qDone = abs(targetQ - currentQ) <= 5.0e-4f
        val gainDone = abs(targetGainDb - currentGainDb) <= 5.0e-4f
        if (freqDone && qDone && gainDone) {
            currentFreqHz = targetFreqHz
            currentQ = targetQ
            currentGainDb = targetGainDb
            rampCompletesAtSegEnd = true
        } else {
            rampCompletesAtSegEnd = false
        }

        computeCoeffs(currentFreqHz.toDouble(), currentQ.toDouble(), currentGainDb.toDouble())
        segEndB0 = calcB0
        segEndB1 = calcB1
        segEndB2 = calcB2
        segEndA1 = calcA1
        segEndA2 = calcA2

        val invN = 1.0 / CONTROL_INTERVAL
        stepB0 = (segEndB0 - b0) * invN
        stepB1 = (segEndB1 - b1) * invN
        stepB2 = (segEndB2 - b2) * invN
        stepA1 = (segEndA1 - a1) * invN
        stepA2 = (segEndA2 - a2) * invN
        segStepsRemaining = CONTROL_INTERVAL
    }

    private fun isGainFilterType(t: KotlinBiquadType): Boolean =
        t == KotlinBiquadType.PEAKING_EQ || t == KotlinBiquadType.LOW_SHELF || t == KotlinBiquadType.HIGH_SHELF

    private fun updateUnityFlag() {
        isUnity = (type == KotlinBiquadType.BYPASS) ||
            (isGainFilterType(type) && abs(targetGainDb) < 1.0e-4f)
    }

    private fun setUnityCoeffs() {
        b0 = 1.0
        b1 = 0.0
        b2 = 0.0
        a1 = 0.0
        a2 = 0.0
    }

    private fun setCalcUnity() {
        calcB0 = 1.0
        calcB1 = 0.0
        calcB2 = 0.0
        calcA1 = 0.0
        calcA2 = 0.0
    }

    private fun computeCoeffs(freqHz: Double, q: Double, gainDb: Double) {
        if (type == KotlinBiquadType.BYPASS || (isGainFilterType(type) && abs(gainDb) < 1.0e-5)) {
            setCalcUnity()
            return
        }
        val fs = sampleRate.toDouble()
        val safeFreq = freqHz.coerceIn(5.0, 0.48 * fs)
        val safeQ = q.coerceIn(0.1, 24.0)
        val safeGain = gainDb.coerceIn(-30.0, 60.0)

        val omega0 = DspMath.TWO_PI_D * safeFreq / fs
        val sinW0 = sin(omega0)
        val cosW0 = cos(omega0)
        val alpha = sinW0 / (2.0 * safeQ)
        val bigA = 10.0.pow(safeGain / 40.0)

        val rawB0: Double
        val rawB1: Double
        val rawB2: Double
        val rawA0: Double
        val rawA1: Double
        val rawA2: Double

        when (type) {
            KotlinBiquadType.PEAKING_EQ -> {
                val alphaMulA = alpha * bigA
                val alphaDivA = alpha / bigA
                rawB0 = 1.0 + alphaMulA
                rawB1 = -2.0 * cosW0
                rawB2 = 1.0 - alphaMulA
                rawA0 = 1.0 + alphaDivA
                rawA1 = -2.0 * cosW0
                rawA2 = 1.0 - alphaDivA
            }
            KotlinBiquadType.LOW_SHELF -> {
                val shelfSlope = safeQ.coerceIn(0.1, 1.0)
                val shelfAlpha = (sinW0 * 0.5) * sqrt(
                    (bigA + 1.0 / bigA) * (1.0 / shelfSlope - 1.0) + 2.0
                )
                val twoSqrtAAlpha = 2.0 * sqrt(bigA) * shelfAlpha
                val aPlus1 = bigA + 1.0
                val aMinus1 = bigA - 1.0
                rawB0 = bigA * (aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha)
                rawB1 = 2.0 * bigA * (aMinus1 - aPlus1 * cosW0)
                rawB2 = bigA * (aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha)
                rawA0 = aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha
                rawA1 = -2.0 * (aMinus1 + aPlus1 * cosW0)
                rawA2 = aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha
            }
            KotlinBiquadType.HIGH_SHELF -> {
                val shelfQ = safeQ.coerceIn(0.35, 0.75)
                val shelfAlpha = sinW0 / (2.0 * shelfQ)
                val twoSqrtAAlpha = 2.0 * sqrt(bigA) * shelfAlpha
                val aPlus1 = bigA + 1.0
                val aMinus1 = bigA - 1.0
                rawB0 = bigA * (aPlus1 + aMinus1 * cosW0 + twoSqrtAAlpha)
                rawB1 = -2.0 * bigA * (aMinus1 + aPlus1 * cosW0)
                rawB2 = bigA * (aPlus1 + aMinus1 * cosW0 - twoSqrtAAlpha)
                rawA0 = aPlus1 - aMinus1 * cosW0 + twoSqrtAAlpha
                rawA1 = 2.0 * (aMinus1 - aPlus1 * cosW0)
                rawA2 = aPlus1 - aMinus1 * cosW0 - twoSqrtAAlpha
            }
            KotlinBiquadType.LOW_PASS -> {
                val omc = 1.0 - cosW0
                rawB0 = omc * 0.5
                rawB1 = omc
                rawB2 = omc * 0.5
                rawA0 = 1.0 + alpha
                rawA1 = -2.0 * cosW0
                rawA2 = 1.0 - alpha
            }
            KotlinBiquadType.HIGH_PASS -> {
                val opc = 1.0 + cosW0
                rawB0 = opc * 0.5
                rawB1 = -opc
                rawB2 = opc * 0.5
                rawA0 = 1.0 + alpha
                rawA1 = -2.0 * cosW0
                rawA2 = 1.0 - alpha
            }
            KotlinBiquadType.ALL_PASS -> {
                rawB0 = 1.0 - alpha
                rawB1 = -2.0 * cosW0
                rawB2 = 1.0 + alpha
                rawA0 = 1.0 + alpha
                rawA1 = -2.0 * cosW0
                rawA2 = 1.0 - alpha
            }
            KotlinBiquadType.BYPASS -> {
                setCalcUnity()
                return
            }
        }

        if (abs(rawA0) < 1.0e-15 || !rawA0.isFinite()) {
            setCalcUnity()
            return
        }
        val invA0 = 1.0 / rawA0
        val nb0 = rawB0 * invA0
        val nb1 = rawB1 * invA0
        val nb2 = rawB2 * invA0
        val na1 = rawA1 * invA0
        val na2 = rawA2 * invA0

        val stable = nb0.isFinite() && nb1.isFinite() && nb2.isFinite() &&
            na1.isFinite() && na2.isFinite() &&
            abs(na2) < (1.0 - 1.0e-7) &&
            abs(na1) < (1.0 + na2 - 1.0e-7)
        if (!stable) {
            setCalcUnity()
            return
        }
        calcB0 = nb0
        calcB1 = nb1
        calcB2 = nb2
        calcA1 = na1
        calcA2 = na2
    }

    private companion object {
        const val CONTROL_INTERVAL = 32
    }
}

internal class KotlinAllpassDelay(maxCapacityPow2: Int = 512) {
    private val mask = maxCapacityPow2 - 1
    private val buffer = FloatArray(maxCapacityPow2)
    private var writeIdx = 0
    private var delaySamples = 64

    fun setDelay(samples: Int) {
        delaySamples = samples.coerceIn(1, mask - 2)
    }

    fun clear() {
        buffer.fill(0f)
        writeIdx = 0
    }

    @Suppress("NOTHING_TO_INLINE")
    inline fun process(input: Float, coeff: Float): Float {
        val readIdx = (writeIdx + buffer.size - delaySamples) and mask
        val delayed = buffer[readIdx]
        val vRaw = input + delayed * coeff
        val v = if (abs(vRaw) < 1.0e-18f || !vRaw.isFinite()) 0f else vRaw
        buffer[writeIdx] = v
        writeIdx = (writeIdx + 1) and mask
        return delayed - v * coeff
    }
}
