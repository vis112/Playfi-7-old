package com.example.core.playback

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.audia.dsp.AudiaDSP
import com.example.R
import com.example.core.data.CustomAudioFxPresetRepository
import com.example.core.data.DeviceMediaRepository
import com.example.core.data.PersistedAudioFxPresetState
import com.example.core.data.PresetMutationResult
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.AudioMediaItem
import com.example.core.model.CustomAudioFxPreset
import com.example.core.model.CustomPresetTarget
import com.example.core.model.DspPlaybackTarget
import com.example.core.model.RepeatMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

data class PlayFiAudioHostState(
    val allAudios: List<AudioMediaItem> = emptyList(),
    val featuredAudio: AudioMediaItem? = null,
    val activeAudio: AudioMediaItem? = null,
    val playbackQueue: List<AudioMediaItem> = emptyList(),
    val queueLabel: String = "",
    val isAudioPlaying: Boolean = false,
    val hasAudioPlaybackStarted: Boolean = false,
    val audioPositionMs: Long = 0L,
    val audioDurationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val audioFxSettings: AudioFxSettings = AudioFxSettings(),
    val videoAudioFxSettings: AudioFxSettings = AudioFxSettings(),
    val customPresets: List<CustomAudioFxPreset> = emptyList(),
    val activeCustomPresetId: String? = null,
    val isAudioFxPresetModified: Boolean = false,
    val activeVideoCustomPresetId: String? = null,
    val isVideoAudioFxPresetModified: Boolean = false,
    val eqBandLabels: List<String> = AudiaDSP.EQ_BAND_LABELS,
    val eqMinLevelMb: Int = AudiaDSP.EQ_MIN_GAIN_MB,
    val eqMaxLevelMb: Int = AudiaDSP.EQ_MAX_GAIN_MB,
    val activeDspTarget: DspPlaybackTarget = DspPlaybackTarget.STANDBY,
    val isAudioResumeEnabled: Boolean = true,
    val isDeviceFloatingPlayerEnabled: Boolean = true,
)

data class SuspendedAudioSnapshot(
    val audio: AudioMediaItem,
    val baseQueue: List<AudioMediaItem>,
    val shuffledQueue: List<AudioMediaItem>,
    val hasCustomQueue: Boolean,
    val queueLabel: String,
    val positionMs: Long,
    val durationMs: Long,
    val wasPlaying: Boolean,
    val hasPlaybackStarted: Boolean,
)

/**
 * Application-scoped audio playback & DSP runtime so active audio playback, queue progression,
 * and lock-screen/notification controls remain alive even if MainActivity is swiped from Recent Apps.
 */
class PlayFiAudioPlaybackHost private constructor(
    private val application: Application,
) {
    val repository = DeviceMediaRepository(application.applicationContext)
    val presetRepository = CustomAudioFxPresetRepository(application.applicationContext)
    val dspEngine = PlayFiDspEngine()
    val audioController: PlayFiAudioController = PlayFiAudioController(
        context = application.applicationContext,
        dspEngine = dspEngine,
        onCapabilitiesDetected = { labels, minMb, maxMb ->
            onDspCapabilitiesDetected(labels, minMb, maxMb)
        },
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var baseQueue: List<AudioMediaItem> = emptyList()
    private var shuffledQueue: List<AudioMediaItem> = emptyList()
    private var hasCustomQueue: Boolean = false
    private var hasExplicitAudioSelection: Boolean = false
    private var currentQueueLabel: String = application.getString(R.string.cat_all)

    @Volatile
    var suspendedAudioSnapshot: SuspendedAudioSnapshot? = null

    @Volatile
    private var videoDelegate: PlayFiPlaybackCommandListener? = null

    @Volatile
    private var isVideoActiveProvider: () -> Boolean = { false }

    @Volatile
    private var onVideoTakeoverCallback: (() -> Unit)? = null

    @Volatile
    private var hasSessionFxMutation: Boolean = false

    private val presetWriteMutex = Mutex()
    private val pendingPresetWrites = AtomicInteger(0)
    private val initialPresetsLoaded = CompletableDeferred<Unit>()
    @Volatile
    private var lastPresetWriteJob: Job? = null
    @Volatile
    private var lastPersistedResumeUri: String? = null
    @Volatile
    private var lastPersistedResumePosMs: Long = -1L
    private var playbackProgressJob: Job? = null

    private val _audioState = MutableStateFlow(
        repository.getAudioFxSettings().let { savedFx ->
            val sanitized = AudioFxPresetValidator.sanitizeSettings(savedFx)
            PlayFiAudioHostState(
                audioFxSettings = sanitized,
                videoAudioFxSettings = sanitized,
                isShuffleEnabled = repository.isShuffleEnabled(),
                repeatMode = repository.getRepeatMode(),
                queueLabel = currentQueueLabel,
                isAudioResumeEnabled = repository.isAudioResumeEnabled(),
                isDeviceFloatingPlayerEnabled = repository.isDeviceFloatingPlayerEnabled(),
            )
        },
    )
    val audioState: StateFlow<PlayFiAudioHostState> = _audioState.asStateFlow()

    private val bridgeCommandListener = object : PlayFiPlaybackCommandListener {
        override fun onPlaybackServiceTogglePlayPause() {
            val delegate = videoDelegate
            if (isVideoActiveProvider() && delegate != null) {
                delegate.onPlaybackServiceTogglePlayPause()
            } else {
                toggleCurrentAudioPlayPause()
            }
        }

        override fun onPlaybackServicePrevious() {
            val delegate = videoDelegate
            if (isVideoActiveProvider() && delegate != null) {
                delegate.onPlaybackServicePrevious()
            } else {
                playPreviousAudio()
            }
        }

        override fun onPlaybackServiceNext() {
            val delegate = videoDelegate
            if (isVideoActiveProvider() && delegate != null) {
                delegate.onPlaybackServiceNext()
            } else {
                playNextAudio()
            }
        }

        override fun onPlaybackServiceStop() {
            val delegate = videoDelegate
            if (isVideoActiveProvider() && delegate != null) {
                delegate.onPlaybackServiceStop()
            } else {
                stopAudioPlayback(hasActiveVideo = false)
            }
        }

        override fun onPlaybackServiceSeekTo(positionMs: Long) {
            val delegate = videoDelegate
            if (isVideoActiveProvider() && delegate != null) {
                delegate.onPlaybackServiceSeekTo(positionMs)
            } else {
                seekAudioTo(positionMs)
            }
        }

        override fun onPlaybackServiceToggleShuffle() {
            toggleShuffle()
        }

        override fun onPlaybackServiceCycleRepeatMode() {
            cycleRepeatMode()
        }
    }

    init {
        PlayFiPlaybackBridge.registerListener(bridgeCommandListener)
        dspEngine.applySettings(_audioState.value.audioFxSettings)
        scope.launch(Dispatchers.IO) {
            AudiaDSP.ensureNativeLoaded()
            dspEngine.applySettings(_audioState.value.audioFxSettings)
        }
        scope.launch(Dispatchers.IO) {
            try {
                val persisted = presetRepository.loadPersistedState()
                applyPersistedPresetsFromStore(persisted, isInitialLoad = true)
            } finally {
                if (!initialPresetsLoaded.isCompleted) {
                    initialPresetsLoaded.complete(Unit)
                }
            }
            presetRepository.stateFlow.collect { persisted ->
                applyPersistedPresetsFromStore(persisted, isInitialLoad = false)
            }
        }
    }

    fun attachVideoHandlers(
        isVideoActive: () -> Boolean,
        commandDelegate: PlayFiPlaybackCommandListener,
        onVideoTakeoverRequired: () -> Unit,
    ) {
        isVideoActiveProvider = isVideoActive
        videoDelegate = commandDelegate
        onVideoTakeoverCallback = onVideoTakeoverRequired
        PlayFiPlaybackBridge.registerListener(bridgeCommandListener)
    }

    fun detachVideoHandlers(commandDelegate: PlayFiPlaybackCommandListener) {
        if (videoDelegate === commandDelegate) {
            videoDelegate = null
            isVideoActiveProvider = { false }
            onVideoTakeoverCallback = null
        }
    }

    fun isBackgroundAudioActive(): Boolean {
        val state = _audioState.value
        return !isVideoActiveProvider() &&
            state.hasAudioPlaybackStarted &&
            (state.isAudioPlaying || audioController.isPlaying())
    }

    fun setAudioResumeEnabled(enabled: Boolean) {
        repository.saveAudioResumeEnabled(enabled)
        _audioState.update { it.copy(isAudioResumeEnabled = enabled) }
    }

    fun setDeviceFloatingPlayerEnabled(enabled: Boolean) {
        repository.saveDeviceFloatingPlayerEnabled(enabled)
        _audioState.update { it.copy(isDeviceFloatingPlayerEnabled = enabled) }
        PlayFiPlaybackService.syncOverlayVisibility(application.applicationContext)
    }

    private fun updateProgressTicker(shouldRun: Boolean) {
        if (!shouldRun) {
            playbackProgressJob?.cancel()
            playbackProgressJob = null
            return
        }
        if (playbackProgressJob?.isActive == true) return
        playbackProgressJob = scope.launch {
            while (isActive) {
                delay(400L)
                val st = _audioState.value
                if (!st.isAudioPlaying || isVideoActiveProvider()) {
                    break
                }
                syncAudioPosition()
                syncAudioServiceNotification(hasActiveVideo = false)
            }
            playbackProgressJob = null
        }
    }

    private fun resolveAudioResumePositionMs(audio: AudioMediaItem): Long {
        if (!_audioState.value.isAudioResumeEnabled) return 0L
        val savedPos = repository.getAudioResumePositionMs(audio.uriString)
        val maxAllowed = if (audio.durationMs > 3_000L) {
            (audio.durationMs - DeviceMediaRepository.AUDIO_RESUME_END_MARGIN_MS).coerceAtLeast(0L)
        } else {
            Long.MAX_VALUE
        }
        return if (savedPos in DeviceMediaRepository.AUDIO_RESUME_MIN_POSITION_MS..maxAllowed) {
            savedPos
        } else {
            0L
        }
    }

    private fun persistActiveAudioResume(force: Boolean = true) {
        val state = _audioState.value
        val active = state.activeAudio ?: return
        if (!state.isAudioResumeEnabled) return
        val hasLiveTrack = audioController.hasActiveTrackFor(active.uriString)
        if (!state.hasAudioPlaybackStarted &&
            !state.isAudioPlaying &&
            !hasLiveTrack &&
            state.audioPositionMs <= 0L
        ) {
            return
        }
        val livePos = if (hasLiveTrack) {
            maxOf(audioController.getCurrentPositionMs(), state.audioPositionMs)
        } else {
            state.audioPositionMs
        }.coerceAtLeast(0L)
        val liveDur = audioController.getDurationMs().takeIf { it > 0L }
            ?: state.audioDurationMs.takeIf { it > 0L }
            ?: active.durationMs
        if (!force &&
            lastPersistedResumeUri == active.uriString &&
            kotlin.math.abs(livePos - lastPersistedResumePosMs) < 1_000L
        ) {
            return
        }
        lastPersistedResumeUri = active.uriString
        lastPersistedResumePosMs = livePos
        repository.saveAudioResumePositionMs(
            uriString = active.uriString,
            positionMs = livePos,
            durationMs = liveDur,
        )
        repository.saveLastAudioSession(
            uriString = active.uriString,
            queueUris = baseQueue.map { it.uriString },
            queueLabel = currentQueueLabel,
        )
    }

    fun onLibraryAudiosRefreshed(
        audios: List<AudioMediaItem>,
        featuredAudio: AudioMediaItem?,
    ) {
        val deduplicatedAudios = audios.distinctBy { it.uriString }
        val audiosByUri = deduplicatedAudios.associateBy { it.uriString }
        val currentState = _audioState.value
        val savedSession = if (!hasExplicitAudioSelection &&
            !currentState.hasAudioPlaybackStarted &&
            currentState.isAudioResumeEnabled
        ) {
            repository.getLastAudioSession()
        } else {
            null
        }
        val restoredSessionAudio = savedSession?.uriString?.let { audiosByUri[it] }

        _audioState.update { state ->
            val resolvedActiveAudio = if (hasExplicitAudioSelection || state.hasAudioPlaybackStarted) {
                state.activeAudio
                    ?.let { current -> deduplicatedAudios.firstOrNull { it.uriString == current.uriString } ?: current }
                    ?: featuredAudio
            } else {
                restoredSessionAudio ?: featuredAudio
            }

            if (restoredSessionAudio != null &&
                !hasCustomQueue &&
                savedSession.queueUris.isNotEmpty()
            ) {
                val restoredQueue = savedSession.queueUris
                    .mapNotNull { audiosByUri[it] }
                    .distinctBy { it.uriString }
                if (restoredQueue.isNotEmpty()) {
                    baseQueue = restoredQueue
                    hasCustomQueue = restoredQueue.size != deduplicatedAudios.size
                    if (savedSession.queueLabel.isNotBlank()) {
                        currentQueueLabel = savedSession.queueLabel
                    }
                }
            } else if (!hasCustomQueue || baseQueue.isEmpty()) {
                baseQueue = deduplicatedAudios
                hasCustomQueue = false
                if (currentQueueLabel.isBlank()) {
                    currentQueueLabel = application.getString(R.string.cat_all)
                }
            } else {
                val refreshedCustom = baseQueue
                    .mapNotNull { audiosByUri[it.uriString] }
                    .distinctBy { it.uriString }
                if (refreshedCustom.isNotEmpty()) {
                    baseQueue = refreshedCustom
                } else {
                    baseQueue = deduplicatedAudios
                    hasCustomQueue = false
                    currentQueueLabel = application.getString(R.string.cat_all)
                }
            }

            val effectiveQueue = syncQueueOrder(
                base = baseQueue,
                shuffle = state.isShuffleEnabled,
                anchor = resolvedActiveAudio,
            )

            val restoredPositionMs = if (restoredSessionAudio != null &&
                state.audioPositionMs == 0L &&
                !state.hasAudioPlaybackStarted
            ) {
                resolveAudioResumePositionMs(restoredSessionAudio)
            } else {
                state.audioPositionMs
            }

            state.copy(
                allAudios = deduplicatedAudios,
                featuredAudio = featuredAudio,
                activeAudio = resolvedActiveAudio,
                playbackQueue = effectiveQueue,
                queueLabel = currentQueueLabel,
                audioPositionMs = restoredPositionMs,
                audioDurationMs = if (state.audioDurationMs > 0L) {
                    state.audioDurationMs
                } else {
                    resolvedActiveAudio?.durationMs ?: 0L
                },
            )
        }
    }

    fun snapshotAudioForVideoTakeover(): SuspendedAudioSnapshot? {
        val state = _audioState.value
        val shouldSnapshot = state.isAudioPlaying ||
            state.hasAudioPlaybackStarted ||
            (hasExplicitAudioSelection && state.activeAudio != null)

        if (shouldSnapshot) {
            state.activeAudio?.let { active ->
                val livePos = if (audioController.hasActiveTrackFor(active.uriString)) {
                    maxOf(audioController.getCurrentPositionMs(), state.audioPositionMs)
                } else {
                    state.audioPositionMs
                }
                val liveDur = audioController.getDurationMs().takeIf { it > 0L }
                    ?: state.audioDurationMs.takeIf { it > 0L }
                    ?: active.durationMs
                suspendedAudioSnapshot = SuspendedAudioSnapshot(
                    audio = active,
                    baseQueue = baseQueue.toList(),
                    shuffledQueue = shuffledQueue.toList(),
                    hasCustomQueue = hasCustomQueue,
                    queueLabel = currentQueueLabel,
                    positionMs = livePos.coerceIn(0L, liveDur.coerceAtLeast(1L)),
                    durationMs = liveDur,
                    wasPlaying = state.isAudioPlaying || audioController.isPlaying(),
                    hasPlaybackStarted = state.hasAudioPlaybackStarted,
                )
            }
        }

        updateProgressTicker(false)
        persistActiveAudioResume(force = true)

        if (state.isAudioPlaying || audioController.hasActiveTrack()) {
            audioController.stop()
        }

        val snapshot = suspendedAudioSnapshot
        _audioState.update {
            it.copy(
                isAudioPlaying = false,
                audioPositionMs = snapshot?.positionMs ?: it.audioPositionMs,
                audioDurationMs = snapshot?.durationMs ?: it.audioDurationMs,
                activeDspTarget = DspPlaybackTarget.VIDEO,
            )
        }
        return snapshot
    }

    fun restoreAudioAfterVideoDismiss(hasActiveVideoAfterDismiss: Boolean) {
        val snapshot = suspendedAudioSnapshot
        suspendedAudioSnapshot = null

        if (snapshot != null) {
            baseQueue = snapshot.baseQueue.distinctBy { it.uriString }
            shuffledQueue = if (_audioState.value.isShuffleEnabled) {
                snapshot.shuffledQueue.distinctBy { it.uriString }
            } else {
                emptyList()
            }
            hasCustomQueue = snapshot.hasCustomQueue
            currentQueueLabel = snapshot.queueLabel
            hasExplicitAudioSelection = true
        }

        _audioState.update { state ->
            val restoredQueue = if (snapshot != null) {
                syncQueueOrder(
                    base = baseQueue,
                    shuffle = state.isShuffleEnabled,
                    anchor = snapshot.audio,
                )
            } else {
                state.playbackQueue
            }
            state.copy(
                activeAudio = snapshot?.audio ?: state.activeAudio,
                playbackQueue = restoredQueue,
                queueLabel = snapshot?.queueLabel ?: state.queueLabel,
                audioPositionMs = snapshot?.positionMs ?: state.audioPositionMs,
                audioDurationMs = snapshot?.durationMs ?: state.audioDurationMs,
                hasAudioPlaybackStarted = snapshot?.hasPlaybackStarted ?: state.hasAudioPlaybackStarted,
                isAudioPlaying = false,
                activeDspTarget = DspPlaybackTarget.STANDBY,
            )
        }

        if (snapshot != null && snapshot.wasPlaying) {
            playAudioInternal(
                audio = snapshot.audio,
                forceRestart = false,
                overrideStartPositionMs = snapshot.positionMs,
            )
        } else {
            syncAudioServiceNotification(hasActiveVideo = hasActiveVideoAfterDismiss)
        }
    }

    fun openAudioInPlayer(
        audio: AudioMediaItem,
        queue: List<AudioMediaItem>? = null,
        queueLabel: String? = null,
        hasActiveVideo: Boolean = false,
    ) {
        hasExplicitAudioSelection = true
        val current = _audioState.value
        if (queue != null) {
            setQueueContext(queue, anchor = audio, label = queueLabel, custom = true)
        } else if (baseQueue.isEmpty() || baseQueue.none { it.uriString == audio.uriString }) {
            ensureDefaultQueueContext(anchor = audio)
        }
        if (current.activeAudio?.uriString == audio.uriString) {
            val restoredPos = if (!current.hasAudioPlaybackStarted && current.audioPositionMs == 0L) {
                resolveAudioResumePositionMs(audio)
            } else {
                current.audioPositionMs
            }
            _audioState.update {
                it.copy(
                    playbackQueue = currentPlaybackQueue(),
                    queueLabel = currentQueueLabel,
                    audioPositionMs = restoredPos,
                )
            }
            return
        }
        persistActiveAudioResume(force = true)
        suspendedAudioSnapshot = null
        if (current.isAudioPlaying || current.hasAudioPlaybackStarted || audioController.hasActiveTrack()) {
            audioController.stop()
        }
        val resumedPositionMs = resolveAudioResumePositionMs(audio)
        repository.saveLastAudioSession(
            uriString = audio.uriString,
            queueUris = baseQueue.map { it.uriString },
            queueLabel = currentQueueLabel,
        )
        _audioState.update { state ->
            state.copy(
                activeAudio = audio,
                playbackQueue = currentPlaybackQueue(),
                queueLabel = currentQueueLabel,
                isAudioPlaying = false,
                hasAudioPlaybackStarted = false,
                audioPositionMs = resumedPositionMs,
                audioDurationMs = audio.durationMs,
                activeDspTarget = if (hasActiveVideo) {
                    DspPlaybackTarget.VIDEO
                } else {
                    DspPlaybackTarget.STANDBY
                },
            )
        }
    }

    fun onAudioSelected(
        audio: AudioMediaItem,
        forceRestart: Boolean = false,
        queue: List<AudioMediaItem>? = null,
        queueLabel: String? = null,
    ) {
        hasExplicitAudioSelection = true
        if (queue != null) {
            setQueueContext(queue, anchor = audio, label = queueLabel, custom = true)
        } else if (baseQueue.isEmpty() || baseQueue.none { it.uriString == audio.uriString }) {
            ensureDefaultQueueContext(anchor = audio)
        }
        playAudioInternal(audio, forceRestart = forceRestart)
    }

    fun onQueueTrackSelected(audio: AudioMediaItem) {
        hasExplicitAudioSelection = true
        if (baseQueue.isEmpty() || baseQueue.none { it.uriString == audio.uriString }) {
            ensureDefaultQueueContext(anchor = audio)
        }
        playAudioInternal(audio, forceRestart = true)
    }

    fun toggleCurrentAudioPlayPause() {
        val target = _audioState.value.activeAudio ?: _audioState.value.featuredAudio ?: return
        if (baseQueue.isEmpty() || baseQueue.none { it.uriString == target.uriString }) {
            ensureDefaultQueueContext(anchor = target)
        }
        playAudioInternal(target, forceRestart = false)
    }

    fun stopAudioPlayback(hasActiveVideo: Boolean = isVideoActiveProvider()) {
        updateProgressTicker(false)
        persistActiveAudioResume(force = true)
        suspendedAudioSnapshot = null
        audioController.stop()
        _audioState.update { state ->
            state.copy(
                isAudioPlaying = false,
                hasAudioPlaybackStarted = false,
                audioPositionMs = 0L,
                activeDspTarget = if (hasActiveVideo) {
                    DspPlaybackTarget.VIDEO
                } else {
                    DspPlaybackTarget.STANDBY
                },
            )
        }
        syncAudioServiceNotification(hasActiveVideo = hasActiveVideo)
    }

    fun playNextAudio() {
        suspendedAudioSnapshot = null
        onVideoTakeoverCallback?.invoke()
        val state = _audioState.value
        val current = state.activeAudio ?: state.featuredAudio
        if (baseQueue.isEmpty() && current != null) {
            ensureDefaultQueueContext(anchor = current)
        }
        val queue = currentPlaybackQueue()
        if (queue.isEmpty()) return
        val next = if (current == null) {
            queue.first()
        } else {
            resolveNextTrack(
                queue = queue,
                current = current,
                wrapAround = true,
                reshuffleOnWrap = state.isShuffleEnabled,
            ) ?: queue.first()
        }
        playAudioInternal(next, forceRestart = true)
    }

    fun playPreviousAudio() {
        suspendedAudioSnapshot = null
        onVideoTakeoverCallback?.invoke()
        val state = _audioState.value
        val current = state.activeAudio ?: state.featuredAudio
        if (baseQueue.isEmpty() && current != null) {
            ensureDefaultQueueContext(anchor = current)
        }
        val queue = currentPlaybackQueue()
        if (queue.isEmpty()) return

        val currentIndex = queue.indexOfFirst { it.uriString == current?.uriString }
        val prevIndex = when {
            current == null || currentIndex < 0 -> 0
            currentIndex == 0 -> queue.lastIndex
            else -> currentIndex - 1
        }
        playAudioInternal(queue[prevIndex], forceRestart = true)
    }

    fun seekAudioTo(positionMs: Long) {
        val state = _audioState.value
        val active = state.activeAudio ?: state.featuredAudio
        if (active != null) {
            hasExplicitAudioSelection = true
        }
        val maxDurationMs = state.audioDurationMs.takeIf { it > 0L }
            ?: active?.durationMs?.takeIf { it > 0L }
            ?: 0L
        val clampedMs = if (maxDurationMs > 0L) {
            positionMs.coerceIn(0L, maxDurationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        audioController.seekTo(clampedMs)
        suspendedAudioSnapshot = suspendedAudioSnapshot?.let { snapshot ->
            if (snapshot.audio.uriString == active?.uriString) {
                snapshot.copy(positionMs = clampedMs)
            } else {
                snapshot
            }
        }
        _audioState.update { it.copy(audioPositionMs = clampedMs) }
        if (_audioState.value.isAudioResumeEnabled && active != null) {
            lastPersistedResumeUri = active.uriString
            lastPersistedResumePosMs = clampedMs
            repository.saveAudioResumePositionMs(
                uriString = active.uriString,
                positionMs = clampedMs,
                durationMs = maxDurationMs,
            )
            repository.saveLastAudioSession(
                uriString = active.uriString,
                queueUris = baseQueue.map { it.uriString },
                queueLabel = currentQueueLabel,
            )
        }
        syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
    }

    fun syncAudioPosition() {
        if (!audioController.hasActiveTrack()) return
        val pos = audioController.getCurrentPositionMs()
        val dur = audioController.getDurationMs()
        val playing = audioController.isPlaying()
        val prevPlaying = _audioState.value.isAudioPlaying
        _audioState.update { state ->
            if (isVideoActiveProvider()) return@update state
            state.copy(
                audioPositionMs = pos,
                audioDurationMs = if (dur > 0L) dur else state.audioDurationMs,
                isAudioPlaying = playing,
                activeDspTarget = if (playing) DspPlaybackTarget.AUDIO else DspPlaybackTarget.STANDBY,
            )
        }
        if (!isVideoActiveProvider()) {
            persistActiveAudioResume(force = false)
        }
        if (prevPlaying != playing) {
            syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
        }
    }

    fun toggleShuffle(): Boolean {
        val next = !_audioState.value.isShuffleEnabled
        repository.saveShuffleEnabled(next)
        val anchor = _audioState.value.activeAudio
        if (baseQueue.isEmpty()) {
            baseQueue = _audioState.value.allAudios.distinctBy { it.uriString }
        }
        shuffledQueue = if (next) {
            buildShuffledQueue(baseQueue, startWith = anchor)
        } else {
            emptyList()
        }
        _audioState.update { state ->
            state.copy(
                isShuffleEnabled = next,
                playbackQueue = currentPlaybackQueue(),
            )
        }
        syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
        return next
    }

    fun cycleRepeatMode(): RepeatMode {
        val next = when (_audioState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        repository.saveRepeatMode(next)
        _audioState.update { it.copy(repeatMode = next) }
        syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
        return next
    }

    private fun applyPersistedPresetsFromStore(
        persisted: PersistedAudioFxPresetState,
        isInitialLoad: Boolean,
    ) {
        if (!isInitialLoad && pendingPresetWrites.get() > 0) return

        val shouldRestoreSettings = isInitialLoad && !hasSessionFxMutation && persisted.lastAppliedSettings != null
        val restoredAudioSettings = if (shouldRestoreSettings) {
            AudioFxPresetValidator.sanitizeSettings(persisted.lastAppliedSettings)
        } else {
            null
        }
        val rawVideoSettings = persisted.lastAppliedVideoSettings ?: persisted.lastAppliedSettings
        val restoredVideoSettings = if (isInitialLoad && !hasSessionFxMutation && rawVideoSettings != null) {
            AudioFxPresetValidator.sanitizeSettings(rawVideoSettings)
        } else {
            null
        }
        if (restoredAudioSettings != null) {
            dspEngine.applySettings(restoredAudioSettings, CustomPresetTarget.AUDIO)
            repository.saveAudioFxSettings(restoredAudioSettings)
        }
        if (restoredVideoSettings != null) {
            dspEngine.applySettings(restoredVideoSettings, CustomPresetTarget.VIDEO)
        }

        _audioState.update { state ->
            val resolvedActiveId = if (!hasSessionFxMutation) {
                persisted.activeCustomPresetId?.takeIf { id -> persisted.customPresets.any { it.id == id } }
            } else {
                state.activeCustomPresetId?.takeIf { id -> persisted.customPresets.any { it.id == id } }
            }
            val resolvedModified = if (!hasSessionFxMutation) {
                persisted.isPresetModified
            } else {
                state.isAudioFxPresetModified
            }
            val resolvedVideoActiveId = if (!hasSessionFxMutation) {
                (persisted.activeVideoCustomPresetId ?: persisted.activeCustomPresetId)
                    ?.takeIf { id -> persisted.customPresets.any { it.id == id } }
            } else {
                state.activeVideoCustomPresetId?.takeIf { id -> persisted.customPresets.any { it.id == id } }
            }
            val resolvedVideoModified = if (!hasSessionFxMutation) {
                persisted.isVideoPresetModified
            } else {
                state.isVideoAudioFxPresetModified
            }
            state.copy(
                customPresets = persisted.customPresets,
                activeCustomPresetId = resolvedActiveId,
                isAudioFxPresetModified = resolvedModified,
                audioFxSettings = restoredAudioSettings ?: state.audioFxSettings,
                activeVideoCustomPresetId = resolvedVideoActiveId,
                isVideoAudioFxPresetModified = resolvedVideoModified,
                videoAudioFxSettings = restoredVideoSettings ?: state.videoAudioFxSettings,
            )
        }
    }

    fun updateAudioFxSettings(
        persist: Boolean = true,
        markAsCustomModified: Boolean = true,
        transform: (AudioFxSettings) -> AudioFxSettings,
    ): AudioFxSettings {
        val currentState = _audioState.value
        val isVideoTarget = isVideoActiveProvider() || currentState.activeDspTarget == DspPlaybackTarget.VIDEO
        val activeVideoIsVideoOnly = currentState.activeVideoCustomPresetId?.let { id ->
            currentState.customPresets.firstOrNull { it.id == id }?.target == CustomPresetTarget.VIDEO
        } == true
        val applyScope = when {
            isVideoTarget -> CustomPresetTarget.VIDEO
            currentState.activeDspTarget == DspPlaybackTarget.STANDBY && !activeVideoIsVideoOnly -> CustomPresetTarget.BOTH
            else -> CustomPresetTarget.AUDIO
        }
        val current = if (isVideoTarget) currentState.videoAudioFxSettings else currentState.audioFxSettings
        val next = AudioFxPresetValidator.sanitizeSettings(transform(current))
        if (next != current) {
            hasSessionFxMutation = true
            dspEngine.applySettings(next, applyScope)
            val updatesAudio = applyScope != CustomPresetTarget.VIDEO
            val updatesVideo = applyScope != CustomPresetTarget.AUDIO
            _audioState.update { state ->
                state.copy(
                    audioFxSettings = if (updatesAudio) next else state.audioFxSettings,
                    activeCustomPresetId = if (updatesAudio && markAsCustomModified) null else state.activeCustomPresetId,
                    isAudioFxPresetModified = if (updatesAudio && markAsCustomModified) true else state.isAudioFxPresetModified,
                    videoAudioFxSettings = if (updatesVideo) next else state.videoAudioFxSettings,
                    activeVideoCustomPresetId = if (updatesVideo && markAsCustomModified) null else state.activeVideoCustomPresetId,
                    isVideoAudioFxPresetModified = if (updatesVideo && markAsCustomModified) true else state.isVideoAudioFxPresetModified,
                )
            }
        }
        if (persist) {
            val updatedState = _audioState.value
            repository.saveAudioFxSettings(updatedState.audioFxSettings)
            enqueuePresetWrite {
                presetRepository.saveActiveSelectionAndSettings(
                    activeCustomPresetId = updatedState.activeCustomPresetId,
                    isPresetModified = updatedState.isAudioFxPresetModified,
                    settings = updatedState.audioFxSettings,
                    activeVideoCustomPresetId = updatedState.activeVideoCustomPresetId,
                    isVideoPresetModified = updatedState.isVideoAudioFxPresetModified,
                    videoSettings = updatedState.videoAudioFxSettings,
                )
            }
        }
        return next
    }

    fun applyAtomicPresetSettings(
        settings: AudioFxSettings,
        activeCustomPresetId: String?,
        isPresetModified: Boolean = false,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
    ): AudioFxSettings {
        val sanitized = AudioFxPresetValidator.sanitizeSettings(settings)
        hasSessionFxMutation = true
        dspEngine.applySettings(sanitized, target)
        val updatesAudio = target == CustomPresetTarget.AUDIO || target == CustomPresetTarget.BOTH
        val updatesVideo = target == CustomPresetTarget.VIDEO || target == CustomPresetTarget.BOTH
        _audioState.update { state ->
            val validCustomId = activeCustomPresetId?.takeIf { id -> state.customPresets.any { it.id == id } }
            state.copy(
                audioFxSettings = if (updatesAudio) sanitized else state.audioFxSettings,
                activeCustomPresetId = if (updatesAudio) validCustomId else state.activeCustomPresetId,
                isAudioFxPresetModified = if (updatesAudio) isPresetModified else state.isAudioFxPresetModified,
                videoAudioFxSettings = if (updatesVideo) sanitized else state.videoAudioFxSettings,
                activeVideoCustomPresetId = if (updatesVideo) validCustomId else state.activeVideoCustomPresetId,
                isVideoAudioFxPresetModified = if (updatesVideo) isPresetModified else state.isVideoAudioFxPresetModified,
            )
        }
        val updatedState = _audioState.value
        if (updatesAudio) {
            repository.saveAudioFxSettings(sanitized)
        }
        enqueuePresetWrite {
            presetRepository.saveActiveSelectionAndSettings(
                activeCustomPresetId = updatedState.activeCustomPresetId,
                isPresetModified = updatedState.isAudioFxPresetModified,
                settings = updatedState.audioFxSettings,
                activeVideoCustomPresetId = updatedState.activeVideoCustomPresetId,
                isVideoPresetModified = updatedState.isVideoAudioFxPresetModified,
                videoSettings = updatedState.videoAudioFxSettings,
            )
        }
        return sanitized
    }

    fun persistCurrentAudioFxSettings() {
        val state = _audioState.value
        repository.saveAudioFxSettings(state.audioFxSettings)
        enqueuePresetWrite {
            presetRepository.saveActiveSelectionAndSettings(
                activeCustomPresetId = state.activeCustomPresetId,
                isPresetModified = state.isAudioFxPresetModified,
                settings = state.audioFxSettings,
                activeVideoCustomPresetId = state.activeVideoCustomPresetId,
                isVideoPresetModified = state.isVideoAudioFxPresetModified,
                videoSettings = state.videoAudioFxSettings,
            )
        }
    }

    suspend fun saveCustomPreset(
        name: String,
        settingsSnapshot: AudioFxSettings = _audioState.value.audioFxSettings,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
        disambiguateOnDuplicate: Boolean = false,
        applyNow: Boolean = true,
    ): PresetMutationResult {
        initialPresetsLoaded.await()
        val sanitized = AudioFxPresetValidator.sanitizeSettings(settingsSnapshot)
        hasSessionFxMutation = true
        pendingPresetWrites.incrementAndGet()
        return try {
            presetWriteMutex.withLock {
                val result = withContext(Dispatchers.IO) {
                    presetRepository.saveNewPreset(
                        name = name,
                        settings = sanitized,
                        target = target,
                        disambiguateOnDuplicate = disambiguateOnDuplicate,
                        setAsActive = applyNow,
                    )
                }
                if (result is PresetMutationResult.Success) {
                    val savedId = result.affectedPreset?.id
                    val updatesAudio = applyNow && (target == CustomPresetTarget.AUDIO || target == CustomPresetTarget.BOTH)
                    val updatesVideo = applyNow && (target == CustomPresetTarget.VIDEO || target == CustomPresetTarget.BOTH)
                    if (applyNow) {
                        dspEngine.applySettings(sanitized, target)
                    }
                    if (updatesAudio) {
                        repository.saveAudioFxSettings(sanitized)
                    }
                    _audioState.update { state ->
                        state.copy(
                            customPresets = result.presets,
                            activeCustomPresetId = if (updatesAudio) savedId else state.activeCustomPresetId,
                            isAudioFxPresetModified = if (updatesAudio) false else state.isAudioFxPresetModified,
                            audioFxSettings = if (updatesAudio) sanitized else state.audioFxSettings,
                            activeVideoCustomPresetId = if (updatesVideo) savedId else state.activeVideoCustomPresetId,
                            isVideoAudioFxPresetModified = if (updatesVideo) false else state.isVideoAudioFxPresetModified,
                            videoAudioFxSettings = if (updatesVideo) sanitized else state.videoAudioFxSettings,
                        )
                    }
                }
                result
            }
        } finally {
            pendingPresetWrites.decrementAndGet()
        }
    }

    suspend fun updateCustomPreset(
        presetId: String,
        settingsSnapshot: AudioFxSettings = _audioState.value.audioFxSettings,
        target: CustomPresetTarget? = null,
        applyNow: Boolean = true,
    ): PresetMutationResult {
        initialPresetsLoaded.await()
        val sanitized = AudioFxPresetValidator.sanitizeSettings(settingsSnapshot)
        hasSessionFxMutation = true
        pendingPresetWrites.incrementAndGet()
        return try {
            presetWriteMutex.withLock {
                val result = withContext(Dispatchers.IO) {
                    presetRepository.updatePreset(
                        presetId = presetId,
                        settings = sanitized,
                        target = target,
                        setAsActive = applyNow,
                    )
                }
                if (result is PresetMutationResult.Success) {
                    val resolvedTarget = result.affectedPreset?.target ?: target ?: CustomPresetTarget.BOTH
                    val updatesAudio = applyNow && (resolvedTarget == CustomPresetTarget.AUDIO || resolvedTarget == CustomPresetTarget.BOTH)
                    val updatesVideo = applyNow && (resolvedTarget == CustomPresetTarget.VIDEO || resolvedTarget == CustomPresetTarget.BOTH)
                    if (applyNow) {
                        dspEngine.applySettings(sanitized, resolvedTarget)
                    }
                    if (updatesAudio) {
                        repository.saveAudioFxSettings(sanitized)
                    }
                    _audioState.update { state ->
                        state.copy(
                            customPresets = result.presets,
                            activeCustomPresetId = if (updatesAudio) presetId else state.activeCustomPresetId,
                            isAudioFxPresetModified = if (updatesAudio) false else state.isAudioFxPresetModified,
                            audioFxSettings = if (updatesAudio) sanitized else state.audioFxSettings,
                            activeVideoCustomPresetId = if (updatesVideo) presetId else state.activeVideoCustomPresetId,
                            isVideoAudioFxPresetModified = if (updatesVideo) false else state.isVideoAudioFxPresetModified,
                            videoAudioFxSettings = if (updatesVideo) sanitized else state.videoAudioFxSettings,
                        )
                    }
                }
                result
            }
        } finally {
            pendingPresetWrites.decrementAndGet()
        }
    }

    suspend fun renameCustomPreset(
        presetId: String,
        newName: String,
    ): PresetMutationResult {
        initialPresetsLoaded.await()
        hasSessionFxMutation = true
        pendingPresetWrites.incrementAndGet()
        return try {
            presetWriteMutex.withLock {
                val result = withContext(Dispatchers.IO) {
                    presetRepository.renamePreset(presetId = presetId, newName = newName)
                }
                if (result is PresetMutationResult.Success) {
                    _audioState.update { state ->
                        state.copy(
                            customPresets = result.presets,
                            activeCustomPresetId = state.activeCustomPresetId?.takeIf { id -> result.presets.any { it.id == id } },
                            isAudioFxPresetModified = state.isAudioFxPresetModified,
                        )
                    }
                }
                result
            }
        } finally {
            pendingPresetWrites.decrementAndGet()
        }
    }

    suspend fun duplicateCustomPreset(presetId: String): PresetMutationResult {
        initialPresetsLoaded.await()
        hasSessionFxMutation = true
        pendingPresetWrites.incrementAndGet()
        return try {
            presetWriteMutex.withLock {
                val result = withContext(Dispatchers.IO) {
                    presetRepository.duplicatePreset(presetId = presetId)
                }
                if (result is PresetMutationResult.Success) {
                    _audioState.update { state ->
                        state.copy(
                            customPresets = result.presets,
                        )
                    }
                }
                result
            }
        } finally {
            pendingPresetWrites.decrementAndGet()
        }
    }

    suspend fun deleteCustomPreset(presetId: String): PresetMutationResult {
        initialPresetsLoaded.await()
        hasSessionFxMutation = true
        pendingPresetWrites.incrementAndGet()
        return try {
            presetWriteMutex.withLock {
                val result = withContext(Dispatchers.IO) {
                    presetRepository.deletePreset(presetId = presetId)
                }
                if (result is PresetMutationResult.Success) {
                    _audioState.update { state ->
                        val wasAudioActive = state.activeCustomPresetId == presetId
                        val wasVideoActive = state.activeVideoCustomPresetId == presetId
                        state.copy(
                            customPresets = result.presets,
                            activeCustomPresetId = if (wasAudioActive) null else state.activeCustomPresetId,
                            isAudioFxPresetModified = if (wasAudioActive) true else state.isAudioFxPresetModified,
                            activeVideoCustomPresetId = if (wasVideoActive) null else state.activeVideoCustomPresetId,
                            isVideoAudioFxPresetModified = if (wasVideoActive) true else state.isVideoAudioFxPresetModified,
                        )
                    }
                }
                result
            }
        } finally {
            pendingPresetWrites.decrementAndGet()
        }
    }

    suspend fun applyCustomPreset(presetId: String): Boolean {
        initialPresetsLoaded.await()
        val targetPreset = _audioState.value.customPresets.firstOrNull { it.id == presetId } ?: return false
        applyAtomicPresetSettings(
            settings = targetPreset.settings,
            activeCustomPresetId = targetPreset.id,
            isPresetModified = false,
            target = targetPreset.target,
        )
        awaitPendingPresetWrites()
        return true
    }

    suspend fun awaitPresetsLoadedAndIdle() {
        initialPresetsLoaded.await()
        awaitPendingPresetWrites()
    }

    suspend fun awaitPendingPresetWrites() {
        lastPresetWriteJob?.join()
        presetWriteMutex.withLock { }
    }

    private fun enqueuePresetWrite(block: suspend () -> Unit) {
        pendingPresetWrites.incrementAndGet()
        val job = scope.launch(Dispatchers.IO) {
            try {
                presetWriteMutex.withLock {
                    block()
                }
            } finally {
                pendingPresetWrites.decrementAndGet()
            }
        }
        lastPresetWriteJob = job
    }

    fun onDspCapabilitiesDetected(labels: List<String>, minMb: Int, maxMb: Int) {
        if (labels.isEmpty()) return
        _audioState.update { state ->
            val resizedAudioBands = List(labels.size) { idx ->
                state.audioFxSettings.eqBandLevelsMb.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb)
            }
            val resizedVideoBands = List(labels.size) { idx ->
                state.videoAudioFxSettings.eqBandLevelsMb.getOrElse(idx) { 0 }.coerceIn(minMb, maxMb)
            }
            val updatedAudioSettings = state.audioFxSettings.copy(eqBandLevelsMb = resizedAudioBands)
            val updatedVideoSettings = state.videoAudioFxSettings.copy(eqBandLevelsMb = resizedVideoBands)
            dspEngine.applySettings(updatedAudioSettings, CustomPresetTarget.AUDIO)
            dspEngine.applySettings(updatedVideoSettings, CustomPresetTarget.VIDEO)
            state.copy(
                eqBandLabels = labels,
                eqMinLevelMb = minMb,
                eqMaxLevelMb = maxMb,
                audioFxSettings = updatedAudioSettings,
                videoAudioFxSettings = updatedVideoSettings,
            )
        }
    }

    fun markVideoTakingDsp() {
        _audioState.update { it.copy(activeDspTarget = DspPlaybackTarget.VIDEO) }
    }

    fun markVideoReleasingDsp() {
        _audioState.update { state ->
            state.copy(
                activeDspTarget = if (state.isAudioPlaying) {
                    DspPlaybackTarget.AUDIO
                } else {
                    DspPlaybackTarget.STANDBY
                },
            )
        }
    }

    fun syncAudioServiceNotification(hasActiveVideo: Boolean = isVideoActiveProvider()) {
        if (hasActiveVideo) return
        val state = _audioState.value
        val activeAudio = state.activeAudio
        if (state.hasAudioPlaybackStarted && activeAudio != null) {
            if (state.isAudioPlaying || PlayFiPlaybackService.latestSnapshot != null) {
                PlayFiPlaybackService.syncPlayback(
                    context = application.applicationContext,
                    snapshot = BackgroundPlaybackSnapshot(
                        mediaId = activeAudio.uriString,
                        title = activeAudio.title,
                        subtitle = activeAudio.artist,
                        isPlaying = state.isAudioPlaying,
                        isVideo = false,
                        positionMs = state.audioPositionMs,
                        durationMs = state.audioDurationMs.takeIf { it > 0L } ?: activeAudio.durationMs,
                        isShuffleEnabled = state.isShuffleEnabled,
                        repeatMode = state.repeatMode,
                        albumArtUriString = activeAudio.albumArtUriString,
                    ),
                )
            }
        } else {
            PlayFiPlaybackService.stopPlaybackService(application.applicationContext)
        }
    }

    private fun playAudioInternal(
        audio: AudioMediaItem,
        forceRestart: Boolean = false,
        overrideStartPositionMs: Long? = null,
        persistPreviousResume: Boolean = true,
    ) {
        suspendedAudioSnapshot = null
        onVideoTakeoverCallback?.invoke()
        hasExplicitAudioSelection = true
        val now = System.currentTimeMillis()
        repository.markMediaPlayed(audio.uriString)

        val previousState = _audioState.value
        val previousActiveUri = previousState.activeAudio?.uriString
        val isNewTrack = previousActiveUri != audio.uriString
        if (persistPreviousResume && isNewTrack && previousActiveUri != null) {
            persistActiveAudioResume(force = true)
        }
        if (forceRestart) {
            repository.clearAudioResumePosition(audio.uriString)
            if (lastPersistedResumeUri == audio.uriString) {
                lastPersistedResumePosMs = 0L
            }
        }
        val hasLiveControllerTrack = audioController.hasActiveTrackFor(audio.uriString)
        val savedResumeMs = if (!forceRestart && isNewTrack) {
            resolveAudioResumePositionMs(audio)
        } else {
            0L
        }
        val resumeFromPositionMs = when {
            overrideStartPositionMs != null -> overrideStartPositionMs.coerceAtLeast(0L)
            forceRestart -> 0L
            isNewTrack -> savedResumeMs
            !hasLiveControllerTrack -> {
                previousState.audioPositionMs.takeIf { it > 0L }
                    ?: resolveAudioResumePositionMs(audio)
            }
            else -> 0L
        }

        baseQueue = baseQueue.map {
            if (it.uriString == audio.uriString) it.copy(lastPlayedAtMs = now) else it
        }.distinctBy { it.uriString }
        if (_audioState.value.isShuffleEnabled && shuffledQueue.isNotEmpty()) {
            shuffledQueue = shuffledQueue.map {
                if (it.uriString == audio.uriString) it.copy(lastPlayedAtMs = now) else it
            }.distinctBy { it.uriString }
        } else {
            shuffledQueue = emptyList()
        }
        val activeQueue = currentPlaybackQueue()

        _audioState.update { state ->
            val updatedAll = state.allAudios.map {
                if (it.uriString == audio.uriString) it.copy(lastPlayedAtMs = now) else it
            }
            val updatedItem = updatedAll.firstOrNull { it.uriString == audio.uriString }
                ?: audio.copy(lastPlayedAtMs = now)
            val resolvedDurationMs = if (isNewTrack || state.audioDurationMs <= 0L) {
                updatedItem.durationMs
            } else {
                state.audioDurationMs
            }
            val targetPosMs = when {
                overrideStartPositionMs != null -> overrideStartPositionMs.coerceIn(0L, resolvedDurationMs.coerceAtLeast(1L))
                forceRestart -> 0L
                isNewTrack -> savedResumeMs.coerceIn(0L, resolvedDurationMs.coerceAtLeast(1L))
                else -> {
                    val basePos = state.audioPositionMs.takeIf { it > 0L } ?: resolveAudioResumePositionMs(updatedItem)
                    basePos.coerceIn(0L, resolvedDurationMs.coerceAtLeast(1L))
                }
            }
            state.copy(
                allAudios = updatedAll,
                activeAudio = updatedItem,
                playbackQueue = activeQueue,
                queueLabel = currentQueueLabel,
                hasAudioPlaybackStarted = true,
                audioDurationMs = resolvedDurationMs,
                audioPositionMs = targetPosMs,
            )
        }
        repository.saveLastAudioSession(
            uriString = audio.uriString,
            queueUris = baseQueue.map { it.uriString },
            queueLabel = currentQueueLabel,
        )

        audioController.playOrToggle(
            uriString = audio.uriString,
            forceRestart = forceRestart,
            initialPositionMs = resumeFromPositionMs,
            onStateChanged = { activeUri, isPlaying, durationMs ->
                _audioState.update { state ->
                    if (isVideoActiveProvider()) {
                        return@update state.copy(isAudioPlaying = false)
                    }
                    val targetUri = activeUri ?: state.activeAudio?.uriString ?: audio.uriString
                    val matched = state.allAudios.firstOrNull { it.uriString == targetUri }
                        ?: state.activeAudio
                        ?: audio
                    val resolvedDurationMs = when {
                        durationMs > 0L -> durationMs
                        state.audioDurationMs > 0L && state.activeAudio?.uriString == matched.uriString -> state.audioDurationMs
                        else -> matched.durationMs
                    }
                    state.copy(
                        activeAudio = matched,
                        isAudioPlaying = isPlaying,
                        activeDspTarget = if (isPlaying) {
                            DspPlaybackTarget.AUDIO
                        } else {
                            DspPlaybackTarget.STANDBY
                        },
                        audioDurationMs = resolvedDurationMs,
                    )
                }
                updateProgressTicker(isPlaying && !isVideoActiveProvider())
                if (!isPlaying && !isVideoActiveProvider()) {
                    persistActiveAudioResume(force = true)
                }
                syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
            },
            onCompleted = {
                updateProgressTicker(false)
                if (!isVideoActiveProvider()) {
                    handleTrackCompletion(completedUri = audio.uriString)
                }
            },
        )
    }

    @VisibleForTesting
    internal fun onTrackCompletedForTest(completedUri: String) {
        handleTrackCompletion(completedUri)
    }

    private fun handleTrackCompletion(completedUri: String) {
        repository.clearAudioResumePosition(completedUri)
        if (lastPersistedResumeUri == completedUri) {
            lastPersistedResumeUri = null
            lastPersistedResumePosMs = -1L
        }
        val state = _audioState.value
        val queue = currentPlaybackQueue()
        val current = state.activeAudio
        if (current == null || current.uriString != completedUri) {
            return
        }
        if (queue.isEmpty()) {
            _audioState.update { it.copy(isAudioPlaying = false, audioPositionMs = 0L) }
            syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
            return
        }

        when (state.repeatMode) {
            RepeatMode.ONE -> {
                playAudioInternal(current, forceRestart = true, persistPreviousResume = false)
            }
            RepeatMode.ALL -> {
                val next = resolveNextTrack(
                    queue = queue,
                    current = current,
                    wrapAround = true,
                    reshuffleOnWrap = state.isShuffleEnabled,
                )
                if (next != null) {
                    playAudioInternal(next, forceRestart = true, persistPreviousResume = false)
                }
            }
            RepeatMode.OFF -> {
                val next = resolveNextTrack(
                    queue = queue,
                    current = current,
                    wrapAround = false,
                    reshuffleOnWrap = false,
                )
                if (next != null) {
                    playAudioInternal(next, forceRestart = true, persistPreviousResume = false)
                } else {
                    _audioState.update {
                        it.copy(
                            isAudioPlaying = false,
                            audioPositionMs = 0L,
                            activeDspTarget = DspPlaybackTarget.STANDBY,
                        )
                    }
                    syncAudioServiceNotification(hasActiveVideo = isVideoActiveProvider())
                }
            }
        }
    }

    private fun ensureDefaultQueueContext(anchor: AudioMediaItem) {
        val all = _audioState.value.allAudios
        val fallbackQueue = if (all.any { it.uriString == anchor.uriString }) {
            all
        } else {
            listOf(anchor) + all
        }
        setQueueContext(
            queue = fallbackQueue,
            anchor = anchor,
            label = application.getString(R.string.cat_all),
            custom = false,
        )
    }

    private fun setQueueContext(
        queue: List<AudioMediaItem>,
        anchor: AudioMediaItem,
        label: String?,
        custom: Boolean,
    ) {
        val normalized = (if (queue.any { it.uriString == anchor.uriString }) {
            queue
        } else {
            listOf(anchor) + queue
        }).distinctBy { it.uriString }
        baseQueue = normalized
        hasCustomQueue = custom
        currentQueueLabel = label.orEmpty()
        shuffledQueue = if (_audioState.value.isShuffleEnabled) {
            buildShuffledQueue(baseQueue, startWith = anchor)
        } else {
            emptyList()
        }
    }

    private fun currentPlaybackQueue(): List<AudioMediaItem> {
        val active = if (_audioState.value.isShuffleEnabled && shuffledQueue.isNotEmpty()) {
            shuffledQueue
        } else {
            baseQueue
        }
        return active.ifEmpty { _audioState.value.allAudios }.distinctBy { it.uriString }
    }

    private fun syncQueueOrder(
        base: List<AudioMediaItem>,
        shuffle: Boolean,
        anchor: AudioMediaItem?,
    ): List<AudioMediaItem> {
        val deduplicatedBase = base.distinctBy { it.uriString }
        if (!shuffle) {
            shuffledQueue = emptyList()
            return deduplicatedBase
        }
        if (deduplicatedBase.isEmpty()) {
            shuffledQueue = emptyList()
            return emptyList()
        }
        val baseByUri = deduplicatedBase.associateBy { it.uriString }
        val existing = shuffledQueue.mapNotNull { baseByUri[it.uriString] }.distinctBy { it.uriString }
        val existingUris = existing.map { it.uriString }.toSet()
        val missing = deduplicatedBase.filterNot { it.uriString in existingUris }
        shuffledQueue = if (existing.isEmpty()) {
            buildShuffledQueue(deduplicatedBase, startWith = anchor)
        } else {
            existing + missing.shuffled()
        }
        return shuffledQueue
    }

    private fun buildShuffledQueue(
        base: List<AudioMediaItem>,
        startWith: AudioMediaItem?,
    ): List<AudioMediaItem> {
        if (base.isEmpty()) return emptyList()
        val anchor = startWith?.let { target -> base.firstOrNull { it.uriString == target.uriString } }
        return if (anchor != null) {
            listOf(anchor) + base.filterNot { it.uriString == anchor.uriString }.shuffled()
        } else {
            base.shuffled()
        }
    }

    private fun resolveNextTrack(
        queue: List<AudioMediaItem>,
        current: AudioMediaItem,
        wrapAround: Boolean,
        reshuffleOnWrap: Boolean,
    ): AudioMediaItem? {
        if (queue.isEmpty()) return null
        val currentIndex = queue.indexOfFirst { it.uriString == current.uriString }
        if (currentIndex < 0) return queue.first()
        val nextIndex = currentIndex + 1
        if (nextIndex < queue.size) {
            return queue[nextIndex]
        }
        if (!wrapAround) return null
        if (reshuffleOnWrap && baseQueue.size > 1) {
            val reshuffled = baseQueue.shuffled().let { list ->
                if (list.first().uriString == current.uriString) {
                    list.drop(1) + list.first()
                } else {
                    list
                }
            }
            shuffledQueue = reshuffled
            _audioState.update { it.copy(playbackQueue = shuffledQueue) }
            return shuffledQueue.first()
        }
        return queue.first()
    }

    fun shutdown() {
        updateProgressTicker(false)
        PlayFiPlaybackBridge.unregisterListener(bridgeCommandListener)
        suspendedAudioSnapshot = null
        videoDelegate = null
        onVideoTakeoverCallback = null
        audioController.stop()
        dspEngine.releaseAll()
        PlayFiPlaybackService.stopPlaybackService(application.applicationContext)
        scope.cancel()
    }

    companion object {
        private val instances = WeakHashMap<Application, PlayFiAudioPlaybackHost>()

        fun getInstance(application: Application): PlayFiAudioPlaybackHost = synchronized(instances) {
            instances[application] ?: PlayFiAudioPlaybackHost(application).also { host ->
                PlayFiPlaybackService.resetSnapshotForNewProcessInstance()
                instances[application] = host
            }
        }

        fun clearForApplication(application: Application) {
            val host = synchronized(instances) {
                instances.remove(application)
            }
            host?.shutdown()
            PlayFiPlaybackService.resetSnapshotForNewProcessInstance()
        }
    }
}
