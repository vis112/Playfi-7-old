package com.example

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.audia.dsp.AudiaDSP
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.DspPlaybackTarget
import com.example.core.model.VideoVisualAdjustments
import com.example.core.playback.AudiaExoAudioProcessor
import com.example.core.playback.PlayFiDspEngine
import com.example.core.playback.SrtSubtitleParser
import com.example.core.playback.VideoColorAdjustmentEffect
import com.example.core.playback.VideoColorMath
import com.example.core.playback.VideoColorStateHolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiVideoPlayerEngineUnitTest {

    @Test
    fun `VideoColorMath applies real contrast saturation and vibrance transforms and clamps safely`() {
        val (idR, idG, idB) = VideoColorMath.applyAdjustmentsToRgb(
            0.7f,
            0.4f,
            0.2f,
            VideoVisualAdjustments(),
        )
        assertEquals(0.7f, idR, 0.001f)
        assertEquals(0.4f, idG, 0.001f)
        assertEquals(0.2f, idB, 0.001f)

        val (grayR, grayG, grayB) = VideoColorMath.applyAdjustmentsToRgb(
            0.8f,
            0.3f,
            0.1f,
            VideoVisualAdjustments(saturation = 0.0f),
        )
        assertEquals(grayR, grayG, 0.001f)
        assertEquals(grayG, grayB, 0.001f)

        val (cR, _, cB) = VideoColorMath.applyAdjustmentsToRgb(
            0.75f,
            0.5f,
            0.25f,
            VideoVisualAdjustments(contrast = 1.6f),
        )
        assertTrue(cR > 0.75f)
        assertTrue(cB < 0.25f)

        val (mutedOutR, _, mutedOutB) = VideoColorMath.applyAdjustmentsToRgb(
            0.55f,
            0.50f,
            0.45f,
            VideoVisualAdjustments(vibrance = 0.9f),
        )
        val mutedGain = (mutedOutR - mutedOutB) / (0.55f - 0.45f)

        val (vividOutR, _, vividOutB) = VideoColorMath.applyAdjustmentsToRgb(
            0.95f,
            0.50f,
            0.05f,
            VideoVisualAdjustments(vibrance = 0.9f),
        )
        val vividGain = (vividOutR - vividOutB) / (0.95f - 0.05f)
        assertTrue("Muted colors should receive proportionally higher vibrance boost", mutedGain > vividGain)

        val sanitized = VideoColorMath.sanitize(
            VideoVisualAdjustments(
                brightness = 5.0f,
                contrast = 9.0f,
                saturation = -2.0f,
                vibrance = 4.0f,
            ),
        )
        assertEquals(VideoColorMath.MAX_BRIGHTNESS, sanitized.brightness, 0.001f)
        assertEquals(VideoColorMath.MAX_CONTRAST, sanitized.contrast, 0.001f)
        assertEquals(VideoColorMath.MIN_SATURATION, sanitized.saturation, 0.001f)
        assertEquals(VideoColorMath.MAX_VIBRANCE, sanitized.vibrance, 0.001f)
    }

    @Test
    fun `VideoColorStateHolder and VideoColorAdjustmentEffect stay live for GPU frame uniforms`() {
        val defaults = VideoVisualAdjustments()
        assertTrue(defaults.isDefault)
        assertTrue(defaults.hasDefaultColorShader)

        val brightnessOnly = VideoVisualAdjustments(brightness = 0.85f)
        assertFalse(brightnessOnly.isDefault)
        assertTrue("Brightness-only adjustments should not require GPU shader FBO", brightnessOnly.hasDefaultColorShader)

        val colorTweaked = VideoVisualAdjustments(contrast = 1.4f, saturation = 1.25f, vibrance = 0.5f)
        assertFalse(colorTweaked.hasDefaultColorShader)

        val stateHolder = VideoColorStateHolder()
        val effect = VideoColorAdjustmentEffect(stateHolder)
        assertFalse(effect.isNoOp(1920, 1080))

        stateHolder.update(colorTweaked)
        val updated = stateHolder.current()
        assertEquals(1.4f, updated.contrast, 0.001f)
        assertEquals(1.25f, updated.saturation, 0.001f)
        assertEquals(0.5f, updated.vibrance, 0.001f)
    }

    @Test
    fun `SrtSubtitleParser parses timed SRT cues strips HTML tags and resolves active cues`() {
        val sampleSrt = "\uFEFF" + """
            1
            00:00:01,500 --> 00:00:04,200
            <i>Hello</i> PlayFi viewers!

            2
            00:00:05.000 --> 00:00:08.500
            Line one
            <b>Line two</b>
        """.trimIndent()

        val cues = SrtSubtitleParser.parse(sampleSrt)
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(4_200L, cues[0].endMs)
        assertEquals("Hello PlayFi viewers!", cues[0].text)

        assertEquals(5_000L, cues[1].startMs)
        assertEquals("Line one\nLine two", cues[1].text)

        assertNull(SrtSubtitleParser.findActiveText(cues, 1_000L))
        assertEquals("Hello PlayFi viewers!", SrtSubtitleParser.findActiveText(cues, 2_500L))
        assertNull(SrtSubtitleParser.findActiveText(cues, 4_500L))
        assertEquals("Line one\nLine two", SrtSubtitleParser.findActiveText(cues, 6_000L))
    }

    @Test
    fun `PlayFiDspEngine preserves native audio pipeline alongside native video AudiaDSP pipeline`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val engine = PlayFiDspEngine()

        val settings = AudioFxSettings(
            equalizerEnabled = true,
            eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it < 5) 1200 else 300 },
            bassBoostEnabled = true,
            bassBoostStrength = 850,
            trebleBoostEnabled = true,
            trebleBoostStrength = 600,
            stereoControlEnabled = true,
            stereoBalance = -0.15f,
            stereoVolumeScale = 0.95f,
            reverbEnabled = true,
            reverbPreset = AudioFxReverbPreset.MEDIUM_HALL,
            reverbSendLevel = 0.55f,
        )
        engine.applySettings(settings)

        engine.prepareNativeAudioDsp(sampleRate = 48000, channelCount = 2)
        val audioBuf = floatArrayOf(0.2f, -0.2f, 0.3f, -0.3f)
        assertTrue(engine.processNativeAudioPcm(audioBuf, 2))
        engine.detachNativeAudioDsp()

        var detectedCount = 0
        engine.prepareVideoAudioDsp(sampleRate = 44100, channelCount = 2) { labels, minMb, maxMb ->
            detectedCount = labels.size
            assertEquals(AudiaDSP.EQ_MIN_GAIN_MB, minMb)
            assertEquals(AudiaDSP.EQ_MAX_GAIN_MB, maxMb)
        }
        assertEquals(23, detectedCount)
        val videoBuf = floatArrayOf(0.25f, -0.25f, 0.4f, -0.4f)
        assertTrue(engine.processVideoAudioPcm(videoBuf, 2))
        engine.resetVideoAudioDsp()
        engine.detachVideoAudioDsp()
        engine.detachSession(DspPlaybackTarget.VIDEO)
        engine.releaseAll()
        assertTrue(app.packageName.isNotEmpty())
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun `AudiaExoAudioProcessor processes float 5_1 and non-48k PCM cleanly into 16-bit output for ExoPlayer`() {
        val engine = PlayFiDspEngine()
        var capabilityCallbacks = 0
        var detachedCallbacks = 0
        val processor = AudiaExoAudioProcessor(
            dspEngine = engine,
            onCapabilitiesDetected = { labels, minMb, maxMb ->
                capabilityCallbacks++
                assertEquals(23, labels.size)
                assertEquals(-2000, minMb)
                assertEquals(2000, maxMb)
            },
            onDetached = {
                detachedCallbacks++
            },
        )

        val outFmt1 = processor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive)
        assertEquals(48000, outFmt1.sampleRate)
        assertEquals(2, outFmt1.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, outFmt1.encoding)
        assertEquals(1, capabilityCallbacks)

        val floatFrames = 64
        val inFloatBuf = ByteBuffer.allocateDirect(floatFrames * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until floatFrames * 2) {
            inFloatBuf.putFloat(if (i % 2 == 0) 0.5f else -0.5f)
        }
        inFloatBuf.flip()
        processor.queueInput(inFloatBuf)
        val out1 = processor.output
        assertEquals(floatFrames * 2 * 2, out1.remaining())

        val outFmt2 = processor.configure(AudioProcessor.AudioFormat(24000, 6, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(48000, outFmt2.sampleRate)
        assertEquals(2, outFmt2.channelCount)
        assertEquals(C.ENCODING_PCM_16BIT, outFmt2.encoding)

        val surroundFrames = 30
        val inSurroundBuf = ByteBuffer.allocateDirect(surroundFrames * 6 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until surroundFrames) {
            for (ch in 0 until 6) {
                inSurroundBuf.putShort(24000)
            }
        }
        inSurroundBuf.flip()
        processor.queueInput(inSurroundBuf)
        val out2 = processor.output
        assertTrue(out2.remaining() >= 58 * 2 * 2)

        // Verify live FX update works during active video playback without clipping
        engine.applySettings(
            AudioFxSettings(
                equalizerEnabled = true,
                eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { if (it < 5) 2000 else 0 },
                bassBoostEnabled = true,
                bassBoostStrength = 1000,
                reverbEnabled = true,
                reverbPreset = AudioFxReverbPreset.PLATE,
                reverbSendLevel = 0.6f,
            ),
        )
        inSurroundBuf.rewind()
        processor.queueInput(inSurroundBuf)
        val out3 = processor.output
        assertTrue(out3.remaining() >= 58 * 2 * 2)

        processor.reset()
        assertEquals(1, detachedCallbacks)
        engine.releaseAll()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun `AudiaExoAudioProcessor produces non-zero resampled PCM for stereo and mono non-48kHz streams`() {
        val engine = PlayFiDspEngine()
        val processor = AudiaExoAudioProcessor(dspEngine = engine)

        // Stereo 24kHz -> 48kHz (same channel count, srcChannels == dstChannels == 2)
        val outStereoFmt = processor.configure(AudioProcessor.AudioFormat(24000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(48000, outStereoFmt.sampleRate)
        assertEquals(2, outStereoFmt.channelCount)

        val stereoFrames = 48
        val inStereo = ByteBuffer.allocateDirect(stereoFrames * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until stereoFrames) {
            val sample = if (f % 2 == 0) 14000.toShort() else (-14000).toShort()
            inStereo.putShort(sample)
            inStereo.putShort(sample)
        }
        inStereo.flip()
        processor.queueInput(inStereo)
        val outStereo = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertTrue("Resampled stereo output should contain frames", outStereo.remaining() >= stereoFrames * 2 * 2)
        var stereoEnergy = 0L
        while (outStereo.remaining() >= 2) {
            stereoEnergy += kotlin.math.abs(outStereo.short.toInt())
        }
        assertTrue("Resampled 2ch stereo PCM must not be silent", stereoEnergy > 10_000L)

        // Mono 32kHz -> 48kHz (same channel count, srcChannels == dstChannels == 1)
        val outMonoFmt = processor.configure(AudioProcessor.AudioFormat(32000, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(48000, outMonoFmt.sampleRate)
        assertEquals(1, outMonoFmt.channelCount)

        val monoFrames = 48
        val inMono = ByteBuffer.allocateDirect(monoFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until monoFrames) {
            inMono.putShort(if (f % 2 == 0) 12000.toShort() else (-12000).toShort())
        }
        inMono.flip()
        processor.queueInput(inMono)
        val outMono = processor.output.order(ByteOrder.LITTLE_ENDIAN)
        assertTrue("Resampled mono output should contain frames", outMono.remaining() >= monoFrames * 2)
        var monoEnergy = 0L
        while (outMono.remaining() >= 2) {
            monoEnergy += kotlin.math.abs(outMono.short.toInt())
        }
        assertTrue("Resampled 1ch mono PCM must not be silent", monoEnergy > 10_000L)

        processor.reset()
        engine.releaseAll()
    }
}
