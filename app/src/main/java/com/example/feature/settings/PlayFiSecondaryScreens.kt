package com.example.feature.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.RepeatMode
import com.example.feature.home.PlayFiLibraryUiState
import com.example.ui.theme.LocalPerformanceProfile
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import kotlinx.coroutines.launch

@Composable
fun PlayFiSettingsScreen(
    uiState: PlayFiLibraryUiState,
    onBackClick: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onOpenAudioFx: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleBackgroundPlay: () -> Unit = {},
    onToggleDeviceFloatingPlayer: () -> Unit = {},
    onToggleVideoResume: () -> Unit = {},
    onToggleAudioResume: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val historyClearedText = stringResource(R.string.settings_clear_history_done)
    val perf = LocalPerformanceProfile.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.navigationBars.union(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    ),
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SecondaryPageTopBar(
                title = stringResource(R.string.settings_title),
                onBackClick = onBackClick,
                backTestTag = "settings_back_button",
            )

            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .testTag("settings_list")
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.union(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            ),
                        ),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "settings_library") {
                        SettingsSectionCard(title = stringResource(R.string.settings_section_library)) {
                            SettingsActionRow(
                                icon = Icons.Rounded.Storage,
                                title = stringResource(R.string.settings_auto_scan_title),
                                subtitle = stringResource(R.string.settings_auto_scan_desc),
                                onClick = onRefreshLibrary,
                                testTag = "settings_auto_scan_status",
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsActionRow(
                                icon = Icons.Rounded.VideoLibrary,
                                title = stringResource(R.string.settings_media_counts_title),
                                subtitle = "${uiState.allVideos.size} video(s), ${uiState.allAudios.size} audio track(s) indexed",
                                onClick = onRefreshLibrary,
                                testTag = "settings_media_counts",
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsActionRow(
                                icon = Icons.Rounded.Refresh,
                                title = stringResource(R.string.drawer_refresh),
                                subtitle = stringResource(R.string.settings_refresh_desc),
                                onClick = onRefreshLibrary,
                                testTag = "settings_refresh_library",
                            )
                        }
                    }

                    item(key = "settings_playback") {
                        SettingsSectionCard(title = stringResource(R.string.settings_section_playback)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = if (uiState.isShuffleEnabled) PlayFiOrange else PlayFiWhite,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_shuffle_label),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PlayFiWhite,
                                    )
                                    Text(
                                        text = if (uiState.isShuffleEnabled) "Enabled" else "Off",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayFiSecondaryText,
                                    )
                                }
                                Switch(
                                    checked = uiState.isShuffleEnabled,
                                    onCheckedChange = { onToggleShuffle() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PlayFiWhite,
                                        checkedTrackColor = PlayFiOrange,
                                        checkedBorderColor = PlayFiOrange,
                                        uncheckedThumbColor = PlayFiSecondaryText,
                                        uncheckedTrackColor = PlayFiElevatedSurface,
                                        uncheckedBorderColor = PlayFiBorder,
                                    ),
                                    modifier = Modifier.testTag("settings_shuffle_switch"),
                                )
                            }

                            HorizontalDivider(color = PlayFiBorder)

                            SettingsActionRow(
                                icon = Icons.Rounded.Repeat,
                                title = stringResource(R.string.settings_repeat_label),
                                subtitle = when (uiState.repeatMode) {
                                    RepeatMode.OFF -> "Off"
                                    RepeatMode.ALL -> "Repeat All"
                                    RepeatMode.ONE -> "Repeat One"
                                },
                                onClick = onCycleRepeatMode,
                                testTag = "settings_repeat_row",
                            )

                            HorizontalDivider(color = PlayFiBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = null,
                                    tint = if (uiState.isBackgroundPlayEnabled) PlayFiOrange else PlayFiWhite,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_bg_play_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PlayFiWhite,
                                    )
                                    Text(
                                        text = stringResource(
                                            if (uiState.isBackgroundPlayEnabled) {
                                                R.string.settings_bg_play_desc_on
                                            } else {
                                                R.string.settings_bg_play_desc_off
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayFiSecondaryText,
                                    )
                                }
                                Switch(
                                    checked = uiState.isBackgroundPlayEnabled,
                                    onCheckedChange = { onToggleBackgroundPlay() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PlayFiWhite,
                                        checkedTrackColor = PlayFiOrange,
                                        checkedBorderColor = PlayFiOrange,
                                        uncheckedThumbColor = PlayFiSecondaryText,
                                        uncheckedTrackColor = PlayFiElevatedSurface,
                                        uncheckedBorderColor = PlayFiBorder,
                                    ),
                                    modifier = Modifier.testTag("settings_bg_play_switch"),
                                )
                            }

                            HorizontalDivider(color = PlayFiBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onToggleDeviceFloatingPlayer)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = null,
                                    tint = if (uiState.isDeviceFloatingPlayerEnabled && uiState.canDrawOverlayPermission) {
                                        PlayFiOrange
                                    } else {
                                        PlayFiWhite
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_device_floating_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PlayFiWhite,
                                    )
                                    Text(
                                        text = stringResource(
                                            when {
                                                uiState.isDeviceFloatingPlayerEnabled && !uiState.canDrawOverlayPermission ->
                                                    R.string.settings_device_floating_permission_needed
                                                uiState.isDeviceFloatingPlayerEnabled ->
                                                    R.string.settings_device_floating_desc_on
                                                else ->
                                                    R.string.settings_device_floating_desc_off
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayFiSecondaryText,
                                    )
                                }
                                Switch(
                                    checked = uiState.isDeviceFloatingPlayerEnabled && uiState.canDrawOverlayPermission,
                                    onCheckedChange = { onToggleDeviceFloatingPlayer() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PlayFiWhite,
                                        checkedTrackColor = PlayFiOrange,
                                        checkedBorderColor = PlayFiOrange,
                                        uncheckedThumbColor = PlayFiSecondaryText,
                                        uncheckedTrackColor = PlayFiElevatedSurface,
                                        uncheckedBorderColor = PlayFiBorder,
                                    ),
                                    modifier = Modifier.testTag("settings_device_floating_switch"),
                                )
                            }

                            HorizontalDivider(color = PlayFiBorder)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onToggleVideoResume)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = if (uiState.isVideoResumeEnabled) PlayFiOrange else PlayFiWhite,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_video_resume_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PlayFiWhite,
                                    )
                                    Text(
                                        text = stringResource(
                                            if (uiState.isVideoResumeEnabled) {
                                                R.string.settings_video_resume_desc_on
                                            } else {
                                                R.string.settings_video_resume_desc_off
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayFiSecondaryText,
                                    )
                                }
                                Switch(
                                    checked = uiState.isVideoResumeEnabled,
                                    onCheckedChange = { onToggleVideoResume() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PlayFiWhite,
                                        checkedTrackColor = PlayFiOrange,
                                        checkedBorderColor = PlayFiOrange,
                                        uncheckedThumbColor = PlayFiSecondaryText,
                                        uncheckedTrackColor = PlayFiElevatedSurface,
                                        uncheckedBorderColor = PlayFiBorder,
                                    ),
                                    modifier = Modifier.testTag("settings_video_resume_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onToggleAudioResume)
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = if (uiState.isAudioResumeEnabled) PlayFiOrange else PlayFiSecondaryText,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_audio_resume_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PlayFiWhite,
                                    )
                                    Text(
                                        text = stringResource(
                                            if (uiState.isAudioResumeEnabled) {
                                                R.string.settings_audio_resume_desc_on
                                            } else {
                                                R.string.settings_audio_resume_desc_off
                                            },
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PlayFiSecondaryText,
                                    )
                                }
                                Switch(
                                    checked = uiState.isAudioResumeEnabled,
                                    onCheckedChange = { onToggleAudioResume() },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = PlayFiWhite,
                                        checkedTrackColor = PlayFiOrange,
                                        checkedBorderColor = PlayFiOrange,
                                        uncheckedThumbColor = PlayFiSecondaryText,
                                        uncheckedTrackColor = PlayFiElevatedSurface,
                                        uncheckedBorderColor = PlayFiBorder,
                                    ),
                                    modifier = Modifier.testTag("settings_audio_resume_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            SettingsActionRow(
                                icon = Icons.Rounded.Equalizer,
                                title = stringResource(R.string.settings_open_audiofx),
                                subtitle = "${uiState.audioFxSettings.activeModuleCount} of 6 DSP modules enabled",
                                onClick = onOpenAudioFx,
                                testTag = "settings_open_audiofx",
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            SettingsActionRow(
                                icon = Icons.Rounded.DeleteSweep,
                                title = stringResource(R.string.settings_clear_history),
                                subtitle = "Clear saved playback history timestamps",
                                onClick = {
                                    onClearHistory()
                                    scope.launch { snackbarHostState.showSnackbar(historyClearedText) }
                                },
                                testTag = "settings_clear_history",
                            )
                        }
                    }

                    item(key = "settings_performance") {
                        SettingsSectionCard(title = stringResource(R.string.settings_section_performance)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = if (perf.isLowRamDevice || perf.isPowerSaveMode) {
                                            "Low-Resource Mode Active"
                                        } else {
                                            "Balanced Performance Mode"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Thumbnail cap ${perf.maxThumbnailDecodePx}px • Cache ${perf.maxCachedThumbnails} items • Android ${Build.VERSION.RELEASE}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SecondaryPageTopBar(
    title: String,
    onBackClick: () -> Unit,
    backTestTag: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PlayFiBlack,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.statusBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(backTestTag),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = PlayFiWhite,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = PlayFiOrange,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = PlayFiCardSurface,
            border = BorderStroke(1.dp, PlayFiBorder),
            shadowElevation = 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PlayFiWhite,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PlayFiWhite,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PlayFiSecondaryText,
            )
        }
    }
}
