package com.example.feature.home

import android.app.Application
import android.database.ContentObserver
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.audia.dsp.AudiaDSP
import com.example.R
import com.example.core.data.DeviceMediaRepository
import com.example.core.data.PresetMutationResult
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.AudioMediaItem
import com.example.core.model.AudioSortOption
import com.example.core.model.CustomAudioFxPreset
import com.example.core.model.CustomPresetTarget
import com.example.core.model.CustomPresetTemplate
import com.example.core.model.DspPlaybackTarget
import com.example.core.model.RepeatMode
import com.example.core.model.UserPlaylist
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoMediaItem
import com.example.core.model.VideoSubtitleTrack
import com.example.core.model.VideoVisualAdjustments
import com.example.core.permission.MediaPermissions
import com.example.feature.library.AudioLibraryCategory
import com.example.feature.library.VideoLibraryCategory
import com.example.core.playback.AudiaExoAudioProcessor
import com.example.core.playback.BackgroundPlaybackSnapshot
import com.example.core.playback.PlayFiAudioController
import com.example.core.playback.PlayFiAudioHostState
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.core.playback.PlayFiDspEngine
import com.example.core.playback.PlayFiPlaybackCommandListener
import com.example.core.playback.PlayFiPlaybackService
import com.example.core.playback.VideoColorMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

@Immutable
data class PlayFiLibraryUiState(
    val isStartupBrandingVisible: Boolean = true,
    val isLoading: Boolean = true,
    val hasLoadedOnce: Boolean = false,
    val hasPermissions: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasVideoPermission: Boolean = false,
    val allVideos: List<VideoMediaItem> = emptyList(),
    val allAudios: List<AudioMediaItem> = emptyList(),
    val featuredVideo: VideoMediaItem? = null,
    val recentVideos: List<VideoMediaItem> = emptyList(),
    val featuredAudio: AudioMediaItem? = null,
    val recentAudios: List<AudioMediaItem> = emptyList(),
    val activeAudio: AudioMediaItem? = null,
    val playbackQueue: List<AudioMediaItem> = emptyList(),
    val queueLabel: String = "",
    val isAudioPlaying: Boolean = false,
    val hasAudioPlaybackStarted: Boolean = false,
    val audioPositionMs: Long = 0L,
    val audioDurationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val favoriteUris: Set<String> = emptySet(),
    val favoriteVideoUris: Set<String> = emptySet(),
    val playlists: List<UserPlaylist> = emptyList(),
    val devicePlaylists: List<UserPlaylist> = emptyList(),
    val videoPlaylists: List<UserPlaylist> = emptyList(),
    val externalVolumeLabels: List<String> = emptyList(),
    val activeVideoPlayback: VideoMediaItem? = null,
    val videoPlaybackSessionId: Long = 0L,
    val isVideoMinimized: Boolean = false,
    val isVideoPlaying: Boolean = false,
    val videoPositionMs: Long = 0L,
    val videoDurationMs: Long = 0L,
    val videoQueue: List<VideoMediaItem> = emptyList(),
    val videoQueueLabel: String = "",
    val videoVisualAdjustments: VideoVisualAdjustments = VideoVisualAdjustments(),
    val videoAspectRatio: VideoAspectRatio = VideoAspectRatio.ORIGINAL,
    val videoPlaybackSpeed: Float = 1.0f,
    val videoOrientationLocked: Boolean = false,
    val isBackgroundPlayEnabled: Boolean = true,
    val isDeviceFloatingPlayerEnabled: Boolean = true,
    val canDrawOverlayPermission: Boolean = false,
    val isVideoResumeEnabled: Boolean = true,
    val isAudioResumeEnabled: Boolean = true,
    val activeVideoSubtitle: VideoSubtitleTrack? = null,
    val audioFxPreset: AudioFxPreset = AudioFxPreset.FLAT,
    val audioFxSettings: AudioFxSettings = AudioFxSettings(),
    val videoAudioFxSettings: AudioFxSettings = AudioFxSettings(),
    val customAudioFxPresets: List<CustomAudioFxPreset> = emptyList(),
    val activeCustomAudioFxPresetId: String? = null,
    val isAudioFxPresetModified: Boolean = false,
    val activeVideoCustomAudioFxPresetId: String? = null,
    val isVideoAudioFxPresetModified: Boolean = false,
    val eqBandLabels: List<String> = AudiaDSP.EQ_BAND_LABELS,
    val eqMinLevelMb: Int = AudiaDSP.EQ_MIN_GAIN_MB,
    val eqMaxLevelMb: Int = AudiaDSP.EQ_MAX_GAIN_MB,
    val activeDspTarget: DspPlaybackTarget = DspPlaybackTarget.STANDBY,
    val audioCategorySortOptions: Map<String, AudioSortOption> = emptyMap(),
    val pendingAudioLibraryCategory: AudioLibraryCategory? = null,
    val pendingVideoLibraryCategory: VideoLibraryCategory? = null,
) {
    fun sortOptionForCategory(categoryName: String): AudioSortOption {
        if (categoryName == AudioLibraryCategory.RECENT_AUDIOS.name) return AudioSortOption.NAME_ASC
        return audioCategorySortOptions[categoryName] ?: AudioSortOption.NAME_ASC
    }

    val isCurrentAudioFavorite: Boolean
        get() = activeAudio?.uriString?.let { it in favoriteUris } ?: false

    val canNavigateVideoQueue: Boolean
        get() = videoQueue.size > 1

    val effectiveAudioFxSettings: AudioFxSettings
        get() = if (activeDspTarget == DspPlaybackTarget.VIDEO) {
            videoAudioFxSettings
        } else {
            audioFxSettings
        }

    val effectiveActiveCustomPresetId: String?
        get() = if (activeDspTarget == DspPlaybackTarget.VIDEO) {
            activeVideoCustomAudioFxPresetId
        } else {
            activeCustomAudioFxPresetId
        }

    val effectiveIsAudioFxPresetModified: Boolean
        get() = if (activeDspTarget == DspPlaybackTarget.VIDEO) {
            isVideoAudioFxPresetModified
        } else {
            isAudioFxPresetModified
        }

    val activeCustomAudioFxPreset: CustomAudioFxPreset?
        get() = effectiveActiveCustomPresetId?.let { id ->
            customAudioFxPresets.firstOrNull { it.id == id }
        }

    val activeAudioFxPresetIndicator: String
        get() {
            val activeCustom = activeCustomAudioFxPreset
            val modified = effectiveIsAudioFxPresetModified
            val settings = effectiveAudioFxSettings
            return when {
                activeCustom != null && !modified -> activeCustom.name
                modified || settings.equalizerPreset == AudioFxPreset.CUSTOM ->
                    AudioFxPreset.CUSTOM.title
                else -> settings.equalizerPreset.title
            }
        }
}

class PlayFiLibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val playbackHost = PlayFiAudioPlaybackHost.getInstance(application)
    val repository: DeviceMediaRepository
        get() = playbackHost.repository
    private val dspEngine: PlayFiDspEngine
        get() = playbackHost.dspEngine
    private val audioController: PlayFiAudioController
        get() = playbackHost.audioController

    private var activeExoPlayerRef: WeakReference<ExoPlayer>? = null

    private var mediaObserver: ContentObserver? = null
    private var mediaObserverJob: Job? = null
    private var refreshJob: Job? = null
    private val mediaScanCount = AtomicInteger(0)
    private var isContinuousFxEditActive: Boolean = false
    private var completedVideoSessionKey: Pair<String, Long>? = null

    private val playbackCommandListener = object : PlayFiPlaybackCommandListener {
        override fun onPlaybackServiceTogglePlayPause() {
            val state = _uiState.value
            if (state.activeVideoPlayback != null) {
                val exo = activeExoPlayerRef?.get()
                if (exo != null) {
                    val nextPlaying = !state.isVideoPlaying
                    runCatching {
                        if (nextPlaying) exo.play() else exo.pause()
                    }
                    updateVideoPlaybackState(isPlaying = nextPlaying)
                }
            } else {
                toggleCurrentAudioPlayPause()
            }
        }

        override fun onPlaybackServicePrevious() {
            val state = _uiState.value
            if (state.activeVideoPlayback != null) {
                playPreviousVideo(state.videoPositionMs)
            } else {
                playPreviousAudio()
            }
        }

        override fun onPlaybackServiceNext() {
            val state = _uiState.value
            if (state.activeVideoPlayback != null) {
                playNextVideo()
            } else {
                playNextAudio()
            }
        }

        override fun onPlaybackServiceStop() {
            if (_uiState.value.activeVideoPlayback != null) {
                dismissVideoPlayer()
            } else {
                stopAudioPlayback()
            }
        }

        override fun onPlaybackServiceSeekTo(positionMs: Long) {
            if (_uiState.value.activeVideoPlayback != null) {
                runCatching { activeExoPlayerRef?.get()?.seekTo(positionMs.coerceAtLeast(0L)) }
                updateVideoPlaybackState(
                    isPlaying = _uiState.value.isVideoPlaying,
                    positionMs = positionMs,
                )
            } else {
                seekAudioTo(positionMs)
            }
        }
    }

    private val _uiState = MutableStateFlow(
        playbackHost.audioState.value.let { hostState ->
            val ctx = application.applicationContext
            val audioPerm = MediaPermissions.hasAudioPermission(ctx)
            val videoPerm = MediaPermissions.hasVideoPermission(ctx)
            PlayFiLibraryUiState(
                isStartupBrandingVisible = !(hostState.hasAudioPlaybackStarted && hostState.isAudioPlaying),
                hasPermissions = audioPerm && videoPerm,
                hasAudioPermission = audioPerm,
                hasVideoPermission = videoPerm,
                allAudios = hostState.allAudios,
                featuredAudio = hostState.featuredAudio,
                activeAudio = hostState.activeAudio,
                playbackQueue = hostState.playbackQueue,
                queueLabel = hostState.queueLabel,
                isAudioPlaying = hostState.isAudioPlaying,
                hasAudioPlaybackStarted = hostState.hasAudioPlaybackStarted,
                audioPositionMs = hostState.audioPositionMs,
                audioDurationMs = hostState.audioDurationMs,
                audioFxPreset = hostState.audioFxSettings.equalizerPreset,
                audioFxSettings = hostState.audioFxSettings,
                videoAudioFxSettings = hostState.videoAudioFxSettings,
                customAudioFxPresets = hostState.customPresets,
                activeCustomAudioFxPresetId = hostState.activeCustomPresetId,
                isAudioFxPresetModified = hostState.isAudioFxPresetModified,
                activeVideoCustomAudioFxPresetId = hostState.activeVideoCustomPresetId,
                isVideoAudioFxPresetModified = hostState.isVideoAudioFxPresetModified,
                eqBandLabels = hostState.eqBandLabels,
                eqMinLevelMb = hostState.eqMinLevelMb,
                eqMaxLevelMb = hostState.eqMaxLevelMb,
                activeDspTarget = hostState.activeDspTarget,
                isShuffleEnabled = hostState.isShuffleEnabled,
                repeatMode = hostState.repeatMode,
                favoriteUris = repository.getFavoriteAudioUris(),
                favoriteVideoUris = repository.getFavoriteVideoUris(),
                playlists = repository.getPlaylists(),
                videoPlaylists = repository.getVideoPlaylists(),
                externalVolumeLabels = emptyList(),
                videoVisualAdjustments = repository.getVideoVisualAdjustments(),
                videoAspectRatio = repository.getVideoAspectRatio(),
                videoPlaybackSpeed = repository.getVideoPlaybackSpeed(),
                videoOrientationLocked = repository.isVideoOrientationLocked(),
                isBackgroundPlayEnabled = repository.isBackgroundPlayEnabled(),
                isDeviceFloatingPlayerEnabled = hostState.isDeviceFloatingPlayerEnabled,
                canDrawOverlayPermission = runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(false),
                isVideoResumeEnabled = repository.isVideoResumeEnabled(),
                isAudioResumeEnabled = hostState.isAudioResumeEnabled,
                audioCategorySortOptions = repository.getAudioSortOptions(
                    AudioLibraryCategory.entries.map { it.name },
                ),
            )
        },
    )
    val uiState: StateFlow<PlayFiLibraryUiState> = _uiState.asStateFlow()

    init {
        playbackHost.attachVideoHandlers(
            isVideoActive = { _uiState.value.activeVideoPlayback != null },
            commandDelegate = playbackCommandListener,
            onVideoTakeoverRequired = { clearVideoSessionForAudioTakeover() },
        )
        viewModelScope.launch(Dispatchers.Main.immediate) {
            playbackHost.audioState.collect { hostState ->
                syncUiFromAudioHost(hostState)
            }
        }
        viewModelScope.launch {
            withContext(Dispatchers.Default) {
                delay(2600L)
            }
            dismissStartupBranding()
        }
        startObservingMediaChanges()
        loadMediaIfNeeded()
    }

    fun dismissStartupBranding() {
        _uiState.update { state ->
            if (state.isStartupBrandingVisible) {
                state.copy(isStartupBrandingVisible = false)
            } else {
                state
            }
        }
    }

    @VisibleForTesting
    fun getMediaScanCountForTest(): Int = mediaScanCount.get()

    @Suppress("DEPRECATION")
    private fun startObservingMediaChanges() {
        if (mediaObserver != null) return
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                val uriPath = uri?.toString().orEmpty()
                if (uriPath.contains("/images/", ignoreCase = true) ||
                    uriPath.contains("/thumbnails", ignoreCase = true)
                ) {
                    return
                }
                mediaObserverJob?.cancel()
                mediaObserverJob = viewModelScope.launch {
                    delay(350L) // Debounce rapid MediaStore writes
                    refreshLibrary()
                }
            }
        }
        mediaObserver = observer
        runCatching {
            val resolver = getApplication<Application>().contentResolver
            resolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            resolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            resolver.registerContentObserver(
                MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            resolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"),
                true,
                observer,
            )
        }
    }

    fun updatePermissionState(granted: Boolean) {
        val ctx = getApplication<Application>().applicationContext
        val audioPerm = MediaPermissions.hasAudioPermission(ctx) || granted
        val videoPerm = MediaPermissions.hasVideoPermission(ctx) || granted
        val hadAudio = _uiState.value.hasAudioPermission
        val hadVideo = _uiState.value.hasVideoPermission
        _uiState.update {
            it.copy(
                hasPermissions = audioPerm && videoPerm,
                hasAudioPermission = audioPerm,
                hasVideoPermission = videoPerm,
            )
        }
        if ((audioPerm && !hadAudio) || (videoPerm && !hadVideo) || granted) {
            refreshLibrary()
        }
    }

    fun checkPermissions(refreshOnReturn: Boolean = false) {
        val ctx = getApplication<Application>().applicationContext
        val audioPerm = MediaPermissions.hasAudioPermission(ctx)
        val videoPerm = MediaPermissions.hasVideoPermission(ctx)
        val changed = audioPerm != _uiState.value.hasAudioPermission ||
            videoPerm != _uiState.value.hasVideoPermission
        _uiState.update {
            it.copy(
                hasPermissions = audioPerm && videoPerm,
                hasAudioPermission = audioPerm,
                hasVideoPermission = videoPerm,
            )
        }
        if (changed || refreshOnReturn) {
            refreshLibrary()
        }
    }

    fun loadMediaIfNeeded() {
        if (_uiState.value.hasLoadedOnce) return
        refreshLibrary()
    }

    fun refreshLibrary() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (!_uiState.value.hasLoadedOnce) {
                _uiState.update { it.copy(isLoading = true) }
            }
            val (videos, audios, mediaStorePlaylists, externalVolumes) = withContext(Dispatchers.IO) {
                mediaScanCount.incrementAndGet()
                val loadedMedia = repository.loadDeviceMedia()
                val loadedPlaylists = repository.loadMediaStorePlaylists(loadedMedia.second)
                val volumes = repository.getExternalStorageVolumeLabels()
                MediaScanSnapshot(
                    videos = loadedMedia.first,
                    audios = loadedMedia.second,
                    mediaStorePlaylists = loadedPlaylists,
                    externalVolumes = volumes,
                )
            }

            val recentVideosOrdered = sortVideosByRecentlyAdded(videos)
            val recentAudiosOrdered = sortAudiosByRecentlyAdded(audios)
            val featuredVideo = recentVideosOrdered.firstOrNull()
            val recentVideos = if (recentVideosOrdered.size > 1) recentVideosOrdered.drop(1) else emptyList()
            val featuredAudio = recentAudiosOrdered.firstOrNull()
            val recentAudios = if (recentAudiosOrdered.size > 1) recentAudiosOrdered.drop(1) else emptyList()

            val autoPlaylists = buildDevicePlaylists(
                audios = audios,
                mediaStorePlaylists = mediaStorePlaylists,
                favoriteUris = _uiState.value.favoriteUris,
            )

            playbackHost.onLibraryAudiosRefreshed(audios = audios, featuredAudio = featuredAudio)
            val hostState = playbackHost.audioState.value

            _uiState.update { state ->
                state.copy(
                    isLoading = false,
                    hasLoadedOnce = true,
                    allVideos = videos,
                    allAudios = audios,
                    featuredVideo = featuredVideo,
                    recentVideos = recentVideos,
                    featuredAudio = featuredAudio,
                    recentAudios = recentAudios,
                    activeAudio = hostState.activeAudio,
                    playbackQueue = hostState.playbackQueue,
                    queueLabel = hostState.queueLabel,
                    devicePlaylists = autoPlaylists,
                    externalVolumeLabels = externalVolumes,
                    audioPositionMs = hostState.audioPositionMs,
                    audioDurationMs = hostState.audioDurationMs,
                    isAudioResumeEnabled = hostState.isAudioResumeEnabled,
                )
            }
        }
    }

    fun clearPlaybackHistory() {
        repository.clearPlaybackHistory()
        refreshLibrary()
    }

    fun onVideoSelected(
        video: VideoMediaItem,
        queue: List<VideoMediaItem>? = null,
        queueLabel: String? = null,
        forceRestart: Boolean = false,
    ) {
        val currentState = _uiState.value
        val previousVideo = currentState.activeVideoPlayback
        val previousSessionKey = previousVideo?.let { it.uriString to currentState.videoPlaybackSessionId }
        if (previousVideo != null &&
            previousVideo.uriString != video.uriString &&
            currentState.isVideoResumeEnabled &&
            completedVideoSessionKey != previousSessionKey
        ) {
            val previousLivePos = runCatching { activeExoPlayerRef?.get()?.currentPosition }.getOrNull()
                ?.coerceAtLeast(0L)
                ?: currentState.videoPositionMs
            val previousLiveDur = runCatching { activeExoPlayerRef?.get()?.duration }
                .getOrNull()
                ?.takeIf { it > 0L }
                ?: currentState.videoDurationMs.takeIf { it > 0L }
                ?: previousVideo.durationMs
            repository.saveVideoResumePositionMs(
                uriString = previousVideo.uriString,
                positionMs = previousLivePos,
                durationMs = previousLiveDur,
            )
        }
        val snapshot = if (currentState.activeVideoPlayback == null) {
            playbackHost.snapshotAudioForVideoTakeover()
        } else {
            playbackHost.suspendedAudioSnapshot
        }

        if (forceRestart) {
            repository.clearVideoResumePosition(video.uriString)
        }
        val sameVideo = currentState.activeVideoPlayback?.uriString == video.uriString
        val targetStartPositionMs = when {
            forceRestart -> 0L
            !sameVideo && currentState.isVideoResumeEnabled -> {
                val savedPos = repository.getVideoResumePositionMs(video.uriString)
                val maxAllowed = if (video.durationMs > 3_000L) {
                    (video.durationMs - DeviceMediaRepository.VIDEO_RESUME_END_MARGIN_MS).coerceAtLeast(0L)
                } else {
                    Long.MAX_VALUE
                }
                if (savedPos in DeviceMediaRepository.VIDEO_RESUME_MIN_POSITION_MS..maxAllowed) {
                    savedPos
                } else {
                    0L
                }
            }
            !sameVideo -> 0L
            else -> currentState.videoPositionMs
        }

        repository.markMediaPlayed(video.uriString)
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val updatedAll = state.allVideos.map {
                if (it.uriString == video.uriString) it.copy(lastPlayedAtMs = now) else it
            }
            val rawQueue = when {
                queue != null && queue.isNotEmpty() -> queue
                state.videoQueue.any { it.uriString == video.uriString } -> state.videoQueue
                updatedAll.any { it.uriString == video.uriString } -> updatedAll
                else -> listOf(video) + updatedAll
            }
            val normalizedQueue = rawQueue
                .let { list ->
                    if (list.any { it.uriString == video.uriString }) list else listOf(video) + list
                }
                .distinctBy { it.uriString }
                .map { item -> if (item.uriString == video.uriString) item.copy(lastPlayedAtMs = now) else item }
            val recentOrdered = sortVideosByRecentlyAdded(updatedAll)
            val updatedVideo = normalizedQueue.firstOrNull { it.uriString == video.uriString }
                ?: video.copy(lastPlayedAtMs = now)
            val resolvedLabel = queueLabel ?: state.videoQueueLabel.ifBlank {
                getApplication<Application>().getString(R.string.cat_all)
            }
            val nextSessionId = if (!sameVideo || forceRestart) {
                state.videoPlaybackSessionId + 1L
            } else {
                state.videoPlaybackSessionId
            }
            if (!sameVideo || forceRestart) {
                completedVideoSessionKey = null
            }
            state.copy(
                allVideos = updatedAll,
                featuredVideo = recentOrdered.firstOrNull(),
                recentVideos = if (recentOrdered.size > 1) recentOrdered.drop(1) else emptyList(),
                isAudioPlaying = false,
                audioPositionMs = snapshot?.positionMs ?: state.audioPositionMs,
                audioDurationMs = snapshot?.durationMs ?: state.audioDurationMs,
                activeVideoPlayback = updatedVideo,
                videoPlaybackSessionId = nextSessionId,
                isVideoMinimized = false,
                isVideoPlaying = if (!sameVideo || forceRestart) true else state.isVideoPlaying,
                videoPositionMs = targetStartPositionMs,
                videoDurationMs = if (!sameVideo || forceRestart) updatedVideo.durationMs else state.videoDurationMs,
                videoQueue = normalizedQueue,
                videoQueueLabel = resolvedLabel,
                activeVideoSubtitle = if (sameVideo) state.activeVideoSubtitle else null,
                activeDspTarget = DspPlaybackTarget.VIDEO,
            )
        }
        syncBackgroundPlaybackService()
    }

    fun minimizeVideoPlayer() {
        _uiState.update { state ->
            if (state.activeVideoPlayback != null) {
                state.copy(isVideoMinimized = true)
            } else {
                state
            }
        }
    }

    fun expandVideoPlayer() {
        _uiState.update { state ->
            if (state.activeVideoPlayback != null) {
                state.copy(isVideoMinimized = false)
            } else {
                state
            }
        }
    }

    fun playNextVideo() {
        val state = _uiState.value
        val queue = state.videoQueue.ifEmpty { state.allVideos }
        if (queue.isEmpty()) return
        val currentUri = state.activeVideoPlayback?.uriString
        val currentIdx = queue.indexOfFirst { it.uriString == currentUri }
        val nextIdx = if (currentIdx < 0 || currentIdx >= queue.lastIndex) 0 else currentIdx + 1
        onVideoSelected(
            video = queue[nextIdx],
            queue = queue,
            queueLabel = state.videoQueueLabel,
            forceRestart = true,
        )
    }

    fun playPreviousVideo(currentPositionMs: Long = 0L) {
        val state = _uiState.value
        val queue = state.videoQueue.ifEmpty { state.allVideos }
        if (queue.isEmpty()) return
        val active = state.activeVideoPlayback
        if (active != null && (currentPositionMs > 3_000L || queue.size <= 1)) {
            val activeExo = activeExoPlayerRef?.get()
            if (activeExo != null) {
                runCatching {
                    activeExo.seekTo(0L)
                    activeExo.play()
                }
                _uiState.update {
                    if (it.activeVideoPlayback?.uriString == active.uriString) {
                        it.copy(isVideoPlaying = true, videoPositionMs = 0L)
                    } else {
                        it
                    }
                }
            } else {
                onVideoSelected(
                    video = active,
                    queue = queue,
                    queueLabel = state.videoQueueLabel,
                    forceRestart = true,
                )
            }
            return
        }
        val currentUri = active?.uriString
        val currentIdx = queue.indexOfFirst { it.uriString == currentUri }
        val prevIdx = if (currentIdx <= 0) queue.lastIndex else currentIdx - 1
        onVideoSelected(
            video = queue[prevIdx],
            queue = queue,
            queueLabel = state.videoQueueLabel,
            forceRestart = true,
        )
    }

    fun updateVideoVisualAdjustments(adjustments: VideoVisualAdjustments) {
        val safe = VideoColorMath.sanitize(adjustments)
        repository.saveVideoVisualAdjustments(safe)
        _uiState.update { it.copy(videoVisualAdjustments = safe) }
    }

    fun resetVideoVisualAdjustments() {
        val reset = VideoVisualAdjustments()
        repository.saveVideoVisualAdjustments(reset)
        _uiState.update { it.copy(videoVisualAdjustments = reset) }
    }

    fun setVideoAspectRatio(aspectRatio: VideoAspectRatio) {
        repository.saveVideoAspectRatio(aspectRatio)
        _uiState.update { it.copy(videoAspectRatio = aspectRatio) }
    }

    fun cycleVideoAspectRatio() {
        val entries = VideoAspectRatio.entries
        val currentIdx = entries.indexOf(_uiState.value.videoAspectRatio)
        val next = entries[(currentIdx + 1) % entries.size]
        setVideoAspectRatio(next)
    }

    fun setVideoPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        repository.saveVideoPlaybackSpeed(clamped)
        _uiState.update { it.copy(videoPlaybackSpeed = clamped) }
    }

    fun setVideoOrientationLocked(locked: Boolean) {
        repository.saveVideoOrientationLocked(locked)
        _uiState.update { it.copy(videoOrientationLocked = locked) }
    }

    fun setBackgroundPlayEnabled(enabled: Boolean) {
        repository.saveBackgroundPlayEnabled(enabled)
        _uiState.update { it.copy(isBackgroundPlayEnabled = enabled) }
        syncBackgroundPlaybackService()
    }

    fun toggleBackgroundPlayEnabled() {
        setBackgroundPlayEnabled(!_uiState.value.isBackgroundPlayEnabled)
    }

    fun setVideoResumeEnabled(enabled: Boolean) {
        repository.saveVideoResumeEnabled(enabled)
        _uiState.update { it.copy(isVideoResumeEnabled = enabled) }
    }

    fun toggleVideoResumeEnabled() {
        setVideoResumeEnabled(!_uiState.value.isVideoResumeEnabled)
    }

    fun setAudioResumeEnabled(enabled: Boolean) {
        playbackHost.setAudioResumeEnabled(enabled)
        syncUiFromAudioHost()
    }

    fun toggleAudioResumeEnabled() {
        setAudioResumeEnabled(!_uiState.value.isAudioResumeEnabled)
    }

    fun setDeviceFloatingPlayerEnabled(enabled: Boolean) {
        playbackHost.setDeviceFloatingPlayerEnabled(enabled)
        refreshOverlayPermission()
        syncUiFromAudioHost()
    }

    fun toggleDeviceFloatingPlayerEnabled() {
        setDeviceFloatingPlayerEnabled(!_uiState.value.isDeviceFloatingPlayerEnabled)
    }

    fun refreshOverlayPermission() {
        val ctx = getApplication<Application>().applicationContext
        val granted = runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(false)
        _uiState.update { state ->
            if (state.canDrawOverlayPermission == granted) state else state.copy(canDrawOverlayPermission = granted)
        }
        PlayFiPlaybackService.syncOverlayVisibility(ctx)
    }

    fun setVideoSubtitleTrack(track: VideoSubtitleTrack?) {
        _uiState.update { it.copy(activeVideoSubtitle = track) }
    }

    fun toggleVideoSubtitleEnabled() {
        _uiState.update { state ->
            val current = state.activeVideoSubtitle ?: return@update state
            state.copy(activeVideoSubtitle = current.copy(enabled = !current.enabled))
        }
    }

    @OptIn(UnstableApi::class)
    fun createVideoAudioProcessor(): AudiaExoAudioProcessor = AudiaExoAudioProcessor(
        dspEngine = dspEngine,
        onCapabilitiesDetected = { labels, minMb, maxMb ->
            onDspCapabilitiesDetected(labels, minMb, maxMb)
            _uiState.update { it.copy(activeDspTarget = DspPlaybackTarget.VIDEO) }
        },
        onDetached = {
            _uiState.update { state ->
                if (state.activeDspTarget == DspPlaybackTarget.VIDEO) {
                    state.copy(
                        activeDspTarget = if (state.isAudioPlaying) {
                            DspPlaybackTarget.AUDIO
                        } else {
                            DspPlaybackTarget.STANDBY
                        },
                    )
                } else {
                    state
                }
            }
        },
    )

    fun attachVideoDsp(mediaPlayer: MediaPlayer, audioSessionId: Int) {
        dspEngine.attachSession(
            mediaPlayer = mediaPlayer,
            audioSessionId = audioSessionId,
            target = DspPlaybackTarget.VIDEO,
            onCapabilitiesChanged = { labels, minMb, maxMb ->
                onDspCapabilitiesDetected(labels, minMb, maxMb)
            },
        )
        _uiState.update { it.copy(activeDspTarget = DspPlaybackTarget.VIDEO) }
    }

    fun attachVideoExoPlayerDsp(exoPlayer: ExoPlayer, audioSessionId: Int) {
        dspEngine.attachExoPlayerSession(
            exoPlayer = exoPlayer,
            audioSessionId = audioSessionId,
            target = DspPlaybackTarget.VIDEO,
            onCapabilitiesChanged = { labels, minMb, maxMb ->
                onDspCapabilitiesDetected(labels, minMb, maxMb)
            },
        )
        _uiState.update { it.copy(activeDspTarget = DspPlaybackTarget.VIDEO) }
    }

    fun detachVideoDsp() {
        dspEngine.detachVideoAudioDsp()
        dspEngine.detachSession(DspPlaybackTarget.VIDEO)
        _uiState.update { state ->
            state.copy(
                activeDspTarget = if (state.isAudioPlaying) {
                    DspPlaybackTarget.AUDIO
                } else {
                    DspPlaybackTarget.STANDBY
                },
            )
        }
    }

    fun registerVideoPlayer(exoPlayer: ExoPlayer) {
        val previous = activeExoPlayerRef?.get()
        if (previous != null && previous !== exoPlayer) {
            runCatching {
                previous.playWhenReady = false
                previous.pause()
                previous.stop()
            }
        }
        activeExoPlayerRef = WeakReference(exoPlayer)
    }

    fun unregisterVideoPlayer(exoPlayer: ExoPlayer) {
        if (activeExoPlayerRef?.get() === exoPlayer) {
            activeExoPlayerRef = null
        }
    }

    fun updateVideoPlaybackState(
        isPlaying: Boolean,
        positionMs: Long = _uiState.value.videoPositionMs,
        durationMs: Long = _uiState.value.videoDurationMs,
    ) {
        val nextPos = positionMs.coerceAtLeast(0L)
        val nextDur = durationMs.coerceAtLeast(0L)
        val stateSnapshot = _uiState.value
        val activeVideo = stateSnapshot.activeVideoPlayback
        val prevPlaying = stateSnapshot.isVideoPlaying
        val sessionKey = activeVideo?.let { it.uriString to stateSnapshot.videoPlaybackSessionId }
        if (isPlaying && completedVideoSessionKey == sessionKey) {
            completedVideoSessionKey = null
        }
        if (activeVideo != null &&
            stateSnapshot.isVideoResumeEnabled &&
            completedVideoSessionKey != sessionKey
        ) {
            val resolvedDur = nextDur.takeIf { it > 0L } ?: activeVideo.durationMs
            repository.saveVideoResumePositionMs(
                uriString = activeVideo.uriString,
                positionMs = nextPos,
                durationMs = resolvedDur,
            )
        }
        _uiState.update { state ->
            if (state.activeVideoPlayback == null ||
                (state.isVideoPlaying == isPlaying &&
                    state.videoPositionMs == nextPos &&
                    state.videoDurationMs == nextDur)
            ) {
                state
            } else {
                state.copy(
                    isVideoPlaying = isPlaying,
                    videoPositionMs = nextPos,
                    videoDurationMs = nextDur,
                )
            }
        }
        if (prevPlaying != isPlaying) {
            syncBackgroundPlaybackService()
        }
    }

    fun onVideoPlaybackCompleted(uriString: String) {
        val currentState = _uiState.value
        if (currentState.activeVideoPlayback?.uriString == uriString) {
            completedVideoSessionKey = uriString to currentState.videoPlaybackSessionId
        }
        repository.clearVideoResumePosition(uriString)
        _uiState.update { state ->
            if (state.activeVideoPlayback?.uriString == uriString) {
                state.copy(videoPositionMs = 0L, isVideoPlaying = false)
            } else {
                state
            }
        }
    }

    private fun persistActiveVideoResumeBeforeRelease() {
        val state = _uiState.value
        val activeVideo = state.activeVideoPlayback ?: return
        if (!state.isVideoResumeEnabled) return
        if (completedVideoSessionKey == (activeVideo.uriString to state.videoPlaybackSessionId)) return
        val liveExo = activeExoPlayerRef?.get()
        val livePos = runCatching {
            liveExo?.let { exo ->
                if (exo.playbackState != androidx.media3.common.Player.STATE_ENDED) {
                    exo.currentPosition.coerceAtLeast(0L)
                } else {
                    0L
                }
            }
        }.getOrNull() ?: state.videoPositionMs
        val liveDur = runCatching {
            liveExo?.duration?.takeIf { it > 0L }
        }.getOrNull() ?: state.videoDurationMs.takeIf { it > 0L } ?: activeVideo.durationMs
        repository.saveVideoResumePositionMs(
            uriString = activeVideo.uriString,
            positionMs = livePos,
            durationMs = liveDur,
        )
    }

    private fun stopAndReleaseActiveVideoSession(clearDsp: Boolean = true) {
        persistActiveVideoResumeBeforeRelease()
        activeExoPlayerRef?.get()?.let { exo ->
            runCatching {
                exo.playWhenReady = false
                exo.pause()
                exo.stop()
            }
        }
        activeExoPlayerRef = null
        if (clearDsp) {
            dspEngine.detachVideoAudioDsp()
            dspEngine.detachSession(DspPlaybackTarget.VIDEO)
        }
    }

    private fun clearVideoSessionForAudioTakeover() {
        playbackHost.suspendedAudioSnapshot = null
        if (_uiState.value.activeVideoPlayback != null || activeExoPlayerRef?.get() != null) {
            stopAndReleaseActiveVideoSession(clearDsp = true)
            _uiState.update { state ->
                state.copy(
                    activeVideoPlayback = null,
                    isVideoMinimized = false,
                    isVideoPlaying = false,
                    videoPositionMs = 0L,
                    videoDurationMs = 0L,
                    activeVideoSubtitle = null,
                    videoVisualAdjustments = state.videoVisualAdjustments.copy(brightness = -1f),
                    activeDspTarget = if (state.isAudioPlaying) {
                        DspPlaybackTarget.AUDIO
                    } else {
                        DspPlaybackTarget.STANDBY
                    },
                )
            }
        }
    }

    fun dismissVideoPlayer() {
        stopAndReleaseActiveVideoSession(clearDsp = true)
        _uiState.update { state ->
            state.copy(
                activeVideoPlayback = null,
                isVideoMinimized = false,
                isVideoPlaying = false,
                videoPositionMs = 0L,
                videoDurationMs = 0L,
                activeVideoSubtitle = null,
                videoVisualAdjustments = state.videoVisualAdjustments.copy(brightness = -1f),
            )
        }
        playbackHost.restoreAudioAfterVideoDismiss(hasActiveVideoAfterDismiss = false)
        syncUiFromAudioHost()
        syncBackgroundPlaybackService()
    }

    fun openAudioInPlayer(
        audio: AudioMediaItem,
        queue: List<AudioMediaItem>? = null,
        queueLabel: String? = null,
    ) {
        playbackHost.openAudioInPlayer(
            audio = audio,
            queue = queue,
            queueLabel = queueLabel,
            hasActiveVideo = _uiState.value.activeVideoPlayback != null,
        )
        syncUiFromAudioHost()
    }

    fun onAudioSelected(
        audio: AudioMediaItem,
        forceRestart: Boolean = false,
        queue: List<AudioMediaItem>? = null,
        queueLabel: String? = null,
    ) {
        playbackHost.onAudioSelected(
            audio = audio,
            forceRestart = forceRestart,
            queue = queue,
            queueLabel = queueLabel,
        )
        syncUiFromAudioHost()
    }

    fun onQueueTrackSelected(audio: AudioMediaItem) {
        playbackHost.onQueueTrackSelected(audio)
        syncUiFromAudioHost()
    }

    fun toggleCurrentAudioPlayPause() {
        playbackHost.toggleCurrentAudioPlayPause()
        syncUiFromAudioHost()
    }

    fun stopAudioPlayback() {
        playbackHost.stopAudioPlayback(hasActiveVideo = _uiState.value.activeVideoPlayback != null)
        syncUiFromAudioHost()
    }

    fun playNextAudio() {
        clearVideoSessionForAudioTakeover()
        playbackHost.playNextAudio()
        syncUiFromAudioHost()
    }

    fun playPreviousAudio() {
        clearVideoSessionForAudioTakeover()
        playbackHost.playPreviousAudio()
        syncUiFromAudioHost()
    }

    fun seekAudioTo(positionMs: Long) {
        playbackHost.seekAudioTo(positionMs)
        syncUiFromAudioHost()
    }

    fun syncAudioPosition() {
        playbackHost.syncAudioPosition()
        syncUiFromAudioHost()
    }

    fun toggleShuffle() {
        playbackHost.toggleShuffle()
        syncUiFromAudioHost()
    }

    fun cycleRepeatMode() {
        playbackHost.cycleRepeatMode()
        syncUiFromAudioHost()
    }

    fun setAudioCategorySortOption(categoryName: String, option: AudioSortOption) {
        if (categoryName == AudioLibraryCategory.RECENT_AUDIOS.name) return
        repository.saveAudioSortOption(categoryName, option)
        _uiState.update { state ->
            state.copy(
                audioCategorySortOptions = state.audioCategorySortOptions + (categoryName to option),
            )
        }
    }

    fun openRecentAudiosLibrary() {
        _uiState.update { it.copy(pendingAudioLibraryCategory = AudioLibraryCategory.RECENT_AUDIOS) }
    }

    fun consumePendingAudioLibraryCategory() {
        _uiState.update { state ->
            if (state.pendingAudioLibraryCategory != null) {
                state.copy(pendingAudioLibraryCategory = null)
            } else {
                state
            }
        }
    }

    fun openRecentVideosLibrary() {
        _uiState.update { it.copy(pendingVideoLibraryCategory = VideoLibraryCategory.RECENT_VIDEOS) }
    }

    fun consumePendingVideoLibraryCategory() {
        _uiState.update { state ->
            if (state.pendingVideoLibraryCategory != null) {
                state.copy(pendingVideoLibraryCategory = null)
            } else {
                state
            }
        }
    }

    @VisibleForTesting
    internal fun simulateAudioTrackCompletedForTest(completedUri: String) {
        playbackHost.onTrackCompletedForTest(completedUri)
        syncUiFromAudioHost()
    }

    fun toggleFavoriteCurrentAudio() {
        val uri = _uiState.value.activeAudio?.uriString ?: return
        toggleFavoriteAudio(uri)
    }

    fun toggleFavoriteAudio(uriString: String) {
        val updated = repository.toggleFavoriteAudio(uriString)
        _uiState.update { state ->
            val updatedDevicePlaylists = buildDevicePlaylists(
                audios = state.allAudios,
                mediaStorePlaylists = state.devicePlaylists.filter { it.id.startsWith("mediastore_") },
                favoriteUris = updated,
            )
            state.copy(
                favoriteUris = updated,
                devicePlaylists = updatedDevicePlaylists,
            )
        }
    }

    fun toggleFavoriteVideo(uriString: String) {
        val updated = repository.toggleFavoriteVideo(uriString)
        _uiState.update { it.copy(favoriteVideoUris = updated) }
    }

    fun createPlaylist(name: String, initialTrackUri: String? = _uiState.value.activeAudio?.uriString) {
        val updated = repository.createPlaylist(name, initialTrackUri = initialTrackUri)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun createVideoPlaylist(name: String, initialVideoUri: String? = null) {
        val updated = repository.createVideoPlaylist(name, initialVideoUri = initialVideoUri)
        _uiState.update { it.copy(videoPlaylists = updated) }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val updated = repository.renamePlaylist(playlistId, newName)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun renameVideoPlaylist(playlistId: String, newName: String) {
        val updated = repository.renameVideoPlaylist(playlistId, newName)
        _uiState.update { it.copy(videoPlaylists = updated) }
    }

    fun deletePlaylist(playlistId: String) {
        val updated = repository.deletePlaylist(playlistId)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun deleteVideoPlaylist(playlistId: String) {
        val updated = repository.deleteVideoPlaylist(playlistId)
        _uiState.update { it.copy(videoPlaylists = updated) }
    }

    fun toggleCurrentTrackInPlaylist(playlistId: String) {
        val currentUri = _uiState.value.activeAudio?.uriString ?: return
        val updated = repository.toggleTrackInPlaylist(playlistId, currentUri)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun addTrackToPlaylist(playlistId: String, trackUri: String) {
        val updated = repository.addTrackToPlaylist(playlistId, trackUri)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun addVideoToPlaylist(playlistId: String, videoUri: String) {
        val updated = repository.addVideoToPlaylist(playlistId, videoUri)
        _uiState.update { it.copy(videoPlaylists = updated) }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackUri: String) {
        val updated = repository.removeTrackFromPlaylist(playlistId, trackUri)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun removeVideoFromPlaylist(playlistId: String, videoUri: String) {
        val updated = repository.removeVideoFromPlaylist(playlistId, videoUri)
        _uiState.update { it.copy(videoPlaylists = updated) }
    }

    fun selectAudioFxPreset(preset: AudioFxPreset) {
        if (preset == AudioFxPreset.CUSTOM) return
        val isVideo = _uiState.value.activeDspTarget == DspPlaybackTarget.VIDEO
        val current = if (isVideo) {
            playbackHost.audioState.value.videoAudioFxSettings
        } else {
            playbackHost.audioState.value.audioFxSettings
        }
        val bands = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
            preset.eqOffsetsMb.getOrElse(idx) { 0 }
                .coerceIn(_uiState.value.eqMinLevelMb, _uiState.value.eqMaxLevelMb)
        }
        val next = current.copy(
            equalizerEnabled = true,
            equalizerPreset = preset,
            eqBandLevelsMb = bands,
            inputGainDb = preset.gainDb.coerceIn(-20f, 20f),
            bassBoostEnabled = true,
            bassBoostStrength = (preset.bassBoostDb.coerceIn(0f, 20f) / 20f * 1000f).roundToInt(),
        )
        val scopeTarget = when (_uiState.value.activeDspTarget) {
            DspPlaybackTarget.VIDEO -> CustomPresetTarget.VIDEO
            DspPlaybackTarget.AUDIO -> CustomPresetTarget.AUDIO
            DspPlaybackTarget.STANDBY -> CustomPresetTarget.BOTH
        }
        playbackHost.applyAtomicPresetSettings(
            settings = next,
            activeCustomPresetId = null,
            isPresetModified = false,
            target = scopeTarget,
        )
        syncUiFromAudioHost()
    }

    fun applyCustomAudioFxPreset(presetId: String) {
        viewModelScope.launch {
            playbackHost.applyCustomPreset(presetId)
            syncUiFromAudioHost()
        }
    }

    fun saveCurrentAsCustomPreset(
        name: String,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
        disambiguateOnDuplicate: Boolean = false,
    ) {
        val snapshot = _uiState.value.effectiveAudioFxSettings
        viewModelScope.launch {
            playbackHost.saveCustomPreset(
                name = name,
                settingsSnapshot = snapshot,
                target = target,
                disambiguateOnDuplicate = disambiguateOnDuplicate,
                applyNow = true,
            )
            syncUiFromAudioHost()
        }
    }

    fun createNewCustomPreset(
        name: String,
        baseTemplate: CustomPresetTemplate = CustomPresetTemplate.CURRENT,
        baseBuiltInPreset: AudioFxPreset? = null,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
        disambiguateOnDuplicate: Boolean = false,
    ) {
        val initialSettings = when {
            baseBuiltInPreset != null && baseBuiltInPreset != AudioFxPreset.CUSTOM ->
                AudioFxPresetValidator.builtInBaselineSettings(baseBuiltInPreset)
            baseTemplate == CustomPresetTemplate.FLAT ->
                AudioFxSettings(eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { 0 })
            else -> _uiState.value.effectiveAudioFxSettings
        }
        viewModelScope.launch {
            playbackHost.saveCustomPreset(
                name = name,
                settingsSnapshot = initialSettings,
                target = target,
                disambiguateOnDuplicate = disambiguateOnDuplicate,
                applyNow = true,
            )
            syncUiFromAudioHost()
        }
    }

    fun updateCustomAudioFxPreset(presetId: String) {
        val snapshot = _uiState.value.effectiveAudioFxSettings
        viewModelScope.launch {
            playbackHost.updateCustomPreset(
                presetId = presetId,
                settingsSnapshot = snapshot,
                applyNow = true,
            )
            syncUiFromAudioHost()
        }
    }

    fun overwriteCustomAudioFxPreset(presetId: String, settings: AudioFxSettings) {
        viewModelScope.launch {
            playbackHost.updateCustomPreset(
                presetId = presetId,
                settingsSnapshot = settings,
                applyNow = true,
            )
            syncUiFromAudioHost()
        }
    }

    fun updateCustomAudioFxPresetTarget(presetId: String, target: CustomPresetTarget) {
        val existing = _uiState.value.customAudioFxPresets.firstOrNull { it.id == presetId } ?: return
        viewModelScope.launch {
            playbackHost.updateCustomPreset(
                presetId = presetId,
                settingsSnapshot = existing.settings,
                target = target,
                applyNow = true,
            )
            syncUiFromAudioHost()
        }
    }

    fun renameCustomAudioFxPreset(presetId: String, newName: String) {
        viewModelScope.launch {
            playbackHost.renameCustomPreset(presetId = presetId, newName = newName)
            syncUiFromAudioHost()
        }
    }

    fun duplicateCustomAudioFxPreset(presetId: String) {
        viewModelScope.launch {
            playbackHost.duplicateCustomPreset(presetId = presetId)
            syncUiFromAudioHost()
        }
    }

    fun deleteCustomAudioFxPreset(presetId: String) {
        viewModelScope.launch {
            playbackHost.deleteCustomPreset(presetId = presetId)
            syncUiFromAudioHost()
        }
    }

    @VisibleForTesting
    suspend fun awaitAudioFxPresetsIdle() {
        playbackHost.awaitPresetsLoadedAndIdle()
        syncUiFromAudioHost()
    }

    @VisibleForTesting
    suspend fun saveCurrentAsCustomPresetAndAwait(
        name: String,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
        disambiguateOnDuplicate: Boolean = false,
    ): PresetMutationResult {
        val result = playbackHost.saveCustomPreset(
            name = name,
            settingsSnapshot = _uiState.value.effectiveAudioFxSettings,
            target = target,
            disambiguateOnDuplicate = disambiguateOnDuplicate,
            applyNow = true,
        )
        syncUiFromAudioHost()
        return result
    }

    @VisibleForTesting
    fun getActiveDspEngineForTest(): PlayFiDspEngine = dspEngine

    fun setEqualizerEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(equalizerEnabled = enabled) }
    }

    fun setEqualizerBandLevel(bandIndex: Int, levelMb: Int) {
        if (bandIndex !in 0 until AudiaDSP.EQ_BAND_COUNT) return
        updateAudioFxSettings { current ->
            val mutable = MutableList(AudiaDSP.EQ_BAND_COUNT) { idx -> current.eqBandLevelsMb.getOrElse(idx) { 0 } }
            mutable[bandIndex] = levelMb.coerceIn(_uiState.value.eqMinLevelMb, _uiState.value.eqMaxLevelMb)
            current.copy(
                equalizerEnabled = true,
                equalizerPreset = AudioFxPreset.CUSTOM,
                eqBandLevelsMb = mutable,
            )
        }
    }

    fun setSubFrequencyEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(bassBoostEnabled = true, bassSubFrequencyEnabled = enabled) }
    }

    fun setSubVolumeEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(bassBoostEnabled = true, bassSubVolumeEnabled = enabled) }
    }

    fun setSubFrequencyHz(value: Float) {
        updateAudioFxSettings { it.copy(bassBoostEnabled = true, bassSubFrequencyHz = value.coerceIn(20f, 60f)) }
    }

    fun setInputGainDb(gainDb: Float) {
        updateAudioFxSettings { it.copy(inputGainDb = gainDb.coerceIn(-20f, 20f)) }
    }

    fun setBassBoostEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(bassBoostEnabled = enabled) }
    }

    fun setBassBoostStrength(strength: Int) {
        updateAudioFxSettings {
            it.copy(
                bassBoostEnabled = true,
                bassBoostStrength = strength.coerceIn(0, 1000),
            )
        }
    }

    fun setTrebleBoostEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(trebleBoostEnabled = enabled) }
    }

    fun setTrebleBoostStrength(strength: Int) {
        updateAudioFxSettings {
            it.copy(
                trebleBoostEnabled = true,
                trebleBoostStrength = strength.coerceIn(0, 1000),
            )
        }
    }

    fun setStereoControlEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(stereoControlEnabled = enabled) }
    }

    fun setStereoBalance(balance: Float) {
        val snapped = if (kotlin.math.abs(balance) < 0.04f) 0f else balance.coerceIn(-1f, 1f)
        updateAudioFxSettings {
            it.copy(
                stereoControlEnabled = true,
                stereoBalance = snapped,
            )
        }
    }

    fun setStereoVolumeScale(scale: Float) {
        updateAudioFxSettings {
            it.copy(
                stereoControlEnabled = true,
                stereoVolumeScale = scale.coerceIn(0.2f, 1.0f),
            )
        }
    }

    fun setStereoMonoMode(monoEnabled: Boolean) {
        updateAudioFxSettings {
            it.copy(
                stereoControlEnabled = true,
                stereoMonoMode = monoEnabled,
            )
        }
    }

    fun setReverbEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(reverbEnabled = enabled) }
    }

    fun selectReverbPreset(preset: AudioFxReverbPreset) {
        updateAudioFxSettings {
            it.copy(
                reverbEnabled = true,
                reverbPreset = preset,
            )
        }
    }

    fun setReverbSendLevel(sendLevel: Float) {
        updateAudioFxSettings { it.copy(reverbEnabled = true, reverbSendLevel = sendLevel.coerceIn(0f, 1f)) }
    }

    fun setReverbDistance(percent: Float) {
        updateAudioFxSettings { it.copy(reverbEnabled = true, reverbDistancePercent = percent.coerceIn(0f, 100f)) }
    }

    fun setReverbSpread(percent: Float) {
        updateAudioFxSettings { it.copy(reverbEnabled = true, reverbSpreadPercent = percent.coerceIn(0f, 100f)) }
    }

    fun setReverbSpreadEnabled(enabled: Boolean) {
        updateAudioFxSettings { it.copy(reverbEnabled = true, reverbSpreadEnabled = enabled) }
    }

    fun resetAudioFx() {
        val scopeTarget = when (_uiState.value.activeDspTarget) {
            DspPlaybackTarget.VIDEO -> CustomPresetTarget.VIDEO
            DspPlaybackTarget.AUDIO -> CustomPresetTarget.AUDIO
            DspPlaybackTarget.STANDBY -> CustomPresetTarget.BOTH
        }
        playbackHost.applyAtomicPresetSettings(
            settings = AudioFxSettings(eqBandLevelsMb = List(AudiaDSP.EQ_BAND_COUNT) { 0 }),
            activeCustomPresetId = null,
            isPresetModified = false,
            target = scopeTarget,
        )
        syncUiFromAudioHost()
    }

    fun setContinuousFxEditActive(active: Boolean) {
        if (isContinuousFxEditActive && !active) {
            playbackHost.persistCurrentAudioFxSettings()
        }
        isContinuousFxEditActive = active
    }

    private fun onDspCapabilitiesDetected(labels: List<String>, minMb: Int, maxMb: Int) {
        playbackHost.onDspCapabilitiesDetected(labels, minMb, maxMb)
        syncUiFromAudioHost()
    }

    private fun updateAudioFxSettings(transform: (AudioFxSettings) -> AudioFxSettings) {
        val before = playbackHost.audioState.value.audioFxSettings
        val after = playbackHost.updateAudioFxSettings(
            persist = !isContinuousFxEditActive,
            transform = transform,
        )
        if (after != before) {
            syncUiFromAudioHost()
        }
    }

    private fun syncUiFromAudioHost(hostState: PlayFiAudioHostState = playbackHost.audioState.value) {
        _uiState.update { state ->
            val updatedAll = if (hostState.allAudios.isNotEmpty()) {
                hostState.allAudios
            } else {
                state.allAudios
            }
            val allAudiosChanged = updatedAll !== state.allAudios && updatedAll != state.allAudios
            val needsRecentSort = allAudiosChanged || (updatedAll.isNotEmpty() && state.featuredAudio == null)
            val recentOrdered = if (needsRecentSort) sortAudiosByRecentlyAdded(updatedAll) else emptyList()
            val resolvedFeaturedAudio = when {
                needsRecentSort -> recentOrdered.firstOrNull()
                updatedAll.isNotEmpty() -> state.featuredAudio
                else -> state.featuredAudio ?: hostState.featuredAudio
            }
            val resolvedRecentAudios = when {
                needsRecentSort -> if (recentOrdered.size > 1) recentOrdered.drop(1) else emptyList()
                else -> state.recentAudios
            }
            val resolvedTarget = if (state.activeVideoPlayback != null) {
                DspPlaybackTarget.VIDEO
            } else {
                hostState.activeDspTarget
            }
            state.copy(
                allAudios = updatedAll,
                featuredAudio = resolvedFeaturedAudio,
                recentAudios = resolvedRecentAudios,
                activeAudio = hostState.activeAudio ?: state.activeAudio,
                playbackQueue = hostState.playbackQueue,
                queueLabel = hostState.queueLabel,
                isAudioPlaying = if (state.activeVideoPlayback != null) false else hostState.isAudioPlaying,
                hasAudioPlaybackStarted = hostState.hasAudioPlaybackStarted,
                audioPositionMs = hostState.audioPositionMs,
                audioDurationMs = hostState.audioDurationMs,
                isShuffleEnabled = hostState.isShuffleEnabled,
                repeatMode = hostState.repeatMode,
                audioFxPreset = hostState.audioFxSettings.equalizerPreset,
                audioFxSettings = hostState.audioFxSettings,
                videoAudioFxSettings = hostState.videoAudioFxSettings,
                customAudioFxPresets = hostState.customPresets,
                activeCustomAudioFxPresetId = hostState.activeCustomPresetId,
                isAudioFxPresetModified = hostState.isAudioFxPresetModified,
                activeVideoCustomAudioFxPresetId = hostState.activeVideoCustomPresetId,
                isVideoAudioFxPresetModified = hostState.isVideoAudioFxPresetModified,
                eqBandLabels = hostState.eqBandLabels,
                eqMinLevelMb = hostState.eqMinLevelMb,
                eqMaxLevelMb = hostState.eqMaxLevelMb,
                activeDspTarget = resolvedTarget,
                isAudioResumeEnabled = hostState.isAudioResumeEnabled,
                isDeviceFloatingPlayerEnabled = hostState.isDeviceFloatingPlayerEnabled,
            )
        }
    }

    private fun sortVideosByRecentlyAdded(videos: List<VideoMediaItem>): List<VideoMediaItem> =
        videos.sortedWith(
            compareByDescending<VideoMediaItem> { it.recentTimestampSec }
                .thenBy { it.title.lowercase() },
        )

    private fun sortAudiosByRecentlyAdded(audios: List<AudioMediaItem>): List<AudioMediaItem> =
        audios.sortedWith(
            compareByDescending<AudioMediaItem> { it.recentTimestampSec }
                .thenBy { it.title.lowercase() },
        )

    private fun buildDevicePlaylists(
        audios: List<AudioMediaItem>,
        mediaStorePlaylists: List<UserPlaylist>,
        favoriteUris: Set<String>,
    ): List<UserPlaylist> {
        val app = getApplication<Application>()
        val result = mutableListOf<UserPlaylist>()
        if (audios.isNotEmpty()) {
            val recentlyAddedUris = audios
                .sortedByDescending { it.recentTimestampSec }
                .take(25)
                .map { it.uriString }
            result += UserPlaylist(
                id = "smart_recently_added",
                name = app.getString(R.string.playlist_recently_added),
                trackUris = recentlyAddedUris,
                isReadOnly = true,
            )
        }
        val favUris = audios.filter { it.uriString in favoriteUris }.map { it.uriString }
        if (favUris.isNotEmpty()) {
            result += UserPlaylist(
                id = "smart_favorites",
                name = app.getString(R.string.playlist_favorites_auto),
                trackUris = favUris,
                isReadOnly = true,
            )
        }
        result += mediaStorePlaylists
        return result
    }

    private fun syncBackgroundPlaybackService() {
        val state = _uiState.value
        val ctx = getApplication<Application>().applicationContext
        val activeVideo = state.activeVideoPlayback
        if (activeVideo != null) {
            val subtitle = state.videoQueueLabel.ifBlank { activeVideo.folderName }
            val dur = state.videoDurationMs.takeIf { it > 0L } ?: activeVideo.durationMs
            if (state.isBackgroundPlayEnabled && state.isVideoPlaying) {
                PlayFiPlaybackService.syncPlayback(
                    context = ctx,
                    snapshot = BackgroundPlaybackSnapshot(
                        mediaId = activeVideo.uriString,
                        title = activeVideo.title,
                        subtitle = subtitle,
                        isPlaying = true,
                        isVideo = true,
                        positionMs = state.videoPositionMs,
                        durationMs = dur,
                    ),
                )
            } else if (state.isBackgroundPlayEnabled &&
                PlayFiPlaybackService.latestSnapshot?.mediaId == activeVideo.uriString
            ) {
                PlayFiPlaybackService.syncPlayback(
                    context = ctx,
                    snapshot = BackgroundPlaybackSnapshot(
                        mediaId = activeVideo.uriString,
                        title = activeVideo.title,
                        subtitle = subtitle,
                        isPlaying = false,
                        isVideo = true,
                        positionMs = state.videoPositionMs,
                        durationMs = dur,
                    ),
                )
            } else {
                PlayFiPlaybackService.stopPlaybackService(ctx)
            }
            return
        }

        playbackHost.syncAudioServiceNotification(hasActiveVideo = false)
    }

    override fun onCleared() {
        playbackHost.detachVideoHandlers(playbackCommandListener)
        mediaObserver?.let { observer ->
            runCatching {
                getApplication<Application>().contentResolver.unregisterContentObserver(observer)
            }
            mediaObserver = null
        }
        refreshJob?.cancel()
        mediaObserverJob?.cancel()
        if (_uiState.value.activeVideoPlayback != null || activeExoPlayerRef?.get() != null) {
            stopAndReleaseActiveVideoSession(clearDsp = true)
            if (!playbackHost.isBackgroundAudioActive()) {
                PlayFiPlaybackService.stopPlaybackService(getApplication<Application>().applicationContext)
            }
        } else if (!playbackHost.isBackgroundAudioActive()) {
            playbackHost.stopAudioPlayback(hasActiveVideo = false)
            dspEngine.releaseAll()
        }
        super.onCleared()
    }

    private data class MediaScanSnapshot(
        val videos: List<VideoMediaItem>,
        val audios: List<AudioMediaItem>,
        val mediaStorePlaylists: List<UserPlaylist>,
        val externalVolumes: List<String>,
    )
}
