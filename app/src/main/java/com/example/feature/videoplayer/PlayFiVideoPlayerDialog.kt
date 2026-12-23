package com.example.feature.videoplayer

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Rational
import android.view.LayoutInflater
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenLockRotation
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.VideoSize
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoMediaItem
import com.example.core.model.VideoSubtitleTrack
import com.example.core.model.VideoVisualAdjustments
import com.example.core.model.formatMediaDuration
import com.example.core.playback.SrtSubtitleCue
import com.example.core.playback.SrtSubtitleParser
import com.example.core.playback.VideoColorAdjustmentEffect
import com.example.core.playback.VideoColorMath
import com.example.core.playback.VideoColorStateHolder
import com.example.feature.audiofx.AudioFxActions
import com.example.feature.audiofx.AudioFxCompactSheetList
import com.example.feature.home.PlayFiLibraryUiState
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiVideoPlayerDarkTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class VideoPlayerSheet {
    NONE,
    VISUALS,
    SPEED,
    ASPECT,
    VOLUME,
    SUBTITLES,
    AUDIO_FX,
}

private data class VideoOsdFeedback(
    val icon: ImageVector,
    val label: String,
    val progress: Float? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
private const val SEEK_SETTLE_GRACE_MS = 1_500L

@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayFiVideoPlaybackDialog(
    video: VideoMediaItem,
    uiState: PlayFiLibraryUiState,
    audioFxActions: AudioFxActions,
    audioProcessorFactory: () -> AudioProcessor,
    onMediaReleased: () -> Unit,
    onNextVideo: () -> Unit,
    onPreviousVideo: () -> Unit,
    onVisualAdjustmentsChange: (VideoVisualAdjustments) -> Unit,
    onResetVisualAdjustments: () -> Unit,
    onAspectRatioSelect: (VideoAspectRatio) -> Unit,
    onPlaybackSpeedSelect: (Float) -> Unit,
    onOrientationLockToggle: (Boolean) -> Unit,
    onSubtitleTrackSelected: (VideoSubtitleTrack?) -> Unit,
    onToggleSubtitleEnabled: () -> Unit,
    onDismiss: () -> Unit,
    isMinimized: Boolean = false,
    hasBottomBarVisible: Boolean = true,
    isInPictureInPictureMode: Boolean = false,
    supportsPip: Boolean = false,
    pipPlayPauseSignal: Int = 0,
    pipDismissSignal: Int = 0,
    onMinimize: () -> Unit = {},
    onExpandFromMini: () -> Unit = {},
    onRequestPip: () -> Unit = {},
    onPipPlaybackStateChanged: (Boolean) -> Unit = {},
    onVideoPipMetadataChanged: (aspectRatio: Rational, sourceRectHint: Rect?) -> Unit = { _, _ -> },
    onPreviousVideoAtPosition: (currentPositionMs: Long) -> Unit = { onPreviousVideo() },
    onRegisterPlayer: (ExoPlayer) -> Unit = {},
    onUnregisterPlayer: (ExoPlayer) -> Unit = {},
    onPlaybackPositionChanged: (isPlaying: Boolean, positionMs: Long, durationMs: Long) -> Unit = { _, _, _ -> },
    onVideoCompleted: (uriString: String) -> Unit = {},
    onToggleBackgroundPlay: () -> Unit = {},
    onImmersiveFullscreenChanged: (Boolean) -> Unit = {},
    preCapturedSafeBars: WindowInsets = WindowInsets(0, 0, 0, 0),
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var activeSheet by remember { mutableStateOf(VideoPlayerSheet.NONE) }
    var controlsVisible by remember { mutableStateOf(true) }
    var touchLocked by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(true) }

    val sessionKey = uiState.videoPlaybackSessionId
    val initialSessionPositionMs = remember(video.uriString, sessionKey) {
        if (uiState.isVideoResumeEnabled) uiState.videoPositionMs.coerceAtLeast(0L) else 0L
    }
    var isPlaying by remember(video.uriString, sessionKey) { mutableStateOf(true) }
    var videoLoadError by remember(video.uriString, sessionKey) { mutableStateOf(false) }
    var hasCompletedPlayback by remember(video.uriString, sessionKey) { mutableStateOf(false) }
    var durationMs by remember(video.uriString, sessionKey) {
        mutableLongStateOf(video.durationMs.coerceAtLeast(1L))
    }
    var positionMs by remember(video.uriString, sessionKey) { mutableLongStateOf(initialSessionPositionMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderMs by remember(video.uriString, sessionKey) { mutableLongStateOf(initialSessionPositionMs) }
    var pendingSeekTargetMs by remember(video.uriString, sessionKey) {
        mutableStateOf(initialSessionPositionMs.takeIf { it > 0L })
    }
    var pendingSeekGraceUntilMs by remember(video.uriString, sessionKey) {
        mutableLongStateOf(
            if (initialSessionPositionMs > 0L) SystemClock.elapsedRealtime() + SEEK_SETTLE_GRACE_MS else 0L,
        )
    }

    var videoAspectRatioState by remember(video.uriString) {
        mutableStateOf(
            if (video.width > 0 && video.height > 0) {
                Rational(video.width, video.height)
            } else {
                Rational(16, 9)
            },
        )
    }
    var videoSourceRectHint by remember { mutableStateOf<Rect?>(null) }

    val maxVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    var volumeNormalized by remember {
        mutableFloatStateOf(readSystemMusicVolumeNormalized(audioManager, maxVolume))
    }
    var previousVolumeBeforeMute by remember {
        mutableFloatStateOf(volumeNormalized.takeIf { it > 0.05f } ?: 0.75f)
    }

    var osdFeedback by remember { mutableStateOf<VideoOsdFeedback?>(null) }
    var media3CueText by remember { mutableStateOf<String?>(null) }
    var parsedSrtCues by remember(uiState.activeVideoSubtitle?.uriString) {
        mutableStateOf<List<SrtSubtitleCue>>(emptyList())
    }

    val currentSpeed by rememberUpdatedState(uiState.videoPlaybackSpeed)
    val currentCanNavigateQueue by rememberUpdatedState(uiState.canNavigateVideoQueue)
    val currentIsInPip by rememberUpdatedState(isInPictureInPictureMode)
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentIsBackgroundPlayEnabled by rememberUpdatedState(uiState.isBackgroundPlayEnabled)
    val currentVideoUri by rememberUpdatedState(video.uriString)
    val currentOnPlaybackPositionChanged by rememberUpdatedState(onPlaybackPositionChanged)
    val currentOnVideoCompleted by rememberUpdatedState(onVideoCompleted)

    var lastAppVolumeStep by remember { mutableIntStateOf(-1) }
    var lastAppVolumeElapsedMs by remember { mutableLongStateOf(0L) }

    val colorStateHolder = remember { VideoColorStateHolder(uiState.videoVisualAdjustments) }
    LaunchedEffect(uiState.videoVisualAdjustments) {
        colorStateHolder.update(uiState.videoVisualAdjustments)
    }

    // Preserve and restore window brightness, orientation, and system bars on close
    val initialBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    val initialOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    val shouldHideSystemBars = isFullscreen && !isMinimized && !isInPictureInPictureMode
    val currentShouldHideSystemBars by rememberUpdatedState(shouldHideSystemBars)
    val currentOnImmersiveFullscreenChanged by rememberUpdatedState(onImmersiveFullscreenChanged)

    LaunchedEffect(shouldHideSystemBars) {
        currentOnImmersiveFullscreenChanged(shouldHideSystemBars)
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.let { win ->
                win.attributes = win.attributes.apply { screenBrightness = initialBrightness }
                WindowCompat.getInsetsController(win, win.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
            currentOnImmersiveFullscreenChanged(false)
            activity?.requestedOrientation = initialOrientation
            onMediaReleased()
        }
    }

    // Dismiss active modal sheets cleanly when entering Mini or PiP mode
    LaunchedEffect(isMinimized, isInPictureInPictureMode) {
        if (isMinimized || isInPictureInPictureMode) {
            activeSheet = VideoPlayerSheet.NONE
            activity?.requestedOrientation = initialOrientation
        }
    }

    // Apply brightness changes only while full player is active
    LaunchedEffect(uiState.videoVisualAdjustments.brightness, isMinimized, isInPictureInPictureMode, activity) {
        activity?.window?.let { win ->
            val target = if (isMinimized || isInPictureInPictureMode) {
                initialBrightness
            } else {
                val requested = uiState.videoVisualAdjustments.brightness
                if (requested < 0f) {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                } else {
                    requested.coerceIn(VideoColorMath.MIN_BRIGHTNESS, VideoColorMath.MAX_BRIGHTNESS)
                }
            }
            win.attributes = win.attributes.apply { screenBrightness = target }
        }
    }

    // Re-apply immersive bars cleanly when window focus returns (e.g., after system dialogs)
    var windowFocusTick by remember { mutableIntStateOf(0) }
    val focusTargetView = activity?.window?.decorView ?: view
    DisposableEffect(focusTargetView) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                windowFocusTick += 1
            }
        }
        focusTargetView.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose {
            focusTargetView.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
        }
    }

    // Apply fullscreen immersive system bars in full player mode and keep window steady across floating popups and HUD toggles
    LaunchedEffect(
        shouldHideSystemBars,
        isFullscreen,
        isMinimized,
        isInPictureInPictureMode,
        isLandscape,
        controlsVisible,
        activeSheet,
        windowFocusTick,
        activity,
    ) {
        activity?.window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            if (!isMinimized) {
                win.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            }
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (!isMinimized && !isInPictureInPictureMode) {
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
            when {
                shouldHideSystemBars -> {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    win.decorView.post {
                        if (currentShouldHideSystemBars) {
                            val postedController = WindowCompat.getInsetsController(win, win.decorView)
                            postedController.systemBarsBehavior =
                                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            postedController.hide(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                }
                !isInPictureInPictureMode && (isMinimized || !isFullscreen) -> {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // Apply orientation lock when toggled
    LaunchedEffect(uiState.videoOrientationLocked, activity) {
        if (isMinimized || isInPictureInPictureMode) return@LaunchedEffect
        activity?.let { act ->
            act.requestedOrientation = if (uiState.videoOrientationLocked) {
                if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // Build optimized ExoPlayer: zero-copy direct SurfaceView decoding by default, lazy GLSL
    // color shader only when Contrast/Saturation/Vibrance differ from default, AudioFocus + Sonic
    // pitch-preserving playback speed, tuned local playback buffers, and native C++17 AudiaDSP audio.
    val videoAudioProcessor = remember(audioProcessorFactory) { audioProcessorFactory() }
    val initialUseColorShader = remember { !uiState.videoVisualAdjustments.hasDefaultColorShader }
    var hasAttachedColorEffects by remember { mutableStateOf(initialUseColorShader) }
    val exoPlayer = remember(context, videoAudioProcessor) {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                // Keep SonicAudioProcessor in-process so 0.25x..2.0x speed works cleanly alongside AudiaDSP
                .setEnableAudioTrackPlaybackParams(false)
                .setAudioProcessors(arrayOf(videoAudioProcessor))
                .build()
        }.setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .forceEnableMediaCodecAsynchronousQueueing()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMsForLocalPlayback(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .setPrioritizeTimeOverSizeThresholdsForLocalPlayback(true)
            .build()

        val movieAudioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(movieAudioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                if (initialUseColorShader) {
                    runCatching {
                        setVideoEffects(listOf(VideoColorAdjustmentEffect(colorStateHolder)))
                    }
                }
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }

    // Sync hardware volume keys / external AudioManager changes with UI volume state
    DisposableEffect(context, audioManager, maxVolume, exoPlayer) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == ACTION_VOLUME_CHANGED) {
                    val currentStep = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
                    val isRecentSelfBroadcast =
                        currentStep == lastAppVolumeStep &&
                            (SystemClock.elapsedRealtime() - lastAppVolumeElapsedMs) < 350L
                    if (!isRecentSelfBroadcast) {
                        val synced = readSystemMusicVolumeNormalized(audioManager, maxVolume)
                        volumeNormalized = synced
                        runCatching { exoPlayer.volume = if (synced <= 0.01f) 0f else 1f }
                        if (synced > 0.05f) {
                            previousVolumeBeforeMute = synced
                        }
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION_VOLUME_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED) }
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            runCatching { context.registerReceiver(receiver, filter) }
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Attach GPU color adjustment shader lazily only when Contrast/Saturation/Vibrance are adjusted
    LaunchedEffect(exoPlayer, uiState.videoVisualAdjustments) {
        colorStateHolder.update(uiState.videoVisualAdjustments)
        if (!hasAttachedColorEffects && !uiState.videoVisualAdjustments.hasDefaultColorShader) {
            hasAttachedColorEffects = true
            // Attach the GPU effect to the existing renderer without stopping or reloading
            // the current media item. Re-preparing ExoPlayer here interrupts playback and
            // can briefly reset the video surface/layout while the user moves a slider.
            runCatching {
                exoPlayer.setVideoEffects(listOf(VideoColorAdjustmentEffect(colorStateHolder)))
            }.onFailure {
                hasAttachedColorEffects = false
            }
        }
    }

    // Parse external SRT cues for reliable rendering alongside Media3 SubtitleConfiguration
    LaunchedEffect(uiState.activeVideoSubtitle?.uriString) {
        val subUri = uiState.activeVideoSubtitle?.uriString
        parsedSrtCues = if (subUri != null) {
            SrtSubtitleParser.loadFromUri(context, Uri.parse(subUri))
        } else {
            emptyList()
        }
    }

    val srtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { pickedUri ->
        if (pickedUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    pickedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val displayName = SrtSubtitleParser.resolveDisplayName(context, pickedUri)
            onSubtitleTrackSelected(
                VideoSubtitleTrack(
                    uriString = pickedUri.toString(),
                    displayName = displayName,
                    enabled = true,
                ),
            )
            osdFeedback = VideoOsdFeedback(
                icon = Icons.Rounded.ClosedCaption,
                label = displayName,
            )
        }
    }

    // Load video + optional subtitle URI into ExoPlayer without reloading on simple enable/disable toggle
    var loadedVideoKey by remember { mutableStateOf<Pair<String, Long>?>(null) }
    LaunchedEffect(video.uriString, sessionKey, uiState.activeVideoSubtitle?.uriString) {
        val currentKey = video.uriString to sessionKey
        val isSameVideoSession = loadedVideoKey == currentKey
        val resumePos = if (isSameVideoSession) {
            maxOf(
                positionMs,
                runCatching { exoPlayer.currentPosition }.getOrDefault(0L),
            ).coerceAtLeast(0L)
        } else {
            initialSessionPositionMs
        }
        loadedVideoKey = currentKey
        videoLoadError = false
        media3CueText = null
        if (!isSameVideoSession) {
            hasCompletedPlayback = false
            positionMs = initialSessionPositionMs
            seekSliderMs = initialSessionPositionMs
            pendingSeekTargetMs = initialSessionPositionMs.takeIf { it > 0L }
            pendingSeekGraceUntilMs = if (initialSessionPositionMs > 0L) {
                SystemClock.elapsedRealtime() + SEEK_SETTLE_GRACE_MS
            } else {
                0L
            }
            isPlaying = true
            if (initialSessionPositionMs > 0L) {
                osdFeedback = VideoOsdFeedback(
                    icon = Icons.Rounded.History,
                    label = context.getString(R.string.video_resumed_at, formatMediaDuration(initialSessionPositionMs)),
                )
            }
            if (hasAttachedColorEffects && uiState.videoVisualAdjustments.hasDefaultColorShader) {
                hasAttachedColorEffects = false
                runCatching { exoPlayer.setVideoEffects(emptyList()) }
            }
        }

        val builder = MediaItem.Builder().setUri(Uri.parse(video.uriString))
        val subUri = uiState.activeVideoSubtitle?.uriString
        if (subUri != null) {
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUri))
                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .setLabel(uiState.activeVideoSubtitle.displayName)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }

        runCatching {
            exoPlayer.setMediaItem(builder.build(), resumePos)
            exoPlayer.playbackParameters = PlaybackParameters(currentSpeed, 1.0f)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = isPlaying
        }.onFailure {
            videoLoadError = true
        }
    }

    // Enable/disable subtitle text tracks smoothly without restarting playback
    LaunchedEffect(exoPlayer, uiState.activeVideoSubtitle?.enabled) {
        val textEnabled = uiState.activeVideoSubtitle?.enabled == true
        runCatching {
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !textEnabled)
                .build()
        }
    }

    // Apply playback speed updates immediately across sessions
    LaunchedEffect(exoPlayer, uiState.videoPlaybackSpeed, sessionKey) {
        runCatching {
            exoPlayer.playbackParameters = PlaybackParameters(uiState.videoPlaybackSpeed, 1.0f)
        }
    }

    // Listener + release ONLY when video playback exits composition
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (exoPlayer.playbackState != Player.STATE_ENDED && !videoLoadError) {
                    isPlaying = playWhenReady
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (playing) {
                    isPlaying = true
                } else if (!exoPlayer.playWhenReady || exoPlayer.playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        videoLoadError = false
                        val dur = exoPlayer.duration
                        if (dur != C.TIME_UNSET && dur > 0L) {
                            durationMs = dur
                        }
                        if (abs(exoPlayer.playbackParameters.speed - currentSpeed) > 0.01f) {
                            exoPlayer.playbackParameters = PlaybackParameters(currentSpeed, 1.0f)
                        }
                        val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val target = pendingSeekTargetMs
                        if (target != null) {
                            if (abs(cur - target) <= 1_500L) {
                                pendingSeekTargetMs = null
                                positionMs = cur
                                if (!isSeeking) seekSliderMs = cur
                            }
                        } else {
                            positionMs = cur
                            if (!isSeeking) seekSliderMs = cur
                        }
                    }

                    Player.STATE_ENDED -> {
                        pendingSeekTargetMs = null
                        hasCompletedPlayback = true
                        currentOnVideoCompleted(currentVideoUri)
                        if (currentCanNavigateQueue) {
                            onNextVideo()
                        } else {
                            isPlaying = false
                            positionMs = durationMs
                            if (!isSeeking) seekSliderMs = durationMs
                        }
                    }

                    else -> Unit
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val dur = exoPlayer.duration
                if (dur != C.TIME_UNSET && dur > 0L) {
                    durationMs = dur
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK &&
                    exoPlayer.playbackState != Player.STATE_IDLE
                ) {
                    val target = pendingSeekTargetMs
                    val pos = newPosition.positionMs.coerceAtLeast(0L)
                    if (target == null || abs(pos - target) <= 1_500L) {
                        pendingSeekTargetMs = null
                        positionMs = pos
                        if (!isSeeking) seekSliderMs = pos
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatioState = Rational(videoSize.width, videoSize.height)
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                val joined = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
                media3CueText = joined.ifBlank { null }
            }

            override fun onPlayerError(error: PlaybackException) {
                videoLoadError = true
            }
        }
        onRegisterPlayer(exoPlayer)
        exoPlayer.addListener(listener)
        onDispose {
            val disposeState = runCatching { exoPlayer.playbackState }.getOrDefault(Player.STATE_IDLE)
            if (!hasCompletedPlayback && disposeState != Player.STATE_ENDED) {
                val finalPos = runCatching { exoPlayer.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0L)
                val finalDur = runCatching { exoPlayer.duration }.getOrDefault(durationMs)
                    .takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: durationMs
                currentOnPlaybackPositionChanged(false, finalPos, finalDur)
            }
            onUnregisterPlayer(exoPlayer)
            exoPlayer.removeListener(listener)
            runCatching {
                exoPlayer.playWhenReady = false
                exoPlayer.stop()
                exoPlayer.release()
            }
        }
    }

    // Lifecycle sync: re-read volume on resume; pause playback if app is stopped outside PiP
    DisposableEffect(lifecycleOwner, exoPlayer, activity, audioManager, maxVolume) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val synced = readSystemMusicVolumeNormalized(audioManager, maxVolume)
                    volumeNormalized = synced
                    runCatching { exoPlayer.volume = if (synced <= 0.01f) 0f else 1f }
                    if (synced > 0.05f) {
                        previousVolumeBeforeMute = synced
                    }
                    if (currentShouldHideSystemBars) {
                        activity?.window?.let { win ->
                            val controller = WindowCompat.getInsetsController(win, win.decorView)
                            controller.systemBarsBehavior =
                                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            controller.hide(WindowInsetsCompat.Type.systemBars())
                            win.decorView.post {
                                if (currentShouldHideSystemBars) {
                                    val postedController = WindowCompat.getInsetsController(win, win.decorView)
                                    postedController.systemBarsBehavior =
                                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                    postedController.hide(WindowInsetsCompat.Type.systemBars())
                                }
                            }
                        }
                    }
                }

                Lifecycle.Event.ON_STOP -> {
                    val changingConfig = activity?.isChangingConfigurations == true
                    val stoppedPos = runCatching { exoPlayer.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0L)
                    if (!hasCompletedPlayback) {
                        currentOnPlaybackPositionChanged(currentIsPlaying, stoppedPos, durationMs)
                    }
                    if (!changingConfig && !currentIsInPip && !currentIsBackgroundPlayEnabled && currentIsPlaying) {
                        runCatching { exoPlayer.pause() }
                        isPlaying = false
                    }
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Pause cleanly if PiP window was dismissed by the user
    var lastHandledPipDismissSignal by remember { mutableIntStateOf(pipDismissSignal) }
    LaunchedEffect(pipDismissSignal) {
        if (pipDismissSignal > lastHandledPipDismissSignal) {
            lastHandledPipDismissSignal = pipDismissSignal
            runCatching { exoPlayer.pause() }
            isPlaying = false
        }
    }

    fun syncPositionFromPlayer() {
        if (isSeeking) return
        val state = runCatching { exoPlayer.playbackState }.getOrDefault(Player.STATE_IDLE)
        val dur = runCatching { exoPlayer.duration }.getOrDefault(C.TIME_UNSET)
        if (dur != C.TIME_UNSET && dur > 0L) {
            durationMs = dur
        }
        if (state == Player.STATE_READY) {
            val cur = runCatching { exoPlayer.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0L)
            val target = pendingSeekTargetMs
            if (target != null) {
                val nowElapsed = SystemClock.elapsedRealtime()
                if (abs(cur - target) <= 1_500L || nowElapsed >= pendingSeekGraceUntilMs) {
                    pendingSeekTargetMs = null
                    positionMs = cur
                    seekSliderMs = cur
                }
            } else {
                positionMs = cur
                seekSliderMs = cur
            }
        }
    }

    fun livePositionMs(): Long {
        pendingSeekTargetMs?.let { return it }
        val state = runCatching { exoPlayer.playbackState }.getOrDefault(Player.STATE_IDLE)
        if (state == Player.STATE_READY) {
            return runCatching { exoPlayer.currentPosition }.getOrDefault(positionMs).coerceAtLeast(0L)
        }
        return positionMs
    }

    // Poll playback position only while playing and HUD controls or timed SRT subtitles are visible
    val hasActiveSrtSubtitles = uiState.activeVideoSubtitle?.enabled == true && parsedSrtCues.isNotEmpty()
    LaunchedEffect(
        exoPlayer,
        video.uriString,
        sessionKey,
        isPlaying,
        isSeeking,
        controlsVisible,
        hasActiveSrtSubtitles,
    ) {
        syncPositionFromPlayer()
        if (!isPlaying || isSeeking || (!controlsVisible && !hasActiveSrtSubtitles)) {
            return@LaunchedEffect
        }
        while (true) {
            syncPositionFromPlayer()
            delay(250L)
        }
    }

    // Periodically persist active video position for Video Playback Resume
    LaunchedEffect(exoPlayer, video.uriString, sessionKey, isPlaying, hasCompletedPlayback) {
        if (hasCompletedPlayback) return@LaunchedEffect
        val livePos = livePositionMs()
        if (!isSeeking) {
            currentOnPlaybackPositionChanged(isPlaying, livePos, durationMs)
        }
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            if (!isSeeking && !hasCompletedPlayback) {
                syncPositionFromPlayer()
                currentOnPlaybackPositionChanged(true, livePositionMs(), durationMs)
            }
        }
    }

    // Auto-clear OSD pill after brief display
    LaunchedEffect(osdFeedback?.timestamp) {
        if (osdFeedback != null) {
            delay(1300L)
            osdFeedback = null
        }
    }

    // Helper actions
    fun togglePlayPause() {
        val next = !isPlaying
        runCatching {
            if (next) {
                when (exoPlayer.playbackState) {
                    Player.STATE_IDLE -> {
                        exoPlayer.prepare()
                    }
                    Player.STATE_ENDED -> {
                        pendingSeekTargetMs = 0L
                        pendingSeekGraceUntilMs = SystemClock.elapsedRealtime() + SEEK_SETTLE_GRACE_MS
                        positionMs = 0L
                        seekSliderMs = 0L
                        exoPlayer.seekTo(0L)
                    }
                    else -> Unit
                }
                exoPlayer.play()
            } else {
                exoPlayer.pause()
            }
        }
        isPlaying = next
    }

    // Sync PiP RemoteAction Play/Pause broadcasts and notify host activity of state & PiP bounds
    var lastHandledPipSignal by remember { mutableIntStateOf(pipPlayPauseSignal) }
    LaunchedEffect(pipPlayPauseSignal) {
        if (pipPlayPauseSignal > lastHandledPipSignal) {
            lastHandledPipSignal = pipPlayPauseSignal
            togglePlayPause()
        }
    }

    LaunchedEffect(isPlaying) {
        onPipPlaybackStateChanged(isPlaying)
    }

    LaunchedEffect(videoAspectRatioState, videoSourceRectHint, isMinimized, isInPictureInPictureMode) {
        onVideoPipMetadataChanged(
            videoAspectRatioState,
            if (!isMinimized && !isInPictureInPictureMode) videoSourceRectHint else null,
        )
    }

    fun seekToAbsolute(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(1L))
        hasCompletedPlayback = false
        pendingSeekTargetMs = clamped
        pendingSeekGraceUntilMs = SystemClock.elapsedRealtime() + SEEK_SETTLE_GRACE_MS
        positionMs = clamped
        seekSliderMs = clamped
        runCatching { exoPlayer.seekTo(clamped) }
        currentOnPlaybackPositionChanged(isPlaying, clamped, durationMs)
    }

    fun seekBy(deltaMs: Long) {
        val base = if (isSeeking) seekSliderMs else livePositionMs()
        val target = (base + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(1L))
        seekToAbsolute(target)
        val seconds = (deltaMs / 1000L).toInt()
        osdFeedback = VideoOsdFeedback(
            icon = if (deltaMs >= 0L) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
            label = if (seconds >= 0) {
                "+${seconds}s  (${formatMediaDuration(target)})"
            } else {
                "${seconds}s  (${formatMediaDuration(target)})"
            },
        )
    }

    fun restartCurrentVideo(showOsd: Boolean = true) {
        hasCompletedPlayback = false
        seekToAbsolute(0L)
        runCatching {
            if (exoPlayer.playbackState == Player.STATE_IDLE) {
                exoPlayer.prepare()
            }
            exoPlayer.play()
        }
        isPlaying = true
        currentOnPlaybackPositionChanged(true, 0L, durationMs)
        if (showOsd) {
            osdFeedback = VideoOsdFeedback(
                icon = Icons.Rounded.SkipPrevious,
                label = context.getString(R.string.video_restarted),
            )
        }
    }

    fun handlePreviousAction() {
        val currentPos = livePositionMs()
        if (uiState.videoQueue.size <= 1 || currentPos > 3_000L) {
            restartCurrentVideo()
        } else {
            onPreviousVideoAtPosition(currentPos)
        }
    }

    fun handleNextAction() {
        if (uiState.videoQueue.size <= 1) {
            restartCurrentVideo()
        } else {
            onNextVideo()
        }
    }

    fun updateVolumeNormalized(normalized: Float, showOsd: Boolean = true) {
        val clamped = normalized.coerceIn(0f, 1f)
        volumeNormalized = clamped
        val isFixedVolume = audioManager?.isVolumeFixed == true
        if (isFixedVolume) {
            runCatching { exoPlayer.volume = clamped }
        } else {
            val targetStep = if (clamped <= 0.01f) {
                0
            } else {
                (clamped * maxVolume).roundToInt().coerceIn(1, maxVolume)
            }
            runCatching { exoPlayer.volume = if (targetStep == 0) 0f else 1f }
            lastAppVolumeStep = targetStep
            lastAppVolumeElapsedMs = SystemClock.elapsedRealtime()
            audioManager?.let { am ->
                runCatching {
                    if (targetStep > 0 && am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                    }
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                }
            }
        }
        if (clamped > 0.01f) previousVolumeBeforeMute = clamped
        if (showOsd) {
            osdFeedback = VideoOsdFeedback(
                icon = if (clamped <= 0.01f) {
                    Icons.AutoMirrored.Rounded.VolumeOff
                } else {
                    Icons.AutoMirrored.Rounded.VolumeUp
                },
                label = "${(clamped * 100).roundToInt()}%",
                progress = clamped,
            )
        }
    }

    fun updateBrightnessNormalized(normalized: Float, showOsd: Boolean = true) {
        val clamped = normalized.coerceIn(VideoColorMath.MIN_BRIGHTNESS, VideoColorMath.MAX_BRIGHTNESS)
        onVisualAdjustmentsChange(uiState.videoVisualAdjustments.copy(brightness = clamped))
        if (showOsd) {
            osdFeedback = VideoOsdFeedback(
                icon = Icons.Rounded.Brightness6,
                label = "${(clamped * 100).roundToInt()}%",
                progress = clamped,
            )
        }
    }

    fun rotateScreenOrientation() {
        val target = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        activity?.requestedOrientation = target
        osdFeedback = VideoOsdFeedback(
            icon = Icons.Rounded.ScreenRotation,
            label = if (isLandscape) "Portrait" else "Landscape",
        )
    }

    val effectiveSubtitleText = remember(
        uiState.activeVideoSubtitle,
        media3CueText,
        parsedSrtCues,
        positionMs,
    ) {
        val sub = uiState.activeVideoSubtitle
        when {
            sub != null && !sub.enabled -> null
            !media3CueText.isNullOrBlank() -> media3CueText
            sub != null && sub.enabled && parsedSrtCues.isNotEmpty() ->
                SrtSubtitleParser.findActiveText(parsedSrtCues, positionMs)
            else -> null
        }
    }

    val queueIndex = remember(uiState.videoQueue, video.uriString) {
        uiState.videoQueue.indexOfFirst { it.uriString == video.uriString }
    }

    when {
        isInPictureInPictureMode -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .testTag("pip_video_player"),
            ) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(
                            R.layout.playfi_full_player_view,
                            null,
                            false,
                        ) as PlayerView).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
                                ?.setBackgroundColor(android.graphics.Color.BLACK)
                            useController = false
                            subtitleView?.visibility = View.GONE
                            keepScreenOn = isPlaying
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            player = exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) {
                            pv.player = exoPlayer
                        }
                        if (pv.keepScreenOn != isPlaying) {
                            pv.keepScreenOn = isPlaying
                        }
                    },
                    onRelease = { pv ->
                        pv.keepScreenOn = false
                        if (pv.player === exoPlayer) {
                            pv.player = null
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        isMinimized -> {
            PlayFiMiniVideoPlayer(
                video = video,
                exoPlayer = exoPlayer,
                isPlaying = isPlaying,
                hasBottomBarVisible = hasBottomBarVisible,
                aspectRatio = uiState.videoAspectRatio,
                supportsPip = supportsPip,
                onRequestPip = onRequestPip,
                onTogglePlayPause = { togglePlayPause() },
                onExpand = onExpandFromMini,
                onClose = onDismiss,
            )
        }

        else -> PlayFiVideoPlayerDarkTheme {
            BackHandler {
                if (activeSheet != VideoPlayerSheet.NONE) {
                    activeSheet = VideoPlayerSheet.NONE
                } else {
                    onDismiss()
                }
            }

            // Use safe insets that persist on Android 10 (API 29) even when system bars are hidden in fullscreen,
            // so HUD controls never overlap status bars, navigation bars, or display cutouts.
            val safeHudInsets = rememberSafeVideoHudInsets(
                isFullscreen = isFullscreen,
                isLandscape = isLandscape,
                preCapturedSafeBars = preCapturedSafeBars,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clipToBounds()
                    .testTag("video_player_root"),
            ) {
                // 1. Edge-to-Edge Hardware Video Surface (SurfaceView-backed PlayerView + Black Backdrop)
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(
                            R.layout.playfi_full_player_view,
                            null,
                            false,
                        ) as PlayerView).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
                                ?.setBackgroundColor(android.graphics.Color.BLACK)
                            useController = false
                            subtitleView?.visibility = View.GONE
                            keepScreenOn = isPlaying
                            player = exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) {
                            pv.player = exoPlayer
                        }
                        if (pv.keepScreenOn != isPlaying) {
                            pv.keepScreenOn = isPlaying
                        }
                        val targetResizeMode = when (uiState.videoAspectRatio) {
                            VideoAspectRatio.ORIGINAL,
                            VideoAspectRatio.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            VideoAspectRatio.FILL, VideoAspectRatio.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            VideoAspectRatio.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        }
                        if (pv.resizeMode != targetResizeMode) {
                            pv.resizeMode = targetResizeMode
                        }
                    },
                    onRelease = { pv ->
                        pv.keepScreenOn = false
                        if (pv.player === exoPlayer) {
                            pv.player = null
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInWindow()
                            if (bounds.width > 0f && bounds.height > 0f) {
                                videoSourceRectHint = Rect(
                                    bounds.left.roundToInt(),
                                    bounds.top.roundToInt(),
                                    bounds.right.roundToInt(),
                                    bounds.bottom.roundToInt(),
                                )
                            }
                        },
                )

                    // 2. Gesture Control Canvas (Tap, Double-Tap -10s/+10s, Vertical Brightness/Volume, Horizontal Seek)
                    var dragStartBrightness by remember { mutableFloatStateOf(0.5f) }
                    var dragStartVolume by remember { mutableFloatStateOf(0.75f) }
                    var dragAccumulatedY by remember { mutableFloatStateOf(0f) }
                    var dragStartSeekMs by remember { mutableLongStateOf(0L) }
                    var dragAccumulatedX by remember { mutableFloatStateOf(0f) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("video_player_gesture_surface")
                            .pointerInput(touchLocked) {
                                detectTapGestures(
                                    onTap = {
                                        controlsVisible = !controlsVisible
                                    },
                                    onDoubleTap = if (touchLocked) {
                                        null
                                    } else {
                                        { offset ->
                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                            when {
                                                offset.x < w * 0.35f -> seekBy(-10_000L)
                                                offset.x > w * 0.65f -> seekBy(10_000L)
                                                else -> togglePlayPause()
                                            }
                                        }
                                    },
                                )
                            }
                            .pointerInput(touchLocked, durationMs) {
                                if (touchLocked) return@pointerInput
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        dragStartSeekMs = livePositionMs()
                                        dragAccumulatedX = 0f
                                        isSeeking = true
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccumulatedX += dragAmount
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val deltaMs = ((dragAccumulatedX / w) * 90_000f).toLong()
                                        val preview = (dragStartSeekMs + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(1L))
                                        seekSliderMs = preview
                                        val deltaSec = ((preview - dragStartSeekMs) / 1000L).toInt()
                                        val prefix = if (deltaSec >= 0) "+${deltaSec}s" else "${deltaSec}s"
                                        osdFeedback = VideoOsdFeedback(
                                            icon = if (deltaSec >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                                            label = "$prefix  ${formatMediaDuration(preview)} / ${formatMediaDuration(durationMs)}",
                                            progress = preview.toFloat() / durationMs.coerceAtLeast(1L).toFloat(),
                                        )
                                    },
                                    onDragEnd = {
                                        isSeeking = false
                                        seekToAbsolute(seekSliderMs)
                                    },
                                    onDragCancel = {
                                        isSeeking = false
                                    },
                                )
                            }
                            .pointerInput(touchLocked) {
                                if (touchLocked) return@pointerInput
                                var dragLeftSide = true
                                detectVerticalDragGestures(
                                    onDragStart = { offset ->
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        dragLeftSide = offset.x < w * 0.5f
                                        dragAccumulatedY = 0f
                                        dragStartBrightness = if (uiState.videoVisualAdjustments.brightness >= 0f) {
                                            uiState.videoVisualAdjustments.brightness
                                        } else {
                                            0.5f
                                        }
                                        dragStartVolume = volumeNormalized
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccumulatedY -= dragAmount
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val delta = (dragAccumulatedY / (h * 0.65f))
                                        if (dragLeftSide) {
                                            updateBrightnessNormalized(dragStartBrightness + delta)
                                        } else {
                                            updateVolumeNormalized(dragStartVolume + delta)
                                        }
                                    },
                                )
                            },
                    )

                    // 3. Safe-area inset container for overlays (Subtitles, Error, OSD, Unlock pill)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(safeHudInsets),
                    ) {
                        val isCompactHeight = maxHeight < 420.dp

                        // Synchronized Subtitle Overlay
                        if (!effectiveSubtitleText.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(
                                        start = 24.dp,
                                        end = 24.dp,
                                        bottom = if (controlsVisible && !touchLocked) {
                                            if (isCompactHeight) 114.dp else 148.dp
                                        } else {
                                            24.dp
                                        },
                                    )
                                    .widthIn(max = 620.dp)
                                    .testTag("video_player_subtitle_overlay"),
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Black.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = effectiveSubtitleText,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }

                        // Non-blocking Error Banner
                        if (videoLoadError) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(
                                        top = if (isCompactHeight) 62.dp else 80.dp,
                                        start = 24.dp,
                                        end = 24.dp,
                                    )
                                    .widthIn(max = 380.dp)
                                    .testTag("video_player_error_banner"),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Text(
                                    text = stringResource(R.string.video_playback_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }

                        // OSD Gesture / Adjustment Feedback Pill
                        osdFeedback?.let { feedback ->
                            VideoOsdPill(
                                icon = feedback.icon,
                                label = feedback.label,
                                progress = feedback.progress,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = if (isCompactHeight) 64.dp else 84.dp),
                            )
                        }

                        // Touch-Lock Unlock Pill
                        if (touchLocked) {
                            AnimatedVisibility(
                                visible = controlsVisible,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 20.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .minimumInteractiveComponentSize()
                                        .clickable { touchLocked = false }
                                        .testTag("video_player_unlock_touch_button"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.LockOpen,
                                            contentDescription = stringResource(R.string.cd_unlock_controls),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = stringResource(R.string.video_controls_locked),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. PlayFi Obsidian & Purple Translucent HUD (Column guarantees zero vertical overlap in landscape)
                    AnimatedVisibility(
                        visible = controlsVisible && !touchLocked,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(safeHudInsets),
                        ) {
                            val isCompactHeight = maxHeight < 420.dp

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        horizontal = 12.dp,
                                        vertical = if (isCompactHeight) 6.dp else 12.dp,
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // Top Bar (Responsive single/two-row layout so title & buttons are never crushed)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 920.dp)
                                        .testTag("video_player_top_bar"),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shadowElevation = 4.dp,
                                ) {
                                    val queueLabel = if (queueIndex >= 0 && uiState.videoQueue.size > 1) {
                                        "${queueIndex + 1} / ${uiState.videoQueue.size}  •  ${uiState.videoQueueLabel}"
                                    } else {
                                        "${video.formattedResolution}  •  ${video.folderName}"
                                    }

                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                horizontal = 6.dp,
                                                vertical = if (isCompactHeight) 2.dp else 4.dp,
                                            ),
                                    ) {
                                        val topBarMaxWidth = maxWidth
                                        if (topBarMaxWidth < 480.dp && !isCompactHeight) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    TopBarCloseButton(onDismiss = onDismiss)
                                                    TopBarTitleColumn(
                                                        title = video.title,
                                                        subtitle = queueLabel,
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(horizontal = 4.dp),
                                                    )
                                                    TopBarMinimizeButton(onMinimize = onMinimize)
                                                    if (supportsPip) {
                                                        TopBarPipButton(onRequestPip = onRequestPip)
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    TopBarRotateButton(onClick = { rotateScreenOrientation() })
                                                    TopBarOrientationLockButton(
                                                        locked = uiState.videoOrientationLocked,
                                                        onClick = {
                                                            val nextLock = !uiState.videoOrientationLocked
                                                            onOrientationLockToggle(nextLock)
                                                            osdFeedback = VideoOsdFeedback(
                                                                icon = if (nextLock) {
                                                                    Icons.Rounded.ScreenLockRotation
                                                                } else {
                                                                    Icons.Rounded.ScreenRotation
                                                                },
                                                                label = context.getString(
                                                                    if (nextLock) {
                                                                        R.string.video_orientation_locked
                                                                    } else {
                                                                        R.string.video_orientation_unlocked
                                                                    },
                                                                ),
                                                            )
                                                        },
                                                    )
                                                    TopBarFullscreenButton(
                                                        isFullscreen = isFullscreen,
                                                        onClick = { isFullscreen = !isFullscreen },
                                                    )
                                                    TopBarAudioFxButton(onClick = { activeSheet = VideoPlayerSheet.AUDIO_FX })
                                                }
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                TopBarCloseButton(onDismiss = onDismiss)
                                                TopBarTitleColumn(
                                                    title = video.title,
                                                    subtitle = queueLabel,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(horizontal = 4.dp),
                                                )
                                                val actionRowModifier = if (topBarMaxWidth < 460.dp) {
                                                    Modifier.horizontalScroll(rememberScrollState())
                                                } else {
                                                    Modifier
                                                }
                                                Row(
                                                    modifier = actionRowModifier,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    TopBarMinimizeButton(onMinimize = onMinimize)
                                                    if (supportsPip) {
                                                        TopBarPipButton(onRequestPip = onRequestPip)
                                                    }
                                                    TopBarRotateButton(onClick = { rotateScreenOrientation() })
                                                    TopBarOrientationLockButton(
                                                        locked = uiState.videoOrientationLocked,
                                                        onClick = {
                                                            val nextLock = !uiState.videoOrientationLocked
                                                            onOrientationLockToggle(nextLock)
                                                            osdFeedback = VideoOsdFeedback(
                                                                icon = if (nextLock) {
                                                                    Icons.Rounded.ScreenLockRotation
                                                                } else {
                                                                    Icons.Rounded.ScreenRotation
                                                                },
                                                                label = context.getString(
                                                                    if (nextLock) {
                                                                        R.string.video_orientation_locked
                                                                    } else {
                                                                        R.string.video_orientation_unlocked
                                                                    },
                                                                ),
                                                            )
                                                        },
                                                    )
                                                    TopBarFullscreenButton(
                                                        isFullscreen = isFullscreen,
                                                        onClick = { isFullscreen = !isFullscreen },
                                                    )
                                                    TopBarAudioFxButton(onClick = { activeSheet = VideoPlayerSheet.AUDIO_FX })
                                                }
                                            }
                                        }
                                    }
                                }

                                // Middle Flexible Zone: Center Transport Controls (Previous, -10s, Play/Pause, +10s, Next)
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val isTightWidth = maxWidth < 340.dp
                                    val playBtnSize = when {
                                        isCompactHeight -> 54.dp
                                        isTightWidth -> 56.dp
                                        else -> 64.dp
                                    }
                                    Row(
                                        modifier = Modifier
                                            .padding(horizontal = 8.dp)
                                            .testTag("video_player_center_controls"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(
                                            when {
                                                isTightWidth -> 6.dp
                                                isCompactHeight -> 10.dp
                                                else -> 12.dp
                                            },
                                        ),
                                    ) {
                                        TransportPillIconButton(
                                            icon = Icons.Rounded.SkipPrevious,
                                            contentDescription = stringResource(R.string.cd_previous_video),
                                            enabled = uiState.videoQueue.isNotEmpty() || positionMs > 0L,
                                            testTag = "video_player_previous_button",
                                            onClick = { handlePreviousAction() },
                                        )

                                        TransportPillIconButton(
                                            icon = Icons.Rounded.Replay10,
                                            contentDescription = stringResource(R.string.cd_rewind_10s),
                                            testTag = "video_player_rewind_10s_button",
                                            onClick = { seekBy(-10_000L) },
                                        )

                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary,
                                            shadowElevation = 6.dp,
                                            modifier = Modifier
                                                .size(playBtnSize)
                                                .clip(CircleShape)
                                                .clickable { togglePlayPause() }
                                                .testTag("video_player_play_pause_button"),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = stringResource(R.string.cd_play_pause_video),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(if (isCompactHeight) 30.dp else 34.dp),
                                                )
                                            }
                                        }

                                        TransportPillIconButton(
                                            icon = Icons.Rounded.Forward10,
                                            contentDescription = stringResource(R.string.cd_forward_10s),
                                            testTag = "video_player_forward_10s_button",
                                            onClick = { seekBy(10_000L) },
                                        )

                                        TransportPillIconButton(
                                            icon = Icons.Rounded.SkipNext,
                                            contentDescription = stringResource(R.string.cd_next_video),
                                            enabled = uiState.videoQueue.isNotEmpty(),
                                            testTag = "video_player_next_button",
                                            onClick = { handleNextAction() },
                                        )
                                    }
                                }

                                // Bottom Control Dock (Seek Bar + Visuals, Speed, Aspect Ratio, Subtitles, Volume, Lock)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 920.dp)
                                        .testTag("video_player_bottom_dock"),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    shadowElevation = 4.dp,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(
                                                horizontal = 14.dp,
                                                vertical = if (isCompactHeight) 6.dp else 10.dp,
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 2.dp else 6.dp),
                                    ) {
                                        val displayedPos = if (isSeeking) seekSliderMs else positionMs
                                        val safeDur = durationMs.coerceAtLeast(1L)

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Text(
                                                text = formatMediaDuration(displayedPos),
                                                style = PlayFiMonoTextStyle,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.testTag("video_player_current_time"),
                                            )

                                            val seekInteractionSource = remember { MutableInteractionSource() }
                                            val isSeekDragging by seekInteractionSource.collectIsDraggedAsState()
                                            LaunchedEffect(isSeeking, isSeekDragging, seekSliderMs) {
                                                if (isSeeking && !isSeekDragging) {
                                                    delay(120L)
                                                    if (isSeeking && !isSeekDragging) {
                                                        seekToAbsolute(seekSliderMs)
                                                        isSeeking = false
                                                    }
                                                }
                                            }
                                            Slider(
                                                value = displayedPos.coerceIn(0L, safeDur).toFloat(),
                                                interactionSource = seekInteractionSource,
                                                onValueChange = { next ->
                                                    isSeeking = true
                                                    seekSliderMs = next.toLong()
                                                },
                                                onValueChangeFinished = {
                                                    seekToAbsolute(seekSliderMs)
                                                    isSeeking = false
                                                },
                                                valueRange = 0f..safeDur.toFloat(),
                                                colors = SliderDefaults.colors(
                                                    thumbColor = MaterialTheme.colorScheme.primary,
                                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                                    inactiveTrackColor = MaterialTheme.colorScheme.primaryContainer,
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("video_player_seek_slider"),
                                            )

                                            Text(
                                                text = formatMediaDuration(safeDur),
                                                style = PlayFiMonoTextStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.testTag("video_player_duration_time"),
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            VideoDockActionChip(
                                                icon = Icons.Rounded.Tune,
                                                label = stringResource(R.string.video_action_visuals),
                                                active = !uiState.videoVisualAdjustments.isDefault,
                                                testTag = "video_player_visuals_button",
                                                onClick = { activeSheet = VideoPlayerSheet.VISUALS },
                                            )

                                            VideoDockActionChip(
                                                icon = Icons.Rounded.Speed,
                                                label = formatSpeedLabel(uiState.videoPlaybackSpeed),
                                                active = abs(uiState.videoPlaybackSpeed - 1.0f) > 0.02f,
                                                testTag = "video_player_speed_button",
                                                onClick = { activeSheet = VideoPlayerSheet.SPEED },
                                            )

                                            VideoDockActionChip(
                                                icon = Icons.Rounded.AspectRatio,
                                                label = uiState.videoAspectRatio.label,
                                                active = uiState.videoAspectRatio != VideoAspectRatio.ORIGINAL,
                                                testTag = "video_player_aspect_button",
                                                onClick = { activeSheet = VideoPlayerSheet.ASPECT },
                                            )

                                            VideoDockActionChip(
                                                icon = Icons.Rounded.ClosedCaption,
                                                label = stringResource(R.string.video_action_subtitles),
                                                active = uiState.activeVideoSubtitle?.enabled == true,
                                                testTag = "video_player_subtitles_button",
                                                onClick = { activeSheet = VideoPlayerSheet.SUBTITLES },
                                            )

                                            VideoDockActionChip(
                                                icon = if (volumeNormalized <= 0.01f) {
                                                    Icons.AutoMirrored.Rounded.VolumeOff
                                                } else {
                                                    Icons.AutoMirrored.Rounded.VolumeUp
                                                },
                                                label = "${(volumeNormalized * 100).roundToInt()}%",
                                                active = volumeNormalized <= 0.01f,
                                                testTag = "video_player_volume_button",
                                                onClick = { activeSheet = VideoPlayerSheet.VOLUME },
                                            )

                                            VideoDockActionChip(
                                                icon = Icons.Rounded.Lock,
                                                label = stringResource(R.string.video_action_lock),
                                                active = false,
                                                testTag = "video_player_touch_lock_button",
                                                onClick = {
                                                    touchLocked = true
                                                    controlsVisible = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                }

                // 5. Compact Floating Popups (No full-screen bottom sheets or heavy black panels)
                if (activeSheet != VideoPlayerSheet.NONE) {
                    val maxPopupWidth = when (activeSheet) {
                        VideoPlayerSheet.VISUALS -> 380.dp
                        VideoPlayerSheet.ASPECT -> if (isLandscape) 360.dp else 316.dp
                        VideoPlayerSheet.SPEED -> if (isLandscape) 350.dp else 310.dp
                        VideoPlayerSheet.VOLUME -> if (isLandscape) 290.dp else 270.dp
                        VideoPlayerSheet.SUBTITLES -> if (isLandscape) 330.dp else 300.dp
                        VideoPlayerSheet.AUDIO_FX -> if (isLandscape) 420.dp else 360.dp
                        VideoPlayerSheet.NONE -> 320.dp
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.22f))
                            .pointerInput(Unit) {
                                detectTapGestures { activeSheet = VideoPlayerSheet.NONE }
                            }
                            .windowInsetsPadding(safeHudInsets)
                            .padding(
                                horizontal = 14.dp,
                                vertical = if (isLandscape) 10.dp else 16.dp,
                            )
                            .testTag("video_popup_scrim"),
                        contentAlignment = if (isLandscape) Alignment.Center else Alignment.BottomCenter,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF141414).copy(alpha = 0.94f),
                            contentColor = Color.White,
                            border = BorderStroke(1.dp, Color(0xFF2D2D2D)),
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .widthIn(max = maxPopupWidth)
                                .pointerInput(Unit) { detectTapGestures {} }
                                .testTag("video_popup_container"),
                        ) {
                            when (activeSheet) {
                                VideoPlayerSheet.VISUALS -> {
                                    VideoVisualAdjustmentsSheet(
                                        adjustments = uiState.videoVisualAdjustments,
                                        currentWindowBrightnessFallback = if (initialBrightness >= 0f) initialBrightness else 0.5f,
                                        onChange = onVisualAdjustmentsChange,
                                        onReset = onResetVisualAdjustments,
                                        isLandscape = isLandscape,
                                        onClose = { activeSheet = VideoPlayerSheet.NONE },
                                    )
                                }

                                VideoPlayerSheet.SPEED -> {
                                    VideoSpeedSheet(
                                        currentSpeed = uiState.videoPlaybackSpeed,
                                        onSelectSpeed = { speed ->
                                            runCatching {
                                                exoPlayer.playbackParameters = PlaybackParameters(speed, 1.0f)
                                            }
                                            onPlaybackSpeedSelect(speed)
                                            osdFeedback = VideoOsdFeedback(
                                                icon = Icons.Rounded.Speed,
                                                label = formatSpeedLabel(speed),
                                            )
                                        },
                                        isLandscape = isLandscape,
                                        onClose = { activeSheet = VideoPlayerSheet.NONE },
                                    )
                                }

                                VideoPlayerSheet.ASPECT -> {
                                    VideoAspectRatioSheet(
                                        currentAspectRatio = uiState.videoAspectRatio,
                                        onSelectAspectRatio = { ratio ->
                                            onAspectRatioSelect(ratio)
                                            osdFeedback = VideoOsdFeedback(
                                                icon = Icons.Rounded.AspectRatio,
                                                label = ratio.label,
                                            )
                                        },
                                        isLandscape = isLandscape,
                                        onClose = { activeSheet = VideoPlayerSheet.NONE },
                                    )
                                }

                                VideoPlayerSheet.VOLUME -> {
                                    VideoVolumeSheet(
                                        volumeNormalized = volumeNormalized,
                                        onVolumeNormalizedChange = { updateVolumeNormalized(it, showOsd = false) },
                                        onToggleMute = {
                                            if (volumeNormalized <= 0.01f) {
                                                updateVolumeNormalized(
                                                    previousVolumeBeforeMute.coerceAtLeast(0.4f),
                                                    showOsd = false,
                                                )
                                            } else {
                                                updateVolumeNormalized(0f, showOsd = false)
                                            }
                                        },
                                        isLandscape = isLandscape,
                                        onClose = { activeSheet = VideoPlayerSheet.NONE },
                                    )
                                }

                                VideoPlayerSheet.SUBTITLES -> {
                                    VideoSubtitlesSheet(
                                        subtitleTrack = uiState.activeVideoSubtitle,
                                        onPickSrtClick = {
                                            srtPickerLauncher.launch(
                                                arrayOf(
                                                    "application/x-subrip",
                                                    "text/plain",
                                                    "application/octet-stream",
                                                    "*/*",
                                                ),
                                            )
                                        },
                                        onToggleEnabled = onToggleSubtitleEnabled,
                                        onClearSubtitle = { onSubtitleTrackSelected(null) },
                                        isLandscape = isLandscape,
                                        onClose = { activeSheet = VideoPlayerSheet.NONE },
                                    )
                                }

                                VideoPlayerSheet.AUDIO_FX -> {
                                    Box(
                                        modifier = Modifier.heightIn(
                                            max = if (isLandscape) 280.dp else 400.dp,
                                        ),
                                    ) {
                                        AudioFxCompactSheetList(
                                            uiState = uiState,
                                            actions = audioFxActions,
                                        )
                                    }
                                }

                                VideoPlayerSheet.NONE -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberSafeVideoHudInsets(
    isFullscreen: Boolean,
    isLandscape: Boolean,
    preCapturedSafeBars: WindowInsets = WindowInsets(0, 0, 0, 0),
): WindowInsets {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val view = LocalView.current
    val systemBars = WindowInsets.systemBars
    val ignoringVisibility = WindowInsets.systemBarsIgnoringVisibility
    val cutout = WindowInsets.displayCutout

    var cachedLeftPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedTopPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedRightPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedBottomPx by remember(isLandscape) { mutableIntStateOf(0) }

    val rootStable = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        view.rootWindowInsets
    } else {
        null
    }
    val rootCutout = rootStable?.displayCutout

    @Suppress("DEPRECATION")
    val observedLeft = maxOf(
        systemBars.getLeft(density, layoutDirection),
        ignoringVisibility.getLeft(density, layoutDirection),
        cutout.getLeft(density, layoutDirection),
        preCapturedSafeBars.getLeft(density, layoutDirection),
        rootStable?.stableInsetLeft ?: 0,
        rootCutout?.safeInsetLeft ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedTop = maxOf(
        systemBars.getTop(density),
        ignoringVisibility.getTop(density),
        cutout.getTop(density),
        preCapturedSafeBars.getTop(density),
        rootStable?.stableInsetTop ?: 0,
        rootCutout?.safeInsetTop ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedRight = maxOf(
        systemBars.getRight(density, layoutDirection),
        ignoringVisibility.getRight(density, layoutDirection),
        cutout.getRight(density, layoutDirection),
        preCapturedSafeBars.getRight(density, layoutDirection),
        rootStable?.stableInsetRight ?: 0,
        rootCutout?.safeInsetRight ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedBottom = maxOf(
        systemBars.getBottom(density),
        ignoringVisibility.getBottom(density),
        cutout.getBottom(density),
        preCapturedSafeBars.getBottom(density),
        rootStable?.stableInsetBottom ?: 0,
        rootCutout?.safeInsetBottom ?: 0,
    )

    if (observedLeft > cachedLeftPx) cachedLeftPx = observedLeft
    if (observedTop > cachedTopPx) cachedTopPx = observedTop
    if (observedRight > cachedRightPx) cachedRightPx = observedRight
    if (observedBottom > cachedBottomPx) cachedBottomPx = observedBottom

    val baseBars = if (isFullscreen) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            ignoringVisibility.union(
                WindowInsets(
                    left = cachedLeftPx,
                    top = cachedTopPx,
                    right = cachedRightPx,
                    bottom = cachedBottomPx,
                ),
            )
        } else {
            ignoringVisibility
        }
    } else {
        systemBars
    }
    return baseBars.union(cutout)
}

private fun readSystemMusicVolumeNormalized(audioManager: AudioManager?, maxVolume: Int): Float {
    if (audioManager == null) return 0.75f
    if (audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) return 0f
    return (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume.toFloat())
        .coerceIn(0f, 1f)
}

@Composable
private fun TopBarTitleColumn(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TopBarCloseButton(onDismiss: () -> Unit) {
    IconButton(
        onClick = onDismiss,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_close_button"),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.cd_close),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TopBarMinimizeButton(onMinimize: () -> Unit) {
    IconButton(
        onClick = onMinimize,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_minimize_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.CloseFullscreen,
            contentDescription = stringResource(R.string.cd_minimize_video),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopBarPipButton(onRequestPip: () -> Unit) {
    IconButton(
        onClick = onRequestPip,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_pip_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.PictureInPictureAlt,
            contentDescription = stringResource(R.string.cd_pip_video),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopBarRotateButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_rotate_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.ScreenRotation,
            contentDescription = stringResource(R.string.cd_rotate_screen),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopBarOrientationLockButton(
    locked: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_orientation_lock_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.ScreenLockRotation,
            contentDescription = stringResource(R.string.cd_orientation_lock),
            tint = if (locked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun TopBarFullscreenButton(
    isFullscreen: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_fullscreen_button"),
    ) {
        Icon(
            imageVector = if (isFullscreen) {
                Icons.Rounded.FullscreenExit
            } else {
                Icons.Rounded.Fullscreen
            },
            contentDescription = stringResource(R.string.cd_fullscreen_toggle),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopBarAudioFxButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("video_player_audiofx_button"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Equalizer,
            contentDescription = stringResource(R.string.cd_audio_fx),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun TransportPillIconButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun VideoDockActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
