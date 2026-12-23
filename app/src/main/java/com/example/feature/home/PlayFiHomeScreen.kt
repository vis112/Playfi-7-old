package com.example.feature.home

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.AudioMediaItem
import com.example.core.model.VideoMediaItem
import com.example.core.ui.components.DeviceMediaThumbnail
import com.example.core.ui.components.PlayFiBrandLogo
import com.example.core.ui.components.PlayFiGradientButton
import com.example.core.ui.components.PlayFiHomeTopBar
import com.example.core.ui.components.PlayFiIcons
import com.example.core.ui.components.PlayFiWordmark
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import com.example.ui.theme.playFiTokens

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayFiHomeScreen(
    uiState: PlayFiLibraryUiState,
    repository: DeviceMediaRepository,
    onMenuClick: () -> Unit,
    onAudioFxClick: () -> Unit,
    onVideoClick: (VideoMediaItem) -> Unit,
    onAudioClick: (AudioMediaItem) -> Unit,
    onOpenAudioPlayer: (AudioMediaItem) -> Unit,
    @Suppress("UNUSED_PARAMETER") onRefreshLibrary: (() -> Unit)? = null,
    onToggleFavoriteAudio: (String) -> Unit = {},
    onNavigateAudio: () -> Unit = {},
    onNavigateVideo: () -> Unit = {},
    onNavigateAudioPlayer: () -> Unit = {},
    onShowAllRecentVideos: () -> Unit = {},
    onShowAllRecentAudios: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current

    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showCastSheet by remember { mutableStateOf(false) }
    var showLibrarySheet by remember { mutableStateOf(false) }
    var infoDialogVideo by remember { mutableStateOf<VideoMediaItem?>(null) }
    var infoDialogAudio by remember { mutableStateOf<AudioMediaItem?>(null) }

    val trimmedQuery = searchQuery.trim()
    val filteredSearchVideos = remember(uiState.allVideos, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else uiState.allVideos.filter { it.title.contains(trimmedQuery, ignoreCase = true) }
    }
    val filteredSearchAudios = remember(uiState.allAudios, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else uiState.allAudios.filter {
            it.title.contains(trimmedQuery, ignoreCase = true) ||
                it.artist.contains(trimmedQuery, ignoreCase = true) ||
                it.album.contains(trimmedQuery, ignoreCase = true)
        }
    }
    val favoriteAudios = remember(uiState.allAudios, uiState.favoriteUris) {
        uiState.allAudios.filter { it.uriString in uiState.favoriteUris }
    }

    val visibleRecentVideos = remember(uiState.recentVideos) {
        uiState.recentVideos.take(12)
    }
    val leadRecentVideo = visibleRecentVideos.firstOrNull()
    val compactRecentVideos = remember(visibleRecentVideos) {
        visibleRecentVideos.drop(1)
    }
    val hasMoreRecentVideos = uiState.recentVideos.size > 12

    val visibleRecentAudios = remember(uiState.recentAudios) {
        uiState.recentAudios.take(11)
    }
    val hasMoreRecentAudios = uiState.recentAudios.size > 11

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PlayFiBlack),
    ) {
        PlayFiHomeTopBar(
            onMenuClick = onMenuClick,
            onAudioFxClick = onAudioFxClick,
            onSearchClick = {
                isSearchVisible = !isSearchVisible
                if (!isSearchVisible) searchQuery = ""
            },
            onCastClick = { showCastSheet = true },
            isSearchActive = isSearchVisible,
        )

        AnimatedVisibility(visible = isSearchVisible) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = PlayFiBlack,
                shadowElevation = 0.dp,
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_home_hint),
                            color = PlayFiMutedText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = PlayFiIcons.Search,
                            contentDescription = null,
                            tint = PlayFiOrange,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) searchQuery = ""
                                else isSearchVisible = false
                            },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = PlayFiSecondaryText,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = PlayFiCardSurface,
                        unfocusedContainerColor = PlayFiCardSurface,
                        focusedBorderColor = PlayFiOrange,
                        unfocusedBorderColor = PlayFiBorder,
                        focusedTextColor = PlayFiWhite,
                        unfocusedTextColor = PlayFiWhite,
                        cursorColor = PlayFiOrange,
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("home_search_field"),
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isWide = maxWidth >= 600.dp

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .testTag("home_scroll_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 10.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (trimmedQuery.isNotEmpty()) {
                    if (filteredSearchVideos.isEmpty() && filteredSearchAudios.isEmpty()) {
                        item(key = "home_search_empty") {
                            MinimalMediaEmptyCard(
                                title = stringResource(R.string.search_home_hint),
                                body = stringResource(R.string.search_home_empty),
                                testTag = "home_search_empty_card",
                            )
                        }
                    } else {
                        if (filteredSearchVideos.isNotEmpty()) {
                            item(key = "home_search_videos_header") {
                                HomeSectionHeader(
                                    icon = PlayFiIcons.VideoPlay,
                                    title = stringResource(R.string.shortcut_video),
                                )
                            }
                            items(
                                items = filteredSearchVideos,
                                key = { "search_video_${it.uriString}" },
                            ) { video ->
                                RecentVideoListItem(
                                    video = video,
                                    repository = repository,
                                    onClick = { onVideoClick(video) },
                                    onShowInfo = { infoDialogVideo = video },
                                )
                            }
                        }
                        if (filteredSearchAudios.isNotEmpty()) {
                            item(key = "home_search_audios_header") {
                                HomeSectionHeader(
                                    icon = PlayFiIcons.AudioNote,
                                    title = stringResource(R.string.shortcut_audio),
                                )
                            }
                            items(
                                items = filteredSearchAudios,
                                key = { "search_audio_${it.uriString}" },
                            ) { audio ->
                                val isCurrentPlaying = uiState.activeAudio?.uriString == audio.uriString &&
                                    uiState.isAudioPlaying
                                RecentAudioListItem(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = isCurrentPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio) },
                                    onOpenAudioPlayer = { onOpenAudioPlayer(audio) },
                                    onToggleFavorite = { onToggleFavoriteAudio(audio.uriString) },
                                    onShowInfo = { infoDialogAudio = audio },
                                )
                            }
                        }
                    }
                } else if (uiState.isLoading && !uiState.hasLoadedOnce) {
                    item(key = "loading_indicator") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = PlayFiOrange,
                                trackColor = PlayFiBorder,
                                strokeWidth = 3.dp,
                            )
                        }
                    }
                } else {
                    // 1. Continue Watching Featured Video
                    item(key = "featured_video_card_item") {
                        val activeProgress = uiState.featuredVideo?.let { featured ->
                            if (uiState.activeVideoPlayback?.uriString == featured.uriString &&
                                uiState.videoDurationMs > 0L
                            ) {
                                (uiState.videoPositionMs.toFloat() / uiState.videoDurationMs.toFloat())
                                    .coerceIn(0f, 1f)
                            } else {
                                0.45f
                            }
                        } ?: 0f
                        ContinueWatchingHeroCard(
                            video = uiState.featuredVideo,
                            repository = repository,
                            progressFraction = activeProgress,
                            isWide = isWide,
                            onVideoClick = onVideoClick,
                        )
                    }

                    // 2. Quick Shortcuts: Audio, Video, AudioFX, Library
                    item(key = "home_shortcuts_strip") {
                        HomeShortcutsStrip(
                            onAudioClick = onNavigateAudio,
                            onVideoClick = onNavigateVideo,
                            onAudioFxClick = onAudioFxClick,
                            onLibraryClick = { showLibrarySheet = true },
                        )
                    }

                    // 3. Recent Videos Section (1st large landscape item + compact vertical list)
                    item(key = "recent_videos_header") {
                        HomeSectionHeader(
                            icon = PlayFiIcons.VideoPlay,
                            title = stringResource(R.string.section_recent_videos),
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    if (leadRecentVideo == null) {
                        item(key = "recent_videos_empty_hint") {
                            SubtleSectionNote(
                                text = stringResource(R.string.empty_recent_videos_hint),
                            )
                        }
                    } else {
                        item(key = "recent_video_lead_${leadRecentVideo.uriString}") {
                            RecentVideoLeadItem(
                                video = leadRecentVideo,
                                repository = repository,
                                onClick = { onVideoClick(leadRecentVideo) },
                                onShowInfo = { infoDialogVideo = leadRecentVideo },
                            )
                        }
                        if (compactRecentVideos.isNotEmpty()) {
                            items(
                                items = compactRecentVideos,
                                key = { "video_${it.uriString}" },
                            ) { video ->
                                RecentVideoListItem(
                                    video = video,
                                    repository = repository,
                                    onClick = { onVideoClick(video) },
                                    onShowInfo = { infoDialogVideo = video },
                                )
                            }
                        }
                        if (hasMoreRecentVideos) {
                            item(key = "recent_videos_show_all") {
                                HomeShowAllButton(
                                    totalCount = uiState.recentVideos.size,
                                    onClick = onShowAllRecentVideos,
                                    testTag = "recent_videos_show_all",
                                )
                            }
                        }
                    }

                    // 4. Recent Audios Section (1st large square artwork + compact vertical list)
                    item(key = "recent_audios_header") {
                        HomeSectionHeader(
                            icon = PlayFiIcons.AudioNote,
                            title = stringResource(R.string.section_recent_audios),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    val featuredAudio = uiState.featuredAudio
                    if (featuredAudio == null) {
                        item(key = "featured_audio_card_item") {
                            MinimalMediaEmptyCard(
                                title = stringResource(R.string.empty_audio_title),
                                body = stringResource(R.string.empty_audio_body),
                                testTag = "empty_audio_status_card",
                            )
                        }
                    } else {
                        item(key = "featured_audio_card_item") {
                            val isPlaying = uiState.activeAudio?.uriString == featuredAudio.uriString &&
                                uiState.isAudioPlaying
                            RecentAudioLeadItem(
                                audio = featuredAudio,
                                repository = repository,
                                isPlaying = isPlaying,
                                isFavorite = featuredAudio.uriString in uiState.favoriteUris,
                                onCardClick = { onOpenAudioPlayer(featuredAudio) },
                                onPlayClick = { onAudioClick(featuredAudio) },
                                onToggleFavorite = { onToggleFavoriteAudio(featuredAudio.uriString) },
                                onShowInfo = { infoDialogAudio = featuredAudio },
                            )
                        }

                        if (visibleRecentAudios.isEmpty()) {
                            item(key = "recent_audios_empty_hint") {
                                SubtleSectionNote(
                                    text = stringResource(R.string.empty_recent_audios_hint),
                                )
                            }
                        } else {
                            items(
                                items = visibleRecentAudios,
                                key = { "audio_${it.uriString}" },
                            ) { audio ->
                                val isCurrentPlaying = uiState.activeAudio?.uriString == audio.uriString &&
                                    uiState.isAudioPlaying
                                RecentAudioListItem(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = isCurrentPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio) },
                                    onOpenAudioPlayer = { onOpenAudioPlayer(audio) },
                                    onToggleFavorite = { onToggleFavoriteAudio(audio.uriString) },
                                    onShowInfo = { infoDialogAudio = audio },
                                )
                            }
                            if (hasMoreRecentAudios) {
                                item(key = "recent_audios_show_all") {
                                    HomeShowAllButton(
                                        totalCount = uiState.recentAudios.size + 1,
                                        onClick = onShowAllRecentAudios,
                                        testTag = "recent_audios_show_all",
                                    )
                                }
                            }
                        }
                    }

                    // 5. Favorite Audios Section (compact vertical list with clear favorite indicator)
                    item(key = "favorite_audios_header") {
                        HomeSectionHeader(
                            icon = Icons.Rounded.Favorite,
                            title = stringResource(R.string.section_favorite_audios),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    if (favoriteAudios.isEmpty()) {
                        item(key = "favorite_audios_empty_hint") {
                            SubtleSectionNote(
                                text = stringResource(R.string.empty_favorite_audios_hint),
                                modifier = Modifier.testTag("favorite_audios_empty_hint"),
                            )
                        }
                    } else {
                        items(
                            items = favoriteAudios,
                            key = { "fav_audio_${it.uriString}" },
                        ) { audio ->
                            val isCurrentPlaying = uiState.activeAudio?.uriString == audio.uriString &&
                                uiState.isAudioPlaying
                            FavoriteAudioListItem(
                                audio = audio,
                                repository = repository,
                                isPlaying = isCurrentPlaying,
                                onClick = { onAudioClick(audio) },
                                onOpenAudioPlayer = { onOpenAudioPlayer(audio) },
                                onToggleFavorite = { onToggleFavoriteAudio(audio.uriString) },
                                onShowInfo = { infoDialogAudio = audio },
                            )
                        }
                    }
                }
            }
        }
    }

    infoDialogVideo?.let { video ->
        HomeVideoInfoDialog(
            video = video,
            onDismiss = { infoDialogVideo = null },
        )
    }

    infoDialogAudio?.let { audio ->
        HomeAudioInfoDialog(
            audio = audio,
            onDismiss = { infoDialogAudio = null },
        )
    }

    if (showCastSheet) {
        val outputDevices = remember(showCastSheet) {
            queryAudioOutputDeviceLabels(context)
        }
        ModalBottomSheet(
            onDismissRequest = { showCastSheet = false },
            containerColor = PlayFiElevatedSurface,
            contentColor = PlayFiWhite,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("home_cast_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = PlayFiCardSurface,
                        border = BorderStroke(1.dp, PlayFiBorder),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = PlayFiOrange,
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.cast_sheet_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PlayFiWhite,
                        )
                        Text(
                            text = stringResource(R.string.cast_sheet_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayFiSecondaryText,
                        )
                    }
                }

                HorizontalDivider(color = PlayFiBorder)

                Text(
                    text = stringResource(R.string.cast_active_output),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = PlayFiOrange,
                )

                if (outputDevices.isEmpty()) {
                    Text(
                        text = stringResource(R.string.cast_no_devices),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PlayFiWhite,
                    )
                } else {
                    outputDevices.forEach { deviceLabel ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PlayFiCardSurface,
                            border = BorderStroke(1.dp, PlayFiBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Speaker,
                                    contentDescription = null,
                                    tint = PlayFiOrange,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = deviceLabel,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = PlayFiWhite,
                                )
                            }
                        }
                    }
                }

                PlayFiGradientButton(
                    text = stringResource(R.string.cast_open_system_settings),
                    icon = Icons.Rounded.Cast,
                    onClick = {
                        showCastSheet = false
                        openSystemCastOrAudioSettings(context)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                )
            }
        }
    }

    if (showLibrarySheet) {
        ModalBottomSheet(
            onDismissRequest = { showLibrarySheet = false },
            containerColor = PlayFiElevatedSurface,
            contentColor = PlayFiWhite,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("home_library_sheet"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.library_sheet_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = PlayFiWhite,
                )
                HorizontalDivider(color = PlayFiBorder)

                LibrarySheetActionRow(
                    icon = PlayFiIcons.AudioNote,
                    title = stringResource(R.string.drawer_nav_audio_library),
                    subtitle = "${uiState.allAudios.size} tracks • ${uiState.playlists.size} playlists",
                    onClick = {
                        showLibrarySheet = false
                        onNavigateAudio()
                    },
                )
                LibrarySheetActionRow(
                    icon = PlayFiIcons.VideoPlay,
                    title = stringResource(R.string.drawer_nav_video_library),
                    subtitle = "${uiState.allVideos.size} videos • ${uiState.videoPlaylists.size} playlists",
                    onClick = {
                        showLibrarySheet = false
                        onNavigateVideo()
                    },
                )
                LibrarySheetActionRow(
                    icon = Icons.Rounded.Headphones,
                    title = stringResource(R.string.drawer_nav_audio_player),
                    subtitle = uiState.activeAudio?.title ?: stringResource(R.string.audio_player_now_playing),
                    onClick = {
                        showLibrarySheet = false
                        onNavigateAudioPlayer()
                    },
                )
                LibrarySheetActionRow(
                    icon = PlayFiIcons.Equalizer,
                    title = stringResource(R.string.drawer_nav_audio_fx),
                    subtitle = "${uiState.audioFxPreset.title} • ${uiState.audioFxSettings.activeModuleCount}/6 active",
                    onClick = {
                        showLibrarySheet = false
                        onAudioFxClick()
                    },
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ContinueWatchingHeroCard(
    video: VideoMediaItem?,
    repository: DeviceMediaRepository,
    progressFraction: Float,
    isWide: Boolean,
    onVideoClick: (VideoMediaItem) -> Unit,
) {
    if (video == null) {
        MinimalMediaEmptyCard(
            title = stringResource(R.string.empty_video_title),
            body = stringResource(R.string.empty_video_body),
            testTag = "empty_video_status_card",
        )
    } else {
        val heroShape = RoundedCornerShape(12.dp)
        val bannerHeight = if (isWide) 168.dp else 148.dp
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = bannerHeight)
                .clip(heroShape)
                .clickable { onVideoClick(video) }
                .testTag("featured_video_card"),
            shape = heroShape,
            color = PlayFiCardSurface,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, PlayFiOrange.copy(alpha = 0.8f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = bannerHeight),
            ) {
                DeviceMediaThumbnail(
                    uriString = video.uriString,
                    isVideo = true,
                    repository = repository,
                    shape = heroShape,
                    contentDescription = video.title,
                    placeholderIconSize = 40.dp,
                    modifier = Modifier.matchParentSize(),
                )

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    PlayFiBlack.copy(alpha = 0.82f),
                                    PlayFiBlack.copy(alpha = 0.50f),
                                    PlayFiBlack.copy(alpha = 0.30f),
                                ),
                            ),
                        ),
                )

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    PlayFiBlack.copy(alpha = 0.72f),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.section_continue_watching),
                                style = MaterialTheme.typography.labelMedium,
                                color = PlayFiWhite.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = PlayFiWhite,
                            )
                        }

                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = CircleShape,
                            color = PlayFiBlack.copy(alpha = 0.45f),
                            border = BorderStroke(1.5.dp, PlayFiWhite),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = video.title,
                                    tint = PlayFiWhite,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(PlayFiWhite.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0.08f, 1f))
                                .height(3.dp)
                                .background(PlayFiOrange),
                        )
                    }

                    VideoMetadataMicroRow(
                        video = video,
                        textColor = PlayFiWhite.copy(alpha = 0.9f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeShortcutsStrip(
    onAudioClick: () -> Unit,
    onVideoClick: () -> Unit,
    onAudioFxClick: () -> Unit,
    onLibraryClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("home_shortcuts_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HomeShortcutTile(
            label = stringResource(R.string.shortcut_audio),
            icon = PlayFiIcons.AudioNote,
            testTag = "home_shortcut_audio",
            onClick = onAudioClick,
            modifier = Modifier.weight(1f),
        )
        HomeShortcutTile(
            label = stringResource(R.string.shortcut_video),
            icon = PlayFiIcons.VideoPlay,
            testTag = "home_shortcut_video",
            onClick = onVideoClick,
            modifier = Modifier.weight(1f),
        )
        HomeShortcutTile(
            label = stringResource(R.string.shortcut_audiofx),
            icon = PlayFiIcons.Equalizer,
            testTag = "home_shortcut_audiofx",
            onClick = onAudioFxClick,
            modifier = Modifier.weight(1f),
        )
        HomeShortcutTile(
            label = stringResource(R.string.shortcut_library),
            icon = Icons.Outlined.Folder,
            testTag = "home_shortcut_library",
            onClick = onLibraryClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun HomeShortcutTile(
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(10.dp)
    Surface(
        modifier = modifier
            .clip(tileShape)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = tileShape,
        color = PlayFiCardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = PlayFiOrange,
                modifier = Modifier.size(21.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PlayFiWhite,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeSectionHeader(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PlayFiOrange,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = PlayFiWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecentVideoLeadItem(
    video: VideoMediaItem,
    repository: DeviceMediaRepository,
    onClick: () -> Unit,
    onShowInfo: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("recent_video_item"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(thumbShape)
                .border(1.dp, PlayFiBorder, thumbShape),
        ) {
            DeviceMediaThumbnail(
                uriString = video.uriString,
                isVideo = true,
                repository = repository,
                shape = thumbShape,
                contentDescription = video.title,
                placeholderIconSize = 44.dp,
                modifier = Modifier.fillMaxSize(),
            )

            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp),
                shape = CircleShape,
                color = PlayFiBlack.copy(alpha = 0.50f),
                border = BorderStroke(1.5.dp, PlayFiWhite),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = video.title,
                        tint = PlayFiWhite,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(4.dp),
                color = PlayFiBlack.copy(alpha = 0.85f),
            ) {
                Text(
                    text = video.formattedDuration,
                    style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                    color = PlayFiWhite,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = PlayFiWhite,
                )
                VideoMetadataMicroRow(video = video)
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = PlayFiElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_play_now), color = PlayFiWhite) },
                        leadingIcon = {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = PlayFiOrange)
                        },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_video_info), color = PlayFiWhite) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = PlayFiSecondaryText)
                        },
                        onClick = {
                            menuExpanded = false
                            onShowInfo()
                        },
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = PlayFiBorder.copy(alpha = 0.55f),
        )
    }
}

@Composable
fun RecentVideoListItem(
    video: VideoMediaItem,
    repository: DeviceMediaRepository,
    onClick: () -> Unit,
    onShowInfo: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("recent_video_item"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(112.dp)
                    .aspectRatio(16f / 9f)
                    .clip(thumbShape)
                    .border(1.dp, PlayFiBorder, thumbShape),
            ) {
                DeviceMediaThumbnail(
                    uriString = video.uriString,
                    isVideo = true,
                    repository = repository,
                    shape = thumbShape,
                    contentDescription = video.title,
                    placeholderIconSize = 24.dp,
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = PlayFiBlack.copy(alpha = 0.88f),
                ) {
                    Text(
                        text = video.formattedDuration,
                        style = PlayFiMonoTextStyle.copy(fontSize = 10.sp),
                        color = PlayFiWhite,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = PlayFiWhite,
                )
                VideoMetadataMicroRow(video = video)
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = PlayFiElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_play_now), color = PlayFiWhite) },
                        leadingIcon = {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = PlayFiOrange)
                        },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_video_info), color = PlayFiWhite) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = PlayFiSecondaryText)
                        },
                        onClick = {
                            menuExpanded = false
                            onShowInfo()
                        },
                    )
                }
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = PlayFiBorder.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun RecentAudioLeadItem(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick)
            .testTag("featured_audio_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .aspectRatio(1f)
                    .clip(thumbShape)
                    .border(
                        width = 1.dp,
                        color = if (isPlaying) PlayFiOrange else PlayFiBorder,
                        shape = thumbShape,
                    ),
            ) {
                DeviceMediaThumbnail(
                    uriString = audio.uriString,
                    isVideo = false,
                    repository = repository,
                    albumArtUriString = audio.albumArtUriString,
                    shape = thumbShape,
                    contentDescription = audio.title,
                    placeholderIconSize = 56.dp,
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.cd_play_pause_track),
                            onClick = onPlayClick,
                        )
                        .testTag("featured_audio_play_button"),
                    shape = CircleShape,
                    color = PlayFiBlack.copy(alpha = 0.65f),
                    border = BorderStroke(1.5.dp, if (isPlaying) PlayFiOrange else PlayFiWhite),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) PlayFiIcons.Pause else PlayFiIcons.Play,
                            contentDescription = stringResource(R.string.cd_play_pause_track),
                            tint = if (isPlaying) PlayFiOrange else PlayFiWhite,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = PlayFiBlack.copy(alpha = 0.85f),
                ) {
                    Text(
                        text = audio.formattedDuration,
                        style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                        color = PlayFiWhite,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isPlaying) PlayFiOrange else PlayFiWhite,
                )
                AudioMetadataMicroRow(audio = audio)
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                AudioOverflowDropdownMenu(
                    expanded = menuExpanded,
                    isFavorite = isFavorite,
                    onDismiss = { menuExpanded = false },
                    onPlay = onPlayClick,
                    onOpenAudioPlayer = onCardClick,
                    onToggleFavorite = onToggleFavorite,
                    onShowInfo = onShowInfo,
                )
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = PlayFiBorder.copy(alpha = 0.55f),
        )
    }
}

@Composable
fun RecentAudioListItem(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onPlayClick: () -> Unit = onClick,
    isFavorite: Boolean = false,
    onOpenAudioPlayer: () -> Unit = onClick,
    onToggleFavorite: () -> Unit = {},
    onShowInfo: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("recent_audio_item"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .aspectRatio(1f)
                    .clip(thumbShape)
                    .border(
                        width = 1.dp,
                        color = if (isPlaying) PlayFiOrange else PlayFiBorder,
                        shape = thumbShape,
                    ),
            ) {
                DeviceMediaThumbnail(
                    uriString = audio.uriString,
                    isVideo = false,
                    repository = repository,
                    albumArtUriString = audio.albumArtUriString,
                    shape = thumbShape,
                    contentDescription = audio.title,
                    placeholderIconSize = 22.dp,
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = PlayFiBlack.copy(alpha = 0.88f),
                ) {
                    Text(
                        text = audio.formattedDuration,
                        style = PlayFiMonoTextStyle.copy(fontSize = 9.sp),
                        color = PlayFiWhite,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isPlaying) PlayFiOrange else PlayFiWhite,
                )
                AudioMetadataMicroRow(audio = audio)
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                AudioOverflowDropdownMenu(
                    expanded = menuExpanded,
                    isFavorite = isFavorite,
                    onDismiss = { menuExpanded = false },
                    onPlay = onPlayClick,
                    onOpenAudioPlayer = onOpenAudioPlayer,
                    onToggleFavorite = onToggleFavorite,
                    onShowInfo = onShowInfo,
                )
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = PlayFiBorder.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun FavoriteAudioListItem(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("favorite_audio_item"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .aspectRatio(1f)
                    .clip(thumbShape)
                    .border(
                        width = 1.dp,
                        color = if (isPlaying) PlayFiOrange else PlayFiBorder,
                        shape = thumbShape,
                    ),
            ) {
                DeviceMediaThumbnail(
                    uriString = audio.uriString,
                    isVideo = false,
                    repository = repository,
                    albumArtUriString = audio.albumArtUriString,
                    shape = thumbShape,
                    contentDescription = audio.title,
                    placeholderIconSize = 22.dp,
                    modifier = Modifier.fillMaxSize(),
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = PlayFiBlack.copy(alpha = 0.88f),
                ) {
                    Text(
                        text = audio.formattedDuration,
                        style = PlayFiMonoTextStyle.copy(fontSize = 9.sp),
                        color = PlayFiWhite,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isPlaying) PlayFiOrange else PlayFiWhite,
                )
                AudioMetadataMicroRow(audio = audio)
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("favorite_audio_indicator"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.menu_remove_favorite),
                    tint = PlayFiOrange,
                    modifier = Modifier.size(19.dp),
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(20.dp),
                    )
                }
                AudioOverflowDropdownMenu(
                    expanded = menuExpanded,
                    isFavorite = true,
                    onDismiss = { menuExpanded = false },
                    onPlay = onClick,
                    onOpenAudioPlayer = onOpenAudioPlayer,
                    onToggleFavorite = onToggleFavorite,
                    onShowInfo = onShowInfo,
                )
            }
        }

        HorizontalDivider(
            thickness = 0.5.dp,
            color = PlayFiBorder.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun AudioOverflowDropdownMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowInfo: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = PlayFiElevatedSurface,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_play_now), color = PlayFiWhite) },
            leadingIcon = {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = PlayFiOrange)
            },
            onClick = {
                onDismiss()
                onPlay()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_open_audio_player), color = PlayFiWhite) },
            leadingIcon = {
                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = PlayFiWhite)
            },
            onClick = {
                onDismiss()
                onOpenAudioPlayer()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(
                        if (isFavorite) R.string.menu_remove_favorite else R.string.menu_add_favorite,
                    ),
                    color = PlayFiWhite,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = null,
                    tint = PlayFiOrange,
                )
            },
            onClick = {
                onDismiss()
                onToggleFavorite()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.menu_track_info), color = PlayFiWhite) },
            leadingIcon = {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = PlayFiSecondaryText)
            },
            onClick = {
                onDismiss()
                onShowInfo()
            },
        )
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoMetadataMicroRow(
    video: VideoMediaItem,
    textColor: Color = PlayFiSecondaryText,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        MetadataChip(
            icon = Icons.Rounded.SmartDisplay,
            text = video.formattedDuration,
            color = textColor,
        )
        if (video.formattedResolution.isNotBlank() && video.width > 0 && video.height > 0) {
            MetadataSeparator(textColor)
            MetadataChip(
                icon = Icons.Rounded.Tv,
                text = video.formattedResolution,
                color = textColor,
            )
        }
        if (video.formatLabel.isNotBlank()) {
            MetadataSeparator(textColor)
            MetadataChip(
                icon = Icons.Rounded.Movie,
                text = video.formatLabel,
                color = textColor,
            )
        }
        if (video.formattedSize.isNotBlank()) {
            MetadataSeparator(textColor)
            MetadataChip(
                icon = Icons.Rounded.Storage,
                text = video.formattedSize,
                color = textColor,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioMetadataMicroRow(
    audio: AudioMediaItem,
    textColor: Color = PlayFiSecondaryText,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (audio.artist.isNotBlank()) {
            Text(
                text = audio.artist,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            MetadataSeparator(textColor)
        }
        MetadataChip(
            icon = Icons.Rounded.Schedule,
            text = audio.formattedDuration,
            color = textColor,
        )
        if (audio.formatLabel.isNotBlank()) {
            MetadataSeparator(textColor)
            MetadataChip(
                icon = Icons.Rounded.Headphones,
                text = audio.formatLabel,
                color = textColor,
            )
        }
        if (audio.formattedSize.isNotBlank()) {
            MetadataSeparator(textColor)
            MetadataChip(
                icon = Icons.Rounded.Storage,
                text = audio.formattedSize,
                color = textColor,
            )
        }
    }
}

@Composable
private fun MetadataChip(
    icon: ImageVector,
    text: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color.copy(alpha = 0.85f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MetadataSeparator(color: Color) {
    Text(
        text = "|",
        style = MaterialTheme.typography.bodySmall,
        color = color.copy(alpha = 0.5f),
    )
}

@Composable
private fun HomeVideoInfoDialog(
    video: VideoMediaItem,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PlayFiElevatedSurface,
        titleContentColor = PlayFiWhite,
        textContentColor = PlayFiSecondaryText,
        title = {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Duration: ${video.formattedDuration}", color = PlayFiWhite)
                if (video.formattedResolution.isNotBlank()) {
                    Text("Resolution: ${video.formattedResolution}", color = PlayFiSecondaryText)
                }
                if (video.formatLabel.isNotBlank()) {
                    Text("Format: ${video.formatLabel}", color = PlayFiSecondaryText)
                }
                if (video.formattedSize.isNotBlank()) {
                    Text("File Size: ${video.formattedSize}", color = PlayFiSecondaryText)
                }
                Text("Folder: ${video.folderName}", color = PlayFiSecondaryText)
                Text("Storage: ${video.volumeLabel}", color = PlayFiSecondaryText)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cd_close), color = PlayFiOrange)
            }
        },
    )
}

@Composable
private fun HomeAudioInfoDialog(
    audio: AudioMediaItem,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PlayFiElevatedSurface,
        titleContentColor = PlayFiWhite,
        textContentColor = PlayFiSecondaryText,
        title = {
            Text(
                text = audio.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Artist: ${audio.artist}", color = PlayFiWhite)
                Text("Album: ${audio.album}", color = PlayFiSecondaryText)
                Text("Duration: ${audio.formattedDuration}", color = PlayFiSecondaryText)
                if (audio.formatLabel.isNotBlank()) {
                    Text("Format: ${audio.formatLabel}", color = PlayFiSecondaryText)
                }
                if (audio.formattedSize.isNotBlank()) {
                    Text("File Size: ${audio.formattedSize}", color = PlayFiSecondaryText)
                }
                Text("Folder: ${audio.folderName}", color = PlayFiSecondaryText)
                Text("Storage: ${audio.volumeLabel}", color = PlayFiSecondaryText)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cd_close), color = PlayFiOrange)
            }
        },
    )
}

@Composable
private fun LibrarySheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(8.dp),
                color = PlayFiElevatedSurface,
                border = BorderStroke(1.dp, PlayFiBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = PlayFiOrange,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = PlayFiIcons.ChevronRight,
                contentDescription = null,
                tint = PlayFiSecondaryText,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun MinimalMediaEmptyCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    testTag: String = "",
) {
    val tokens = MaterialTheme.playFiTokens
    val shape = RoundedCornerShape(tokens.cardCornerRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        shape = shape,
        color = PlayFiCardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = PlayFiWhite,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = PlayFiSecondaryText,
            )
            if (!actionLabel.isNullOrBlank() && onActionClick != null) {
                Button(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlayFiOrange,
                        contentColor = PlayFiWhite,
                    ),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .minimumInteractiveComponentSize(),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = PlayFiWhite,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeShowAllButton(
    totalCount: Int,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, PlayFiOrange.copy(alpha = 0.75f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = PlayFiCardSurface,
            contentColor = PlayFiWhite,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .testTag(testTag),
    ) {
        Text(
            text = stringResource(R.string.action_show_all),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = PlayFiOrange,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = PlayFiElevatedSurface,
            border = BorderStroke(1.dp, PlayFiBorder),
        ) {
            Text(
                text = totalCount.toString(),
                style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                color = PlayFiSecondaryText,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = PlayFiIcons.ChevronRight,
            contentDescription = stringResource(R.string.action_show_all),
            tint = PlayFiOrange,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SubtleSectionNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.playFiTokens
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = tokens.secondaryText,
        modifier = modifier,
    )
}

@Composable
fun PlayFiDrawerContent(
    currentRoute: String,
    onNavigateHome: () -> Unit,
    onNavigateAudioPlayer: () -> Unit,
    onNavigateAudioLibrary: () -> Unit,
    onNavigateVideoLibrary: () -> Unit,
    onNavigateAudioFx: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateAbout: () -> Unit,
    onNavigatePrivacyPolicy: () -> Unit,
) {
    ModalDrawerSheet(
        drawerContainerColor = PlayFiSecondaryBlack,
        drawerContentColor = PlayFiWhite,
        modifier = Modifier
            .testTag("playfi_navigation_drawer"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PlayFiSecondaryBlack),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    PlayFiBrandLogo(
                        modifier = Modifier.size(44.dp),
                        iconSize = 44.dp,
                        showBadgeFrame = false,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        PlayFiWordmark(style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = stringResource(R.string.drawer_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayFiSecondaryText,
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    thickness = 1.dp,
                    color = PlayFiBorder,
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_home),
                    icon = PlayFiIcons.Home,
                    selected = currentRoute == com.example.core.navigation.PlayFiBottomTab.HOME.route,
                    onClick = onNavigateHome,
                    testTag = "drawer_item_home",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_audio_player),
                    icon = PlayFiIcons.Headphones,
                    selected = currentRoute == com.example.core.navigation.PlayFiBottomTab.AUDIO_PLAYER.route,
                    onClick = onNavigateAudioPlayer,
                    testTag = "drawer_item_audio_player",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_audio_library),
                    icon = PlayFiIcons.AudioNote,
                    selected = currentRoute == com.example.core.navigation.PlayFiBottomTab.AUDIO.route,
                    onClick = onNavigateAudioLibrary,
                    testTag = "drawer_item_audio_library",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_video_library),
                    icon = PlayFiIcons.VideoPlay,
                    selected = currentRoute == com.example.core.navigation.PlayFiBottomTab.VIDEO.route,
                    onClick = onNavigateVideoLibrary,
                    testTag = "drawer_item_video_library",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_audio_fx),
                    icon = PlayFiIcons.Equalizer,
                    selected = currentRoute == com.example.core.navigation.ROUTE_AUDIO_FX,
                    onClick = onNavigateAudioFx,
                    testTag = "drawer_item_audiofx",
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    thickness = 1.dp,
                    color = PlayFiBorder,
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_settings),
                    icon = PlayFiIcons.Settings,
                    selected = currentRoute == com.example.core.navigation.ROUTE_SETTINGS,
                    onClick = onNavigateSettings,
                    testTag = "drawer_item_settings",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_about),
                    icon = Icons.Rounded.Info,
                    selected = currentRoute == com.example.core.navigation.ROUTE_ABOUT,
                    onClick = onNavigateAbout,
                    testTag = "drawer_item_about",
                )

                PlayFiStyledDrawerItem(
                    label = stringResource(R.string.drawer_nav_privacy),
                    icon = Icons.Rounded.PrivacyTip,
                    selected = currentRoute == com.example.core.navigation.ROUTE_PRIVACY_POLICY,
                    onClick = onNavigatePrivacyPolicy,
                    testTag = "drawer_item_privacy",
                )
            }
        }
    }
}

@Composable
private fun PlayFiStyledDrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val itemShape = RoundedCornerShape(8.dp)
    val itemColors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = PlayFiOrange,
        selectedIconColor = PlayFiWhite,
        selectedTextColor = PlayFiWhite,
        unselectedContainerColor = Color.Transparent,
        unselectedIconColor = PlayFiSecondaryText,
        unselectedTextColor = PlayFiWhite,
    )

    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
            )
        },
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(21.dp),
            )
        },
        selected = selected,
        onClick = onClick,
        colors = itemColors,
        shape = itemShape,
        modifier = Modifier
            .clip(itemShape)
            .testTag(testTag),
    )
}

private fun queryAudioOutputDeviceLabels(context: Context): List<String> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyList()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
    return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .mapNotNull { device ->
            val name = device.productName?.toString()?.takeIf { it.isNotBlank() }
            val typeLabel = when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> null
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE Audio"
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI / Display Audio"
                else -> "Audio Output"
            } ?: return@mapNotNull null
            if (name != null && !name.equals(typeLabel, ignoreCase = true)) {
                "$name ($typeLabel)"
            } else {
                typeLabel
            }
        }
        .distinct()
}

private fun openSystemCastOrAudioSettings(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_CAST_SETTINGS),
        Intent(Settings.ACTION_SOUND_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) != null) {
            runCatching {
                context.startActivity(intent)
                return
            }
        }
    }
}
