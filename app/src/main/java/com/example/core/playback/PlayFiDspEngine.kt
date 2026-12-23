package com.example.core.playback

import android.media.MediaPlayer
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.audia.dsp.AudiaDSP
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.CustomPresetTarget
import com.example.core.model.DspPlaybackTarget
import java.lang.ref.WeakReference
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.ln
import kotlin.math.max

/**
 * Shared real-time DSP engine for audio and video playback.
 *
 * The engine prefers the C++17 AudiaDSP implementation when its JNI library loads, and falls
 * back to the pure-Kotlin PCM processor when native loading is unavailable. Audio and video
 * each own independent processor state and matching output-protection stages.
 */
class PlayFiDspEngine {

    private val targetLock = Any()
    private var activeTarget: DspPlaybackTarget = DspPlaybackTarget.STANDBY

    // Native AudiaDSP state for decoded float32 PCM audio & video playback
    // Read lock permits lock-free atomic parameter updates from UI sliders concurrently with PCM rendering
    // without blocking the audio callback; write lock serializes create/reset/sample-rate/destroy lifecycle.
    private val audioNativeLock = ReentrantReadWriteLock()
    private var audiaDsp: AudiaDSP? = null
    private val audioKotlinDsp = KotlinAudiaDspProcessor()
    private var nativeSampleRate: Int = 48000
    private var nativeChannelCount: Int = 2

    private val videoNativeLock = ReentrantReadWriteLock()
    private var videoAudiaDsp: AudiaDSP? = null
    private val videoKotlinDsp = KotlinAudiaDspProcessor()
    private var videoSampleRate: Int = 48000
    private var videoChannelCount: Int = 2

    // Player references are retained only for output level and stereo balance.
    // All EQ, bass, surround and reverb processing is performed by the software DSP chain.
    private val sessionEffectsLock = Any()
    private var attachedSessionId: Int = 0
    private var attachedPlayerRef: WeakReference<MediaPlayer>? = null
    private var attachedExoPlayerRef: WeakReference<ExoPlayer>? = null

    @Volatile
    private var audioCurrentSettings: AudioFxSettings = AudioFxSettings()

    @Volatile
    private var videoCurrentSettings: AudioFxSettings = AudioFxSettings()

    fun prepareNativeAudioDsp(
        sampleRate: Int,
        channelCount: Int,
        onCapabilitiesChanged: ((bandLabels: List<String>, minMb: Int, maxMb: Int) -> Unit)? = null,
    ) {
        synchronized(sessionEffectsLock) {
            releaseSessionEffectsLocked()
            attachedPlayerRef = null
            attachedExoPlayerRef = null
            attachedSessionId = 0
        }
        val activeAudioSettings = audioCurrentSettings
        audioNativeLock.write {
            nativeSampleRate = if (sampleRate == 44100 || sampleRate == 48000) sampleRate else 48000
            nativeChannelCount = 2

            audioKotlinDsp.configureFormat(nativeSampleRate, nativeChannelCount)
            audioKotlinDsp.updateSettings(activeAudioSettings)
            audioKotlinDsp.reset()

            val dsp = audiaDsp?.takeUnless { it.isReleased }
                ?: AudiaDSP(nativeSampleRate, nativeChannelCount).also { audiaDsp = it }
            if (AudiaDSP.isNativeLoaded) {
                dsp.setSampleRate(nativeSampleRate)
                dsp.setChannelCount(nativeChannelCount)
                dsp.reset()
                applyToAudiaDsp(dsp, activeAudioSettings)
            }
        }
        synchronized(targetLock) {
            activeTarget = DspPlaybackTarget.AUDIO
        }
        onCapabilitiesChanged?.invoke(
            AudiaDSP.EQ_BAND_LABELS,
            AudiaDSP.EQ_MIN_GAIN_MB,
            AudiaDSP.EQ_MAX_GAIN_MB,
        )
    }

    fun processNativeAudioPcm(interleavedPcm: FloatArray, numFrames: Int): Boolean {
        if (numFrames <= 0) return false
        return audioNativeLock.read {
            if (AudiaDSP.isNativeLoaded) {
                val dsp = audiaDsp ?: return@read false
                !dsp.isReleased && dsp.process(interleavedPcm, interleavedPcm, numFrames)
            } else {
                audioKotlinDsp.processBlock(interleavedPcm, numFrames)
                true
            }
        }
    }

    fun resetNativeAudioDsp() {
        audioNativeLock.write {
            audiaDsp?.takeUnless { it.isReleased }?.reset()
            audioKotlinDsp.reset()
        }
    }

    fun detachNativeAudioDsp() {
        audioNativeLock.write {
            audiaDsp?.takeUnless { it.isReleased }?.reset()
            audioKotlinDsp.reset()
        }
        synchronized(targetLock) {
            if (activeTarget == DspPlaybackTarget.AUDIO) {
                activeTarget = DspPlaybackTarget.STANDBY
            }
        }
    }

    fun prepareVideoAudioDsp(
        sampleRate: Int,
        channelCount: Int,
        onCapabilitiesChanged: ((bandLabels: List<String>, minMb: Int, maxMb: Int) -> Unit)? = null,
    ) {
        synchronized(sessionEffectsLock) {
            releaseSessionEffectsLocked()
            attachedPlayerRef = null
            attachedExoPlayerRef = null
            attachedSessionId = 0
        }
        val activeVideoSettings = videoCurrentSettings
        videoNativeLock.write {
            videoSampleRate = if (sampleRate == 44100 || sampleRate == 48000) sampleRate else 48000
            videoChannelCount = 2

            videoKotlinDsp.configureFormat(videoSampleRate, videoChannelCount)
            videoKotlinDsp.updateSettings(activeVideoSettings)
            videoKotlinDsp.reset()

            val dsp = videoAudiaDsp?.takeUnless { it.isReleased }
                ?: AudiaDSP(videoSampleRate, videoChannelCount).also { videoAudiaDsp = it }
            if (AudiaDSP.isNativeLoaded) {
                dsp.setSampleRate(videoSampleRate)
                dsp.setChannelCount(videoChannelCount)
                dsp.reset()
                applyToAudiaDsp(dsp, activeVideoSettings)
            }
        }
        synchronized(targetLock) {
            activeTarget = DspPlaybackTarget.VIDEO
        }
        onCapabilitiesChanged?.invoke(
            AudiaDSP.EQ_BAND_LABELS,
            AudiaDSP.EQ_MIN_GAIN_MB,
            AudiaDSP.EQ_MAX_GAIN_MB,
        )
    }

    fun processVideoAudioPcm(interleavedPcm: FloatArray, numFrames: Int): Boolean {
        if (numFrames <= 0) return false
        return videoNativeLock.read {
            if (AudiaDSP.isNativeLoaded) {
                val dsp = videoAudiaDsp ?: return@read false
                !dsp.isReleased && dsp.process(interleavedPcm, interleavedPcm, numFrames)
            } else {
                videoKotlinDsp.processBlock(interleavedPcm, numFrames)
                true
            }
        }
    }

    fun resetVideoAudioDsp() {
        videoNativeLock.write {
            videoAudiaDsp?.takeUnless { it.isReleased }?.reset()
            videoKotlinDsp.reset()
        }
    }

    fun detachVideoAudioDsp() {
        videoNativeLock.write {
            videoAudiaDsp?.takeUnless { it.isReleased }?.reset()
            videoKotlinDsp.reset()
        }
        synchronized(sessionEffectsLock) {
            releaseSessionEffectsLocked()
            attachedPlayerRef = null
            attachedExoPlayerRef = null
            attachedSessionId = 0
        }
        synchronized(targetLock) {
            if (activeTarget == DspPlaybackTarget.VIDEO) {
                activeTarget = DspPlaybackTarget.STANDBY
            }
        }
    }

    fun attachSession(
        mediaPlayer: MediaPlayer,
        audioSessionId: Int,
        target: DspPlaybackTarget,
        onCapabilitiesChanged: ((bandLabels: List<String>, minMb: Int, maxMb: Int) -> Unit)? = null,
    ) {
        if (audioSessionId == 0) return
        val activeSettings = if (target == DspPlaybackTarget.VIDEO) {
            videoCurrentSettings
        } else {
            audioCurrentSettings
        }
        synchronized(sessionEffectsLock) {
            val sameTarget = synchronized(targetLock) { activeTarget == target }
            if (attachedSessionId == audioSessionId &&
                sameTarget &&
                attachedPlayerRef?.get() === mediaPlayer
            ) {
                applySessionEffectsLocked(activeSettings)
                return
            }

            releaseSessionEffectsLocked()
            attachedSessionId = audioSessionId
            synchronized(targetLock) { activeTarget = target }
            attachedExoPlayerRef = null
            attachedPlayerRef = WeakReference(mediaPlayer)

            applySessionEffectsLocked(activeSettings)
        }

        // Preserve unified 11-band AudiaDSP scale when Video AudioFX sheet opens
        onCapabilitiesChanged?.invoke(
            AudiaDSP.EQ_BAND_LABELS,
            AudiaDSP.EQ_MIN_GAIN_MB,
            AudiaDSP.EQ_MAX_GAIN_MB,
        )
    }

    @OptIn(UnstableApi::class)
    fun attachExoPlayerSession(
        exoPlayer: ExoPlayer,
        audioSessionId: Int,
        target: DspPlaybackTarget,
        onCapabilitiesChanged: ((bandLabels: List<String>, minMb: Int, maxMb: Int) -> Unit)? = null,
    ) {
        if (audioSessionId == 0) return
        val activeSettings = if (target == DspPlaybackTarget.VIDEO) {
            videoCurrentSettings
        } else {
            audioCurrentSettings
        }
        synchronized(sessionEffectsLock) {
            val sameTarget = synchronized(targetLock) { activeTarget == target }
            if (attachedSessionId == audioSessionId &&
                sameTarget &&
                attachedExoPlayerRef?.get() === exoPlayer
            ) {
                applySessionEffectsLocked(activeSettings)
                return
            }

            releaseSessionEffectsLocked()
            attachedSessionId = audioSessionId
            synchronized(targetLock) { activeTarget = target }
            attachedPlayerRef = null
            attachedExoPlayerRef = WeakReference(exoPlayer)

            applySessionEffectsLocked(activeSettings)
        }

        onCapabilitiesChanged?.invoke(
            AudiaDSP.EQ_BAND_LABELS,
            AudiaDSP.EQ_MIN_GAIN_MB,
            AudiaDSP.EQ_MAX_GAIN_MB,
        )
    }

    fun detachSession(target: DspPlaybackTarget) {
        val shouldDetach = synchronized(targetLock) {
            if (activeTarget != target) {
                false
            } else {
                activeTarget = DspPlaybackTarget.STANDBY
                true
            }
        }
        if (!shouldDetach) return
        if (target == DspPlaybackTarget.VIDEO) {
            videoNativeLock.write {
                videoAudiaDsp?.takeUnless { it.isReleased }?.reset()
            }
        }
        synchronized(sessionEffectsLock) {
            releaseSessionEffectsLocked()
            attachedPlayerRef = null
            attachedExoPlayerRef = null
            attachedSessionId = 0
        }
    }

    fun currentAppliedSettings(): AudioFxSettings =
        if (synchronized(targetLock) { activeTarget == DspPlaybackTarget.VIDEO }) {
            videoCurrentSettings
        } else {
            audioCurrentSettings
        }

    fun currentAudioAppliedSettings(): AudioFxSettings = audioCurrentSettings

    fun currentVideoAppliedSettings(): AudioFxSettings = videoCurrentSettings

    fun applySettings(
        settings: AudioFxSettings,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) {
        val safeSettings = AudioFxPresetValidator.sanitizeSettings(settings)
        val applyAudio = target == CustomPresetTarget.AUDIO || target == CustomPresetTarget.BOTH
        val applyVideo = target == CustomPresetTarget.VIDEO || target == CustomPresetTarget.BOTH

        if (applyAudio) {
            audioCurrentSettings = safeSettings
            audioKotlinDsp.updateSettings(safeSettings)
        }
        if (applyVideo) {
            videoCurrentSettings = safeSettings
            videoKotlinDsp.updateSettings(safeSettings)
        }

        if (AudiaDSP.isNativeLoaded) {
            if (applyAudio) {
                audioNativeLock.read {
                    audiaDsp?.takeUnless { it.isReleased }?.let { dsp ->
                        applyToAudiaDsp(dsp, safeSettings)
                    }
                }
            }
            if (applyVideo) {
                videoNativeLock.read {
                    videoAudiaDsp?.takeUnless { it.isReleased }?.let { dsp ->
                        applyToAudiaDsp(dsp, safeSettings)
                    }
                }
            }
        }
        val currentPlaybackTarget = synchronized(targetLock) { activeTarget }
        val shouldRefreshSession = (currentPlaybackTarget == DspPlaybackTarget.VIDEO && applyVideo) ||
            (currentPlaybackTarget != DspPlaybackTarget.VIDEO && applyAudio)
        if (shouldRefreshSession && attachedSessionId != 0) {
            synchronized(sessionEffectsLock) {
                if (attachedSessionId != 0) {
                    applySessionEffectsLocked(safeSettings)
                }
            }
        }
    }

    fun releaseAll() {
        synchronized(sessionEffectsLock) {
            releaseSessionEffectsLocked()
            attachedPlayerRef = null
            attachedExoPlayerRef = null
            attachedSessionId = 0
        }
        audioNativeLock.write {
            audiaDsp?.close()
            audiaDsp = null
        }
        videoNativeLock.write {
            videoAudiaDsp?.close()
            videoAudiaDsp = null
        }
        synchronized(targetLock) {
            activeTarget = DspPlaybackTarget.STANDBY
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun applySessionEffectsLocked(settings: AudioFxSettings) {
        // The PCM DSP path already applies Stereo Control and all audio effects.
        // Keep platform player gain at unity to prevent a second balance/volume stage.
        attachedPlayerRef?.get()?.let { player ->
            runCatching { player.setVolume(1.0f, 1.0f) }
        }
        attachedExoPlayerRef?.get()?.let { exo ->
            runCatching { exo.volume = 1.0f }
        }
    }

    private fun releaseSessionEffectsLocked() {
        // Clear only output gain/balance. No Android session DSP effects are attached.
        runCatching { attachedPlayerRef?.get()?.setVolume(1.0f, 1.0f) }
        runCatching { attachedExoPlayerRef?.get()?.volume = 1.0f }
    }

    companion object {
        internal fun applyToAudiaDsp(dsp: AudiaDSP, settings: AudioFxSettings) {
            if (!AudiaDSP.isNativeLoaded || dsp.isReleased) return

            // Keep three-band peak protection and final anti-clipping always enabled.
            dsp.setEnabled(true)

            // Keep input headroom at unity. EQ and Bass must not change the master gain.
            dsp.setInputHeadroom(0.0f)

            // 1. PlayFi 11-band Equalizer.
            dsp.setEqualizerEnabled(settings.equalizerEnabled)
            dsp.setEqualizerPreamp(0.0f)
            for (band in 0 until AudiaDSP.EQ_BAND_COUNT) {
                val gainDb = (settings.eqBandLevelsMb.getOrElse(band) { 0 }
                    .coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB)) / 100.0f
                dsp.setEqualizerBand(band, gainDb, AudiaDSP.getDefaultQForBand(band))
            }

            // 2. Mono subwoofer path: low-pass sub extraction, not a broad mid-bass shelf.
            val bassStrengthDb = settings.bassBoostStrength.coerceIn(0, 1000) * 20.0f / 1000.0f
            dsp.setSubBass(
                frequencyEnabled = settings.bassBoostEnabled && settings.bassSubFrequencyEnabled,
                volumeEnabled = settings.bassBoostEnabled && settings.bassSubVolumeEnabled,
                strengthDb = bassStrengthDb,
                cutoffHz = settings.bassSubFrequencyHz.coerceIn(20f, 60f),
            )

            // 3. Treble Boost (5 kHz - 20 kHz)
            val trebleStrength = (settings.trebleBoostStrength.coerceIn(0, 1000) / 1000.0f)
            dsp.setTrebleBoost(
                enabled = settings.trebleBoostEnabled,
                strength = trebleStrength,
                centerFreqHz = 5600.0f,
                q = 0.70710678f,
            )

            // 4. Stereo Reverb: conservative parallel wet send; preserve the dry signal.
            val room = reverbParamsForPreset(settings.reverbPreset)
            val sendNorm = settings.reverbSendLevel.coerceIn(0f, 1f)
            val wetPercent = if (settings.reverbEnabled) {
                sendNorm * 100.0f
            } else {
                0.0f
            }
            // Keep foreground direct vocals & instruments focused while ambience expands behind them.
            val dryPercent = 100.0f
            dsp.setReverbAlgorithm(room.algorithm)
            dsp.setReverb(
                enabled = settings.reverbEnabled,
                roomSizePercent = room.roomSizePercent,
                decaySeconds = room.decaySeconds,
                dampingPercent = room.dampingPercent,
                wetPercent = wetPercent,
                dryPercent = dryPercent,
                spreadPercent = settings.reverbSpreadPercent.coerceIn(0f, 100f),
                distancePercent = settings.reverbDistancePercent.coerceIn(0f, 100f),
            )

            // 7. Master Gain is independent from EQ and stereo controls.
            // Keep it in the requested -20 dB .. +20 dB range for both playback paths.
            if (settings.stereoControlEnabled) {
                dsp.setStereoPosition(pan = 0.0f, balance = settings.stereoBalance.coerceIn(-1f, 1f))
                dsp.setMonoMode(settings.stereoMonoMode)
            } else {
                dsp.setStereoPosition(pan = 0.0f, balance = 0.0f)
                dsp.setMonoMode(false)
            }
            dsp.setMasterGain(settings.inputGainDb.coerceIn(-20f, 20f))
        }

        private data class ReverbRoomParams(
            val algorithm: Int,
            val roomSizePercent: Float,
            val decaySeconds: Float,
            val dampingPercent: Float,
            val spreadPercent: Float,
            val distancePercent: Float,
        )

        private fun reverbParamsForPreset(preset: AudioFxReverbPreset): ReverbRoomParams = when (preset) {
            AudioFxReverbPreset.SMALL_ROOM -> ReverbRoomParams(0, 36f, 0.85f, 50f, 76f, 20f)
            AudioFxReverbPreset.MEDIUM_ROOM -> ReverbRoomParams(1, 54f, 1.40f, 54f, 86f, 34f)
            AudioFxReverbPreset.LARGE_ROOM -> ReverbRoomParams(2, 72f, 2.10f, 40f, 94f, 48f)
            AudioFxReverbPreset.MEDIUM_HALL -> ReverbRoomParams(3, 88f, 3.10f, 28f, 98f, 68f)
            AudioFxReverbPreset.LARGE_HALL -> ReverbRoomParams(4, 92f, 3.85f, 32f, 100f, 76f)
            AudioFxReverbPreset.PLATE -> ReverbRoomParams(5, 76f, 2.75f, 34f, 100f, 58f)
        }
    }
}
