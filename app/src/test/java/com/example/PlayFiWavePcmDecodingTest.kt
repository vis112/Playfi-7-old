package com.example

import android.media.AudioFormat
import com.example.core.playback.FrameAlignedByteAccumulator
import com.example.core.playback.PcmSampleDecoder
import com.example.core.playback.StatefulAudioResampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class PlayFiWavePcmDecodingTest {

    @Test
    fun `raw WAV mime never overrides PCM encoding to float while compressed codecs still prefer float`() {
        assertTrue(PcmSampleDecoder.isRawPcmMime("audio/raw"))
        assertTrue(PcmSampleDecoder.isRawPcmMime("AUDIO/RAW"))
        assertFalse(PcmSampleDecoder.shouldRequestFloatPcmOutput("audio/raw"))
        assertFalse(PcmSampleDecoder.shouldRequestFloatPcmOutput("AUDIO/RAW"))

        assertTrue(PcmSampleDecoder.shouldRequestFloatPcmOutput("audio/mpeg"))
        assertTrue(PcmSampleDecoder.shouldRequestFloatPcmOutput("audio/flac"))
        assertTrue(PcmSampleDecoder.shouldRequestFloatPcmOutput("audio/mp4a-latm"))
    }

    @Test
    fun `decodeLittleEndianPcmToFloat decodes 8bit 16bit 24bit 32bit and sanitizes non-finite float WAV`() {
        // 8-bit unsigned WAV
        val buf8 = ByteBuffer.wrap(byteArrayOf(0x00, 0x80.toByte(), 0xFF.toByte()))
        val out8 = FloatArray(3)
        assertEquals(3, PcmSampleDecoder.decodeLittleEndianPcmToFloat(buf8, 3, AudioFormat.ENCODING_PCM_8BIT, out8))
        assertEquals(-1.0f, out8[0], 1e-4f)
        assertEquals(0.0f, out8[1], 1e-4f)
        assertEquals(127f / 128f, out8[2], 1e-4f)

        // 16-bit signed LE WAV
        val buf16 = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(Short.MIN_VALUE)
            .putShort(0)
            .putShort(Short.MAX_VALUE)
            .apply { flip() }
        val out16 = FloatArray(3)
        assertEquals(3, PcmSampleDecoder.decodeLittleEndianPcmToFloat(buf16, 6, AudioFormat.ENCODING_PCM_16BIT, out16))
        assertEquals(-1.0f, out16[0], 1e-4f)
        assertEquals(0.0f, out16[1], 1e-4f)
        assertEquals(32767f / 32768f, out16[2], 1e-4f)

        // 24-bit packed signed LE WAV (-4194304 = -0.5, 0 = 0.0, +4194304 = +0.5)
        val raw24 = ByteArray(9)
        fun put24(offset: Int, value: Int) {
            raw24[offset] = (value and 0xFF).toByte()
            raw24[offset + 1] = ((value ushr 8) and 0xFF).toByte()
            raw24[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        }
        put24(0, -4_194_304)
        put24(3, 0)
        put24(6, 4_194_304)
        val buf24 = ByteBuffer.wrap(raw24)
        val out24 = FloatArray(3)
        assertEquals(3, PcmSampleDecoder.decodeLittleEndianPcmToFloat(buf24, 9, AudioFormat.ENCODING_PCM_24BIT_PACKED, out24))
        assertEquals(-0.5f, out24[0], 1e-5f)
        assertEquals(0.0f, out24[1], 1e-5f)
        assertEquals(0.5f, out24[2], 1e-5f)

        // 32-bit signed LE WAV
        val buf32 = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(Int.MIN_VALUE)
            .putInt(0)
            .putInt(Int.MAX_VALUE)
            .apply { flip() }
        val out32 = FloatArray(3)
        assertEquals(3, PcmSampleDecoder.decodeLittleEndianPcmToFloat(buf32, 12, AudioFormat.ENCODING_PCM_32BIT, out32))
        assertEquals(-1.0f, out32[0], 1e-5f)
        assertEquals(0.0f, out32[1], 1e-5f)
        assertEquals(1.0f, out32[2], 1e-5f)

        // 32-bit float LE WAV with NaN and Inf sanitization
        val bufFloat = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(0.25f)
            .putFloat(Float.NaN)
            .putFloat(Float.POSITIVE_INFINITY)
            .putFloat(-0.75f)
            .apply { flip() }
        val outFloat = FloatArray(4)
        assertEquals(4, PcmSampleDecoder.decodeLittleEndianPcmToFloat(bufFloat, 16, AudioFormat.ENCODING_PCM_FLOAT, outFloat))
        assertEquals(0.25f, outFloat[0], 1e-6f)
        assertEquals(0.0f, outFloat[1], 1e-6f)
        assertEquals(0.0f, outFloat[2], 1e-6f)
        assertEquals(-0.75f, outFloat[3], 1e-6f)
    }

    @Test
    fun `FrameAlignedByteAccumulator prevents byte-shift static across unevenly split 24bit stereo WAV chunks`() {
        val sampleCount = 8 // 4 stereo frames = 24 bytes
        val expectedSamples = intArrayOf(
            1_000_000, -1_000_000,
            2_000_000, -2_000_000,
            3_000_000, -3_000_000,
            4_000_000, -4_000_000,
        )
        val fullBytes = ByteArray(sampleCount * 3)
        for (i in 0 until sampleCount) {
            val v = expectedSamples[i]
            fullBytes[i * 3] = (v and 0xFF).toByte()
            fullBytes[i * 3 + 1] = ((v ushr 8) and 0xFF).toByte()
            fullBytes[i * 3 + 2] = ((v ushr 16) and 0xFF).toByte()
        }

        // Split 24 bytes across awkward non-6-byte boundaries: 10, 1, 7, 6 bytes
        val accumulator = FrameAlignedByteAccumulator(initialFrameBytes = 2 * 3)
        val splits = listOf(0 until 10, 10 until 11, 11 until 18, 18 until 24)
        val decodedAll = mutableListOf<Float>()
        val scratch = FloatArray(16)

        for (range in splits) {
            val slice = ByteBuffer.wrap(fullBytes, range.first, range.last - range.first + 1)
            val aligned = accumulator.alignChunk(slice)
            val alignedBytes = aligned.remaining()
            assertEquals("Aligned byte count must always be multiple of 6", 0, alignedBytes % 6)
            if (alignedBytes > 0) {
                val n = PcmSampleDecoder.decodeLittleEndianPcmToFloat(
                    buffer = aligned,
                    byteSize = alignedBytes,
                    encoding = AudioFormat.ENCODING_PCM_24BIT_PACKED,
                    out = scratch,
                )
                for (i in 0 until n) decodedAll += scratch[i]
            }
        }

        assertEquals(sampleCount, decodedAll.size)
        for (i in 0 until sampleCount) {
            val expected = expectedSamples[i] / 8388608.0f
            assertEquals("Sample $i must decode identically without byte-shift noise", expected, decodedAll[i], 1e-5f)
        }
    }

    @Test
    fun `StatefulAudioResampler attenuates ultrasonic aliasing on 96kHz to 48kHz downsampling and preserves audible tone`() {
        val resampler = StatefulAudioResampler()
        val srcRate = 96_000
        val dstRate = 48_000
        val srcFrames = 4_800 // 50 ms at 96 kHz
        val inBuf = FloatArray(srcFrames * 2)

        // Mix an audible 1 kHz sine wave (amp 0.4) with an ultrasonic 36 kHz tone (amp 0.4)
        // Without anti-aliasing, 36 kHz sampled at 48 kHz aliases to 12 kHz full-scale noise!
        for (f in 0 until srcFrames) {
            val t = f.toDouble() / srcRate
            val audible = 0.4 * sin(2.0 * PI * 1_000.0 * t)
            val ultrasonic = 0.4 * sin(2.0 * PI * 36_000.0 * t)
            val s = (audible + ultrasonic).toFloat()
            inBuf[f * 2] = s
            inBuf[f * 2 + 1] = s
        }

        val outBuf = FloatArray(srcFrames * 2)
        val outFrames = resampler.process(
            input = inBuf,
            srcFrames = srcFrames,
            channels = 2,
            srcSampleRate = srcRate,
            dstSampleRate = dstRate,
            output = outBuf,
        )
        assertTrue(outFrames >= 2300)

        fun dftAmplitude(freqHz: Double): Double {
            val start = 480 // skip initial filter transient (10 ms)
            val count = outFrames - start
            var sumSin = 0.0
            var sumCos = 0.0
            for (f in start until outFrames) {
                val angle = 2.0 * PI * freqHz * f / dstRate
                val v = outBuf[f * 2].toDouble()
                sumSin += v * sin(angle)
                sumCos += v * kotlin.math.cos(angle)
            }
            return (2.0 / count) * sqrt(sumSin * sumSin + sumCos * sumCos)
        }

        val amp1k = dftAmplitude(1_000.0)
        val ampAlias12k = dftAmplitude(12_000.0)
        assertTrue("1 kHz audible signal must stay near original 0.4 amplitude (got $amp1k)", amp1k in 0.35..0.42)
        assertTrue("Aliased 12 kHz artifact from 36 kHz ultrasonic tone must be strongly suppressed (got $ampAlias12k)", ampAlias12k < 0.06)
    }

    @Test
    fun `StatefulAudioResampler maintains click-free continuity across chunk boundaries when upsampling`() {
        val resampler = StatefulAudioResampler()
        val srcRate = 22_050
        val dstRate = 48_000
        val chunkFrames = 256
        val totalChunks = 6
        var srcPhase = 0.0
        val step = 2.0 * PI * 440.0 / srcRate

        val outBuf = FloatArray(2048)
        var prevOutL = 0f
        var hasPrev = false
        var maxDelta = 0f

        repeat(totalChunks) {
            val inBuf = FloatArray(chunkFrames * 2)
            for (f in 0 until chunkFrames) {
                val s = (0.5 * sin(srcPhase)).toFloat()
                inBuf[f * 2] = s
                inBuf[f * 2 + 1] = s
                srcPhase += step
            }
            val outFrames = resampler.process(
                input = inBuf,
                srcFrames = chunkFrames,
                channels = 2,
                srcSampleRate = srcRate,
                dstSampleRate = dstRate,
                output = outBuf,
            )
            assertTrue(outFrames > 500)
            for (f in 0 until outFrames) {
                val l = outBuf[f * 2]
                assertTrue(l.isFinite())
                if (hasPrev) {
                    val d = abs(l - prevOutL)
                    if (d > maxDelta) maxDelta = d
                } else {
                    hasPrev = true
                }
                prevOutL = l
            }
        }
        assertTrue("Upsampled 440 Hz wave must remain smooth across chunk boundaries (maxDelta=$maxDelta)", maxDelta < 0.04f)
    }
}
