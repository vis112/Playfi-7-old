package com.example.feature.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.AudioStorageLocation
import com.example.core.model.UserPlaylist
import com.example.core.model.VideoFolderGroup
import com.example.core.model.VideoMediaItem
import com.example.core.permission.MediaPermissions
import com.example.core.ui.components.DeviceMediaThumbnail
import com.example.feature.home.MinimalMediaEmptyCard
import com.example.feature.home.PlayFiLibraryUiState
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite

enum class VideoLibraryCategory(val labelResId: Int) {
    ALL(R.string.cat_all),
    RECENT_VIDEOS(R.string.cat_recent),
    FOLDERS(R.string.cat_folders),
    PLAYLISTS(R.string.cat_playlists),
    FAVORITES(R.string.cat_favorites),
    INTERNAL_STORAGE(R.string.cat_internal_storage),
    EXTERNAL_STORAGE(R.string.cat_external_storage),
}

@Composable
fun VideoLibraryScreen(
    uiState: PlayFiLibraryUiState,
    repository: DeviceMediaRepository,
    onVideoClick: (video: VideoMediaItem, queue: List<VideoMediaItem>, queueLabel: String) -> Unit,
    onToggleFavoriteVideo: (String) -> Unit,
    onCreateVideoPlaylist: (name: String, initialVideoUri: String?) -> Unit,
    onRenameVideoPlaylist: (playlistId: String, newName: String) -> Unit,
    onDeleteVideoPlaylist: (playlistId: String) -> Unit,
    onAddVideoToPlaylist: (playlistId: String, videoUri: String) -> Unit,
    onRemoveVideoFromPlaylist: (playlistId: String, videoUri: String) -> Unit,
    onRefreshLibrary: () -> Unit,
    onPermissionGranted: () -> Unit = {},
    onConsumePendingCategory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val videoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.any { it }) {
            onPermissionGranted()
        }
    }

    var selectedCategoryName by rememberSaveable {
        mutableStateOf(VideoLibraryCategory.ALL.name)
    }
    val selectedCategory = remember(selectedCategoryName) {
        VideoLibraryCategory.entries.firstOrNull { it.name == selectedCategoryName }
            ?: VideoLibraryCategory.ALL
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFolderPath by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.pendingVideoLibraryCategory) {
        val pending = uiState.pendingVideoLibraryCategory
        if (pending != null) {
            selectedCategoryName = pending.name
            searchQuery = ""
            selectedFolderPath = null
            selectedPlaylistId = null
            onConsumePendingCategory()
        }
    }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingAddVideoToPlaylist by remember { mutableStateOf<VideoMediaItem?>(null) }
    var playlistToRename by remember { mutableStateOf<UserPlaylist?>(null) }
    var playlistToDelete by remember { mutableStateOf<UserPlaylist?>(null) }
    var videoForInfoDialog by remember { mutableStateOf<VideoMediaItem?>(null) }

    val listState = rememberLazyListState()

    BackHandler(
        enabled = (selectedCategory == VideoLibraryCategory.FOLDERS && selectedFolderPath != null) ||
            (selectedCategory == VideoLibraryCategory.PLAYLISTS && selectedPlaylistId != null),
    ) {
        if (selectedCategory == VideoLibraryCategory.FOLDERS) {
            selectedFolderPath = null
        } else if (selectedCategory == VideoLibraryCategory.PLAYLISTS) {
            selectedPlaylistId = null
        }
    }

    val recentVideosSorted = remember(uiState.allVideos) {
        uiState.allVideos.sortedWith(
            compareByDescending<VideoMediaItem> { it.recentTimestampSec }
                .thenBy { it.title.lowercase() },
        )
    }
    val favoriteVideos = remember(uiState.allVideos, uiState.favoriteVideoUris) {
        uiState.allVideos.filter { it.uriString in uiState.favoriteVideoUris }
    }
    val folderGroups = remember(uiState.allVideos) {
        uiState.allVideos.groupBy { it.folderPath }.map { (path, items) ->
            VideoFolderGroup(
                folderPath = path,
                folderName = items.first().folderName,
                storageLocation = items.first().storageLocation,
                videoCount = items.size,
            )
        }.sortedBy { it.folderName.lowercase() }
    }
    val internalVideos = remember(uiState.allVideos) {
        uiState.allVideos.filter { it.storageLocation == AudioStorageLocation.INTERNAL }
    }
    val externalVideos = remember(uiState.allVideos) {
        uiState.allVideos.filter { it.storageLocation == AudioStorageLocation.EXTERNAL }
    }

    val selectedPlaylist = remember(uiState.videoPlaylists, selectedPlaylistId) {
        selectedPlaylistId?.let { id -> uiState.videoPlaylists.firstOrNull { it.id == id } }
    }

    fun filterVideos(source: List<VideoMediaItem>): List<VideoMediaItem> {
        val q = searchQuery.trim()
        return if (q.isEmpty()) {
            source
        } else {
            source.filter { it.title.contains(q, ignoreCase = true) }
        }
    }

    val allLabel = stringResource(R.string.cat_all)
    val recentLabel = stringResource(R.string.cat_recent)
    val favoritesLabel = stringResource(R.string.cat_favorites)
    val internalLabel = stringResource(R.string.cat_internal_storage)
    val externalLabel = stringResource(R.string.cat_external_storage)

    Column(modifier = modifier.fillMaxSize()) {
        VideoLibraryHeader(
            totalCount = uiState.allVideos.size,
            onRefreshClick = onRefreshLibrary,
        )

        // Category Selector Row (1..6 in exact order)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .testTag("video_library_categories_row"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = VideoLibraryCategory.entries,
                key = { it.name },
            ) { category ->
                val isSelected = category == selectedCategory
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        selectedCategoryName = category.name
                        if (category != VideoLibraryCategory.FOLDERS) selectedFolderPath = null
                        if (category != VideoLibraryCategory.PLAYLISTS) selectedPlaylistId = null
                    },
                    label = {
                        Text(
                            text = stringResource(category.labelResId),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PlayFiOrange,
                        selectedLabelColor = PlayFiWhite,
                        containerColor = PlayFiCardSurface,
                        labelColor = PlayFiSecondaryText,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = PlayFiBorder,
                        selectedBorderColor = PlayFiOrange,
                    ),
                    modifier = Modifier.testTag("video_cat_${category.name.lowercase()}"),
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .testTag("video_library_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!uiState.hasVideoPermission) {
                    item(key = "video_permission_card") {
                        VideoPermissionCard(
                            onGrantClick = {
                                videoPermissionLauncher.launch(MediaPermissions.getVideoPermissions())
                            },
                        )
                    }
                }

                if (uiState.allVideos.isNotEmpty()) {
                    item(key = "video_search") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.search_video_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PlayFiSecondaryText,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = PlayFiWhite,
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_close),
                                            tint = PlayFiWhite,
                                        )
                                    }
                                }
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_library_search"),
                        )
                    }
                }

                when (selectedCategory) {
                    VideoLibraryCategory.ALL -> {
                        val videos = filterVideos(uiState.allVideos)
                        if (videos.isEmpty()) {
                            item(key = "empty_all_videos") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_all_video_title),
                                    body = stringResource(R.string.empty_all_video_body),
                                    testTag = "empty_all_video_action",
                                )
                            }
                        } else {
                            items(items = videos, key = { "all_v_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = video.uriString in uiState.favoriteVideoUris,
                                    onClick = { onVideoClick(video, uiState.allVideos, allLabel) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        }
                    }

                    VideoLibraryCategory.RECENT_VIDEOS -> {
                        val videos = filterVideos(recentVideosSorted)
                        if (videos.isEmpty()) {
                            item(key = "empty_recent_videos") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_recent_videos_played_title),
                                    body = stringResource(R.string.empty_recent_videos_played_body),
                                    testTag = "empty_recent_video_action",
                                )
                            }
                        } else {
                            items(items = videos, key = { "rec_v_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = video.uriString in uiState.favoriteVideoUris,
                                    onClick = { onVideoClick(video, recentVideosSorted, recentLabel) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        }
                    }

                    VideoLibraryCategory.FAVORITES -> {
                        val videos = filterVideos(favoriteVideos)
                        if (videos.isEmpty()) {
                            item(key = "empty_video_favorites") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_video_favorites_title),
                                    body = stringResource(R.string.empty_video_favorites_body),
                                    testTag = "empty_video_favorites_action",
                                )
                            }
                        } else {
                            items(items = videos, key = { "fav_v_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = true,
                                    onClick = { onVideoClick(video, favoriteVideos, favoritesLabel) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        }
                    }

                    VideoLibraryCategory.PLAYLISTS -> {
                        if (selectedPlaylist != null) {
                            val playlistVideosRaw = selectedPlaylist.trackUris.mapNotNull { uri ->
                                uiState.allVideos.firstOrNull { it.uriString == uri }
                            }
                            item(key = "video_playlist_drill_header") {
                                VideoDrillDownHeader(
                                    title = selectedPlaylist.name,
                                    subtitle = "${selectedPlaylist.trackUris.size} video(s)",
                                    onBack = { selectedPlaylistId = null },
                                )
                            }
                            val playlistVideos = filterVideos(playlistVideosRaw)
                            if (playlistVideos.isEmpty()) {
                                item(key = "empty_video_playlist_items") {
                                    MinimalMediaEmptyCard(
                                        title = selectedPlaylist.name,
                                        body = stringResource(R.string.empty_video_playlist_tracks),
                                        testTag = "empty_video_playlist_action",
                                    )
                                }
                            } else {
                                items(
                                    items = playlistVideos,
                                    key = { "vpl_${selectedPlaylist.id}_${it.uriString}" },
                                ) { video ->
                                    VideoLibraryRow(
                                        video = video,
                                        repository = repository,
                                        isFavorite = video.uriString in uiState.favoriteVideoUris,
                                        onClick = { onVideoClick(video, playlistVideosRaw, selectedPlaylist.name) },
                                        onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                        onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                        onRemoveFromPlaylist = {
                                            onRemoveVideoFromPlaylist(selectedPlaylist.id, video.uriString)
                                        },
                                        onShowInfo = { videoForInfoDialog = video },
                                    )
                                }
                            }
                        } else {
                            item(key = "create_video_playlist_bar") {
                                OutlinedButton(
                                    onClick = { showCreatePlaylistDialog = true },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, PlayFiOrange),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = PlayFiCardSurface,
                                        contentColor = PlayFiWhite,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("video_lib_create_playlist_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = PlayFiOrange)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.dialog_new_playlist),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }

                            if (uiState.videoPlaylists.isEmpty()) {
                                item(key = "empty_video_playlists") {
                                    MinimalMediaEmptyCard(
                                        title = stringResource(R.string.empty_video_playlists_title),
                                        body = stringResource(R.string.empty_video_playlists_body),
                                        actionLabel = stringResource(R.string.dialog_new_playlist),
                                        onActionClick = { showCreatePlaylistDialog = true },
                                        testTag = "empty_video_playlists_create_action",
                                    )
                                }
                            } else {
                                items(items = uiState.videoPlaylists, key = { "vpl_card_${it.id}" }) { playlist ->
                                    VideoPlaylistCardItem(
                                        playlist = playlist,
                                        onClick = { selectedPlaylistId = playlist.id },
                                        onRename = { playlistToRename = playlist },
                                        onDelete = { playlistToDelete = playlist },
                                    )
                                }
                            }
                        }
                    }

                    VideoLibraryCategory.FOLDERS -> {
                        val activeFolder = selectedFolderPath
                        if (activeFolder != null) {
                            val folderVideosRaw = uiState.allVideos.filter { it.folderPath == activeFolder }
                            val folderVideos = filterVideos(folderVideosRaw)
                            val folderTitle = folderVideosRaw.firstOrNull()?.folderName
                                ?: activeFolder.substringAfterLast('/')
                            item(key = "video_folder_drill_header") {
                                VideoDrillDownHeader(
                                    title = folderTitle,
                                    subtitle = activeFolder,
                                    onBack = { selectedFolderPath = null },
                                )
                            }
                            items(items = folderVideos, key = { "vfld_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = video.uriString in uiState.favoriteVideoUris,
                                    onClick = { onVideoClick(video, folderVideosRaw, folderTitle) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        } else if (folderGroups.isEmpty()) {
                            item(key = "empty_video_folders") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_video_folders_title),
                                    body = stringResource(R.string.empty_video_folders_body),
                                    testTag = "empty_video_folders_scan_action",
                                )
                            }
                        } else {
                            items(items = folderGroups, key = { "vfolder_${it.folderPath}" }) { group ->
                                VideoFolderCardItem(
                                    group = group,
                                    onClick = { selectedFolderPath = group.folderPath },
                                )
                            }
                        }
                    }

                    VideoLibraryCategory.INTERNAL_STORAGE -> {
                        val videos = filterVideos(internalVideos)
                        item(key = "video_internal_storage_banner") {
                            VideoStorageBannerRow(
                                icon = Icons.Rounded.PhoneAndroid,
                                title = stringResource(R.string.cat_internal_storage),
                                subtitle = "${internalVideos.size} video file(s)",
                            )
                        }
                        if (videos.isEmpty()) {
                            item(key = "empty_video_internal") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_video_internal_title),
                                    body = stringResource(R.string.empty_video_internal_body),
                                    testTag = "empty_video_internal_action",
                                )
                            }
                        } else {
                            items(items = videos, key = { "vint_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = video.uriString in uiState.favoriteVideoUris,
                                    onClick = { onVideoClick(video, internalVideos, internalLabel) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        }
                    }

                    VideoLibraryCategory.EXTERNAL_STORAGE -> {
                        val videos = filterVideos(externalVideos)
                        val volumeSubtitle = if (uiState.externalVolumeLabels.isNotEmpty()) {
                            uiState.externalVolumeLabels.joinToString(", ")
                        } else {
                            "${externalVideos.size} external file(s)"
                        }
                        item(key = "video_external_storage_banner") {
                            VideoStorageBannerRow(
                                icon = Icons.Rounded.SdStorage,
                                title = stringResource(R.string.cat_external_storage),
                                subtitle = volumeSubtitle,
                            )
                        }
                        if (videos.isEmpty()) {
                            item(key = "empty_video_external") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_video_external_title),
                                    body = stringResource(R.string.empty_video_external_body),
                                    testTag = "empty_video_external_action",
                                )
                            }
                        } else {
                            items(items = videos, key = { "vext_${it.uriString}" }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    repository = repository,
                                    isFavorite = video.uriString in uiState.favoriteVideoUris,
                                    onClick = { onVideoClick(video, externalVideos, externalLabel) },
                                    onToggleFavorite = { onToggleFavoriteVideo(video.uriString) },
                                    onAddToPlaylist = { pendingAddVideoToPlaylist = video },
                                    onShowInfo = { videoForInfoDialog = video },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        VideoPlaylistNameDialog(
            title = stringResource(R.string.dialog_new_playlist),
            initialValue = "",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                onCreateVideoPlaylist(name, null)
                showCreatePlaylistDialog = false
            },
        )
    }

    playlistToRename?.let { playlist ->
        VideoPlaylistNameDialog(
            title = stringResource(R.string.dialog_rename_playlist),
            initialValue = playlist.name,
            onDismiss = { playlistToRename = null },
            onConfirm = { newName ->
                onRenameVideoPlaylist(playlist.id, newName)
                playlistToRename = null
            },
        )
    }

    playlistToDelete?.let { playlist ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            shape = RoundedCornerShape(10.dp),
            containerColor = PlayFiElevatedSurface,
            titleContentColor = PlayFiWhite,
            textContentColor = PlayFiSecondaryText,
            title = { Text(stringResource(R.string.menu_delete_playlist)) },
            text = { Text("Delete playlist \"${playlist.name}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteVideoPlaylist(playlist.id)
                        if (selectedPlaylistId == playlist.id) selectedPlaylistId = null
                        playlistToDelete = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.dialog_delete),
                        color = PlayFiOrange,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text(stringResource(R.string.dialog_cancel), color = PlayFiSecondaryText)
                }
            },
        )
    }

    pendingAddVideoToPlaylist?.let { video ->
        AddVideoToPlaylistDialog(
            video = video,
            playlists = uiState.videoPlaylists,
            onDismiss = { pendingAddVideoToPlaylist = null },
            onSelectPlaylist = { playlist ->
                onAddVideoToPlaylist(playlist.id, video.uriString)
                pendingAddVideoToPlaylist = null
            },
            onCreateAndAdd = { name ->
                onCreateVideoPlaylist(name, video.uriString)
                pendingAddVideoToPlaylist = null
            },
        )
    }

    videoForInfoDialog?.let { video ->
        AlertDialog(
            onDismissRequest = { videoForInfoDialog = null },
            shape = RoundedCornerShape(10.dp),
            containerColor = PlayFiElevatedSurface,
            titleContentColor = PlayFiWhite,
            textContentColor = PlayFiSecondaryText,
            title = { Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Duration: ${video.formattedDuration}", style = MaterialTheme.typography.bodyMedium)
                    Text("Resolution: ${video.formattedResolution}", style = MaterialTheme.typography.bodyMedium)
                    if (video.formatLabel.isNotBlank()) {
                        Text("Format: ${video.formatLabel}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("File Size: ${video.formattedSize}", style = MaterialTheme.typography.bodyMedium)
                    Text("Folder: ${video.folderPath}", style = MaterialTheme.typography.bodyMedium)
                    Text("Storage: ${video.volumeLabel}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { videoForInfoDialog = null }) {
                    Text(stringResource(R.string.cd_close), color = PlayFiOrange)
                }
            },
        )
    }
}

@Composable
private fun VideoLibraryHeader(
    totalCount: Int,
    onRefreshClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PlayFiSecondaryBlack,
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.video_library_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = PlayFiWhite,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PlayFiCardSurface,
                        border = BorderStroke(1.dp, PlayFiBorder),
                    ) {
                        Text(
                            text = totalCount.toString(),
                            style = PlayFiMonoTextStyle,
                            color = PlayFiOrange,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }

                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_library_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_refresh_library),
                        tint = PlayFiWhite,
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)
        }
    }
}

@Composable
private fun VideoLibraryRow(
    video: VideoMediaItem,
    repository: DeviceMediaRepository,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShowInfo: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("video_library_item_row"),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceMediaThumbnail(
                uriString = video.uriString,
                isVideo = true,
                repository = repository,
                shape = RoundedCornerShape(6.dp),
                contentDescription = video.title,
                placeholderIconSize = 24.dp,
                modifier = Modifier
                    .width(108.dp)
                    .height(64.dp),
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(
                        video.formattedDuration,
                        video.formattedResolution,
                        video.formatLabel,
                        video.formattedSize,
                    ).filter { it.isNotBlank() }.joinToString("  •  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_item_three_dot_menu"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = PlayFiWhite,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = PlayFiElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_play_now)) },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite, leadingIconColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (isFavorite) {
                                    stringResource(R.string.menu_remove_favorite)
                                } else {
                                    stringResource(R.string.menu_add_favorite)
                                },
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFavorite) PlayFiOrange else PlayFiWhite,
                            )
                        },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onToggleFavorite()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_add_to_playlist)) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite, leadingIconColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        },
                    )
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_remove_from_playlist)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                            },
                            colors = MenuDefaults.itemColors(textColor = PlayFiWhite, leadingIconColor = PlayFiWhite),
                            onClick = {
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_video_info)) },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite, leadingIconColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onShowInfo()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoPlaylistCardItem(
    playlist: UserPlaylist,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("video_playlist_card_item"),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(6.dp),
                color = PlayFiElevatedSurface,
                border = BorderStroke(1.dp, PlayFiBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = PlayFiOrange,
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.trackUris.size} video(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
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
                        tint = PlayFiWhite,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = PlayFiElevatedSurface,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_rename_playlist)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite, leadingIconColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_delete_playlist)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = PlayFiOrange,
                            )
                        },
                        colors = MenuDefaults.itemColors(textColor = PlayFiWhite),
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoFolderCardItem(
    group: VideoFolderGroup,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("video_folder_card_item"),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(6.dp),
                color = PlayFiElevatedSurface,
                border = BorderStroke(1.dp, PlayFiBorder),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = PlayFiOrange,
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.folderName,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${group.folderPath}  •  ${group.videoCount} video(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoStorageBannerRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayFiOrange,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun VideoDrillDownHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = PlayFiWhite,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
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

@Composable
private fun VideoPermissionCard(
    onGrantClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.perm_video_title),
                style = MaterialTheme.typography.titleSmall,
                color = PlayFiWhite,
            )
            Text(
                text = stringResource(R.string.perm_video_body),
                style = MaterialTheme.typography.bodySmall,
                color = PlayFiSecondaryText,
            )
            Button(
                onClick = onGrantClick,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PlayFiOrange,
                    contentColor = PlayFiWhite,
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("video_permission_grant_button"),
            ) {
                Text(
                    text = stringResource(R.string.perm_audio_grant),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun VideoPlaylistNameDialog(
    title: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = PlayFiElevatedSurface,
        titleContentColor = PlayFiWhite,
        textContentColor = PlayFiSecondaryText,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.playlist_create_hint), color = PlayFiSecondaryText) },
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
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
            ) {
                Text(stringResource(R.string.dialog_save), color = PlayFiOrange)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel), color = PlayFiSecondaryText)
            }
        },
    )
}

@Composable
private fun AddVideoToPlaylistDialog(
    video: VideoMediaItem,
    playlists: List<UserPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (UserPlaylist) -> Unit,
    onCreateAndAdd: (String) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = PlayFiElevatedSurface,
        titleContentColor = PlayFiWhite,
        textContentColor = PlayFiSecondaryText,
        title = { Text(stringResource(R.string.dialog_add_to_playlist)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                playlists.forEach { playlist ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .minimumInteractiveComponentSize()
                            .clickable { onSelectPlaylist(playlist) },
                        shape = RoundedCornerShape(8.dp),
                        color = PlayFiCardSurface,
                        border = BorderStroke(1.dp, PlayFiBorder),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(playlist.name, style = MaterialTheme.typography.titleSmall, color = PlayFiWhite)
                            Text(
                                "${playlist.trackUris.size}",
                                style = PlayFiMonoTextStyle,
                                color = PlayFiOrange,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.playlist_create_hint), color = PlayFiSecondaryText) },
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (newName.isNotBlank()) {
                        onCreateAndAdd(newName.trim())
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text(
                    text = if (newName.isNotBlank()) {
                        stringResource(R.string.playlist_create_button)
                    } else {
                        stringResource(R.string.cd_close)
                    },
                    color = PlayFiOrange,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel), color = PlayFiSecondaryText)
            }
        },
    )
}
