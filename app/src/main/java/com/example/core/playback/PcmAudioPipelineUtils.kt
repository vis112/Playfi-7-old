package com.example.core.playback

import android.media.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Buffers partial PCM frame bytes across uneven MediaExtractor/MediaCodec chunk boundaries so
 * multi-byte samples (especially 24-bit packed stereo = 6 bytes/frame) never misalign across reads.
 */
internal class FrameAlignedByteAccumulator(initialFrameBytes: Int = 4) {
    private var frameBytes: Int = initialFrameBytes.coerceAtLeast(1)
    private var carryBuffer: ByteArray = ByteArray(frameBytes * 2)
    private var carryLength: Int = 0
    private var alignedArray: ByteArray = ByteArray(4096)
    private var alignedByteBuffer: ByteBuffer =
        ByteBuffer.wrap(alignedArray).order(ByteOrder.LITTLE_ENDIAN)

    fun reset(newFrameBytes: Int = frameBytes) {
        frameBytes = newFrameBytes.coerceAtLeast(1)
        if (carryBuffer.size < frameBytes * 2) {
            carryBuffer = ByteArray(frameBytes * 2)
        }
        carryLength = 0
    }

    /**
     * Combines any carried trailing bytes with [incoming] (`[position, limit)`), saves any new
     * trailing `< frameBytes` remainder for the next call, and returns a little-endian [ByteBuffer]
     * whose `remaining()` is an exact multiple of `frameBytes`.
     *
     * Consumes [incoming] up to its limit.
     */
    fun alignChunk(incoming: ByteBuffer): ByteBuffer {
        val incomingBytes = incoming.remaining()
        if (incomingBytes <= 0) {
            alignedByteBuffer.limit(0)
            alignedByteBuffer.position(0)
            return alignedByteBuffer
        }

        val totalBytes = carryLength + incomingBytes
        val alignedBytes = (totalBytes / frameBytes) * frameBytes
        val nextCarryLen = totalBytes - alignedBytes

        if (alignedBytes == 0) {
            if (carryBuffer.size < totalBytes) {
                carryBuffer = carryBuffer.copyOf(totalBytes.coerceAtLeast(frameBytes * 2))
            }
            incoming.get(carryBuffer, carryLength, incomingBytes)
            carryLength = totalBytes
            alignedByteBuffer.limit(0)
            alignedByteBuffer.position(0)
            return alignedByteBuffer
        }

        if (alignedArray.size < alignedBytes) {
            alignedArray = ByteArray(alignedBytes)
            alignedByteBuffer = ByteBuffer.wrap(alignedArray).order(ByteOrder.LITTLE_ENDIAN)
        }

        val carriedUsed = carryLength
        if (carriedUsed > 0) {
            System.arraycopy(carryBuffer, 0, alignedArray, 0, carriedUsed)
        }

        val incomingForAligned = alignedBytes - carriedUsed
        if (incomingForAligned > 0) {
            incoming.get(alignedArray, carriedUsed, incomingForAligned)
        }

        if (nextCarryLen > 0) {
            if (carryBuffer.size < nextCarryLen) {
                carryBuffer = ByteArray(nextCarryLen.coerceAtLeast(frameBytes * 2))
            }
            incoming.get(carryBuffer, 0, nextCarryLen)
        }
        carryLength = nextCarryLen

        alignedByteBuffer.position(0)
        alignedByteBuffer.limit(alignedBytes)
        return alignedByteBuffer
    }
}

internal object PcmSampleDecoder {

    fun isRawPcmMime(mime: String): Boolean = mime.equals("audio/raw", ignoreCase = true)

    fun shouldRequestFloatPcmOutput(mime: String): Boolean = !isRawPcmMime(mime)

    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> 2
    }

    fun estimateSampleCount(byteSize: Int, encoding: Int): Int {
        val bps = bytesPerSample(encoding)
        return (byteSize / bps) + 4
    }

    fun decodeLittleEndianPcmToFloat(
        buffer: ByteBuffer,
        byteSize: Int,
        encoding: Int,
        out: FloatArray,
    ): Int {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        return when (encoding) {
            AudioFormat.ENCODING_PCM_8BIT -> {
                val count = minOf(byteSize, out.size)
                val invScale = 1.0f / 128.0f
                for (i in 0 until count) {
                    val unsigned = buffer.get().toInt() and 0xFF
                    out[i] = (unsigned - 128) * invScale
                }
                count
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val count = minOf(byteSize / 4, out.size)
                for (i in 0 until count) {
                    val sample = buffer.float
                    out[i] = if (sample.isFinite()) sample.coerceIn(-8.0f, 8.0f) else 0f
                }
                count
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val count = minOf(byteSize / 3, out.size)
                val invScale = 1.0f / 8388608.0f
                for (i in 0 until count) {
                    val b0 = buffer.get().toInt() and 0xFF
                    val b1 = buffer.get().toInt() and 0xFF
                    val b2 = buffer.get().toInt() // signed high byte
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    out[i] = sample24 * invScale
                }
                count
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val count = minOf(byteSize / 4, out.size)
                val invScale = 1.0 / 2147483648.0
                for (i in 0 until count) {
                    out[i] = (buffer.int * invScale).toFloat()
                }
                count
            }
            else -> {
                val count = minOf(byteSize / 2, out.size)
                val invScale = 1.0f / 32768.0f
                for (i in 0 until count) {
                    out[i] = buffer.short * invScale
                }
                count
            }
        }
    }

    fun normalizeToStereo(
        input: FloatArray,
        srcFrames: Int,
        srcChannels: Int,
        dstChannels: Int,
        output: FloatArray,
    ) {
        if (srcChannels == dstChannels) {
            for (i in 0 until srcFrames * srcChannels) {
                val s = input[i]
                output[i] = if (s.isFinite()) s else 0f
            }
            return
        }
        if (srcChannels == 1 && dstChannels == 2) {
            for (f in 0 until srcFrames) {
                val raw = input[f]
                val s = if (raw.isFinite()) raw else 0f
                output[f * 2] = s
                output[f * 2 + 1] = s
            }
            return
        }
        val invSqrt2 = 1.0f / sqrt(2.0f)
        val downmixScale = when {
            srcChannels >= 6 -> 0.65f
            srcChannels >= 3 -> 0.75f
            else -> 1.0f
        }
        for (f in 0 until srcFrames) {
            val base = f * srcChannels
            var l = input[base].let { if (it.isFinite()) it else 0f }
            var r = input[base + 1].let { if (it.isFinite()) it else 0f }
            if (srcChannels >= 3) {
                val center = input[base + 2].let { if (it.isFinite()) it else 0f } * invSqrt2
                l += center
                r += center
            }
            if (srcChannels >= 6) {
                l += input[base + 4].let { if (it.isFinite()) it else 0f } * 0.5f
                r += input[base + 5].let { if (it.isFinite()) it else 0f } * 0.5f
            }
            output[f * 2] = l * downmixScale
            output[f * 2 + 1] = r * downmixScale
        }
    }
}

/**
 * Stateful anti-aliasing low-pass + cross-chunk linear resampler.
 *
 * When downsampling hi-res sources (e.g., 88.2 kHz / 96 kHz / 192 kHz -> 48 kHz), applies a
 * cascaded 4th-order Butterworth anti-aliasing filter at ~0.44 * dstSampleRate before decimation
 * so ultrasonic content cannot fold back into audible static/aliasing noise.
 */
internal class StatefulAudioResampler {
    private var frac: Double = 0.0
    private var prevL: Float = 0f
    private var prevR: Float = 0f
    private var hasPrev: Boolean = false

    private var configuredSrcRate: Int = 0
    private var configuredDstRate: Int = 0
    private var configuredChannels: Int = 0
    private var lowPassActive: Boolean = false

    // Two cascaded biquad low-pass stages for left (or mono) and right channels
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f

    private var l1z1 = 0f
    private var l1z2 = 0f
    private var l2z1 = 0f
    private var l2z2 = 0f
    private var r1z1 = 0f
    private var r1z2 = 0f
    private var r2z1 = 0f
    private var r2z2 = 0f

    fun reset() {
        frac = 0.0
        prevL = 0f
        prevR = 0f
        hasPrev = false
        clearFilterStates()
    }

    private fun clearFilterStates() {
        l1z1 = 0f
        l1z2 = 0f
        l2z1 = 0f
        l2z2 = 0f
        r1z1 = 0f
        r1z2 = 0f
        r2z1 = 0f
        r2z2 = 0f
    }

    private fun ensureConfigured(srcSampleRate: Int, dstSampleRate: Int, channels: Int) {
        if (srcSampleRate == configuredSrcRate &&
            dstSampleRate == configuredDstRate &&
            channels == configuredChannels
        ) {
            return
        }
        configuredSrcRate = srcSampleRate
        configuredDstRate = dstSampleRate
        configuredChannels = channels
        clearFilterStates()

        if (srcSampleRate > dstSampleRate && srcSampleRate > 0 && dstSampleRate > 0) {
            val cutoffHz = (dstSampleRate * 0.44).coerceAtMost(srcSampleRate * 0.45)
            val omega = 2.0 * PI * cutoffHz / srcSampleRate.toDouble()
            val sinW = sin(omega)
            val cosW = cos(omega)
            val alpha = sinW / (2.0 * 0.7071067811865476)
            val norm = 1.0 + alpha
            b0 = (((1.0 - cosW) * 0.5) / norm).toFloat()
            b1 = ((1.0 - cosW) / norm).toFloat()
            b2 = b0
            a1 = ((-2.0 * cosW) / norm).toFloat()
            a2 = ((1.0 - alpha) / norm).toFloat()
            lowPassActive = true
        } else {
            lowPassActive = false
        }
    }

    /**
     * Resamples [srcFrames] from [input] (mutating [input] in-place if downsampling anti-aliasing
     * filtering is active) into [output] and returns the number of output frames written.
     */
    fun process(
        input: FloatArray,
        srcFrames: Int,
        channels: Int,
        srcSampleRate: Int,
        dstSampleRate: Int,
        output: FloatArray,
    ): Int {
        if (srcFrames <= 0 || channels <= 0 || srcSampleRate <= 0 || dstSampleRate <= 0) return 0
        ensureConfigured(srcSampleRate, dstSampleRate, channels)

        if (lowPassActive) {
            if (channels == 1) {
                for (f in 0 until srcFrames) {
                    val x = input[f].let { if (it.isFinite()) it else 0f }
                    val y1 = b0 * x + l1z1
                    l1z1 = b1 * x - a1 * y1 + l1z2
                    l1z2 = b2 * x - a2 * y1

                    val y2 = b0 * y1 + l2z1
                    l2z1 = b1 * y1 - a1 * y2 + l2z2
                    l2z2 = b2 * y1 - a2 * y2
                    input[f] = y2
                }
            } else {
                for (f in 0 until srcFrames) {
                    val idxL = f * 2
                    val idxR = idxL + 1
                    val xL = input[idxL].let { if (it.isFinite()) it else 0f }
                    val xR = input[idxR].let { if (it.isFinite()) it else 0f }

                    val yL1 = b0 * xL + l1z1
                    l1z1 = b1 * xL - a1 * yL1 + l1z2
                    l1z2 = b2 * xL - a2 * yL1
                    val yL2 = b0 * yL1 + l2z1
                    l2z1 = b1 * yL1 - a1 * yL2 + l2z2
                    l2z2 = b2 * yL1 - a2 * yL2

                    val yR1 = b0 * xR + r1z1
                    r1z1 = b1 * xR - a1 * yR1 + r1z2
                    r1z2 = b2 * xR - a2 * yR1
                    val yR2 = b0 * yR1 + r2z1
                    r2z1 = b1 * yR1 - a1 * yR2 + r2z2
                    r2z2 = b2 * yR1 - a2 * yR2

                    input[idxL] = yL2
                    input[idxR] = yR2
                }
            }
        }

        val stepRatio = srcSampleRate.toDouble() / dstSampleRate.toDouble()
        var pos = frac
        var outFrame = 0
        val maxOut = output.size / channels
        val limit = (srcFrames - 1).toDouble()

        while (pos < limit && outFrame < maxOut) {
            val idx0 = floor(pos).toInt()
            val fracPart = (pos - idx0).toFloat()

            if (channels == 1) {
                val s0 = if (idx0 < 0) (if (hasPrev) prevL else input[0]) else input[idx0]
                val nextIdx = (idx0 + 1).coerceIn(0, srcFrames - 1)
                val s1 = input[nextIdx]
                output[outFrame] = s0 + (s1 - s0) * fracPart
            } else {
                val l0: Float
                val r0: Float
                if (idx0 < 0) {
                    l0 = if (hasPrev) prevL else input[0]
                    r0 = if (hasPrev) prevR else input[1]
                } else {
                    l0 = input[idx0 * 2]
                    r0 = input[idx0 * 2 + 1]
                }
                val nextIdx = (idx0 + 1).coerceIn(0, srcFrames - 1)
                val l1 = input[nextIdx * 2]
                val r1 = input[nextIdx * 2 + 1]
                output[outFrame * 2] = l0 + (l1 - l0) * fracPart
                output[outFrame * 2 + 1] = r0 + (r1 - r0) * fracPart
            }
            outFrame++
            pos += stepRatio
        }

        prevL = if (channels == 1) input[srcFrames - 1] else input[(srcFrames - 1) * 2]
        prevR = if (channels == 1) prevL else input[(srcFrames - 1) * 2 + 1]
        hasPrev = true
        frac = pos - srcFrames
        return outFrame
    }
}
