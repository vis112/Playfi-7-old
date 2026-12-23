package com.example

import com.audia.dsp.AudiaDSP
import com.example.core.model.AudioFxSettings
import com.example.core.model.AudioFxPreset
import com.example.core.playback.KotlinAudiaDspProcessor
import com.example.core.playback.PlayFiDspEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class PlayFiDspReferenceParityTest {

    private companion object {
        const val SAMPLE_RATE = 48_000
    }

    private fun generateStereoSine(freqHz: Float, amplitude: Float, numFrames: Int): FloatArray {
        val buf = FloatArray(numFrames * 2)
        for (f in 0 until numFrames) {
            val s = (amplitude * sin(2.0 * PI * freqHz * f / SAMPLE_RATE)).toFloat()
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        return buf
    }

    private fun measureChannelRms(buf: FloatArray, channel: Int, startFrame: Int): Double {
        var sumSq = 0.0
        var count = 0
        val totalFrames = buf.size / 2
        for (f in startFrame until totalFrames) {
            val v = buf[f * 2 + channel].toDouble()
            sumSq += v * v
            count++
        }
        return if (count == 0) 0.0 else sqrt(sumSq / count)
    }

    private fun measureToneMagnitude(buf: FloatArray, freqHz: Double, startFrame: Int): Double {
        var sumCos = 0.0
        var sumSin = 0.0
        var count = 0
        val totalFrames = buf.size / 2
        val omega = 2.0 * PI * freqHz / SAMPLE_RATE
        for (f in startFrame until totalFrames) {
            val v = buf[f * 2].toDouble()
            val angle = omega * f
            sumCos += v * cos(angle)
            sumSin += v * sin(angle)
            count++
        }
        return if (count == 0) 0.0 else (2.0 / count) * sqrt(sumCos * sumCos + sumSin * sumSin)
    }

    private fun linearToDb(ratio: Double): Double = 20.0 * log10(max(ratio, 1.0e-9))

    @Test
    fun `15-band EQ preserves frequency range 25Hz to 16kHz and -20dB to +20dB precision`() {
        assertEquals(15, AudiaDSP.EQ_BAND_COUNT)
        assertEquals(
            listOf(25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f),
            AudiaDSP.EQ_CENTER_FREQUENCIES_HZ.toList(),
        )
        assertTrue(AudiaDSP.EQ_DEFAULT_Q_VALUES.all { abs(it - 3.5f) < 0.0001f })
        assertEquals(-2000, AudiaDSP.EQ_MIN_GAIN_MB)
        assertEquals(2000, AudiaDSP.EQ_MAX_GAIN_MB)

        val totalFrames = 48_000
        val measureStart = 24_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(SAMPLE_RATE, 2)

        val probeBands = listOf(0, 2, 4, 5, 8, 14) // 25Hz, 63Hz, 160Hz, 250Hz, 1kHz, 16kHz
        for (bandIdx in probeBands) {
            val freq = AudiaDSP.EQ_CENTER_FREQUENCIES_HZ[bandIdx]

            // +20 dB max boost
            engine.applySettings(
                AudioFxSettings(
                    equalizerEnabled = true,
                    eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it == bandIdx) 2000 else 0 },
                ),
            )
            engine.resetNativeAudioDsp()
            val boostIn = generateStereoSine(freq, 0.05f, totalFrames)
            val inBoostRms = measureChannelRms(boostIn, 0, measureStart)
            assertTrue(engine.processNativeAudioPcm(boostIn, totalFrames))
            val boostDb = linearToDb(measureChannelRms(boostIn, 0, measureStart) / inBoostRms)
            assertTrue("Band $bandIdx (${freq}Hz) +20 dB expected ~+20 dB, was $boostDb dB", boostDb in 18.0..21.0)

            // -20 dB max cut
            engine.applySettings(
                AudioFxSettings(
                    equalizerEnabled = true,
                    eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it == bandIdx) -2000 else 0 },
                ),
            )
            engine.resetNativeAudioDsp()
            val cutIn = generateStereoSine(freq, 0.30f, totalFrames)
            val inCutRms = measureChannelRms(cutIn, 0, measureStart)
            assertTrue(engine.processNativeAudioPcm(cutIn, totalFrames))
            val cutDb = linearToDb(measureChannelRms(cutIn, 0, measureStart) / inCutRms)
            assertTrue("Band $bandIdx (${freq}Hz) -20 dB expected ~-20 dB, was $cutDb dB", cutDb in -21.0..-18.0)
        }

        engine.releaseAll()
    }

    @Test
    fun `XPlayer reference EQ presets retain exact Gain and Bass values without 3D names`() {
        assertEquals(-4.0f, AudioFxSettings().inputGainDb, 0.001f)
        assertEquals(0, AudioFxSettings().bassBoostStrength)
        assertEquals(-8.0f, AudioFxPreset.BASS_BOOST.gainDb, 0.001f)
        assertEquals(22.5f, AudioFxPreset.BASS_BOOST.bassBoostDb, 0.001f)
        assertEquals(9, AudioFxPreset.entries.count { it != AudioFxPreset.CUSTOM })
        assertTrue(AudioFxPreset.entries.none { it.title.contains("3D", ignoreCase = true) })
        assertTrue(AudioFxPreset.entries.filter { it != AudioFxPreset.CUSTOM }.all { it.eqOffsetsMb.size == AudiaDSP.EQ_BAND_COUNT })
    }

    @Test
    fun `BassBoost follows the first three EQ bands`() {
        val dsp = KotlinAudiaDspProcessor(sampleRate = SAMPLE_RATE, channelCount = 2)
        val baseline = AudioFxSettings(
            equalizerEnabled = true,
            eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { 0 },
            bassBoostEnabled = true,
            bassBoostStrength = 300,
        )
        dsp.updateSettings(baseline)
        val flatShelfDb = dsp.derivedBassShelfGainDb()
        assertEquals(125.0f, dsp.derivedBassCenterFreqHz(), 0.01f)
        assertEquals(0.0f, dsp.eqBassSumDb(), 0.001f)
        assertTrue(flatShelfDb > 0f)

        for (anchor in 0..2) {
            dsp.updateSettings(baseline.copy(
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it == anchor) 1200 else 0 },
            ))
            assertEquals(125.0f, dsp.derivedBassCenterFreqHz(), 0.01f)
            assertEquals(15.0f, dsp.derivedBassShelfGainDb(), 0.01f)
            assertTrue(dsp.derivedBassShelfGainDb() > flatShelfDb)
            assertTrue(dsp.eqBassSumDb() >= 12f && dsp.eqBassSumDb() < 20f)
        }

        dsp.updateSettings(baseline.copy(
            bassBoostStrength = 750, // 22.5 dB reference preset value
            eqBandLevelsMb = listOf(2000, 1500, 900, 0, 0, 0, 0, 0, 0, 0),
        ))
        assertEquals(44.5f, dsp.derivedBassShelfGainDb(), 0.01f)

        dsp.updateSettings(baseline.copy(
            equalizerEnabled = false,
            eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it < 3) -2000 else 0 },
        ))
        assertEquals(125.0f, dsp.derivedBassCenterFreqHz(), 0.01f)
        dsp.updateSettings(baseline.copy(bassBoostStrength = 500))
        assertEquals(10.0f, dsp.derivedBassShelfGainDb(), 0.01f)

        dsp.updateSettings(baseline.copy(bassBoostStrength = 1000))
        assertEquals(20.0f, dsp.derivedBassShelfGainDb(), 0.01f)

        dsp.updateSettings(baseline.copy(bassBoostEnabled = false))
        assertEquals(0.0f, dsp.derivedBassShelfGainDb(), 0.001f)
    }

    @Test
    fun `Bass Boost does not pump vocal and treble levels when mix has headroom`() {
        val totalFrames = SAMPLE_RATE
        val measureStart = totalFrames / 4

        fun render(bassEnabled: Boolean): FloatArray {
            val dsp = KotlinAudiaDspProcessor(SAMPLE_RATE, 2)
            dsp.updateSettings(
                AudioFxSettings(
                    equalizerEnabled = false,
                    bassBoostEnabled = bassEnabled,
                    bassBoostStrength = 750,
                ),
            )
            dsp.reset()
            val pcm = FloatArray(totalFrames * 2)
            for (frame in 0 until totalFrames) {
                val t = frame.toDouble() / SAMPLE_RATE
                val sample = (
                    0.08 * sin(2.0 * PI * 60.0 * t) +
                        0.06 * sin(2.0 * PI * 1000.0 * t) +
                        0.04 * sin(2.0 * PI * 8000.0 * t)
                    ).toFloat()
                pcm[frame * 2] = sample
                pcm[frame * 2 + 1] = sample
            }
            dsp.processBlock(pcm, totalFrames)
            assertTrue("Processed PCM must remain finite and bounded", pcm.all { it.isFinite() && abs(it) <= 1.0f })
            return pcm
        }

        val dry = render(bassEnabled = false)
        val boosted = render(bassEnabled = true)
        val vocalDeltaDb = linearToDb(
            measureToneMagnitude(boosted, 1000.0, measureStart) /
                measureToneMagnitude(dry, 1000.0, measureStart),
        )
        val trebleDeltaDb = linearToDb(
            measureToneMagnitude(boosted, 8000.0, measureStart) /
                measureToneMagnitude(dry, 8000.0, measureStart),
        )
        val bassDeltaDb = linearToDb(
            measureToneMagnitude(boosted, 60.0, measureStart) /
                measureToneMagnitude(dry, 60.0, measureStart),
        )

        assertTrue("Bass Boost must raise bass (delta=$bassDeltaDb dB)", bassDeltaDb > 3.0)
        assertTrue("Bass Boost must not duck vocals (delta=$vocalDeltaDb dB)", abs(vocalDeltaDb) < 0.5)
        assertTrue("Bass Boost must not duck treble (delta=$trebleDeltaDb dB)", abs(trebleDeltaDb) < 0.5)
    }

    @Test
    fun `logarithmic frequency sweep 20Hz to 20kHz stays bounded click-free and stable on audio and video`() {
        val totalFrames = SAMPLE_RATE * 2 // 2.0 seconds
        val f0 = 20.0
        val f1 = 20_000.0
        val durationSec = totalFrames.toDouble() / SAMPLE_RATE
        val k = ln(f1 / f0) / durationSec

        fun buildLogSweep(amplitude: Float): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (f in 0 until totalFrames) {
                val t = f.toDouble() / SAMPLE_RATE
                val phase = (2.0 * PI * f0 / k) * (exp(k * t) - 1.0)
                val s = (amplitude * sin(phase)).toFloat()
                buf[f * 2] = s
                buf[f * 2 + 1] = s
            }
            return buf
        }

        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(SAMPLE_RATE, 2)
        engine.prepareVideoAudioDsp(SAMPLE_RATE, 2)
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
                    when {
                        idx <= 2 -> 1400
                        idx == 15 -> -400
                        idx >= 20 -> 600
                        else -> 0
                    }
                },
                bassBoostEnabled = true,
                bassBoostStrength = 900,
                trebleBoostEnabled = true,
                trebleBoostStrength = 700,
            ),
        )

        val audioSweep = buildLogSweep(0.20f)
        val videoSweep = buildLogSweep(0.20f)
        assertTrue(engine.processNativeAudioPcm(audioSweep, totalFrames))
        assertTrue(engine.processVideoAudioPcm(videoSweep, totalFrames))

        var maxDiffBetweenAudioAndVideo = 0f
        var prevAudioL = 0f
        var maxLowMidJump = 0f
        val halfSweepFrame = totalFrames / 2 // 20 Hz .. 632 Hz
        for (f in 0 until totalFrames) {
            val al = audioSweep[f * 2]
            val ar = audioSweep[f * 2 + 1]
            val vl = videoSweep[f * 2]
            assertTrue(al.isFinite() && ar.isFinite() && vl.isFinite())
            assertTrue(abs(al) <= 1.0f && abs(ar) <= 1.0f && abs(vl) <= 1.0f)
            maxDiffBetweenAudioAndVideo = max(maxDiffBetweenAudioAndVideo, abs(al - vl))
            if (f > 0 && f < halfSweepFrame) {
                maxLowMidJump = max(maxLowMidJump, abs(al - prevAudioL))
            }
            prevAudioL = al
        }
        assertTrue("Audio and video DSP pipelines must match on sweep (maxDiff=$maxDiffBetweenAudioAndVideo)", maxDiffBetweenAudioAndVideo < 1.0e-5f)
        assertTrue("Low-to-mid log sweep (20 Hz..632 Hz) must remain smooth without clicks (maxJump=$maxLowMidJump)", maxLowMidJump < 0.15f)

        engine.releaseAll()
    }

    @Test
    fun `unit impulse response decays cleanly and reset clears all filter state`() {
        val frames = 24_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(SAMPLE_RATE, 2)
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx -> if (idx <= 4) 2000 else 0 },
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
                trebleBoostEnabled = true,
                trebleBoostStrength = 800,
            ),
        )
        engine.resetNativeAudioDsp()

        val impulse = FloatArray(frames * 2)
        impulse[0] = 0.5f
        impulse[1] = 0.5f
        assertTrue(engine.processNativeAudioPcm(impulse, frames))

        var earlyEnergy = 0.0
        var lateEnergy = 0.0
        for (f in 0 until frames) {
            val l = impulse[f * 2]
            val r = impulse[f * 2 + 1]
            assertTrue(l.isFinite() && r.isFinite() && abs(l) <= 1.0f && abs(r) <= 1.0f)
            val e = l.toDouble() * l + r.toDouble() * r
            if (f < 2048) earlyEnergy += e
            if (f >= 18_000) lateEnergy += e
        }
        assertTrue("Impulse must excite filter energy (early=$earlyEnergy)", earlyEnergy > 0.05)
        assertTrue("Impulse tail must decay cleanly (late=$lateEnergy, early=$earlyEnergy)", lateEnergy < earlyEnergy * 0.01)

        engine.resetNativeAudioDsp()
        val silenceAfterReset = FloatArray(1024 * 2)
        assertTrue(engine.processNativeAudioPcm(silenceAfterReset, 1024))
        assertTrue(silenceAfterReset.all { it == 0.0f })

        engine.releaseAll()
    }

    @Test
    fun `stereo Left and Right channels remain strictly independent through EQ BassBoost and TrebleBoost`() {
        val frames = 8_192
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(SAMPLE_RATE, 2)
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
                    when {
                        idx <= 2 -> 1200
                        idx == 15 -> 800
                        else -> 0
                    }
                },
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
                trebleBoostEnabled = true,
                trebleBoostStrength = 800,
                reverbEnabled = false,
                stereoControlEnabled = false,
            ),
        )

        // Left-only excitation
        engine.resetNativeAudioDsp()
        val leftOnly = FloatArray(frames * 2)
        for (f in 0 until frames) {
            leftOnly[f * 2] = (0.15 * sin(2.0 * PI * 60.0 * f / SAMPLE_RATE)).toFloat()
        }
        assertTrue(engine.processNativeAudioPcm(leftOnly, frames))
        var maxL = 0f
        var maxR = 0f
        for (f in 0 until frames) {
            maxL = max(maxL, abs(leftOnly[f * 2]))
            maxR = max(maxR, abs(leftOnly[f * 2 + 1]))
        }
        assertTrue("Left channel must be boosted (maxL=$maxL)", maxL > 0.30f)
        assertTrue("Right channel must have zero bleed (maxR=$maxR)", maxR < 1.0e-7f)

        // Right-only excitation
        engine.resetNativeAudioDsp()
        val rightOnly = FloatArray(frames * 2)
        for (f in 0 until frames) {
            rightOnly[f * 2 + 1] = (0.15 * sin(2.0 * PI * 60.0 * f / SAMPLE_RATE)).toFloat()
        }
        assertTrue(engine.processNativeAudioPcm(rightOnly, frames))
        maxL = 0f
        maxR = 0f
        for (f in 0 until frames) {
            maxL = max(maxL, abs(rightOnly[f * 2]))
            maxR = max(maxR, abs(rightOnly[f * 2 + 1]))
        }
        assertTrue("Right channel must be boosted (maxR=$maxR)", maxR > 0.30f)
        assertTrue("Left channel must have zero bleed (maxL=$maxL)", maxL < 1.0e-7f)

        engine.releaseAll()
    }

    private fun measureMidSideRms(buf: FloatArray, startFrame: Int): Pair<Double, Double> {
        var sumMid = 0.0
        var sumSide = 0.0
        var count = 0
        val totalFrames = buf.size / 2
        for (f in startFrame until totalFrames) {
            val l = buf[f * 2].toDouble()
            val r = buf[f * 2 + 1].toDouble()
            val mid = 0.5 * (l + r)
            val side = 0.5 * (l - r)
            sumMid += mid * mid
            sumSide += side * side
            count++
        }
        return if (count == 0) 0.0 to 0.0 else sqrt(sumMid / count) to sqrt(sumSide / count)
    }

    private fun measureStereoCorrelation(buf: FloatArray, startFrame: Int): Double {
        var sumLr = 0.0
        var sumLl = 0.0
        var sumRr = 0.0
        val totalFrames = buf.size / 2
        for (f in startFrame until totalFrames) {
            val l = buf[f * 2].toDouble()
            val r = buf[f * 2 + 1].toDouble()
            sumLr += l * r
            sumLl += l * l
            sumRr += r * r
        }
        val denom = sqrt(sumLl * sumRr)
        return if (denom < 1.0e-12) 0.0 else sumLr / denom
    }


    @Test
    fun `reverb Depth Spread Distance Decay Diffusion and Damping act as real independent acoustic controls`() {
        val burstFrames = 7_200 // 150ms
        val tailFrames = 14_400 // 300ms
        val totalFrames = burstFrames + tailFrames

        data class TailMetrics(
            val midRms: Double,
            val sideRms: Double,
            val crestRatio: Double,
            val centroidFrames: Double,
            val lateToEarlyRatio: Double,
        )

        fun analyzeReverb(
            preset: com.example.core.model.AudioFxReverbPreset = com.example.core.model.AudioFxReverbPreset.MEDIUM_ROOM,
            freqHz: Float = 900.0f,
            depth: Float = 60f,
            spread: Float = 88f,
            distance: Float = 45f,
            decaySec: Float = 1.8f,
            diffusion: Float = 82f,
            damping: Float = 42f,
            wetPercent: Float = 55f,
            useImpulse: Boolean = false,
        ): TailMetrics {
            val dsp = KotlinAudiaDspProcessor(sampleRate = SAMPLE_RATE, channelCount = 2)
            dsp.configureReverbParameters(
                enabled = true,
                preset = preset,
                wetPercent = wetPercent,
                dryPercent = 96f,
                decaySeconds = decaySec,
                dampingPercent = damping,
                spreadPercent = spread,
                distancePercent = distance,
                depthPercent = depth,
                diffusionPercent = diffusion,
            )
            dsp.reset()

            assertEquals(depth, dsp.currentReverbDepthPercent(), 0.01f)
            assertEquals(spread, dsp.currentReverbSpreadPercent(), 0.01f)
            assertEquals(distance, dsp.currentReverbDistancePercent(), 0.01f)
            assertEquals(decaySec, dsp.currentReverbDecaySeconds(), 0.01f)
            assertEquals(diffusion, dsp.currentReverbDiffusionPercent(), 0.01f)
            assertEquals(damping, dsp.currentReverbDampingPercent(), 0.01f)

            val buf = FloatArray(totalFrames * 2)
            if (useImpulse) {
                buf[0] = 0.70f
                buf[1] = 0.55f
            } else {
                for (f in 0 until burstFrames) {
                    val t = f.toDouble() / SAMPLE_RATE
                    val env = if (f < 240) f / 240.0 else if (f > burstFrames - 240) (burstFrames - f) / 240.0 else 1.0
                    val s = (0.32 * env * sin(2.0 * PI * freqHz * t)).toFloat()
                    buf[f * 2] = s
                    buf[f * 2 + 1] = s * 0.90f
                }
            }
            dsp.processBlock(buf, totalFrames)

            val evalStart = if (useImpulse) 960 else burstFrames + 360
            var sumMid = 0.0
            var sumSide = 0.0
            var peakTail = 0.0
            var count = 0
            for (f in evalStart until totalFrames) {
                val l = buf[f * 2].toDouble()
                val r = buf[f * 2 + 1].toDouble()
                assertTrue(l.isFinite() && r.isFinite() && abs(l) <= 1.1 && abs(r) <= 1.1)
                val m = 0.5 * (l + r)
                val sd = 0.5 * (l - r)
                sumMid += m * m
                sumSide += sd * sd
                peakTail = max(peakTail, max(abs(l), abs(r)))
                count++
            }
            val midRms = sqrt(sumMid / count)
            val sideRms = sqrt(sumSide / count)

            var weightedTime = 0.0
            var totalWetE = 0.0
            var earlyE = 0.0
            var lateE = 0.0
            if (useImpulse) {
                // Measure acoustic tail energy distribution beyond initial 4 ms direct dry impulse
                for (f in 192 until totalFrames) {
                    val l = buf[f * 2].toDouble()
                    val r = buf[f * 2 + 1].toDouble()
                    val e = l * l + r * r
                    weightedTime += f * e
                    totalWetE += e
                    if (f < 1680) { // 4..35 ms early-wall zone
                        earlyE += e
                    } else if (f in 2400 until 12_000) { // 50..250 ms late reverberant space
                        lateE += e
                    }
                }
            }
            return TailMetrics(
                midRms = midRms,
                sideRms = sideRms,
                crestRatio = peakTail / max(midRms, 1.0e-7),
                centroidFrames = weightedTime / max(totalWetE, 1.0e-12),
                lateToEarlyRatio = lateE / max(earlyE, 1.0e-12),
            )
        }

        // 1. Depth drives deeper acoustic late energy and front-to-back space
        val depthShallow = analyzeReverb(depth = 5f, spread = 85f, distance = 50f)
        val depthDeep = analyzeReverb(depth = 95f, spread = 85f, distance = 50f)
        assertTrue(
            "Depth must genuinely deepen reverberant space (${depthShallow.midRms} -> ${depthDeep.midRms})",
            depthDeep.midRms > depthShallow.midRms * 1.25,
        )

        // 2. Spread widens stereo reverberant field from 0% centered to 100% immersive
        val spreadZero = analyzeReverb(depth = 75f, spread = 0f, distance = 50f)
        val spreadWide = analyzeReverb(depth = 75f, spread = 100f, distance = 50f)
        assertTrue(
            "Zero Spread must keep wet side near 0 while 100% Spread creates wide stereo ambience (zero=${spreadZero.sideRms}, wide=${spreadWide.sideRms})",
            spreadZero.sideRms < 0.002 && spreadWide.sideRms > 0.025,
        )

        // 3. Distance moves proximity from intimate (0%) to spacious (100%)
        val nearImp = analyzeReverb(
            preset = com.example.core.model.AudioFxReverbPreset.LARGE_ROOM,
            distance = 0f,
            depth = 70f,
            useImpulse = true,
        )
        val farImp = analyzeReverb(
            preset = com.example.core.model.AudioFxReverbPreset.LARGE_ROOM,
            distance = 100f,
            depth = 70f,
            useImpulse = true,
        )
        assertTrue(
            "Distance must shift proximity outward from intimate to spacious (centroid ${nearImp.centroidFrames} -> ${farImp.centroidFrames}, ratio ${nearImp.lateToEarlyRatio} -> ${farImp.lateToEarlyRatio})",
            farImp.centroidFrames > nearImp.centroidFrames + 800.0 && farImp.lateToEarlyRatio > nearImp.lateToEarlyRatio * 1.8,
        )

        // 4. Decay extends RT60 tail naturally
        val shortDecay = analyzeReverb(decaySec = 0.35f)
        val longDecay = analyzeReverb(decaySec = 3.80f)
        assertTrue(
            "Decay must control tail duration cleanly (${shortDecay.midRms} -> ${longDecay.midRms})",
            longDecay.midRms > shortDecay.midRms * 2.5,
        )

        // 5. Diffusion increases reflection density and smooths peak-to-RMS crest factor (eliminates flutter/echoes)
        val sparseDiff = analyzeReverb(diffusion = 5f, useImpulse = true)
        val denseDiff = analyzeReverb(diffusion = 98f, useImpulse = true)
        assertTrue(
            "High Diffusion must smooth peak-to-RMS crest factor vs sparse diffusion (sparse=${sparseDiff.crestRatio}, dense=${denseDiff.crestRatio})",
            denseDiff.crestRatio < sparseDiff.crestRatio,
        )

        // 6. Damping absorbs high frequencies (6.5 kHz) faster than mid frequencies
        val brightAir = analyzeReverb(freqHz = 6500f, damping = 5f, distance = 20f)
        val warmWood = analyzeReverb(freqHz = 6500f, damping = 95f, distance = 20f)
        assertTrue(
            "Damping must smoothly roll off 6.5 kHz HF tail (${brightAir.midRms} -> ${warmWood.midRms})",
            warmWood.midRms < brightAir.midRms * 0.65,
        )
    }

    @Test
    fun `reverb keeps foreground vocals clear bass unmuddied mono compatible and works across audio and video`() {
        val totalFrames = 24_000
        val measureStart = 6_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(SAMPLE_RATE, 2)
        engine.prepareVideoAudioDsp(SAMPLE_RATE, 2)

        // 1. Centered vocal + music mix with Reverb alone: clear foreground vocals, unmuddied 55Hz tail, mono compatibility
        val reverbSettings = AudioFxSettings(
            equalizerEnabled = false,
            reverbEnabled = true,
            reverbPreset = com.example.core.model.AudioFxReverbPreset.LARGE_ROOM,
            reverbSendLevel = 0.70f,
        )
        engine.applySettings(reverbSettings)
        engine.resetNativeAudioDsp()

        val vocalMusic = FloatArray(totalFrames * 2)
        for (f in 0 until totalFrames) {
            val t = f.toDouble() / SAMPLE_RATE
            val bass = 0.22 * sin(2.0 * PI * 55.0 * t)
            val vocal = 0.22 * sin(2.0 * PI * 1100.0 * t) + 0.14 * sin(2.0 * PI * 2400.0 * t)
            val instL = 0.12 * sin(2.0 * PI * 3200.0 * t)
            val instR = 0.12 * sin(2.0 * PI * 4100.0 * t)
            vocalMusic[f * 2] = (bass + vocal + instL).toFloat()
            vocalMusic[f * 2 + 1] = (bass + vocal + instR).toFloat()
        }
        val inVocal1100 = measureToneMagnitude(vocalMusic, 1100.0, measureStart)
        val processedReverb = vocalMusic.copyOf()
        assertTrue(engine.processNativeAudioPcm(processedReverb, totalFrames))

        // Foreground vocal focus & mono-sum non-cancellation check
        val outVocal1100 = measureToneMagnitude(processedReverb, 1100.0, measureStart)
        val monoVocalDeltaDb = linearToDb(outVocal1100 / inVocal1100)
        assertTrue(
            "Foreground vocal band must remain clear and non-hollow (delta=$monoVocalDeltaDb dB)",
            monoVocalDeltaDb > -1.5 && monoVocalDeltaDb < 3.5,
        )

        // Mono sum preservation across speech mix
        val (inMidRms, _) = measureMidSideRms(vocalMusic, measureStart)
        val (outMidRms, outSideRms) = measureMidSideRms(processedReverb, measureStart)
        val monoSumDeltaDb = linearToDb(outMidRms / inMidRms)
        assertTrue("Stereo->Mono folddown must preserve energy cleanly without phase hollowing ($monoSumDeltaDb dB)", monoSumDeltaDb > -1.2)
        assertTrue("Reverb must create natural stereo ambience ($outSideRms)", outSideRms > 0.025)

        // Sub-bass tail containment: 55 Hz burst produces tiny reverb tail compared to 850 Hz burst
        fun measureReverbBurstTail(freqHz: Float): Double {
            engine.resetNativeAudioDsp()
            val frames = 16_800
            val burst = 4_800
            val b = FloatArray(frames * 2)
            for (f in 0 until burst) {
                val s = (0.35 * sin(2.0 * PI * freqHz * f / SAMPLE_RATE)).toFloat()
                b[f * 2] = s
                b[f * 2 + 1] = s
            }
            assertTrue(engine.processNativeAudioPcm(b, frames))
            return measureChannelRms(b, 0, burst + 960)
        }
        val tail55Hz = measureReverbBurstTail(55.0f)
        val tail850Hz = measureReverbBurstTail(850.0f)
        assertTrue(
            "135 Hz HPF must keep 55 Hz bass out of reverb tank (55Hz=$tail55Hz, 850Hz=$tail850Hz)",
            tail55Hz < tail850Hz * 0.28,
        )

        // 2. Reverb + BassBoost + TrebleBoost + EQ simultaneously across Audio and Video playback
        val fullChainSettings = AudioFxSettings(
            equalizerEnabled = true,
            eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
                when {
                    idx <= 2 -> 900
                    idx == 9 -> 200
                    else -> 0
                }
            },
            bassBoostEnabled = true,
            bassBoostStrength = 600,
            trebleBoostEnabled = true,
            trebleBoostStrength = 400,
            reverbEnabled = true,
            reverbPreset = com.example.core.model.AudioFxReverbPreset.MEDIUM_HALL,
            reverbSendLevel = 0.65f,
        )
        engine.applySettings(fullChainSettings)
        engine.resetNativeAudioDsp()
        engine.resetVideoAudioDsp()

        val audioMix = vocalMusic.copyOf()
        val videoMix = vocalMusic.copyOf()
        assertTrue(engine.processNativeAudioPcm(audioMix, totalFrames))
        assertTrue(engine.processVideoAudioPcm(videoMix, totalFrames))

        var maxAudioVideoDiff = 0f
        for (i in audioMix.indices) {
            val a = audioMix[i]
            val v = videoMix[i]
            assertTrue(a.isFinite() && abs(a) <= 1.0f && v.isFinite() && abs(v) <= 1.0f)
            maxAudioVideoDiff = max(maxAudioVideoDiff, abs(a - v))
        }
        assertTrue("Audio & Video pipelines with Reverb must match identically ($maxAudioVideoDiff)", maxAudioVideoDiff < 1.0e-5f)

        val (_, fullSideRms) = measureMidSideRms(audioMix, measureStart)
        assertTrue("Reverb must deliver immersive stereo ambience ($fullSideRms)", fullSideRms > 0.025)

        // 3. Sweeping all 6 Reverb params live + toggling stays click-free
        val dspDirect = KotlinAudiaDspProcessor(sampleRate = SAMPLE_RATE, channelCount = 2)
        var prevL = 0f
        var maxJump = 0f
        var sampleIdx = 0
        for (step in 0 until 24) {
            val frac = step / 23f
            dspDirect.configureReverbParameters(
                enabled = step < 20,
                preset = com.example.core.model.AudioFxReverbPreset.MEDIUM_HALL,
                wetPercent = 20f + frac * 50f,
                dryPercent = 96f,
                decaySeconds = 0.6f + frac * 3.0f,
                dampingPercent = 15f + frac * 70f,
                spreadPercent = frac * 100f,
                distancePercent = frac * 100f,
                depthPercent = frac * 100f,
                diffusionPercent = 15f + frac * 80f,
            )
            val blk = FloatArray(256 * 2)
            for (f in 0 until 256) {
                val s = (0.28 * sin(2.0 * PI * 440.0 * (sampleIdx++) / SAMPLE_RATE)).toFloat()
                blk[f * 2] = s
                blk[f * 2 + 1] = s * 0.9f
            }
            dspDirect.processBlock(blk, 256)
            for (f in 0 until 256) {
                val l = blk[f * 2]
                assertTrue(l.isFinite() && abs(l) <= 1.1f)
                if (step > 0 || f > 0) {
                    maxJump = max(maxJump, abs(l - prevL))
                }
                prevL = l
            }
        }
        assertTrue("Live sweep of Depth/Spread/Distance/Decay/Diffusion/Damping must be clickless ($maxJump)", maxJump < 0.08f)

        engine.releaseAll()
    }
}
