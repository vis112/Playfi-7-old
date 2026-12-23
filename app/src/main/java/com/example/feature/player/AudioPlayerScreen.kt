package com.example.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.AudioMediaItem
import com.example.core.model.AudioTechnicalInfo
import com.example.core.model.RepeatMode
import com.example.core.model.UserPlaylist
import com.example.core.model.formatAudioChannels
import com.example.core.model.formatFileSize
import com.example.core.model.formatMediaDuration
import com.example.core.ui.components.DeviceMediaThumbnail
import com.example.core.ui.components.PlayFiTransportPlayButton
import com.example.feature.home.PlayFiLibraryUiState
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    uiState: PlayFiLibraryUiState,
    repository: DeviceMediaRepository,
    onTogglePlayPause: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSyncPosition: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onToggleTrackInPlaylist: (String) -> Unit,
    onSelectQueueTrack: (AudioMediaItem) -> Unit,
    onAudioFxClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFloatPlayerClick: () -> Unit = {},
    onOpenDeviceFloatingPlayer: () -> Unit = {},
) {
    val activeAudio = uiState.activeAudio ?: uiState.featuredAudio
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var techInfo by remember(activeAudio?.uriString) {
        mutableStateOf(
            activeAudio?.let {
                AudioTechnicalInfo(
                    genre = it.genre,
                    bitrateKbps = it.bitrateKbps,
                    channelCount = it.channelCount,
                    sizeBytes = it.sizeBytes,
                    formatLabel = it.formatLabel,
                )
            } ?: AudioTechnicalInfo(),
        )
    }

    LaunchedEffect(activeAudio?.uriString) {
        if (activeAudio != null) {
            techInfo = repository.loadAudioTechnicalInfo(activeAudio)
        }
    }

    LaunchedEffect(uiState.isAudioPlaying, activeAudio?.uriString) {
        onSyncPosition()
        while (uiState.isAudioPlaying) {
            delay(300L)
            onSyncPosition()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PlayFiBlack),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            MinimalAudioPlayerTopBar(
                showMenu = showTopMenu,
                onDismissMenu = { showTopMenu = false },
                onBackClick = onFloatPlayerClick,
                onMoreMenuClick = { showTopMenu = true },
                onOpenTrackDetails = {
                    showTopMenu = false
                    showMoreSheet = true
                },
                onOpenPlaylists = {
                    showTopMenu = false
                    showPlaylistSheet = true
                },
                onOpenAudioFx = {
                    showTopMenu = false
                    onAudioFxClick()
                },
                onMinimizePlayer = {
                    showTopMenu = false
                    onFloatPlayerClick()
                },
                onOpenDeviceFloatingPlayer = {
                    showTopMenu = false
                    onOpenDeviceFloatingPlayer()
                },
                hasActiveAudio = activeAudio != null,
            )

            if (activeAudio == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AudioPlayerEmptyCard()
                }
            } else {
                val totalDurationMs = uiState.audioDurationMs.takeIf { it > 0L } ?: activeAudio.durationMs
                val currentPositionMs = uiState.audioPositionMs.coerceIn(0L, totalDurationMs.coerceAtLeast(1L))
                val isFavorite = uiState.isCurrentAudioFavorite

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val isLandscapeWide = maxWidth >= 560.dp && maxWidth > maxHeight

                    if (isLandscapeWide) {
                        val isUltraShortLandscape = maxHeight < 290.dp
                        val artSide = minOf(maxHeight - 8.dp, maxWidth * 0.36f, 270.dp)
                            .coerceAtLeast(96.dp)
                        val landscapeSpacing = if (isUltraShortLandscape) 2.dp else 12.dp

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 900.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isUltraShortLandscape) 18.dp else 28.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                FeaturedAlbumArtwork(
                                    audio = activeAudio,
                                    repository = repository,
                                    cornerRadius = if (artSide < 150.dp) 14.dp else 20.dp,
                                    modifier = Modifier.size(artSide),
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight(),
                                verticalArrangement = if (isUltraShortLandscape) {
                                    Arrangement.SpaceEvenly
                                } else {
                                    Arrangement.Center
                                },
                            ) {
                                TrackIdentityWithFavoriteRow(
                                    audio = activeAudio,
                                    techInfo = techInfo,
                                    isFavorite = isFavorite,
                                    isCompact = isUltraShortLandscape,
                                    onToggleFavorite = onToggleFavorite,
                                )
                                if (!isUltraShortLandscape) {
                                    Spacer(modifier = Modifier.height(landscapeSpacing))
                                }
                                AudioSeekSection(
                                    trackUri = activeAudio.uriString,
                                    positionMs = currentPositionMs,
                                    durationMs = totalDurationMs,
                                    isCompact = isUltraShortLandscape,
                                    inlineCompact = isUltraShortLandscape,
                                    onSeekTo = onSeekTo,
                                )
                                if (!isUltraShortLandscape) {
                                    Spacer(modifier = Modifier.height(landscapeSpacing))
                                }
                                PrimaryTransportControlsRow(
                                    isPlaying = uiState.isAudioPlaying,
                                    isShuffleEnabled = uiState.isShuffleEnabled,
                                    repeatMode = uiState.repeatMode,
                                    isCompact = isUltraShortLandscape,
                                    onToggleShuffle = onToggleShuffle,
                                    onPreviousClick = onPreviousClick,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onNextClick = onNextClick,
                                    onCycleRepeatMode = onCycleRepeatMode,
                                )
                                if (!isUltraShortLandscape) {
                                    Spacer(modifier = Modifier.height(landscapeSpacing))
                                }
                                BottomUtilityShortcutRow(
                                    isFavorite = isFavorite,
                                    isCompact = isUltraShortLandscape,
                                    onPlaylistClick = { showPlaylistSheet = true },
                                    onToggleFavorite = onToggleFavorite,
                                    onAudioFxClick = onAudioFxClick,
                                    onMoreClick = { showMoreSheet = true },
                                )
                            }
                        }
                    } else {
                        val isCompactPortrait = maxHeight < 500.dp
                        val sectionGap = if (isCompactPortrait) 6.dp else 14.dp

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 440.dp)
                                .padding(bottom = if (isCompactPortrait) 6.dp else 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(
                                        top = if (isCompactPortrait) 2.dp else 6.dp,
                                        bottom = if (isCompactPortrait) 6.dp else 14.dp,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val maxArtSide = minOf(
                                    maxWidth * 0.86f,
                                    maxHeight * 0.94f,
                                    320.dp,
                                ).coerceAtLeast(88.dp)

                                FeaturedAlbumArtwork(
                                    audio = activeAudio,
                                    repository = repository,
                                    cornerRadius = if (maxArtSide < 150.dp) 14.dp else 22.dp,
                                    modifier = Modifier.size(maxArtSide),
                                )
                            }

                            TrackIdentityWithFavoriteRow(
                                audio = activeAudio,
                                techInfo = techInfo,
                                isFavorite = isFavorite,
                                isCompact = isCompactPortrait,
                                onToggleFavorite = onToggleFavorite,
                            )

                            Spacer(modifier = Modifier.height(sectionGap))

                            AudioSeekSection(
                                trackUri = activeAudio.uriString,
                                positionMs = currentPositionMs,
                                durationMs = totalDurationMs,
                                isCompact = isCompactPortrait,
                                onSeekTo = onSeekTo,
                            )

                            Spacer(modifier = Modifier.height(if (isCompactPortrait) 4.dp else 10.dp))

                            PrimaryTransportControlsRow(
                                isPlaying = uiState.isAudioPlaying,
                                isShuffleEnabled = uiState.isShuffleEnabled,
                                repeatMode = uiState.repeatMode,
                                isCompact = isCompactPortrait,
                                onToggleShuffle = onToggleShuffle,
                                onPreviousClick = onPreviousClick,
                                onTogglePlayPause = onTogglePlayPause,
                                onNextClick = onNextClick,
                                onCycleRepeatMode = onCycleRepeatMode,
                            )

                            Spacer(modifier = Modifier.height(if (isCompactPortrait) 8.dp else 18.dp))

                            BottomUtilityShortcutRow(
                                isFavorite = isFavorite,
                                isCompact = isCompactPortrait,
                                onPlaylistClick = { showPlaylistSheet = true },
                                onToggleFavorite = onToggleFavorite,
                                onAudioFxClick = onAudioFxClick,
                                onMoreClick = { showMoreSheet = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistSheet) {
        val playlistSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            sheetState = playlistSheetState,
            onDismissRequest = { showPlaylistSheet = false },
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            containerColor = PlayFiElevatedSurface,
            contentColor = PlayFiWhite,
            scrimColor = PlayFiBlack.copy(alpha = 0.72f),
        ) {
            PlayerPlaylistSheetContent(
                activeAudio = activeAudio,
                queue = uiState.playbackQueue.ifEmpty { uiState.allAudios },
                queueLabel = uiState.queueLabel,
                isAudioPlaying = uiState.isAudioPlaying,
                playlists = uiState.playlists,
                repository = repository,
                onCreatePlaylist = onCreatePlaylist,
                onToggleTrackInPlaylist = onToggleTrackInPlaylist,
                onSelectTrack = { track ->
                    onSelectQueueTrack(track)
                    showPlaylistSheet = false
                },
            )
        }
    }

    if (showMoreSheet && activeAudio != null) {
        val moreSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            sheetState = moreSheetState,
            onDismissRequest = { showMoreSheet = false },
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            containerColor = PlayFiElevatedSurface,
            contentColor = PlayFiWhite,
            scrimColor = PlayFiBlack.copy(alpha = 0.72f),
        ) {
            PlayerMoreOptionsSheetContent(
                audio = activeAudio,
                techInfo = techInfo,
                queueCount = uiState.playbackQueue.ifEmpty { uiState.allAudios }.size,
                onOpenQueuePlaylists = {
                    showMoreSheet = false
                    showPlaylistSheet = true
                },
                onOpenAudioFx = {
                    showMoreSheet = false
                    onAudioFxClick()
                },
                onMinimizePlayer = {
                    showMoreSheet = false
                    onFloatPlayerClick()
                },
            )
        }
    }
}

@Composable
private fun MinimalAudioPlayerTopBar(
    showMenu: Boolean,
    onDismissMenu: () -> Unit,
    onBackClick: () -> Unit,
    onMoreMenuClick: () -> Unit,
    onOpenTrackDetails: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenAudioFx: () -> Unit,
    onMinimizePlayer: () -> Unit,
    onOpenDeviceFloatingPlayer: () -> Unit,
    hasActiveAudio: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.statusBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("audio_player_float_button"),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.cd_float_audio_player),
                tint = PlayFiWhite,
                modifier = Modifier.size(30.dp),
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenDeviceFloatingPlayer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("audio_player_device_float_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.cd_device_floating_player),
                    tint = PlayFiWhite,
                    modifier = Modifier.size(21.dp),
                )
            }

            Box {
                IconButton(
                    onClick = onMoreMenuClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_player_top_more_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_player_actions),
                        tint = PlayFiWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = onDismissMenu,
                    containerColor = PlayFiElevatedSurface,
                ) {
                if (hasActiveAudio) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.player_track_details),
                                color = PlayFiWhite,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = PlayFiOrange,
                            )
                        },
                        onClick = onOpenTrackDetails,
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.player_action_queue_playlists),
                            color = PlayFiWhite,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = PlayFiWhite,
                        )
                    },
                    onClick = onOpenPlaylists,
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.action_audio_fx),
                            color = PlayFiWhite,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = PlayFiOrange,
                        )
                    },
                    onClick = onOpenAudioFx,
                )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.player_action_device_float),
                                color = PlayFiWhite,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = null,
                                tint = PlayFiOrange,
                            )
                        },
                        onClick = onOpenDeviceFloatingPlayer,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.player_action_minimize),
                                color = PlayFiWhite,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = null,
                                tint = PlayFiSecondaryText,
                            )
                        },
                        onClick = onMinimizePlayer,
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedAlbumArtwork(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFFFFB48C).copy(alpha = 0.85f),
            PlayFiOrange.copy(alpha = 0.72f),
        ),
    )

    Box(
        modifier = modifier.drawBehind {
            val glowRadius = size.maxDimension * 0.72f
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        PlayFiOrange.copy(alpha = 0.34f),
                        PlayFiOrange.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    radius = glowRadius,
                ),
                cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            color = PlayFiCardSurface,
            border = BorderStroke(1.2.dp, rimBrush),
            shadowElevation = 0.dp,
        ) {
            DeviceMediaThumbnail(
                uriString = audio.uriString,
                isVideo = false,
                repository = repository,
                albumArtUriString = audio.albumArtUriString,
                shape = shape,
                contentDescription = audio.title,
                placeholderIconSize = 68.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TrackIdentityWithFavoriteRow(
    audio: AudioMediaItem,
    techInfo: AudioTechnicalInfo,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    isCompact: Boolean = false,
) {
    val formatLabel = techInfo.formatLabel.ifBlank { audio.formatLabel }.trim()
    val genre = techInfo.genre.ifBlank { audio.genre }.trim()
    val folder = audio.folderName.trim()
    val effectiveSize = techInfo.sizeBytes.takeIf { it > 0L } ?: audio.sizeBytes
    val sizeText = effectiveSize.takeIf { it > 0L }?.let(::formatFileSize).orEmpty()
    val effectiveBitrate = techInfo.bitrateKbps.takeIf { it > 0 } ?: audio.bitrateKbps
    val bitrateText = effectiveBitrate.takeIf { it > 0 }?.let { "$it kbps" }.orEmpty()
    val effectiveChannels = techInfo.channelCount.takeIf { it > 0 } ?: audio.channelCount
    val channelsText = formatAudioChannels(effectiveChannels)

    val specsLine = remember(formatLabel, genre, folder, sizeText, bitrateText, channelsText) {
        listOf(formatLabel, genre, folder, sizeText, bitrateText, channelsText)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("  •  ")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 1.dp else 3.dp),
        ) {
            Text(
                text = audio.title,
                style = (if (isCompact) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.headlineSmall
                }).copy(fontWeight = FontWeight.Bold),
                color = PlayFiWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = audio.artist,
                style = if (isCompact) {
                    MaterialTheme.typography.bodySmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = PlayFiSecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (specsLine.isNotBlank()) {
                Text(
                    text = specsLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (isCompact) 10.sp else 11.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = PlayFiSecondaryText.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("audio_player_queue_meta"),
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("audio_player_favorite_button"),
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_favorite),
                tint = PlayFiOrange,
                modifier = Modifier.size(if (isCompact) 24.dp else 26.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioSeekSection(
    trackUri: String,
    positionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    isCompact: Boolean = false,
    inlineCompact: Boolean = false,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember(trackUri) { mutableStateOf(false) }
    var dragFraction by remember(trackUri) { mutableFloatStateOf(0f) }
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isDragging) dragFraction else liveFraction
    val displayPosMs = (displayFraction * safeDuration).toLong()

    if (inlineCompact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatMediaDuration(displayPosMs),
                style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                color = PlayFiWhite.copy(alpha = 0.92f),
                modifier = Modifier.testTag("audio_player_current_time"),
            )
            Slider(
                value = displayFraction,
                onValueChange = { fraction ->
                    isDragging = true
                    dragFraction = fraction
                },
                onValueChangeFinished = {
                    isDragging = false
                    onSeekTo((dragFraction * safeDuration).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = PlayFiWhite,
                    activeTrackColor = PlayFiOrange,
                    inactiveTrackColor = Color(0xFF4A4A4A),
                ),
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .background(PlayFiWhite, CircleShape)
                            .border(1.5.dp, PlayFiOrange, CircleShape),
                    )
                },
                track = { sliderState ->
                    val activeFrac = sliderState.value.coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF4A4A4A)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(activeFrac)
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(PlayFiOrange),
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .testTag("audio_player_seek_slider"),
            )
            Text(
                text = formatMediaDuration(durationMs),
                style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                color = PlayFiWhite.copy(alpha = 0.92f),
                modifier = Modifier.testTag("audio_player_total_duration"),
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            Slider(
                value = displayFraction,
                onValueChange = { fraction ->
                    isDragging = true
                    dragFraction = fraction
                },
                onValueChangeFinished = {
                    isDragging = false
                    onSeekTo((dragFraction * safeDuration).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = PlayFiWhite,
                    activeTrackColor = PlayFiOrange,
                    inactiveTrackColor = Color(0xFF4A4A4A),
                ),
                thumb = {
                    Box(
                        modifier = Modifier
                            .size(if (isCompact) 13.dp else 15.dp)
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
                            .background(Color(0xFF4A4A4A)),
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
                    .height(if (isCompact) 24.dp else 28.dp)
                    .testTag("audio_player_seek_slider"),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatMediaDuration(displayPosMs),
                    style = PlayFiMonoTextStyle.copy(fontSize = if (isCompact) 11.sp else 12.sp),
                    color = PlayFiWhite.copy(alpha = 0.92f),
                    modifier = Modifier.testTag("audio_player_current_time"),
                )
                Text(
                    text = formatMediaDuration(durationMs),
                    style = PlayFiMonoTextStyle.copy(fontSize = if (isCompact) 11.sp else 12.sp),
                    color = PlayFiWhite.copy(alpha = 0.92f),
                    modifier = Modifier.testTag("audio_player_total_duration"),
                )
            }
        }
    }
}

@Composable
private fun PrimaryTransportControlsRow(
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onToggleShuffle: () -> Unit,
    onPreviousClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextClick: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    isCompact: Boolean = false,
) {
    val playSize = if (isCompact) 48.dp else 64.dp
    val skipSize = 48.dp
    val repeatActive = repeatMode != RepeatMode.OFF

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
                .testTag("audio_player_shuffle_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.cd_shuffle),
                tint = if (isShuffleEnabled) PlayFiOrange else PlayFiWhite,
                modifier = Modifier.size(if (isCompact) 21.dp else 23.dp),
            )
        }

        IconButton(
            onClick = onPreviousClick,
            modifier = Modifier
                .size(skipSize)
                .minimumInteractiveComponentSize()
                .testTag("audio_player_previous_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = stringResource(R.string.cd_previous_track),
                tint = PlayFiWhite,
                modifier = Modifier.size(if (isCompact) 28.dp else 32.dp),
            )
        }

        PlayFiTransportPlayButton(
            isPlaying = isPlaying,
            contentDescription = stringResource(R.string.cd_play_pause_track),
            onClick = onTogglePlayPause,
            buttonSize = playSize,
            iconSize = if (isCompact) 28.dp else 34.dp,
            modifier = Modifier.testTag("audio_player_play_pause_button"),
        )

        IconButton(
            onClick = onNextClick,
            modifier = Modifier
                .size(skipSize)
                .minimumInteractiveComponentSize()
                .testTag("audio_player_next_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = stringResource(R.string.cd_next_track),
                tint = PlayFiWhite,
                modifier = Modifier.size(if (isCompact) 28.dp else 32.dp),
            )
        }

        IconButton(
            onClick = onCycleRepeatMode,
            modifier = Modifier
                .size(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("audio_player_repeat_button"),
        ) {
            Icon(
                imageVector = if (repeatMode == RepeatMode.ONE) {
                    Icons.Rounded.RepeatOne
                } else {
                    Icons.Rounded.Repeat
                },
                contentDescription = stringResource(R.string.cd_repeat),
                tint = if (repeatActive) PlayFiOrange else PlayFiWhite,
                modifier = Modifier.size(if (isCompact) 21.dp else 23.dp),
            )
        }
    }
}

@Composable
private fun BottomUtilityShortcutRow(
    isFavorite: Boolean,
    onPlaylistClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAudioFxClick: () -> Unit,
    onMoreClick: () -> Unit,
    isCompact: Boolean = false,
) {
    val tileHeight = if (isCompact) 50.dp else 58.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SecondaryActionTile(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            label = stringResource(R.string.action_playlists),
            contentDescription = stringResource(R.string.cd_playlist),
            highlighted = false,
            isCompact = isCompact,
            tileHeight = tileHeight,
            onClick = onPlaylistClick,
            modifier = Modifier
                .weight(1f)
                .testTag("audio_player_playlist_shortcut"),
        )

        SecondaryActionTile(
            icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            label = stringResource(if (isFavorite) R.string.action_favorited else R.string.action_favorite),
            contentDescription = stringResource(R.string.cd_favorite),
            highlighted = isFavorite,
            isCompact = isCompact,
            tileHeight = tileHeight,
            onClick = onToggleFavorite,
            modifier = Modifier
                .weight(1f)
                .testTag("audio_player_favorite_shortcut"),
        )

        SecondaryActionTile(
            icon = Icons.Rounded.Tune,
            label = stringResource(R.string.action_audio_fx),
            contentDescription = stringResource(R.string.cd_audio_fx),
            highlighted = true,
            isCompact = isCompact,
            tileHeight = tileHeight,
            onClick = onAudioFxClick,
            modifier = Modifier
                .weight(1f)
                .testTag("audio_player_fx_shortcut"),
        )

        SecondaryActionTile(
            icon = Icons.Rounded.GridView,
            label = stringResource(R.string.action_more),
            contentDescription = stringResource(R.string.cd_more_player_actions),
            highlighted = false,
            isCompact = isCompact,
            tileHeight = tileHeight,
            onClick = onMoreClick,
            modifier = Modifier
                .weight(1f)
                .testTag("audio_player_more_button"),
        )
    }
}

@Composable
private fun SecondaryActionTile(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    highlighted: Boolean,
    isCompact: Boolean,
    tileHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, if (highlighted) PlayFiOrange else PlayFiBorder),
        modifier = modifier
            .heightIn(min = 48.dp)
            .height(tileHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = if (isCompact) 4.dp else 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (highlighted) PlayFiOrange else PlayFiWhite,
                modifier = Modifier.size(if (isCompact) 18.dp else 20.dp),
            )
            Spacer(modifier = Modifier.height(if (isCompact) 2.dp else 3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (isCompact) 10.sp else 11.sp,
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (highlighted) PlayFiWhite else PlayFiSecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlayerMoreOptionsSheetContent(
    audio: AudioMediaItem,
    techInfo: AudioTechnicalInfo,
    queueCount: Int,
    onOpenQueuePlaylists: () -> Unit,
    onOpenAudioFx: () -> Unit,
    onMinimizePlayer: () -> Unit,
) {
    val unavailable = stringResource(R.string.player_detail_unknown)
    val formatLabel = techInfo.formatLabel.ifBlank { audio.formatLabel }.ifBlank { unavailable }
    val genre = techInfo.genre.ifBlank { audio.genre }.ifBlank { unavailable }
    val folder = audio.folderName.ifBlank { unavailable }
    val sizeBytes = techInfo.sizeBytes.takeIf { it > 0L } ?: audio.sizeBytes
    val fileSize = if (sizeBytes > 0L) formatFileSize(sizeBytes) else unavailable
    val bitrateKbps = techInfo.bitrateKbps.takeIf { it > 0 } ?: audio.bitrateKbps
    val bitrate = if (bitrateKbps > 0) "$bitrateKbps kbps" else unavailable
    val channels = formatAudioChannels(
        techInfo.channelCount.takeIf { it > 0 } ?: audio.channelCount,
    ).ifBlank { unavailable }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("audio_player_more_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.player_more_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            color = PlayFiWhite,
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = PlayFiCardSurface,
            border = BorderStroke(1.dp, PlayFiBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.player_track_details),
                    style = MaterialTheme.typography.labelLarge,
                    color = PlayFiOrange,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_format),
                        value = formatLabel,
                        modifier = Modifier.weight(1f),
                    )
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_storage),
                        value = audio.volumeLabel.ifBlank { unavailable },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_genre),
                        value = genre,
                        modifier = Modifier.weight(1f),
                    )
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_folder),
                        value = folder,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_size),
                        value = fileSize,
                        modifier = Modifier.weight(1f),
                    )
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_bitrate),
                        value = bitrate,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_channels),
                        value = channels,
                        modifier = Modifier.weight(1f),
                    )
                    TrackSpecCell(
                        label = stringResource(R.string.player_detail_album),
                        value = audio.album.ifBlank { unavailable },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MoreActionRow(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "${stringResource(R.string.player_action_queue_playlists)} ($queueCount)",
                onClick = onOpenQueuePlaylists,
            )
            MoreActionRow(
                icon = Icons.Rounded.Tune,
                label = stringResource(R.string.action_audio_fx),
                onClick = onOpenAudioFx,
            )
            MoreActionRow(
                icon = Icons.Rounded.CloseFullscreen,
                label = stringResource(R.string.player_action_minimize),
                onClick = onMinimizePlayer,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun TrackSpecCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PlayFiSecondaryText,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = PlayFiWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MoreActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayFiOrange,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = PlayFiWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlayerPlaylistSheetContent(
    activeAudio: AudioMediaItem?,
    queue: List<AudioMediaItem>,
    queueLabel: String,
    isAudioPlaying: Boolean,
    playlists: List<UserPlaylist>,
    repository: DeviceMediaRepository,
    onCreatePlaylist: (String) -> Unit,
    onToggleTrackInPlaylist: (String) -> Unit,
    onSelectTrack: (AudioMediaItem) -> Unit,
) {
    var newPlaylistName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "sheet_header") {
            Text(
                text = stringResource(R.string.playlist_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = PlayFiWhite,
            )
        }

        item(key = "create_playlist_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.playlist_create_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PlayFiSecondaryText,
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PlayFiOrange,
                        unfocusedBorderColor = PlayFiBorder,
                        focusedContainerColor = PlayFiCardSurface,
                        unfocusedContainerColor = PlayFiCardSurface,
                        focusedTextColor = PlayFiWhite,
                        unfocusedTextColor = PlayFiWhite,
                        cursorColor = PlayFiOrange,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName)
                            newPlaylistName = ""
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlayFiOrange,
                        contentColor = PlayFiWhite,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("create_playlist_button"),
                ) {
                    Text(stringResource(R.string.playlist_create_button))
                }
            }
        }

        item(key = "saved_playlists_header") {
            Text(
                text = stringResource(R.string.playlist_saved_section),
                style = MaterialTheme.typography.labelLarge,
                color = PlayFiOrange,
            )
        }

        if (playlists.isEmpty()) {
            item(key = "no_playlists_note") {
                Text(
                    text = stringResource(R.string.playlist_empty_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                )
            }
        } else {
            items(
                items = playlists,
                key = { "pl_${it.id}" },
            ) { playlist ->
                val containsCurrent = activeAudio?.uriString?.let { it in playlist.trackUris } == true
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .minimumInteractiveComponentSize()
                        .clickable { onToggleTrackInPlaylist(playlist.id) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (containsCurrent) PlayFiElevatedSurface else PlayFiCardSurface,
                    border = BorderStroke(1.dp, if (containsCurrent) PlayFiOrange else PlayFiBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = PlayFiWhite,
                            )
                            Text(
                                text = "${playlist.trackUris.size} track(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayFiSecondaryText,
                            )
                        }
                        Icon(
                            imageVector = if (containsCurrent) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (containsCurrent) PlayFiOrange else PlayFiSecondaryText,
                        )
                    }
                }
            }
        }

        item(key = "queue_divider") {
            HorizontalDivider(color = PlayFiBorder)
        }

        item(key = "queue_header") {
            val baseHeader = stringResource(R.string.playlist_queue_section)
            Text(
                text = if (queueLabel.isNotBlank()) "$baseHeader • $queueLabel" else baseHeader,
                style = MaterialTheme.typography.labelLarge,
                color = PlayFiOrange,
            )
        }

        items(
            items = queue,
            key = { "q_${it.uriString}" },
        ) { item ->
            val isActive = item.uriString == activeAudio?.uriString
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .minimumInteractiveComponentSize()
                    .clickable { onSelectTrack(item) },
                shape = RoundedCornerShape(8.dp),
                color = if (isActive) PlayFiElevatedSurface else PlayFiCardSurface,
                border = BorderStroke(1.dp, if (isActive) PlayFiOrange else PlayFiBorder),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DeviceMediaThumbnail(
                        uriString = item.uriString,
                        isVideo = false,
                        repository = repository,
                        albumArtUriString = item.albumArtUriString,
                        shape = RoundedCornerShape(6.dp),
                        contentDescription = item.title,
                        placeholderIconSize = 20.dp,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isActive) PlayFiOrange else PlayFiWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${item.artist}  •  ${item.formattedDuration}",
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayFiSecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isActive && isAudioPlaying) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.badge_playing),
                            tint = PlayFiOrange,
                        )
                    }
                }
            }
        }

        item(key = "sheet_bottom_space") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AudioPlayerEmptyCard() {
    Surface(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .testTag("audio_player_empty_card"),
        shape = RoundedCornerShape(14.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(12.dp),
                color = PlayFiElevatedSurface,
                border = BorderStroke(1.dp, PlayFiBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = PlayFiOrange,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.audio_player_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = PlayFiWhite,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.audio_player_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = PlayFiSecondaryText,
                textAlign = TextAlign.Center,
            )
        }
    }
}
