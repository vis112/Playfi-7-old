package com.example.feature.videoplayer

import android.view.LayoutInflater
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoMediaItem
import com.example.core.ui.components.PlayFiTransportPlayButton
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiWhite
import kotlin.math.roundToInt

/**
 * Draggable 16:9 floating mini video player window anchored above navigation chrome.
 * Uses a TextureView-backed Media3 PlayerView so rounded clipping, drag translation,
 * shadow elevation, and overlay controls render reliably above video frames.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayFiMiniVideoPlayer(
    video: VideoMediaItem,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    hasBottomBarVisible: Boolean,
    onTogglePlayPause: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    aspectRatio: VideoAspectRatio = VideoAspectRatio.ORIGINAL,
    supportsPip: Boolean = false,
    onRequestPip: () -> Unit = {},
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safePadding = WindowInsets.safeDrawing.asPaddingValues()
    val safeTopDp = safePadding.calculateTopPadding()
    val safeBottomDp = safePadding.calculateBottomPadding()
    val safeLeftDp = safePadding.calculateLeftPadding(layoutDirection)
    val safeRightDp = safePadding.calculateRightPadding(layoutDirection)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val marginHorizontal = 12.dp
        val maxAvailWidth = (maxWidth - safeLeftDp - safeRightDp - marginHorizontal * 2).coerceAtLeast(160.dp)
        val maxAvailHeight = (maxHeight - safeTopDp - safeBottomDp - 24.dp).coerceAtLeast(96.dp)

        val preferredWidth = when {
            maxWidth >= 600.dp && maxHeight >= 480.dp -> 248.dp
            maxHeight < 420.dp -> 188.dp
            else -> 196.dp
        }
        val cardWidth = minOf(preferredWidth, maxAvailWidth, maxAvailHeight * (16f / 9f)).coerceAtLeast(160.dp)
        val cardHeight = (cardWidth * (9f / 16f)).coerceAtLeast(96.dp)

        val minLeftPx = with(density) { (safeLeftDp + marginHorizontal).toPx() }
        val maxLeftPx = with(density) {
            (maxWidth - safeRightDp - marginHorizontal - cardWidth).toPx()
        }.coerceAtLeast(minLeftPx)

        val minTopPx = with(density) { (safeTopDp + 12.dp).toPx() }
        val minBottomMargin = safeBottomDp + 12.dp
        val defaultBottomMargin = (if (hasBottomBarVisible) 92.dp else 16.dp) + safeBottomDp

        val maxTopPx = with(density) {
            (maxHeight - minBottomMargin - cardHeight).toPx()
        }.coerceAtLeast(minTopPx)
        val defaultTopPx = with(density) {
            (maxHeight - defaultBottomMargin - cardHeight).toPx()
        }.coerceIn(minTopPx, maxTopPx)

        val defaultLeftPx = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) {
            minLeftPx
        } else {
            maxLeftPx
        }

        var dragOffsetX by remember(video.uriString) { mutableFloatStateOf(0f) }
        var dragOffsetY by remember(video.uriString) { mutableFloatStateOf(0f) }

        LaunchedEffect(minLeftPx, maxLeftPx, minTopPx, maxTopPx, defaultLeftPx, defaultTopPx) {
            val clampedLeft = (defaultLeftPx + dragOffsetX).coerceIn(minLeftPx, maxLeftPx)
            val clampedTop = (defaultTopPx + dragOffsetY).coerceIn(minTopPx, maxTopPx)
            dragOffsetX = clampedLeft - defaultLeftPx
            dragOffsetY = clampedTop - defaultTopPx
        }

        val currentLeftPx = (defaultLeftPx + dragOffsetX).coerceIn(minLeftPx, maxLeftPx)
        val currentTopPx = (defaultTopPx + dragOffsetY).coerceIn(minTopPx, maxTopPx)

        Surface(
            modifier = Modifier
                .offset { IntOffset(currentLeftPx.roundToInt(), currentTopPx.roundToInt()) }
                .size(width = cardWidth, height = cardHeight)
                .pointerInput(minLeftPx, maxLeftPx, minTopPx, maxTopPx, defaultLeftPx, defaultTopPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val nextLeft = (defaultLeftPx + dragOffsetX + dragAmount.x).coerceIn(minLeftPx, maxLeftPx)
                        val nextTop = (defaultTopPx + dragOffsetY + dragAmount.y).coerceIn(minTopPx, maxTopPx)
                        dragOffsetX = nextLeft - defaultLeftPx
                        dragOffsetY = nextTop - defaultTopPx
                    }
                }
                .clickable(onClick = onExpand)
                .testTag("mini_video_player_root"),
            shape = RoundedCornerShape(10.dp),
            color = PlayFiBlack,
            border = BorderStroke(1.5.dp, PlayFiOrange),
            shadowElevation = 0.dp,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(
                            R.layout.playfi_mini_player_view,
                            null,
                            false,
                        ) as PlayerView).apply {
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
                        val targetResizeMode = when (aspectRatio) {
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
                        .clip(RoundedCornerShape(9.dp)),
                )

                // Top action strip (Expand top-start, Close top-end)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("mini_video_expand_button"),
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
                                    contentDescription = stringResource(R.string.cd_expand_video),
                                    tint = PlayFiWhite,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (supportsPip) {
                            IconButton(
                                onClick = onRequestPip,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mini_video_pip_button"),
                            ) {
                                Surface(
                                    modifier = Modifier.size(30.dp),
                                    shape = CircleShape,
                                    color = PlayFiCardSurface,
                                    border = BorderStroke(1.dp, PlayFiBorder),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.PictureInPictureAlt,
                                            contentDescription = stringResource(R.string.cd_pip_video),
                                            tint = PlayFiWhite,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mini_video_close_button"),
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
                                        contentDescription = stringResource(R.string.cd_close_mini_video),
                                        tint = PlayFiWhite,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom bar with video title + play/pause toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(PlayFiSecondaryBlack)
                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    PlayFiTransportPlayButton(
                        isPlaying = isPlaying,
                        contentDescription = stringResource(R.string.cd_play_pause_video),
                        onClick = onTogglePlayPause,
                        buttonSize = 34.dp,
                        iconSize = 20.dp,
                        modifier = Modifier.testTag("mini_video_play_pause_button"),
                    )
                }
            }
        }
    }
}
