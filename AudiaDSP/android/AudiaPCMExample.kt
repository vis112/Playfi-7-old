package com.audia.dsp.example

import com.audia.dsp.AudiaDSP

/**
 * Standalone PCM buffer processing integration example.
 * Independent of any specific media player or Android UI framework.
 */
class AudiaPCMExample(
    sampleRate: Int = 48000,
    channelCount: Int = 2,
) {
    private val dsp = AudiaDSP(sampleRate = sampleRate, channelCount = channelCount)

    fun configureWarmStudioProfile() {
        dsp.setEnabled(true)
        dsp.setEqualizerEnabled(true)
        dsp.setEqualizerBand(bandIndex = 0, gainDb = 2.5f)  // 32 Hz
        dsp.setEqualizerBand(bandIndex = 2, gainDb = 3.0f)  // 64 Hz
        dsp.setEqualizerBand(bandIndex = 6, gainDb = -1.0f) // 1000 Hz
        dsp.setEqualizerBand(bandIndex = 9, gainDb = 2.0f)  // 8000 Hz
        dsp.setSubBass(frequencyEnabled = true, volumeEnabled = true, strengthDb = 9f, cutoffHz = 32f)
        dsp.setTrebleBoost(enabled = true, strength = 0.30f, centerFreqHz = 7500f, q = 0.707f)
        dsp.setReverb(
            enabled = true,
            roomSizePercent = 45f,
            decaySeconds = 1.2f,
            dampingPercent = 55f,
            wetPercent = 16f,
            dryPercent = 100f,
            spreadPercent = 90f,
        )
        dsp.setStereoPosition(pan = 0.0f, balance = 0.0f)
        dsp.setMonoMode(false)
        dsp.setMasterGain(0.0f)
    }

    /**
     * Processes a caller-supplied float32 interleaved PCM buffer into [outputBuffer]
     * without allocating inside the audio callback.
     */
    fun processPcmBuffer(
        inputBuffer: FloatArray,
        outputBuffer: FloatArray,
        numFrames: Int,
    ): Boolean {
        return dsp.process(inputBuffer, outputBuffer, numFrames)
    }

    fun release() {
        dsp.close()
    }
}
