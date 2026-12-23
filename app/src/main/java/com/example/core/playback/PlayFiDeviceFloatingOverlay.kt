package com.example.core.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.R
import com.example.core.model.RepeatMode
import com.example.core.model.formatMediaDuration
import com.example.core.ui.components.PlayFiTransportPlayButton
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiTheme
import com.example.ui.theme.PlayFiWhite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Draggable device-level system overlay card rendered outside the app via [WindowManager]
 * when audio plays in the background. Uses the same transport controls and orange-accented
 * seekbar styling as the main Audio Player.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayFiDeviceFloatingOverlayCard(
    snapshot: BackgroundPlaybackSnapshot,
    albumArtBitmap: Bitmap?,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
    onToggleShuffle: () -> Unit,
    onPreviousClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextClick: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDragDelta: (Offset) -> Unit = {},
) {
    val safeDuration = snapshot.durationMs.coerceAtLeast(1L)
    var isDraggingSlider by remember(snapshot.mediaId) { mutableStateOf(false) }
    var dragFraction by remember(snapshot.mediaId) { mutableFloatStateOf(0f) }
    val liveFraction = (snapshot.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isDraggingSlider) dragFraction else liveFraction
    val displayPosMs = (displayFraction * safeDuration).toLong()
    val repeatActive = snapshot.repeatMode != RepeatMode.OFF

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 360.dp)
            .pointerInput(snapshot.mediaId) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(dragAmount)
                }
            }
            .testTag("device_floating_player_root"),
        shape = RoundedCornerShape(20.dp),
        color = PlayFiBlack,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenApp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(PlayFiCardSurface)
                            .border(1.dp, PlayFiBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (albumArtBitmap != null && !albumArtBitmap.isRecycled) {
                            Image(
                                bitmap = albumArtBitmap.asImageBitmap(),
                                contentDescription = snapshot.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = snapshot.title,
                                tint = PlayFiOrange,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (snapshot.isPlaying) {
                        Box(
                            modifier = Modifier
                                .padding(2.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(PlayFiOrange),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = snapshot.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("device_floating_title"),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PlayFiCardSurface,
                            border = BorderStroke(1.dp, PlayFiBorder),
                            modifier = Modifier.testTag("device_floating_bg_badge"),
                        ) {
                            Text(
                                text = stringResource(R.string.bg_player_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = PlayFiOrange,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            text = snapshot.subtitle.ifBlank { stringResource(R.string.unknown_artist) },
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayFiSecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                IconButton(
                    onClick = onOpenApp,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_expand_button"),
                ) {
                    Surface(
                        modifier = Modifier.size(30.dp),
                        shape = CircleShape,
                        color = PlayFiCardSurface,
                        border = BorderStroke(1.dp, PlayFiBorder),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = stringResource(R.string.cd_expand_to_app),
                                tint = PlayFiWhite,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_close_button"),
                ) {
                    Surface(
                        modifier = Modifier.size(30.dp),
                        shape = CircleShape,
                        color = PlayFiCardSurface,
                        border = BorderStroke(1.dp, PlayFiBorder),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close_device_floating_player),
                                tint = PlayFiSecondaryText,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Slider(
                value = displayFraction,
                onValueChange = { fraction ->
                    isDraggingSlider = true
                    dragFraction = fraction
                },
                onValueChangeFinished = {
                    isDraggingSlider = false
                    onSeekTo((dragFraction * safeDuration).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = PlayFiWhite,
                    activeTrackColor = PlayFiOrange,
                    inactiveTrackColor = Color(0xFF6E6E6E),
                ),
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .background(PlayFiWhite, CircleShape)
                            .border(1.5.dp, PlayFiOrange, CircleShape),
                    )
                },
                track = { sliderState ->
                    val activeFrac = sliderState.value.coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF6E6E6E)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(activeFrac)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(PlayFiOrange),
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("device_floating_seek_slider"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatMediaDuration(displayPosMs),
                    style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                    color = PlayFiWhite.copy(alpha = 0.92f),
                    modifier = Modifier.testTag("device_floating_current_time"),
                )
                Text(
                    text = formatMediaDuration(snapshot.durationMs),
                    style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                    color = PlayFiWhite.copy(alpha = 0.92f),
                    modifier = Modifier.testTag("device_floating_total_duration"),
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_shuffle_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.cd_shuffle),
                        tint = if (snapshot.isShuffleEnabled) PlayFiOrange else PlayFiWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }

                IconButton(
                    onClick = onPreviousClick,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_previous_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_previous_track),
                        tint = PlayFiWhite,
                        modifier = Modifier.size(30.dp),
                    )
                }

                PlayFiTransportPlayButton(
                    isPlaying = snapshot.isPlaying,
                    contentDescription = stringResource(R.string.cd_play_pause_track),
                    onClick = onTogglePlayPause,
                    buttonSize = 54.dp,
                    iconSize = 30.dp,
                    modifier = Modifier.testTag("device_floating_play_pause_button"),
                )

                IconButton(
                    onClick = onNextClick,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_next_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.cd_next_track),
                        tint = PlayFiWhite,
                        modifier = Modifier.size(30.dp),
                    )
                }

                IconButton(
                    onClick = onCycleRepeatMode,
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("device_floating_repeat_button"),
                ) {
                    Icon(
                        imageVector = if (snapshot.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = stringResource(R.string.cd_repeat),
                        tint = if (repeatActive) PlayFiOrange else PlayFiWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

private class DeviceOverlayLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private var attached = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun attach() {
        if (attached) return
        attached = true
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun detach() {
        if (!attached) return
        attached = false
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

class PlayFiDeviceFloatingOverlayController(
    private val context: Context,
    private val onOpenApp: () -> Unit,
    private val onClose: () -> Unit,
    private val onToggleShuffle: () -> Unit,
    private val onPreviousClick: () -> Unit,
    private val onTogglePlayPause: () -> Unit,
    private val onNextClick: () -> Unit,
    private val onCycleRepeatMode: () -> Unit,
    private val onSeekTo: (Long) -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var overlayView: ComposeView? = null
    private var lifecycleOwner: DeviceOverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var snapshotState by mutableStateOf<BackgroundPlaybackSnapshot?>(null)
    private var albumArtState by mutableStateOf<Bitmap?>(null)
    private var lastLoadedArtKey: String? = null
    private var artLoadJob: Job? = null

    @VisibleForTesting
    var isShowing: Boolean = false
        private set

    fun canDrawOverlays(): Boolean = runCatching {
        Settings.canDrawOverlays(context)
    }.getOrDefault(false)

    fun showOrUpdate(snapshot: BackgroundPlaybackSnapshot) {
        snapshotState = snapshot
        loadAlbumArtIfNeeded(snapshot)

        if (!canDrawOverlays()) {
            hide()
            return
        }

        if (overlayView != null && isShowing) {
            return
        }

        val wm = windowManager ?: return
        val metrics = context.resources.displayMetrics
        val density = metrics.density.coerceAtLeast(1f)
        val screenW = metrics.widthPixels.coerceAtLeast((320 * density).roundToInt())
        val screenH = metrics.heightPixels.coerceAtLeast((480 * density).roundToInt())
        val overlayWidthPx = minOf((screenW * 0.92f).roundToInt(), (360f * density).roundToInt())
        val horizontalMargin = ((screenW - overlayWidthPx) / 2).coerceAtLeast(0)
        val initialY = (screenH * 0.56f).roundToInt().coerceIn(
            (48f * density).roundToInt(),
            (screenH - (220f * density).roundToInt()).coerceAtLeast(0),
        )

        val params = layoutParams ?: WindowManager.LayoutParams(
            overlayWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = horizontalMargin
            y = initialY
        }
        params.width = overlayWidthPx
        layoutParams = params

        val owner = DeviceOverlayLifecycleOwner()
        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val active = snapshotState ?: return@setContent
                PlayFiTheme(
                    darkTheme = true,
                    useDarkSystemBars = true,
                    isPureBlackWindow = true,
                ) {
                    PlayFiDeviceFloatingOverlayCard(
                        snapshot = active,
                        albumArtBitmap = albumArtState,
                        onOpenApp = onOpenApp,
                        onClose = onClose,
                        onToggleShuffle = onToggleShuffle,
                        onPreviousClick = onPreviousClick,
                        onTogglePlayPause = onTogglePlayPause,
                        onNextClick = onNextClick,
                        onCycleRepeatMode = onCycleRepeatMode,
                        onSeekTo = onSeekTo,
                        onDragDelta = { delta ->
                            dragBy(delta.x, delta.y)
                        },
                    )
                }
            }
        }

        owner.attach()
        val added = runCatching {
            wm.addView(composeView, params)
            true
        }.getOrElse {
            owner.detach()
            false
        }
        if (added) {
            overlayView = composeView
            lifecycleOwner = owner
            isShowing = true
        }
    }

    private fun dragBy(dx: Float, dy: Float) {
        val wm = windowManager ?: return
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val metrics = context.resources.displayMetrics
        val screenW = metrics.widthPixels.coerceAtLeast(view.width.coerceAtLeast(1))
        val screenH = metrics.heightPixels.coerceAtLeast(view.height.coerceAtLeast(1))
        val maxX = (screenW - view.width.coerceAtLeast(params.width)).coerceAtLeast(0)
        val maxY = (screenH - view.height.coerceAtLeast(180)).coerceAtLeast(0)
        params.x = (params.x + dx.roundToInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.roundToInt()).coerceIn(0, maxY)
        runCatching {
            wm.updateViewLayout(view, params)
        }
    }

    fun hide() {
        val wm = windowManager
        val view = overlayView
        val owner = lifecycleOwner
        overlayView = null
        lifecycleOwner = null
        isShowing = false
        if (view != null && wm != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
        owner?.detach()
    }

    fun destroy() {
        artLoadJob?.cancel()
        artLoadJob = null
        hide()
        snapshotState = null
        albumArtState = null
        lastLoadedArtKey = null
        scope.cancel()
    }

    private fun loadAlbumArtIfNeeded(snapshot: BackgroundPlaybackSnapshot) {
        val artKey = snapshot.albumArtUriString?.takeIf { it.isNotBlank() } ?: snapshot.mediaId
        if (lastLoadedArtKey == artKey) return
        lastLoadedArtKey = artKey
        artLoadJob?.cancel()
        val uriString = snapshot.albumArtUriString
        if (uriString.isNullOrBlank()) {
            albumArtState = null
            return
        }
        artLoadJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
            }
            if (lastLoadedArtKey == artKey) {
                albumArtState = loaded
            }
        }
    }
}
