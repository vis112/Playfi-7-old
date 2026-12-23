package com.example.feature.videoplayer

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoSubtitleTrack
import com.example.core.model.VideoVisualAdjustments
import com.example.core.playback.VideoColorMath
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiOrange
import java.util.Locale
import kotlin.math.roundToInt

val VIDEO_SPEED_OPTIONS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

private val PopupDividerColor = Color(0xFF282828)
private val PopupChipSurface = Color(0xFF222222)
private val PopupChipBorder = Color(0xFF363636)
private val PopupSubtleSurface = Color(0xFF1C1C1C)

@Composable
fun VideoOsdPill(
    icon: ImageVector,
    label: String,
    progress: Float? = null,
    testTag: String = "video_player_osd_pill",
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .width(120.dp)
                        .height(4.dp),
                )
            }
        }
    }
}

@Composable
private fun CompactPopupCloseButton(
    testTag: String,
    onClose: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = PopupChipSurface,
        border = BorderStroke(1.dp, PopupChipBorder),
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(onClick = onClose)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close_popup),
                tint = Color.LightGray,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun CompactThinSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    activeColor: Color = PlayFiOrange,
    inactiveColor: Color = Color(0xFF3E3E3E),
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val coerced = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((coerced - valueRange.start) / span).coerceIn(0f, 1f)
    val thumbSize = 12.dp
    val trackHeight = 3.5.dp
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    fun mapOffsetToValue(xPx: Float, widthPx: Float): Float {
        val usable = widthPx.coerceAtLeast(1f)
        val f = (xPx / usable).coerceIn(0f, 1f)
        return (valueRange.start + f * span).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(18.dp)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(coerced, valueRange)
                setProgress { targetValue ->
                    currentOnValueChange(
                        targetValue.coerceIn(valueRange.start, valueRange.endInclusive),
                    )
                    true
                }
            }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    currentOnValueChange(mapOffsetToValue(offset.x, size.width.toFloat()))
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    currentOnValueChange(mapOffsetToValue(change.position.x, size.width.toFloat()))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val availableTrackWidth = (maxWidth - thumbSize).coerceAtLeast(0.dp)
        val thumbOffsetX = availableTrackWidth * fraction

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(999.dp))
                .background(inactiveColor),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(activeColor),
            )
        }

        Box(
            modifier = Modifier
                .offset(x = thumbOffsetX)
                .size(thumbSize)
                .background(activeColor, CircleShape),
        )
    }
}

@Composable
fun VideoVisualAdjustmentsSheet(
    adjustments: VideoVisualAdjustments,
    currentWindowBrightnessFallback: Float,
    onChange: (VideoVisualAdjustments) -> Unit,
    onReset: () -> Unit,
    isLandscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
    onClose: () -> Unit = {},
) {
    val effectiveBrightness = if (adjustments.brightness >= 0f) {
        adjustments.brightness
    } else {
        currentWindowBrightnessFallback.coerceIn(VideoColorMath.MIN_BRIGHTNESS, VideoColorMath.MAX_BRIGHTNESS)
    }

    val brightnessValueText = if (adjustments.brightness < 0f) {
        stringResource(R.string.video_visual_auto)
    } else {
        "${(effectiveBrightness * 100).roundToInt()}%"
    }
    val contrastValueText = String.format(Locale.US, "%.2fx", adjustments.contrast)
    val saturationValueText = "${(adjustments.saturation * 100).roundToInt()}%"
    val vibranceValueText = "${if (adjustments.vibrance >= 0f) "+" else ""}${(adjustments.vibrance * 100).roundToInt()}%"

    Column(
        modifier = Modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("video_visuals_sheet"),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.video_visuals_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PopupChipSurface,
                    border = BorderStroke(1.dp, PlayFiOrange.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onReset)
                        .testTag("video_visual_reset_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = PlayFiOrange,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.video_visual_reset),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = PlayFiOrange,
                        )
                    }
                }
                CompactPopupCloseButton(
                    testTag = "video_visual_close_button",
                    onClose = onClose,
                )
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = PopupDividerColor)

        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisualAdjustmentSliderControl(
                    icon = Icons.Rounded.Brightness6,
                    label = stringResource(R.string.video_visual_brightness),
                    valueText = brightnessValueText,
                    value = effectiveBrightness,
                    valueRange = VideoColorMath.MIN_BRIGHTNESS..VideoColorMath.MAX_BRIGHTNESS,
                    sliderTag = "video_slider_brightness",
                    cellTag = "video_visual_cell_brightness",
                    onValueChange = { next -> onChange(adjustments.copy(brightness = next)) },
                    modifier = Modifier.weight(1f),
                )
                VisualAdjustmentSliderControl(
                    icon = Icons.Rounded.Contrast,
                    label = stringResource(R.string.video_visual_contrast),
                    valueText = contrastValueText,
                    value = adjustments.contrast,
                    valueRange = VideoColorMath.MIN_CONTRAST..VideoColorMath.MAX_CONTRAST,
                    sliderTag = "video_slider_contrast",
                    cellTag = "video_visual_cell_contrast",
                    onValueChange = { next -> onChange(adjustments.copy(contrast = next)) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VisualAdjustmentSliderControl(
                    icon = Icons.Rounded.Palette,
                    label = stringResource(R.string.video_visual_saturation),
                    valueText = saturationValueText,
                    value = adjustments.saturation,
                    valueRange = VideoColorMath.MIN_SATURATION..VideoColorMath.MAX_SATURATION,
                    sliderTag = "video_slider_saturation",
                    cellTag = "video_visual_cell_saturation",
                    onValueChange = { next -> onChange(adjustments.copy(saturation = next)) },
                    modifier = Modifier.weight(1f),
                )
                VisualAdjustmentSliderControl(
                    icon = Icons.Rounded.Tune,
                    label = stringResource(R.string.video_visual_vibrance),
                    valueText = vibranceValueText,
                    value = adjustments.vibrance,
                    valueRange = VideoColorMath.MIN_VIBRANCE..VideoColorMath.MAX_VIBRANCE,
                    sliderTag = "video_slider_vibrance",
                    cellTag = "video_visual_cell_vibrance",
                    onValueChange = { next -> onChange(adjustments.copy(vibrance = next)) },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VisualAdjustmentCompactRow(
                    icon = Icons.Rounded.Brightness6,
                    label = stringResource(R.string.video_visual_brightness),
                    valueText = brightnessValueText,
                    value = effectiveBrightness,
                    valueRange = VideoColorMath.MIN_BRIGHTNESS..VideoColorMath.MAX_BRIGHTNESS,
                    sliderTag = "video_slider_brightness",
                    cellTag = "video_visual_cell_brightness",
                    onValueChange = { next -> onChange(adjustments.copy(brightness = next)) },
                )
                VisualAdjustmentCompactRow(
                    icon = Icons.Rounded.Contrast,
                    label = stringResource(R.string.video_visual_contrast),
                    valueText = contrastValueText,
                    value = adjustments.contrast,
                    valueRange = VideoColorMath.MIN_CONTRAST..VideoColorMath.MAX_CONTRAST,
                    sliderTag = "video_slider_contrast",
                    cellTag = "video_visual_cell_contrast",
                    onValueChange = { next -> onChange(adjustments.copy(contrast = next)) },
                )
                VisualAdjustmentCompactRow(
                    icon = Icons.Rounded.Palette,
                    label = stringResource(R.string.video_visual_saturation),
                    valueText = saturationValueText,
                    value = adjustments.saturation,
                    valueRange = VideoColorMath.MIN_SATURATION..VideoColorMath.MAX_SATURATION,
                    sliderTag = "video_slider_saturation",
                    cellTag = "video_visual_cell_saturation",
                    onValueChange = { next -> onChange(adjustments.copy(saturation = next)) },
                )
                VisualAdjustmentCompactRow(
                    icon = Icons.Rounded.Tune,
                    label = stringResource(R.string.video_visual_vibrance),
                    valueText = vibranceValueText,
                    value = adjustments.vibrance,
                    valueRange = VideoColorMath.MIN_VIBRANCE..VideoColorMath.MAX_VIBRANCE,
                    sliderTag = "video_slider_vibrance",
                    cellTag = "video_visual_cell_vibrance",
                    onValueChange = { next -> onChange(adjustments.copy(vibrance = next)) },
                )
            }
        }
    }
}

@Composable
private fun VisualAdjustmentCompactRow(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    sliderTag: String,
    cellTag: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 22.dp)
            .testTag(cellTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.width(78.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayFiOrange,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CompactThinSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .weight(1f)
                .testTag(sliderTag),
        )
        Box(
            modifier = Modifier
                .width(42.dp)
                .background(PopupChipSurface, RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = valueText,
                style = PlayFiMonoTextStyle.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = PlayFiOrange,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun VisualAdjustmentSliderControl(
    icon: ImageVector,
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    sliderTag: String,
    cellTag: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.testTag(cellTag),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .background(PopupChipSurface, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = valueText,
                    style = PlayFiMonoTextStyle.copy(
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = PlayFiOrange,
                )
            }
        }
        CompactThinSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.testTag(sliderTag),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoSpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    isLandscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
    onClose: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .widthIn(max = if (isLandscape) 350.dp else 310.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("video_speed_sheet"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.video_speed_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PlayFiOrange.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = formatSpeedLabel(currentSpeed),
                        style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                        color = PlayFiOrange,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                CompactPopupCloseButton(
                    testTag = "video_speed_close_button",
                    onClose = onClose,
                )
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = PopupDividerColor)

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            VIDEO_SPEED_OPTIONS.forEach { speed ->
                val selected = kotlin.math.abs(currentSpeed - speed) < 0.02f
                CompactChoicePill(
                    label = formatSpeedLabel(speed),
                    selected = selected,
                    showSelectedIcon = false,
                    testTag = "video_speed_chip_${speed.toString().replace('.', '_')}",
                    onClick = { onSelectSpeed(speed) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoAspectRatioSheet(
    currentAspectRatio: VideoAspectRatio,
    onSelectAspectRatio: (VideoAspectRatio) -> Unit,
    isLandscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
    onClose: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .widthIn(max = if (isLandscape) 360.dp else 316.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("video_aspect_sheet"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.video_aspect_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
            CompactPopupCloseButton(
                testTag = "video_aspect_close_button",
                onClose = onClose,
            )
        }

        HorizontalDivider(thickness = 0.75.dp, color = PopupDividerColor)

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            VideoAspectRatio.entries.forEach { ratio ->
                val selected = ratio == currentAspectRatio
                CompactChoicePill(
                    label = ratio.label,
                    selected = selected,
                    showSelectedIcon = true,
                    testTag = "video_aspect_chip_${ratio.name.lowercase()}",
                    onClick = { onSelectAspectRatio(ratio) },
                )
            }
        }
    }
}

@Composable
private fun CompactChoicePill(
    label: String,
    selected: Boolean,
    showSelectedIcon: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) PlayFiOrange else PopupChipSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) PlayFiOrange else PopupChipBorder,
        ),
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selected && showSelectedIcon) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) Color.Black else Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun VideoVolumeSheet(
    volumeNormalized: Float,
    onVolumeNormalizedChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    isLandscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
    onClose: () -> Unit = {},
) {
    val pct = (volumeNormalized.coerceIn(0f, 1f) * 100f).roundToInt()
    Column(
        modifier = Modifier
            .widthIn(max = if (isLandscape) 290.dp else 270.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("video_volume_sheet"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (pct == 0) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.video_volume_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PlayFiOrange.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = "$pct%",
                        style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                        color = PlayFiOrange,
                        modifier = Modifier
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("video_volume_sheet_percentage"),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (pct == 0) PlayFiOrange else PopupChipSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (pct == 0) PlayFiOrange else PopupChipBorder,
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleMute)
                        .testTag("video_volume_mute_button"),
                ) {
                    Text(
                        text = if (pct == 0) "Unmute" else "Mute",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (pct == 0) Color.Black else Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                CompactPopupCloseButton(
                    testTag = "video_volume_close_button",
                    onClose = onClose,
                )
            }
        }

        CompactThinSlider(
            value = volumeNormalized.coerceIn(0f, 1f),
            onValueChange = onVolumeNormalizedChange,
            valueRange = 0f..1f,
            modifier = Modifier.testTag("video_slider_volume"),
        )
    }
}

@Composable
fun VideoSubtitlesSheet(
    subtitleTrack: VideoSubtitleTrack?,
    onPickSrtClick: () -> Unit,
    onToggleEnabled: () -> Unit,
    onClearSubtitle: () -> Unit,
    isLandscape: Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE,
    onClose: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .widthIn(max = if (isLandscape) 330.dp else 300.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("video_subtitles_sheet"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ClosedCaption,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.video_subtitles_title),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
            CompactPopupCloseButton(
                testTag = "video_subtitles_close_button",
                onClose = onClose,
            )
        }

        Surface(
            shape = RoundedCornerShape(9.dp),
            color = PopupSubtleSurface,
            border = BorderStroke(1.dp, PopupDividerColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (subtitleTrack == null) {
                Text(
                    text = stringResource(R.string.video_subtitles_none),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Color(0xFFB8B8B8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = subtitleTrack.displayName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("video_subtitle_loaded_name"),
                        )
                        Text(
                            text = stringResource(R.string.video_subtitles_enable),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = Color(0xFFA0A0A0),
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier.height(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Switch(
                            checked = subtitleTrack.enabled,
                            onCheckedChange = { onToggleEnabled() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = PlayFiOrange,
                            ),
                            modifier = Modifier
                                .scale(0.76f)
                                .testTag("video_subtitles_toggle_switch"),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                onClick = onPickSrtClick,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PlayFiOrange,
                    contentColor = Color.Black,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .testTag("video_subtitles_pick_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.video_subtitles_pick_srt),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
            }

            if (subtitleTrack != null) {
                OutlinedButton(
                    onClick = onClearSubtitle,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, PopupChipBorder),
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("video_subtitles_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = Color.LightGray,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = stringResource(R.string.video_subtitles_clear),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

fun formatSpeedLabel(speed: Float): String {
    val rounded = (speed * 100f).roundToInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}.0x"
        rounded % 10 == 0 -> String.format(Locale.US, "%.1fx", speed)
        else -> String.format(Locale.US, "%.2fx", speed)
    }
}
