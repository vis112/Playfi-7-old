package com.audia.dsp

import android.os.Build
import java.io.Closeable
import java.nio.ByteBuffer

/**
 * Single Kotlin JNI wrapper for the native AudiaDSP C++17 engine.
 * Thread-safe parameter updates via native atomics; zero-allocation real-time [process] / [processDirect].
 */
class AudiaDSP(
    sampleRate: Int = 48000,
    channelCount: Int = 2,
) : Closeable {

    private var nativeHandle: Long = 0L

    init {
        if (ensureNativeLoaded()) {
            nativeHandle = nativeCreate()
            check(nativeHandle != 0L) { "Failed to allocate native AudiaDSP processor." }
            require(setSampleRate(sampleRate)) {
                "Unsupported sample rate: $sampleRate (expected 44100 or 48000)."
            }
            require(setChannelCount(channelCount)) {
                "Unsupported channel count: $channelCount (expected 1 or 2)."
            }
        }
    }

    val isReleased: Boolean
        get() = nativeHandle == 0L

    fun setSampleRate(sampleRate: Int): Boolean {
        val h = nativeHandle
        if (h == 0L) return false
        return nativeSetSampleRate(h, sampleRate)
    }

    fun setChannelCount(channelCount: Int): Boolean {
        val h = nativeHandle
        if (h == 0L) return false
        return nativeSetChannelCount(h, channelCount)
    }

    fun process(input: FloatArray, output: FloatArray, numFrames: Int): Boolean {
        val h = nativeHandle
        if (h == 0L || numFrames <= 0) return false
        return nativeProcess(h, input, output, numFrames)
    }

    fun processDirect(
        directInput: ByteBuffer,
        directOutput: ByteBuffer,
        numFrames: Int,
    ): Boolean {
        val h = nativeHandle
        if (h == 0L || numFrames <= 0) return false
        require(directInput.isDirect && directOutput.isDirect) {
            "directInput and directOutput must be direct ByteBuffers."
        }
        return nativeProcessDirect(h, directInput, directOutput, numFrames)
    }

    fun reset() {
        val h = nativeHandle
        if (h != 0L) nativeReset(h)
    }

    fun setEnabled(enabled: Boolean) {
        val h = nativeHandle
        if (h != 0L) nativeSetEnabled(h, enabled)
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        val h = nativeHandle
        if (h != 0L) nativeSetEqualizerEnabled(h, enabled)
    }

    fun setEqualizerPreamp(preampDb: Float) {
        val h = nativeHandle
        if (h != 0L) nativeSetEqualizerPreamp(h, preampDb)
    }

    fun setEqualizerBand(
        bandIndex: Int,
        gainDb: Float,
        q: Float = getDefaultQForBand(bandIndex),
    ): Boolean {
        val h = nativeHandle
        if (h == 0L) return false
        return nativeSetEqualizerBand(h, bandIndex, gainDb, q)
    }

    fun setBassBoost(
        enabled: Boolean,
        strength: Float,
        centerFreqHz: Float = 60.0f,
        q: Float = 0.70710678f,
    ) {
        val h = nativeHandle
        if (h != 0L) nativeSetBassBoost(h, enabled, strength, centerFreqHz, q)
    }

    fun setSubBass(frequencyEnabled: Boolean, volumeEnabled: Boolean, strengthDb: Float, cutoffHz: Float) {
        val h = nativeHandle
        if (h != 0L) nativeSetSubBass(h, frequencyEnabled, volumeEnabled, strengthDb, cutoffHz)
    }

    fun setTrebleBoost(
        enabled: Boolean,
        strength: Float,
        centerFreqHz: Float = 7500.0f,
        q: Float = 1.0f,
    ) {
        val h = nativeHandle
        if (h != 0L) nativeSetTrebleBoost(h, enabled, strength, centerFreqHz, q)
    }

    fun setReverb(
        enabled: Boolean,
        roomSizePercent: Float,
        decaySeconds: Float,
        dampingPercent: Float,
        wetPercent: Float,
        dryPercent: Float,
        spreadPercent: Float,
        distancePercent: Float = 35.0f,
    ) {
        val h = nativeHandle
        if (h != 0L) {
            nativeSetReverb(
                h,
                enabled,
                roomSizePercent,
                decaySeconds,
                dampingPercent,
                wetPercent,
                dryPercent,
                spreadPercent,
                distancePercent,
            )
        }
    }

    fun setReverbAlgorithm(algorithm: Int) {
        val h = nativeHandle
        if (h != 0L) nativeSetReverbAlgorithm(h, algorithm)
    }

    fun setStereoPosition(pan: Float, balance: Float = 0.0f) {
        val h = nativeHandle
        if (h != 0L) nativeSetStereoPosition(h, pan, balance)
    }

    fun setMonoMode(monoEnabled: Boolean) {
        val h = nativeHandle
        if (h != 0L) nativeSetMonoMode(h, monoEnabled)
    }

    fun setMasterGain(gainDb: Float) {
        val h = nativeHandle
        if (h != 0L) nativeSetMasterGain(h, gainDb)
    }

    fun setInputHeadroom(headroomDb: Float) {
        val h = nativeHandle
        if (h != 0L) nativeSetInputHeadroom(h, headroomDb)
    }

    override fun close() {
        val h = nativeHandle
        if (h != 0L) {
            nativeHandle = 0L
            nativeDestroy(h)
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeSetSampleRate(handle: Long, sampleRate: Int): Boolean
    private external fun nativeSetChannelCount(handle: Long, channelCount: Int): Boolean
    private external fun nativeProcess(handle: Long, input: FloatArray, output: FloatArray, numFrames: Int): Boolean
    private external fun nativeProcessDirect(handle: Long, input: ByteBuffer, output: ByteBuffer, numFrames: Int): Boolean
    private external fun nativeReset(handle: Long)
    private external fun nativeSetEnabled(handle: Long, enabled: Boolean)
    private external fun nativeSetEqualizerEnabled(handle: Long, enabled: Boolean)
    private external fun nativeSetEqualizerPreamp(handle: Long, preampDb: Float)
    private external fun nativeSetEqualizerBand(handle: Long, bandIndex: Int, gainDb: Float, q: Float): Boolean
    private external fun nativeSetBassBoost(handle: Long, enabled: Boolean, strength: Float, centerFreqHz: Float, q: Float)
    private external fun nativeSetSubBass(handle: Long, frequencyEnabled: Boolean, volumeEnabled: Boolean, strengthDb: Float, cutoffHz: Float)
    private external fun nativeSetTrebleBoost(handle: Long, enabled: Boolean, strength: Float, centerFreqHz: Float, q: Float)
    private external fun nativeSetReverb(handle: Long, enabled: Boolean, roomSizePercent: Float, decaySeconds: Float, dampingPercent: Float, wetPercent: Float, dryPercent: Float, spreadPercent: Float, distancePercent: Float)
    private external fun nativeSetReverbAlgorithm(handle: Long, algorithm: Int)
    private external fun nativeSetStereoPosition(handle: Long, pan: Float, balance: Float)
    private external fun nativeSetMonoMode(handle: Long, monoEnabled: Boolean)
    private external fun nativeSetMasterGain(handle: Long, gainDb: Float)
    private external fun nativeSetInputHeadroom(handle: Long, headroomDb: Float)

    companion object {
        val EQ_CENTER_FREQUENCIES_HZ = floatArrayOf(
            32f, 46f, 64f, 128f, 256f, 512f, 1000f, 2000f, 4000f, 8000f, 16000f,
        )

        val EQ_DEFAULT_Q_VALUES = floatArrayOf(0.90f, 0.95f, 1.00f, 1.05f, 1.10f, 1.15f, 1.20f, 1.20f, 1.20f, 1.10f, 0.90f)

        val EQ_BAND_LABELS = listOf(
            "32Hz", "46Hz", "64Hz", "128Hz", "256Hz", "512Hz",
            "1kHz", "2kHz", "4kHz", "8kHz", "16kHz",
        )

        const val EQ_BAND_COUNT = 11
        const val EQ_MIN_GAIN_MB = -2000
        const val EQ_MAX_GAIN_MB = 2000

        fun getDefaultQForBand(bandIndex: Int): Float =
            EQ_DEFAULT_Q_VALUES.getOrElse(bandIndex) { 1.4f }

        @Volatile
        private var loadAttempted: Boolean = false

        @Volatile
        private var nativeLoaded: Boolean = false

        @Volatile
        private var loadError: Throwable? = null

        val isNativeLoaded: Boolean
            get() = ensureNativeLoaded()

        fun ensureNativeLoaded(): Boolean {
            if (loadAttempted) return nativeLoaded
            synchronized(this) {
                if (loadAttempted) return nativeLoaded
                nativeLoaded = try {
                    System.loadLibrary("audia_dsp")
                    true
                } catch (err: UnsatisfiedLinkError) {
                    loadError = err
                    false
                }
                loadAttempted = true
                return nativeLoaded
            }
        }

        private fun isRobolectricEnvironment(): Boolean =
            "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
    }
}
