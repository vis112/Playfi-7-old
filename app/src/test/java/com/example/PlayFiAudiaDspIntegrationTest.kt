package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.audia.dsp.AudiaDSP
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.playback.PlayFiDspEngine
import com.example.feature.home.PlayFiLibraryViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiAudiaDspIntegrationTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        Robolectric.setupContentProvider(FakeMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    @Test
    fun `viewmodel exposes 15-band AudiaDSP scale and persists all 6 module controls plus mono mode`() {
        val expectedLabels = listOf(
            "25Hz", "40Hz", "63Hz", "100Hz", "160Hz",
            "250Hz", "400Hz", "630Hz", "1kHz", "1.6kHz",
            "2.5kHz", "4kHz", "6.3kHz", "10kHz", "16kHz",
        )
        val vm = PlayFiLibraryViewModel(app)
        val initial = vm.uiState.value

        assertEquals(15, AudiaDSP.EQ_BAND_COUNT)
        assertEquals(15, initial.eqBandLabels.size)
        assertEquals(expectedLabels, initial.eqBandLabels)
        assertEquals(-2000, initial.eqMinLevelMb)
        assertEquals(2000, initial.eqMaxLevelMb)
        assertEquals(15, initial.audioFxSettings.eqBandLevelsMb.size)

        vm.selectAudioFxPreset(AudioFxPreset.BASS_BOOST)
        assertEquals(15, vm.uiState.value.audioFxSettings.eqBandLevelsMb.size)

        for (band in 0 until 15) {
            vm.setEqualizerBandLevel(band, 2000)
            assertEquals(2000, vm.uiState.value.audioFxSettings.eqBandLevelsMb[band])
            vm.setEqualizerBandLevel(band, -2000)
            assertEquals(-2000, vm.uiState.value.audioFxSettings.eqBandLevelsMb[band])
        }

        for (band in 0 until 15) vm.setEqualizerBandLevel(band, 2000)
        assertTrue(vm.uiState.value.audioFxSettings.eqBandLevelsMb.all { it == 2000 })
        for (band in 0 until 15) vm.setEqualizerBandLevel(band, -2000)
        assertTrue(vm.uiState.value.audioFxSettings.eqBandLevelsMb.all { it == -2000 })

        vm.setEqualizerBandLevel(9, 1250)
        vm.setBassBoostStrength(780)
        vm.setTrebleBoostStrength(640)
        vm.setStereoBalance(-0.45f)
        vm.setStereoVolumeScale(0.85f)
        vm.setStereoMonoMode(true)
        vm.selectReverbPreset(AudioFxReverbPreset.LARGE_HALL)
        vm.setReverbSendLevel(0.72f)

        val updated = vm.uiState.value.audioFxSettings
        assertEquals(AudioFxPreset.CUSTOM, updated.equalizerPreset)
        assertEquals(1250, updated.eqBandLevelsMb[9])
        assertTrue(updated.bassBoostEnabled)
        assertEquals(780, updated.bassBoostStrength)
        assertTrue(updated.trebleBoostEnabled)
        assertEquals(640, updated.trebleBoostStrength)
        assertTrue(updated.stereoControlEnabled)
        assertEquals(-0.45f, updated.stereoBalance, 0.001f)
        assertEquals(0.85f, updated.stereoVolumeScale, 0.001f)
        assertTrue(updated.stereoMonoMode)
        assertTrue(updated.reverbEnabled)
        assertEquals(AudioFxReverbPreset.LARGE_HALL, updated.reverbPreset)
        assertEquals(0.72f, updated.reverbSendLevel, 0.001f)
        assertEquals(5, updated.activeModuleCount)

        assertEquals(AudiaDSP.EQ_BAND_COUNT, AudiaDSP.EQ_DEFAULT_Q_VALUES.size)

        val reloaded = DeviceMediaRepository(app).getAudioFxSettings()
        assertEquals(updated, reloaded)
    }

    @Test
    fun `all effects disabled leaves playback pipeline active without errors`() {
        val vm = PlayFiLibraryViewModel(app)
        vm.setEqualizerEnabled(false)
        vm.setBassBoostEnabled(false)
        vm.setTrebleBoostEnabled(false)
        vm.setStereoControlEnabled(false)
        vm.setReverbEnabled(false)

        val disabled = vm.uiState.value.audioFxSettings
        assertEquals(0, disabled.activeModuleCount)
        assertFalse(disabled.equalizerEnabled)

        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = 48000, channelCount = 2)
        engine.applySettings(AudioFxSettings(equalizerEnabled = false))
        val pcm = floatArrayOf(0.25f, -0.25f, 0.5f, -0.5f)
        assertTrue(engine.processNativeAudioPcm(pcm, 2))
        engine.releaseAll()
    }

    @Test
    fun `AudioFxScreen renders compact 15-band horizontal EQ with -20dB to +20dB numerical gain readouts mono switch and protection badge`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("home_audiofx_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("home_audiofx_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audiofx_eq_horizontal_rack").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_eq_band_0")
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.SetProgress) { action ->
                    action(2000f)
                }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("+20dB").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("-20 dB  |  0 dB  |  +20 dB").performScrollTo().assertIsDisplayed()

            for (band in 0 until 15) {
                composeRule.onNodeWithTag("audiofx_eq_band_$band")
                    .performScrollTo()
                    .assertIsDisplayed()
            }
            composeRule.onNodeWithTag("audiofx_eq_band_22")
                .performSemanticsAction(SemanticsActions.SetProgress) { action ->
                    action(-2000f)
                }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("-20dB").performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_switch_stereo"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_mono_mode")
                .performScrollTo()
                .assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_output_protection_badge"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_output_protection_badge").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_switch_bass"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_bass")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `all 6 AudioFX modules process smoothly without cracking or clipping during live changes and max boost stacking`() {
        val sampleRate = 48_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.prepareVideoAudioDsp(sampleRate = sampleRate, channelCount = 2)

        val blockFrames = 512
        var phase = 0.0
        val freqHz = 440.0
        val step = 2.0 * PI * freqHz / sampleRate
        fun nextSineBlock(amplitude: Float = 0.45f): FloatArray {
            val out = FloatArray(blockFrames * 2)
            for (f in 0 until blockFrames) {
                val s = (amplitude * sin(phase)).toFloat()
                out[f * 2] = s
                out[f * 2 + 1] = s * 0.8f
                phase += step
            }
            return out
        }

        // 1. Verify Stereo balance & Mono mode
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = false,
                stereoControlEnabled = true,
                stereoBalance = -1.0f,
                stereoVolumeScale = 1.0f,
            ),
        )
        repeat(8) { engine.processNativeAudioPcm(nextSineBlock(), blockFrames) }
        val leftOnlyBuf = nextSineBlock()
        assertTrue(engine.processNativeAudioPcm(leftOnlyBuf, blockFrames))
        var rightAbsSum = 0.0
        var leftAbsSum = 0.0
        for (f in 0 until blockFrames) {
            leftAbsSum += abs(leftOnlyBuf[f * 2].toDouble())
            rightAbsSum += abs(leftOnlyBuf[f * 2 + 1].toDouble())
        }
        assertTrue("Full left balance should strongly favor left channel", leftAbsSum > rightAbsSum * 10.0)

        // 2. Verify live toggling & Reverb preset swaps with zero large sample-to-sample step clicks
        val stages = listOf(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it < 5) 1200 else 600 },
                bassBoostEnabled = true,
                bassBoostStrength = 850,
                trebleBoostEnabled = true,
                trebleBoostStrength = 700,
                reverbEnabled = true,
                reverbPreset = AudioFxReverbPreset.SMALL_ROOM,
                reverbSendLevel = 0.65f,
                stereoControlEnabled = true,
                stereoVolumeScale = 1.0f,
            ),
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { -1200 },
                bassBoostEnabled = true,
                bassBoostStrength = 600,
                trebleBoostEnabled = false,
                reverbEnabled = true,
                reverbPreset = AudioFxReverbPreset.LARGE_HALL,
                reverbSendLevel = 0.85f,
            ),
            AudioFxSettings(
                equalizerEnabled = false,
                reverbEnabled = false,
            ),
        )

        engine.resetNativeAudioDsp()
        phase = 0.0
        var prevL = 0f
        var prevR = 0f
        var isFirstFrame = true
        for (stage in stages) {
            engine.applySettings(stage)
            repeat(6) {
                val pcm = nextSineBlock(amplitude = 0.25f)
                assertTrue(engine.processNativeAudioPcm(pcm, blockFrames))
                for (f in 0 until blockFrames) {
                    val l = pcm[f * 2]
                    val r = pcm[f * 2 + 1]
                    assertTrue(
                        "Sample must stay finite and unclipped [-1, 1]",
                        l.isFinite() && r.isFinite() && abs(l) <= 1.0f && abs(r) <= 1.0f,
                    )
                    if (isFirstFrame) {
                        isFirstFrame = false
                    } else {
                        val deltaL = abs(l - prevL)
                        val deltaR = abs(r - prevR)
                        assertTrue("Detected sudden click discontinuity in left channel: $deltaL", deltaL < 0.25f)
                        assertTrue("Detected sudden click discontinuity in right channel: $deltaR", deltaR < 0.25f)
                    }
                    prevL = l
                    prevR = r
                }
            }
        }

        // 3. Verify both Audio and Video DSP pipelines bound extreme simultaneous max boosts cleanly within [-1, 1]
        val extremeMaxBoost = AudioFxSettings(
            equalizerEnabled = true,
            eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { 2000 },
            bassBoostEnabled = true,
            bassBoostStrength = 1000,
            trebleBoostEnabled = true,
            trebleBoostStrength = 1000,
            reverbEnabled = true,
            reverbPreset = AudioFxReverbPreset.PLATE,
            reverbSendLevel = 1.0f,
            stereoControlEnabled = true,
            stereoVolumeScale = 1.0f,
        )
        engine.applySettings(extremeMaxBoost)
        val audioMaxPcm = nextSineBlock(amplitude = 0.85f)
        val videoMaxPcm = nextSineBlock(amplitude = 0.85f)
        assertTrue(engine.processNativeAudioPcm(audioMaxPcm, blockFrames))
        assertTrue(engine.processVideoAudioPcm(videoMaxPcm, blockFrames))
        assertTrue(audioMaxPcm.all { it.isFinite() && abs(it) <= 1.0f })
        assertTrue(videoMaxPcm.all { it.isFinite() && abs(it) <= 1.0f })

        engine.releaseAll()
    }

    @Test
    fun `low frequency EQ and Bass Boost deliver high volume bass RMS without ducking vocals`() {
        val sampleRate = 48_000
        val totalFrames = 4800 // 100 ms -> integer cycles of 60 Hz (6 cycles), 100 Hz (10 cycles), 1000 Hz (100 cycles)
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)

        fun generateCompositeMix(): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (f in 0 until totalFrames) {
                val t = f.toDouble() / sampleRate
                // Realistic hot music mix: 60 Hz sub-bass + 100 Hz kick punch + 1 kHz vocal/lead
                val bass = 0.20 * sin(2.0 * PI * 60.0 * t) + 0.15 * sin(2.0 * PI * 100.0 * t)
                val vocal = 0.45 * sin(2.0 * PI * 1000.0 * t)
                val sample = (bass + vocal).toFloat()
                buf[f * 2] = sample
                buf[f * 2 + 1] = sample
            }
            return buf
        }

        // Measure steady-state (second 50 ms = frames 2400..4799) DFT amplitude at a target frequency
        fun measureToneAmplitude(buf: FloatArray, freqHz: Double): Double {
            val startFrame = 2400
            val count = totalFrames - startFrame
            var sumSin = 0.0
            var sumCos = 0.0
            for (f in startFrame until totalFrames) {
                val angle = 2.0 * PI * freqHz * f / sampleRate
                val s = buf[f * 2].toDouble()
                sumSin += s * sin(angle)
                sumCos += s * kotlin.math.cos(angle)
            }
            return (2.0 / count) * sqrt(sumSin * sumSin + sumCos * sumCos)
        }

        fun measureLowBandRms(buf: FloatArray): Double {
            // Measure pure bass fundamental RMS (60 Hz + 100 Hz) without counting harmonic distortion
            val amps = listOf(60.0, 100.0).map { measureToneAmplitude(buf, it) }
            return sqrt(amps.sumOf { it * it } * 0.5)
        }

        // 1. Flat baseline
        engine.applySettings(AudioFxSettings(equalizerEnabled = false, bassBoostEnabled = false))
        val flatBuf = generateCompositeMix()
        assertTrue(engine.processNativeAudioPcm(flatBuf, totalFrames))
        val flatBassRms = measureLowBandRms(flatBuf)
        val flat60Amp = measureToneAmplitude(flatBuf, 60.0)
        val flatVocalAmp = measureToneAmplitude(flatBuf, 1000.0)

        // 2. Low-frequency EQ boost (+20 dB across 20..150 Hz)
        engine.resetNativeAudioDsp()
        val lowEqBands = List(AudiaDSP.EQ_BAND_COUNT) { idx -> if (idx <= 6) 2000 else 0 }
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = lowEqBands,
                bassBoostEnabled = false,
            ),
        )
        val lowEqBuf = generateCompositeMix()
        assertTrue(engine.processNativeAudioPcm(lowEqBuf, totalFrames))
        val lowEqBassRms = measureLowBandRms(lowEqBuf)
        val lowEqVocalAmp = measureToneAmplitude(lowEqBuf, 1000.0)
        val lowEq180Buzz = measureToneAmplitude(lowEqBuf, 180.0)
        assertTrue(
            "Low-frequency EQ boost should substantially raise bass RMS (flat=$flatBassRms, boosted=$lowEqBassRms)",
            lowEqBassRms > flatBassRms * 1.95,
        )
        assertTrue(
            "Low-frequency EQ boost must not generate 180Hz midrange harmonic buzz (buzz=$lowEq180Buzz)",
            lowEq180Buzz < 0.02,
        )
        assertTrue(
            "Low-frequency EQ boost must not duck 1 kHz vocals (flat=$flatVocalAmp, boosted=$lowEqVocalAmp)",
            lowEqVocalAmp > flatVocalAmp * 0.68,
        )
        assertTrue(lowEqBuf.all { it.isFinite() && abs(it) <= 1.0f })

        // 3. Bass Boost (100%)
        engine.resetNativeAudioDsp()
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = false,
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
            ),
        )
        val bassBoostBuf = generateCompositeMix()
        assertTrue(engine.processNativeAudioPcm(bassBoostBuf, totalFrames))
        val bassBoost60Amp = measureToneAmplitude(bassBoostBuf, 60.0)
        val bassBoostVocalAmp = measureToneAmplitude(bassBoostBuf, 1000.0)
        val bassBoost180Buzz = measureToneAmplitude(bassBoostBuf, 180.0)
        assertTrue(
            "Bass Boost 100% should strongly amplify 60Hz sub-bass (flat=$flat60Amp, boosted=$bassBoost60Amp)",
            bassBoost60Amp > flat60Amp * 2.1,
        )
        assertTrue(
            "Bass Boost 100% must not generate 180Hz midrange harmonic buzz (buzz=$bassBoost180Buzz)",
            bassBoost180Buzz < 0.02,
        )
        assertTrue(
            "Bass Boost 100% must not duck 1 kHz vocals (flat=$flatVocalAmp, boosted=$bassBoostVocalAmp)",
            bassBoostVocalAmp > flatVocalAmp * 0.72,
        )
        assertTrue(bassBoostBuf.all { it.isFinite() && abs(it) <= 1.0f })

        // 4. Combined Low-frequency EQ + Bass Boost
        engine.resetNativeAudioDsp()
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = lowEqBands,
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
            ),
        )
        val combinedBuf = generateCompositeMix()
        assertTrue(engine.processNativeAudioPcm(combinedBuf, totalFrames))
        val combinedBassRms = measureLowBandRms(combinedBuf)
        val combinedVocalAmp = measureToneAmplitude(combinedBuf, 1000.0)
        val combined180Buzz = measureToneAmplitude(combinedBuf, 180.0)
        assertTrue(
            "Combined Low EQ + Bass Boost should deliver high-volume bass RMS (flat=$flatBassRms, combined=$combinedBassRms)",
            combinedBassRms > flatBassRms * 1.95,
        )
        assertTrue(
            "Combined Low EQ + Bass Boost must not generate 180Hz mid buzz (buzz=$combined180Buzz)",
            combined180Buzz < 0.02,
        )
        assertTrue(
            "Combined Low EQ + Bass Boost must preserve vocal clarity (flat=$flatVocalAmp, combined=$combinedVocalAmp)",
            combinedVocalAmp > flatVocalAmp * 0.68,
        )
        assertTrue(combinedBuf.all { it.isFinite() && abs(it) <= 1.0f })

        engine.releaseAll()
    }

    @Test
    fun `rapid live sweeps across all 6 AudioFX controls stay click-free and within real-time CPU budget`() {
        val sampleRate = 48_000
        val blockFrames = 512
        val totalBlocks = 188 // ~2.0 seconds of stereo 48 kHz audio
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.prepareVideoAudioDsp(sampleRate = sampleRate, channelCount = 2)

        var phase = 0.0
        val phaseStep = 2.0 * PI * 320.0 / sampleRate
        val audioBuf = FloatArray(blockFrames * 2)
        val videoBuf = FloatArray(blockFrames * 2)

        // Warm up JIT / initial allocations
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                bassBoostEnabled = true,
                trebleBoostEnabled = true,
                stereoControlEnabled = true,
                reverbEnabled = true,
            ),
        )
        repeat(8) {
            for (f in 0 until blockFrames) {
                val s = (0.3f * sin(phase)).toFloat()
                audioBuf[f * 2] = s
                audioBuf[f * 2 + 1] = s
                videoBuf[f * 2] = s
                videoBuf[f * 2 + 1] = s
                phase += phaseStep
            }
            assertTrue(engine.processNativeAudioPcm(audioBuf, blockFrames))
            assertTrue(engine.processVideoAudioPcm(videoBuf, blockFrames))
        }

        val reverbPresets = AudioFxReverbPreset.entries
        var prevAudioL = 0f
        var prevAudioR = 0f
        var prevVideoL = 0f
        var prevVideoR = 0f
        var isFirst = true

        val startNanos = System.nanoTime()
        for (block in 0 until totalBlocks) {
            val t = block.toFloat() / (totalBlocks - 1)
            val eqLevel = ((-2000) + (4000f * t)).toInt()
            val flipHalf = block % 32 < 24
            val settings = AudioFxSettings(
                equalizerEnabled = block % 48 < 40,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
                    val sign = if ((idx + block) % 2 == 0) 1 else -1
                    (eqLevel * sign).coerceIn(-2000, 2000)
                },
                bassBoostEnabled = flipHalf,
                bassBoostStrength = (1000f * t).toInt().coerceIn(0, 1000),
                trebleBoostEnabled = block % 24 < 18,
                trebleBoostStrength = (1000f * (1f - t)).toInt().coerceIn(0, 1000),
                stereoControlEnabled = true,
                stereoBalance = -1f + 2f * t,
                stereoVolumeScale = 0.7f + 0.3f * t,
                stereoMonoMode = block % 40 in 20..25,
                reverbEnabled = block % 30 < 24,
                reverbPreset = reverbPresets[block % reverbPresets.size],
                reverbSendLevel = 0.2f + 0.8f * t,
            )
            engine.applySettings(settings)

            for (f in 0 until blockFrames) {
                val s = (0.28f * sin(phase)).toFloat()
                audioBuf[f * 2] = s
                audioBuf[f * 2 + 1] = s * 0.9f
                videoBuf[f * 2] = s
                videoBuf[f * 2 + 1] = s * 0.9f
                phase += phaseStep
            }

            assertTrue(engine.processNativeAudioPcm(audioBuf, blockFrames))
            assertTrue(engine.processVideoAudioPcm(videoBuf, blockFrames))

            for (f in 0 until blockFrames) {
                val al = audioBuf[f * 2]
                val ar = audioBuf[f * 2 + 1]
                val vl = videoBuf[f * 2]
                val vr = videoBuf[f * 2 + 1]
                assertTrue(
                    "All processed audio/video samples must remain finite and unclipped",
                    al.isFinite() && ar.isFinite() && vl.isFinite() && vr.isFinite() &&
                        abs(al) <= 1.0f && abs(ar) <= 1.0f && abs(vl) <= 1.0f && abs(vr) <= 1.0f,
                )
                if (isFirst) {
                    isFirst = false
                } else {
                    val dAudioL = abs(al - prevAudioL)
                    val dAudioR = abs(ar - prevAudioR)
                    val dVideoL = abs(vl - prevVideoL)
                    val dVideoR = abs(vr - prevVideoR)
                    assertTrue("Audio L discontinuity ($dAudioL) at block $block frame $f", dAudioL < 0.35f)
                    assertTrue("Audio R discontinuity ($dAudioR) at block $block frame $f", dAudioR < 0.35f)
                    assertTrue("Video L discontinuity ($dVideoL) at block $block frame $f", dVideoL < 0.35f)
                    assertTrue("Video R discontinuity ($dVideoR) at block $block frame $f", dVideoR < 0.35f)
                }
                prevAudioL = al
                prevAudioR = ar
                prevVideoL = vl
                prevVideoR = vr
            }
        }
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0
        // Dual 2.0s pipelines (4.0s total stereo audio) with per-block full FX sweeps must finish well under real-time
        assertTrue("Dual-stream AudioFX sweep exceeded real-time budget: ${elapsedMs}ms", elapsedMs < 2000.0)

        engine.releaseAll()
    }

    @Test
    fun `continuous Fx drag defers disk persistence until release while updating live UI state immediately`() {
        val vm = PlayFiLibraryViewModel(app)
        val repo = DeviceMediaRepository(app)

        vm.setBassBoostStrength(250)
        assertEquals(250, repo.getAudioFxSettings().bassBoostStrength)

        vm.setContinuousFxEditActive(true)
        vm.setBassBoostStrength(790)
        vm.setEqualizerBandLevel(1, 1300)

        // UI & DSP state must update immediately during drag
        assertEquals(790, vm.uiState.value.audioFxSettings.bassBoostStrength)
        assertEquals(1300, vm.uiState.value.audioFxSettings.eqBandLevelsMb[1])
        // SharedPreferences write is deferred while drag is active
        assertEquals(250, repo.getAudioFxSettings().bassBoostStrength)

        // Ending continuous gesture flushes the latest settings synchronously
        vm.setContinuousFxEditActive(false)
        val flushed = repo.getAudioFxSettings()
        assertEquals(790, flushed.bassBoostStrength)
        assertEquals(1300, flushed.eqBandLevelsMb[1])
    }

    @Test
    fun `Bass Boost amplifies 20Hz to 60Hz sub-bass on audio and video PCM while keeping mid frequencies near unity`() {
        val sampleRate = 48_000
        val totalFrames = 9_600 // 200 ms: tail 100 ms has integer cycles for 20Hz, 40Hz, 60Hz, 250Hz, 1kHz

        fun generateStereoTone(freqHz: Float, amplitude: Float): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (f in 0 until totalFrames) {
                val s = (amplitude * sin(2.0 * PI * freqHz * f / sampleRate)).toFloat()
                buf[f * 2] = s
                buf[f * 2 + 1] = s
            }
            return buf
        }

        fun tailRms(buf: FloatArray): Double {
            var sumSq = 0.0
            val start = (totalFrames / 2) * 2
            val count = buf.size - start
            for (i in start until buf.size) {
                val v = buf[i].toDouble()
                sumSq += v * v
            }
            return sqrt(sumSq / count)
        }

        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.prepareVideoAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = false,
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
            ),
        )

        val amplitude = 0.08f
        val targetBassFreqs = listOf(20f, 40f, 60f)
        for (freq in targetBassFreqs) {
            engine.resetNativeAudioDsp()
            val audioBuf = generateStereoTone(freq, amplitude)
            val videoBuf = generateStereoTone(freq, amplitude)
            val inputRms = tailRms(audioBuf)

            assertTrue(engine.processNativeAudioPcm(audioBuf, totalFrames))
            assertTrue(engine.processVideoAudioPcm(videoBuf, totalFrames))

            val audioRatio = tailRms(audioBuf) / inputRms
            val videoRatio = tailRms(videoBuf) / inputRms
            assertTrue(
                "Bass Boost must strongly amplify ${freq.toInt()}Hz on audio (ratio=$audioRatio)",
                audioRatio > 2.4,
            )
            assertTrue(
                "Bass Boost must strongly amplify ${freq.toInt()}Hz on video (ratio=$videoRatio)",
                videoRatio > 2.4,
            )
            assertTrue(audioBuf.all { it.isFinite() && abs(it) <= 1.0f })
            assertTrue(videoBuf.all { it.isFinite() && abs(it) <= 1.0f })
        }

        // Verify minimal bleed above the 20Hz-60Hz target band (250Hz & 1kHz stay near unity)
        for (midFreq in listOf(250f, 1_000f)) {
            engine.resetNativeAudioDsp()
            val midBuf = generateStereoTone(midFreq, amplitude)
            val inputRms = tailRms(midBuf)
            assertTrue(engine.processNativeAudioPcm(midBuf, totalFrames))
            val ratio = tailRms(midBuf) / inputRms
            assertTrue(
                "Bass Boost should keep ${midFreq.toInt()}Hz near unity (ratio=$ratio)",
                ratio in 0.90..1.18,
            )
        }

        engine.releaseAll()
    }

    @Test
    fun `Treble Boost amplifies 5kHz to 20kHz high frequencies on audio and video PCM while keeping 1kHz near unity`() {
        val sampleRate = 48_000
        val totalFrames = 4_800 // 100 ms: tail 50 ms has integer cycles for 1kHz, 5kHz, 10kHz, 15kHz, 20kHz

        fun generateStereoTone(freqHz: Float, amplitude: Float): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (f in 0 until totalFrames) {
                val s = (amplitude * sin(2.0 * PI * freqHz * f / sampleRate)).toFloat()
                buf[f * 2] = s
                buf[f * 2 + 1] = s
            }
            return buf
        }

        fun tailRms(buf: FloatArray): Double {
            var sumSq = 0.0
            val start = (totalFrames / 2) * 2
            val count = buf.size - start
            for (i in start until buf.size) {
                val v = buf[i].toDouble()
                sumSq += v * v
            }
            return sqrt(sumSq / count)
        }

        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.prepareVideoAudioDsp(sampleRate = sampleRate, channelCount = 2)
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = false,
                trebleBoostEnabled = true,
                trebleBoostStrength = 1000,
            ),
        )

        val amplitude = 0.08f
        val targetTrebleFreqs = listOf(5_000f, 10_000f, 15_000f, 20_000f)
        for (freq in targetTrebleFreqs) {
            engine.resetNativeAudioDsp()
            val audioBuf = generateStereoTone(freq, amplitude)
            val videoBuf = generateStereoTone(freq, amplitude)
            val inputRms = tailRms(audioBuf)

            assertTrue(engine.processNativeAudioPcm(audioBuf, totalFrames))
            assertTrue(engine.processVideoAudioPcm(videoBuf, totalFrames))

            val audioRatio = tailRms(audioBuf) / inputRms
            val videoRatio = tailRms(videoBuf) / inputRms
            assertTrue(
                "Treble Boost must strongly amplify ${freq.toInt()}Hz on audio (ratio=$audioRatio)",
                audioRatio > 1.8,
            )
            assertTrue(
                "Treble Boost must strongly amplify ${freq.toInt()}Hz on video (ratio=$videoRatio)",
                videoRatio > 1.8,
            )
            assertTrue(audioBuf.all { it.isFinite() && abs(it) <= 1.0f })
            assertTrue(videoBuf.all { it.isFinite() && abs(it) <= 1.0f })
        }

        // Verify 1kHz midrange stays near unity (no mid/harshness coloration)
        engine.resetNativeAudioDsp()
        val midBuf = generateStereoTone(1_000f, amplitude)
        val inputMidRms = tailRms(midBuf)
        assertTrue(engine.processNativeAudioPcm(midBuf, totalFrames))
        val midRatio = tailRms(midBuf) / inputMidRms
        assertTrue(
            "Treble Boost should keep 1kHz midrange near unity (ratio=$midRatio)",
            midRatio in 0.92..1.12,
        )

        engine.releaseAll()
    }

    @Test
    fun `hot mastered mix keeps strong low-frequency EQ and Bass Boost headroom without choking`() {
        val sampleRate = 48_000
        val totalFrames = 4800
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)

        fun generateHotMix(): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (f in 0 until totalFrames) {
                val t = f.toDouble() / sampleRate
                // Hot track: strong vocal/highs (0.55) alongside 40 Hz + 60 Hz bass (0.30)
                val s = (0.15 * sin(2.0 * PI * 40.0 * t) +
                    0.15 * sin(2.0 * PI * 60.0 * t) +
                    0.55 * sin(2.0 * PI * 1000.0 * t)).toFloat()
                buf[f * 2] = s
                buf[f * 2 + 1] = s
            }
            return buf
        }

        fun measureFreq(buf: FloatArray, freqHz: Double): Double {
            val start = 2400
            val count = totalFrames - start
            var sumSin = 0.0
            var sumCos = 0.0
            for (f in start until totalFrames) {
                val angle = 2.0 * PI * freqHz * f / sampleRate
                val v = buf[f * 2].toDouble()
                sumSin += v * sin(angle)
                sumCos += v * kotlin.math.cos(angle)
            }
            return (2.0 / count) * sqrt(sumSin * sumSin + sumCos * sumCos)
        }

        engine.applySettings(AudioFxSettings(equalizerEnabled = false, bassBoostEnabled = false))
        val flat = generateHotMix()
        assertTrue(engine.processNativeAudioPcm(flat, totalFrames))
        val flatLow = sqrt(
            listOf(40.0, 60.0).sumOf { f ->
                val a = measureFreq(flat, f)
                a * a
            } * 0.5,
        )

        engine.resetNativeAudioDsp()
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx -> if (idx <= 4) 2000 else 0 },
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
            ),
        )
        val hotBoosted = generateHotMix()
        assertTrue(engine.processNativeAudioPcm(hotBoosted, totalFrames))
        val boostedLow = sqrt(
            listOf(40.0, 60.0).sumOf { f ->
                val a = measureFreq(hotBoosted, f)
                a * a
            } * 0.5,
        )
        val midBuzz180 = measureFreq(hotBoosted, 180.0)
        val midBuzz240 = measureFreq(hotBoosted, 240.0)
        assertTrue(
            "Hot track 40Hz+60Hz sub-bass fundamental must boost substantially (flat=$flatLow, boosted=$boostedLow)",
            boostedLow > flatLow * 1.9,
        )
        assertTrue(
            "Hot track bass must stay clean without 180Hz/240Hz midrange buzz (180Hz=$midBuzz180, 240Hz=$midBuzz240)",
            midBuzz180 < 0.025 && midBuzz240 < 0.025,
        )
        assertTrue(hotBoosted.all { it.isFinite() && abs(it) <= 1.0f })

        engine.releaseAll()
    }

    @Test
    fun `reverb delivers clearly audible wet tail across all presets without cracking or exceeding real-time budget`() {
        val sampleRate = 48_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)

        // 1. Measure decaying wet tail after a 150ms 650Hz+2.4kHz stereo tone burst at default 65% send
        val burstFrames = 7_200 // 150ms
        val tailFrames = 14_400 // 300ms silence to measure pure reverb tail
        for (preset in AudioFxReverbPreset.entries) {
            engine.resetNativeAudioDsp()
            engine.applySettings(
                AudioFxSettings(
                    equalizerEnabled = false,
                    reverbEnabled = true,
                    reverbPreset = preset,
                    reverbSendLevel = 0.65f,
                ),
            )
            val burst = FloatArray(burstFrames * 2)
            for (f in 0 until burstFrames) {
                val t = f.toDouble() / sampleRate
                val s = (0.35 * sin(2.0 * PI * 650.0 * t) + 0.20 * sin(2.0 * PI * 2400.0 * t)).toFloat()
                burst[f * 2] = s
                burst[f * 2 + 1] = s
            }
            assertTrue(engine.processNativeAudioPcm(burst, burstFrames))

            val tailBuf = FloatArray(tailFrames * 2) // initially silent
            assertTrue(engine.processNativeAudioPcm(tailBuf, tailFrames))

            var sumSq = 0.0
            for (s in tailBuf) {
                assertTrue(s.isFinite() && abs(s) <= 1.0f)
                sumSq += s.toDouble() * s.toDouble()
            }
            val tailRms = sqrt(sumSq / tailBuf.size)
            assertTrue(
                "Reverb preset $preset at default 65% must produce clearly audible wet tail (rms=$tailRms)",
                tailRms > 0.035,
            )
        }

        // 2. Preset transitions at 100% send stay click-free and within fast real-time CPU budget
        val blockFrames = 512
        var phase = 0.0
        val step = 2.0 * PI * 220.0 / sampleRate
        val buf = FloatArray(blockFrames * 2)
        var prevL = 0f
        var prevR = 0f
        var first = true

        val startNs = System.nanoTime()
        for (preset in AudioFxReverbPreset.entries) {
            engine.applySettings(
                AudioFxSettings(
                    equalizerEnabled = false,
                    reverbEnabled = true,
                    reverbPreset = preset,
                    reverbSendLevel = 1.0f,
                ),
            )
            repeat(12) {
                for (f in 0 until blockFrames) {
                    val s = (0.35f * sin(phase)).toFloat()
                    buf[f * 2] = s
                    buf[f * 2 + 1] = s * 0.85f
                    phase += step
                }
                assertTrue(engine.processNativeAudioPcm(buf, blockFrames))
                for (f in 0 until blockFrames) {
                    val l = buf[f * 2]
                    val r = buf[f * 2 + 1]
                    assertTrue(l.isFinite() && r.isFinite() && abs(l) <= 1.0f && abs(r) <= 1.0f)
                    if (first) {
                        first = false
                    } else {
                        assertTrue("Reverb L discontinuity for $preset", abs(l - prevL) < 0.25f)
                        assertTrue("Reverb R discontinuity for $preset", abs(r - prevR) < 0.25f)
                    }
                    prevL = l
                    prevR = r
                }
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        assertTrue("Reverb FDN processing exceeded fast real-time budget: ${elapsedMs}ms", elapsedMs < 500.0)

        engine.releaseAll()
    }

    @Test
    fun `kick drum transients and live low-frequency sweeps produce smooth deep bass without cracking or plucking`() {
        val sampleRate = 48_000
        val engine = PlayFiDspEngine()
        engine.prepareNativeAudioDsp(sampleRate = sampleRate, channelCount = 2)

        // 4 kick-and-bass hits (250 ms each = 1.0 second total): 2 ms attack transient + 150 ms 55 Hz body + 1 kHz vocal
        val hitFrames = 12_000 // 250 ms
        val totalHits = 4
        val totalFrames = hitFrames * totalHits

        fun generateMusicHits(): FloatArray {
            val buf = FloatArray(totalFrames * 2)
            for (h in 0 until totalHits) {
                for (f in 0 until hitFrames) {
                    val t = f.toDouble() / sampleRate
                    val totalT = (h * hitFrames + f).toDouble() / sampleRate
                    val fadeOut = if (f >= hitFrames - 960) (hitFrames - 1 - f) / 960.0 else 1.0
                    val env = if (f < 96) {
                        // 2 ms smooth kick onset
                        (f / 96.0) * 0.55
                    } else {
                        // 0.55 transient decaying smoothly into 0.25 bass sustain, then clean tail fade
                        (0.25 + 0.30 * kotlin.math.exp(-(t - 0.002) / 0.018)) * fadeOut
                    }
                    val bass = env * sin(2.0 * PI * 55.0 * t)
                    val vocal = 0.35 * sin(2.0 * PI * 1000.0 * totalT)
                    val s = (bass + vocal).toFloat()
                    val idx = (h * hitFrames + f) * 2
                    buf[idx] = s
                    buf[idx + 1] = s
                }
            }
            return buf
        }

        fun measureBodyBassRms(buf: FloatArray): Double {
            // Measure 55 Hz fundamental during frames 1200..4800 (25 ms..100 ms after kick impact) on hits 2..4
            var sumSq = 0.0
            var count = 0
            for (h in 1 until totalHits) {
                val base = h * hitFrames
                val start = base + 1200
                val end = base + 4800
                val len = end - start
                var sumSin = 0.0
                var sumCos = 0.0
                for (f in start until end) {
                    val angle = 2.0 * PI * 55.0 * (f - base) / sampleRate
                    val v = buf[f * 2].toDouble()
                    sumSin += v * sin(angle)
                    sumCos += v * kotlin.math.cos(angle)
                }
                val amp = (2.0 / len) * sqrt(sumSin * sumSin + sumCos * sumCos)
                sumSq += amp * amp
                count++
            }
            return sqrt(sumSq / count)
        }

        // 1. Dry baseline
        engine.applySettings(AudioFxSettings(equalizerEnabled = false, bassBoostEnabled = false))
        val dryBuf = generateMusicHits()
        assertTrue(engine.processNativeAudioPcm(dryBuf, totalFrames))
        val dryBodyBass = measureBodyBassRms(dryBuf)

        // 2. Heavy Low EQ (+20 dB across 20..100 Hz) + Bass Boost (100%)
        engine.resetNativeAudioDsp()
        val lowEqBands = List(AudiaDSP.EQ_BAND_COUNT) { idx -> if (idx <= 5) 2000 else 0 }
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = lowEqBands,
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
            ),
        )
        val boostedBuf = generateMusicHits()
        assertTrue(engine.processNativeAudioPcm(boostedBuf, totalFrames))
        val boostedBodyBass = measureBodyBassRms(boostedBuf)

        var maxDelta = 0f
        var maxSecondDelta = 0f
        for (f in 512 until totalFrames) {
            val s0 = boostedBuf[(f - 2) * 2]
            val s1 = boostedBuf[(f - 1) * 2]
            val s2 = boostedBuf[f * 2]
            val d1 = abs(s2 - s1)
            val d2 = abs((s2 - s1) - (s1 - s0))
            if (d1 > maxDelta) maxDelta = d1
            if (d2 > maxSecondDelta) maxSecondDelta = d2
            assertTrue(s2.isFinite() && abs(s2) <= 1.0f)
        }

        assertTrue(
            "Boosted kick+bass must amplify sustained bass body strongly (dry=$dryBodyBass, boosted=$boostedBodyBass)",
            boostedBodyBass > dryBodyBass * 1.55,
        )
        assertTrue(
            "Kick+bass transients must not produce sharp clicks or plucking (maxDelta=$maxDelta, maxSecondDelta=$maxSecondDelta)",
            maxDelta < 0.085f && maxSecondDelta < 0.015f,
        )

        // 3. Live continuous sweep of Low EQ (0 -> +20 dB) + Bass Boost (0 -> 100%) on active 55 Hz + 1 kHz music
        engine.resetNativeAudioDsp()
        val blockFrames = 512
        var phaseBass = 0.0
        var phaseVocal = 0.0
        val stepBass = 2.0 * PI * 55.0 / sampleRate
        val stepVocal = 2.0 * PI * 1000.0 / sampleRate
        val sweepBuf = FloatArray(blockFrames * 2)
        var prevSample = 0f
        var maxSweepDelta = 0f

        for (stepIdx in 0 until 60) {
            val frac = stepIdx / 59.0f
            val mb = (frac * 2000f).toInt()
            val strength = (frac * 1000f).toInt()
            engine.applySettings(
                AudioFxSettings(
                    equalizerEnabled = true,
                    eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { idx -> if (idx <= 5) mb else 0 },
                    bassBoostEnabled = true,
                    bassBoostStrength = strength,
                ),
            )
            for (f in 0 until blockFrames) {
                val s = (0.35 * sin(phaseBass) + 0.35 * sin(phaseVocal)).toFloat()
                sweepBuf[f * 2] = s
                sweepBuf[f * 2 + 1] = s
                phaseBass += stepBass
                phaseVocal += stepVocal
            }
            assertTrue(engine.processNativeAudioPcm(sweepBuf, blockFrames))
            for (f in 0 until blockFrames) {
                val l = sweepBuf[f * 2]
                assertTrue(l.isFinite() && abs(l) <= 1.0f)
                val d = abs(l - prevSample)
                if (d > maxSweepDelta) maxSweepDelta = d
                prevSample = l
            }
        }
        assertTrue(
            "Live low EQ + Bass Boost sweep must stay click-free (maxSweepDelta=$maxSweepDelta)",
            maxSweepDelta < 0.09f,
        )

        engine.releaseAll()
    }
}
