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
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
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
import com.example.core.model.AudioAlbumGroup
import com.example.core.model.AudioArtistGroup
import com.example.core.model.AudioFolderGroup
import com.example.core.model.AudioMediaItem
import com.example.core.model.AudioSortOption
import com.example.core.model.AudioStorageLocation
import com.example.core.model.UserPlaylist
import com.example.core.model.effectiveDateAddedSec
import com.example.core.model.sortAlbumGroups
import com.example.core.model.sortArtistGroups
import com.example.core.model.sortAudioItems
import com.example.core.model.sortFolderGroups
import com.example.core.model.sortUserPlaylists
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

enum class AudioLibraryCategory(val labelResId: Int) {
    ALL(R.string.cat_all),
    RECENT_AUDIOS(R.string.cat_recent),
    ALBUMS(R.string.cat_albums),
    ARTISTS(R.string.cat_artists),
    PLAYLISTS(R.string.cat_playlists),
    FOLDERS(R.string.cat_folders),
    FAVORITES(R.string.cat_favorites),
    INTERNAL_STORAGE(R.string.cat_internal_storage),
    EXTERNAL_STORAGE(R.string.cat_external_storage),
}

@Composable
fun AudioLibraryScreen(
    uiState: PlayFiLibraryUiState,
    repository: DeviceMediaRepository,
    onAudioClick: (audio: AudioMediaItem, queue: List<AudioMediaItem>, queueLabel: String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCreatePlaylist: (name: String, initialTrackUri: String?) -> Unit,
    onRenamePlaylist: (playlistId: String, newName: String) -> Unit,
    onDeletePlaylist: (playlistId: String) -> Unit,
    onAddTrackToPlaylist: (playlistId: String, trackUri: String) -> Unit,
    onRemoveTrackFromPlaylist: (playlistId: String, trackUri: String) -> Unit,
    onRefreshLibrary: () -> Unit,
    onPermissionGranted: () -> Unit,
    onSortOptionSelected: (AudioLibraryCategory, AudioSortOption) -> Unit = { _, _ -> },
    onConsumePendingCategory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.any { it }) {
            onPermissionGranted()
        }
    }

    var selectedCategoryName by rememberSaveable {
        mutableStateOf(AudioLibraryCategory.ALL.name)
    }
    val selectedCategory = remember(selectedCategoryName) {
        AudioLibraryCategory.entries.firstOrNull { it.name == selectedCategoryName }
            ?: AudioLibraryCategory.ALL
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedAlbumKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedArtistName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedFolderPath by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.pendingAudioLibraryCategory) {
        val pending = uiState.pendingAudioLibraryCategory
        if (pending != null) {
            selectedCategoryName = pending.name
            searchQuery = ""
            selectedAlbumKey = null
            selectedArtistName = null
            selectedFolderPath = null
            selectedPlaylistId = null
            onConsumePendingCategory()
        }
    }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingAddTrackToPlaylist by remember { mutableStateOf<AudioMediaItem?>(null) }
    var playlistToRename by remember { mutableStateOf<UserPlaylist?>(null) }
    var playlistToDelete by remember { mutableStateOf<UserPlaylist?>(null) }
    var trackForInfoDialog by remember { mutableStateOf<AudioMediaItem?>(null) }

    val listState = rememberLazyListState()

    // Handle back button when drilled into an album, artist, folder, or playlist
    BackHandler(
        enabled = (selectedCategory == AudioLibraryCategory.ALBUMS && selectedAlbumKey != null) ||
            (selectedCategory == AudioLibraryCategory.ARTISTS && selectedArtistName != null) ||
            (selectedCategory == AudioLibraryCategory.FOLDERS && selectedFolderPath != null) ||
            (selectedCategory == AudioLibraryCategory.PLAYLISTS && selectedPlaylistId != null),
    ) {
        when (selectedCategory) {
            AudioLibraryCategory.ALBUMS -> selectedAlbumKey = null
            AudioLibraryCategory.ARTISTS -> selectedArtistName = null
            AudioLibraryCategory.FOLDERS -> selectedFolderPath = null
            AudioLibraryCategory.PLAYLISTS -> selectedPlaylistId = null
            else -> Unit
        }
    }

    val currentSort = uiState.sortOptionForCategory(selectedCategory.name)

    LaunchedEffect(
        selectedCategoryName,
        selectedAlbumKey,
        selectedArtistName,
        selectedFolderPath,
        selectedPlaylistId,
        currentSort,
    ) {
        listState.scrollToItem(0)
    }

    val allAudiosSorted = remember(uiState.allAudios, currentSort) {
        sortAudioItems(uiState.allAudios, currentSort)
    }
    val recentAudiosSorted = remember(uiState.allAudios) {
        uiState.allAudios.sortedWith(
            compareByDescending<AudioMediaItem> { it.recentTimestampSec }
                .thenBy { it.title.lowercase() },
        )
    }
    val albumGroups = remember(uiState.allAudios, currentSort) {
        val rawGroups = uiState.allAudios
            .groupBy { audio ->
                if (audio.albumId > 0L) "id_${audio.albumId}" else "name_${audio.album.lowercase()}"
            }
            .map { (key, items) ->
                val sortedForDisplay = sortAudioItems(items, AudioSortOption.NAME_ASC)
                val first = sortedForDisplay.first()
                val primaryArtist = sortedForDisplay
                    .map { it.artist }
                    .firstOrNull { artist ->
                        val norm = artist.trim().lowercase()
                        norm.isNotEmpty() && norm != "<unknown>" && norm != "unknown artist"
                    } ?: first.artist
                val artUri = sortedForDisplay.firstNotNullOfOrNull { it.albumArtUriString }
                val dates = sortedForDisplay.map { it.effectiveDateAddedSec() }.filter { it > 0L }
                AudioAlbumGroup(
                    albumKey = key,
                    albumName = first.album,
                    artistName = primaryArtist,
                    albumArtUriString = artUri,
                    fallbackAudioUri = first.uriString,
                    trackCount = items.size,
                    totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                    latestDateAddedSec = dates.maxOrNull() ?: 0L,
                    earliestDateAddedSec = dates.minOrNull() ?: 0L,
                )
            }
        sortAlbumGroups(rawGroups, currentSort)
    }
    val artistGroups = remember(uiState.allAudios, currentSort) {
        val rawGroups = uiState.allAudios
            .groupBy { it.artist.ifBlank { "Unknown Artist" } }
            .map { (artistName, items) ->
                val sortedForDisplay = sortAudioItems(items, AudioSortOption.NAME_ASC)
                val distinctAlbums = items.map {
                    if (it.albumId > 0L) it.albumId.toString() else it.album.lowercase()
                }.distinct().size
                val artUri = sortedForDisplay.firstNotNullOfOrNull { it.albumArtUriString }
                val dates = sortedForDisplay.map { it.effectiveDateAddedSec() }.filter { it > 0L }
                AudioArtistGroup(
                    artistName = artistName,
                    albumCount = distinctAlbums,
                    trackCount = items.size,
                    artworkUriString = artUri,
                    fallbackAudioUri = sortedForDisplay.first().uriString,
                    totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                    latestDateAddedSec = dates.maxOrNull() ?: 0L,
                    earliestDateAddedSec = dates.minOrNull() ?: 0L,
                )
            }
        sortArtistGroups(rawGroups, currentSort)
    }
    val favoriteAudios = remember(uiState.allAudios, uiState.favoriteUris, currentSort) {
        sortAudioItems(
            uiState.allAudios.filter { it.uriString in uiState.favoriteUris },
            currentSort,
        )
    }
    val folderGroups = remember(uiState.allAudios, currentSort) {
        val rawGroups = uiState.allAudios.groupBy { it.folderPath }.map { (path, items) ->
            val sortedForDisplay = sortAudioItems(items, AudioSortOption.NAME_ASC)
            val primaryArtist = sortedForDisplay
                .map { it.artist }
                .firstOrNull { artist ->
                    val norm = artist.trim().lowercase()
                    norm.isNotEmpty() && norm != "<unknown>" && norm != "unknown artist"
                } ?: sortedForDisplay.first().artist
            val dates = sortedForDisplay.map { it.effectiveDateAddedSec() }.filter { it > 0L }
            AudioFolderGroup(
                folderPath = path,
                folderName = sortedForDisplay.first().folderName,
                storageLocation = sortedForDisplay.first().storageLocation,
                trackCount = items.size,
                artistName = primaryArtist,
                totalDurationMs = items.sumOf { it.durationMs.coerceAtLeast(0L) },
                latestDateAddedSec = dates.maxOrNull() ?: 0L,
                earliestDateAddedSec = dates.minOrNull() ?: 0L,
            )
        }
        sortFolderGroups(rawGroups, currentSort)
    }
    val internalAudios = remember(uiState.allAudios, currentSort) {
        sortAudioItems(
            uiState.allAudios.filter { it.storageLocation == AudioStorageLocation.INTERNAL },
            currentSort,
        )
    }
    val externalAudios = remember(uiState.allAudios, currentSort) {
        sortAudioItems(
            uiState.allAudios.filter { it.storageLocation == AudioStorageLocation.EXTERNAL },
            currentSort,
        )
    }

    val combinedPlaylists = remember(uiState.playlists, uiState.devicePlaylists, uiState.allAudios, currentSort) {
        val audiosByUri = uiState.allAudios.associateBy { it.uriString }
        sortUserPlaylists(
            playlists = uiState.playlists + uiState.devicePlaylists,
            audiosByUri = audiosByUri,
            option = currentSort,
        )
    }
    val selectedPlaylist = remember(combinedPlaylists, selectedPlaylistId) {
        selectedPlaylistId?.let { id -> combinedPlaylists.firstOrNull { it.id == id } }
    }
    val isRecentContext = selectedCategory == AudioLibraryCategory.RECENT_AUDIOS ||
        (selectedCategory == AudioLibraryCategory.PLAYLISTS && selectedPlaylist?.id == "smart_recently_added")

    fun filterTracks(source: List<AudioMediaItem>): List<AudioMediaItem> {
        val q = searchQuery.trim()
        return if (q.isEmpty()) {
            source
        } else {
            source.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.artist.contains(q, ignoreCase = true) ||
                    it.album.contains(q, ignoreCase = true)
            }
        }
    }

    val allLabel = stringResource(R.string.cat_all)
    val recentLabel = stringResource(R.string.cat_recent)
    val favoritesLabel = stringResource(R.string.cat_favorites)
    val internalLabel = stringResource(R.string.cat_internal_storage)
    val externalLabel = stringResource(R.string.cat_external_storage)

    Column(modifier = modifier.fillMaxSize()) {
        AudioLibraryHeader(
            totalCount = uiState.allAudios.size,
            onRefreshClick = onRefreshLibrary,
        )

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .testTag("audio_library_categories_row"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = AudioLibraryCategory.entries,
                key = { it.name },
            ) { category ->
                val isSelected = category == selectedCategory
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        selectedCategoryName = category.name
                        if (category != AudioLibraryCategory.ALBUMS) selectedAlbumKey = null
                        if (category != AudioLibraryCategory.ARTISTS) selectedArtistName = null
                        if (category != AudioLibraryCategory.FOLDERS) selectedFolderPath = null
                        if (category != AudioLibraryCategory.PLAYLISTS) selectedPlaylistId = null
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
                    modifier = Modifier.testTag("audio_cat_${category.name.lowercase()}"),
                )
            }
        }

        if (!isRecentContext) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.TopCenter,
            ) {
                AudioSortControlBar(
                    selectedOption = currentSort,
                    onOptionSelected = { option ->
                        onSortOptionSelected(selectedCategory, option)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 2.dp),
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
                    .testTag("audio_library_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!uiState.hasAudioPermission) {
                    item(key = "audio_permission_card") {
                        AudioPermissionCard(
                            onGrantClick = {
                                audioPermissionLauncher.launch(MediaPermissions.getAudioPermissions())
                            },
                        )
                    }
                }

                if (uiState.allAudios.isNotEmpty()) {
                    item(key = "audio_search_field") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.search_audio_hint),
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
                                .testTag("audio_library_search"),
                        )
                    }
                }

                when (selectedCategory) {
                    AudioLibraryCategory.ALL -> {
                        val tracks = filterTracks(allAudiosSorted)
                        if (tracks.isEmpty()) {
                            item(key = "empty_all_audios") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_all_audio_title),
                                    body = stringResource(R.string.empty_all_audio_body),
                                    testTag = "empty_all_audio_action",
                                )
                            }
                        } else {
                            items(items = tracks, key = { "all_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, allAudiosSorted, allLabel) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        }
                    }

                    AudioLibraryCategory.RECENT_AUDIOS -> {
                        val tracks = filterTracks(recentAudiosSorted)
                        if (tracks.isEmpty()) {
                            item(key = "empty_recent_audios") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_recent_played_title),
                                    body = stringResource(R.string.empty_recent_played_body),
                                    testTag = "empty_recent_audio_action",
                                )
                            }
                        } else {
                            items(items = tracks, key = { "rec_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, recentAudiosSorted, recentLabel) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        }
                    }

                    AudioLibraryCategory.ALBUMS -> {
                        val activeAlbum = selectedAlbumKey?.let { key ->
                            albumGroups.firstOrNull { it.albumKey == key }
                        }
                        if (activeAlbum != null) {
                            val albumTracksRaw = sortAudioItems(
                                uiState.allAudios.filter { audio ->
                                    val key = if (audio.albumId > 0L) "id_${audio.albumId}" else "name_${audio.album.lowercase()}"
                                    key == activeAlbum.albumKey
                                },
                                currentSort,
                            )
                            val albumTracks = filterTracks(albumTracksRaw)
                            item(key = "album_drill_header") {
                                DrillDownHeader(
                                    title = activeAlbum.albumName,
                                    subtitle = "${activeAlbum.artistName}  •  ${albumTracksRaw.size} track(s)",
                                    onBack = { selectedAlbumKey = null },
                                )
                            }
                            items(items = albumTracks, key = { "alb_${activeAlbum.albumKey}_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, albumTracksRaw, activeAlbum.albumName) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        } else {
                            val filteredAlbums = searchQuery.trim().let { q ->
                                if (q.isEmpty()) albumGroups else albumGroups.filter {
                                    it.albumName.contains(q, ignoreCase = true) ||
                                        it.artistName.contains(q, ignoreCase = true)
                                }
                            }
                            if (filteredAlbums.isEmpty()) {
                                item(key = "empty_albums") {
                                    MinimalMediaEmptyCard(
                                        title = stringResource(R.string.empty_albums_title),
                                        body = stringResource(R.string.empty_albums_body),
                                        testTag = "empty_albums_action",
                                    )
                                }
                            } else {
                                items(items = filteredAlbums, key = { "album_${it.albumKey}" }) { group ->
                                    AlbumCardItem(
                                        group = group,
                                        repository = repository,
                                        onClick = { selectedAlbumKey = group.albumKey },
                                    )
                                }
                            }
                        }
                    }

                    AudioLibraryCategory.ARTISTS -> {
                        val activeArtist = selectedArtistName?.let { name ->
                            artistGroups.firstOrNull { it.artistName == name }
                        }
                        if (activeArtist != null) {
                            val artistTracksRaw = sortAudioItems(
                                uiState.allAudios.filter {
                                    it.artist.ifBlank { "Unknown Artist" } == activeArtist.artistName
                                },
                                currentSort,
                            )
                            val artistTracks = filterTracks(artistTracksRaw)
                            item(key = "artist_drill_header") {
                                DrillDownHeader(
                                    title = activeArtist.artistName,
                                    subtitle = "${activeArtist.albumCount} album(s)  •  ${artistTracksRaw.size} track(s)",
                                    onBack = { selectedArtistName = null },
                                )
                            }
                            items(items = artistTracks, key = { "art_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, artistTracksRaw, activeArtist.artistName) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        } else {
                            val filteredArtists = searchQuery.trim().let { q ->
                                if (q.isEmpty()) artistGroups else artistGroups.filter {
                                    it.artistName.contains(q, ignoreCase = true)
                                }
                            }
                            if (filteredArtists.isEmpty()) {
                                item(key = "empty_artists") {
                                    MinimalMediaEmptyCard(
                                        title = stringResource(R.string.empty_artists_title),
                                        body = stringResource(R.string.empty_artists_body),
                                        testTag = "empty_artists_action",
                                    )
                                }
                            } else {
                                items(items = filteredArtists, key = { "artist_${it.artistName}" }) { group ->
                                    ArtistCardItem(
                                        group = group,
                                        repository = repository,
                                        onClick = { selectedArtistName = group.artistName },
                                    )
                                }
                            }
                        }
                    }

                    AudioLibraryCategory.PLAYLISTS -> {
                        if (selectedPlaylist != null) {
                            val resolvedPlaylistTracks = selectedPlaylist.trackUris
                                .distinct()
                                .mapNotNull { uri -> uiState.allAudios.firstOrNull { it.uriString == uri } }
                                .distinctBy { it.uriString }
                            val playlistTracksRaw = if (selectedPlaylist.id == "smart_recently_added") {
                                resolvedPlaylistTracks
                            } else {
                                sortAudioItems(resolvedPlaylistTracks, currentSort)
                            }
                            item(key = "playlist_drill_header") {
                                DrillDownHeader(
                                    title = selectedPlaylist.name,
                                    subtitle = "${playlistTracksRaw.size} track(s)",
                                    onBack = { selectedPlaylistId = null },
                                )
                            }
                            val playlistTracks = filterTracks(playlistTracksRaw)
                            if (playlistTracks.isEmpty()) {
                                item(key = "empty_playlist_tracks") {
                                    MinimalMediaEmptyCard(
                                        title = selectedPlaylist.name,
                                        body = stringResource(R.string.playlist_empty_saved),
                                        testTag = "empty_playlist_tracks_action",
                                    )
                                }
                            } else {
                                items(items = playlistTracks, key = { "pl_${selectedPlaylist.id}_${it.uriString}" }) { audio ->
                                    AudioLibraryTrackRow(
                                        audio = audio,
                                        repository = repository,
                                        isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                        isFavorite = audio.uriString in uiState.favoriteUris,
                                        onClick = { onAudioClick(audio, playlistTracksRaw, selectedPlaylist.name) },
                                        onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                        onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                        onRemoveFromPlaylist = if (selectedPlaylist.isReadOnly) {
                                            null
                                        } else {
                                            { onRemoveTrackFromPlaylist(selectedPlaylist.id, audio.uriString) }
                                        },
                                        onShowInfo = { trackForInfoDialog = audio },
                                    )
                                }
                            }
                        } else {
                            item(key = "create_playlist_bar") {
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
                                        .testTag("audio_lib_create_playlist_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = PlayFiOrange)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.dialog_new_playlist),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }

                            if (combinedPlaylists.isEmpty()) {
                                item(key = "empty_playlists") {
                                    MinimalMediaEmptyCard(
                                        title = stringResource(R.string.empty_playlists_title),
                                        body = stringResource(R.string.empty_playlists_body),
                                        actionLabel = stringResource(R.string.dialog_new_playlist),
                                        onActionClick = { showCreatePlaylistDialog = true },
                                        testTag = "empty_playlists_create_action",
                                    )
                                }
                            } else {
                                items(items = combinedPlaylists, key = { "pl_card_${it.id}" }) { playlist ->
                                    PlaylistCardItem(
                                        playlist = playlist,
                                        onClick = { selectedPlaylistId = playlist.id },
                                        onRename = { playlistToRename = playlist },
                                        onDelete = { playlistToDelete = playlist },
                                    )
                                }
                            }
                        }
                    }

                    AudioLibraryCategory.FOLDERS -> {
                        val activeFolder = selectedFolderPath
                        if (activeFolder != null) {
                            val folderTracksRaw = sortAudioItems(
                                uiState.allAudios.filter { it.folderPath == activeFolder },
                                currentSort,
                            )
                            val folderTracks = filterTracks(folderTracksRaw)
                            val folderTitle = folderTracksRaw.firstOrNull()?.folderName
                                ?: activeFolder.substringAfterLast('/')
                            item(key = "folder_drill_header") {
                                DrillDownHeader(
                                    title = folderTitle,
                                    subtitle = activeFolder,
                                    onBack = { selectedFolderPath = null },
                                )
                            }
                            items(items = folderTracks, key = { "fld_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, folderTracksRaw, folderTitle) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        } else if (folderGroups.isEmpty()) {
                            item(key = "empty_folders") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_folders_title),
                                    body = stringResource(R.string.empty_folders_body),
                                    testTag = "empty_folders_scan_action",
                                )
                            }
                        } else {
                            items(items = folderGroups, key = { "folder_${it.folderPath}" }) { group ->
                                FolderCardItem(
                                    group = group,
                                    onClick = { selectedFolderPath = group.folderPath },
                                )
                            }
                        }
                    }

                    AudioLibraryCategory.FAVORITES -> {
                        val tracks = filterTracks(favoriteAudios)
                        if (tracks.isEmpty()) {
                            item(key = "empty_favorites") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_favorites_title),
                                    body = stringResource(R.string.empty_favorites_body),
                                    testTag = "empty_favorites_action",
                                )
                            }
                        } else {
                            items(items = tracks, key = { "fav_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = true,
                                    onClick = { onAudioClick(audio, favoriteAudios, favoritesLabel) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        }
                    }

                    AudioLibraryCategory.INTERNAL_STORAGE -> {
                        val tracks = filterTracks(internalAudios)
                        item(key = "internal_storage_banner") {
                            StorageBannerRow(
                                icon = Icons.Rounded.PhoneAndroid,
                                title = stringResource(R.string.cat_internal_storage),
                                subtitle = "${internalAudios.size} audio file(s)",
                            )
                        }
                        if (tracks.isEmpty()) {
                            item(key = "empty_internal_storage") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_internal_title),
                                    body = stringResource(R.string.empty_internal_body),
                                    testTag = "empty_internal_action",
                                )
                            }
                        } else {
                            items(items = tracks, key = { "int_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, internalAudios, internalLabel) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        }
                    }

                    AudioLibraryCategory.EXTERNAL_STORAGE -> {
                        val tracks = filterTracks(externalAudios)
                        val volumeSubtitle = if (uiState.externalVolumeLabels.isNotEmpty()) {
                            uiState.externalVolumeLabels.joinToString(", ")
                        } else {
                            "${externalAudios.size} external file(s)"
                        }
                        item(key = "external_storage_banner") {
                            StorageBannerRow(
                                icon = Icons.Rounded.SdStorage,
                                title = stringResource(R.string.cat_external_storage),
                                subtitle = volumeSubtitle,
                            )
                        }
                        if (tracks.isEmpty()) {
                            item(key = "empty_external_storage") {
                                MinimalMediaEmptyCard(
                                    title = stringResource(R.string.empty_external_title),
                                    body = stringResource(R.string.empty_external_body),
                                    testTag = "empty_external_action",
                                )
                            }
                        } else {
                            items(items = tracks, key = { "ext_${it.uriString}" }) { audio ->
                                AudioLibraryTrackRow(
                                    audio = audio,
                                    repository = repository,
                                    isPlaying = uiState.activeAudio?.uriString == audio.uriString && uiState.isAudioPlaying,
                                    isFavorite = audio.uriString in uiState.favoriteUris,
                                    onClick = { onAudioClick(audio, externalAudios, externalLabel) },
                                    onToggleFavorite = { onToggleFavorite(audio.uriString) },
                                    onAddToPlaylist = { pendingAddTrackToPlaylist = audio },
                                    onShowInfo = { trackForInfoDialog = audio },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        PlaylistNameDialog(
            title = stringResource(R.string.dialog_new_playlist),
            initialValue = "",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                onCreatePlaylist(name, null)
                showCreatePlaylistDialog = false
            },
        )
    }

    playlistToRename?.let { playlist ->
        PlaylistNameDialog(
            title = stringResource(R.string.dialog_rename_playlist),
            initialValue = playlist.name,
            onDismiss = { playlistToRename = null },
            onConfirm = { newName ->
                onRenamePlaylist(playlist.id, newName)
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
                        onDeletePlaylist(playlist.id)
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
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        color = PlayFiSecondaryText,
                    )
                }
            },
        )
    }

    pendingAddTrackToPlaylist?.let { track ->
        AddTrackToPlaylistDialog(
            track = track,
            playlists = uiState.playlists,
            onDismiss = { pendingAddTrackToPlaylist = null },
            onSelectPlaylist = { playlist ->
                onAddTrackToPlaylist(playlist.id, track.uriString)
                pendingAddTrackToPlaylist = null
            },
            onCreateAndAdd = { name ->
                onCreatePlaylist(name, track.uriString)
                pendingAddTrackToPlaylist = null
            },
        )
    }

    trackForInfoDialog?.let { track ->
        AlertDialog(
            onDismissRequest = { trackForInfoDialog = null },
            shape = RoundedCornerShape(10.dp),
            containerColor = PlayFiElevatedSurface,
            titleContentColor = PlayFiWhite,
            textContentColor = PlayFiSecondaryText,
            title = { Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Artist: ${track.artist}", style = MaterialTheme.typography.bodyMedium)
                    Text("Album: ${track.album}", style = MaterialTheme.typography.bodyMedium)
                    Text("Duration: ${track.formattedDuration}", style = MaterialTheme.typography.bodyMedium)
                    if (track.formatLabel.isNotBlank()) {
                        Text("Format: ${track.formatLabel}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Folder: ${track.folderPath}", style = MaterialTheme.typography.bodyMedium)
                    Text("Storage: ${track.volumeLabel}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForInfoDialog = null }) {
                    Text(stringResource(R.string.cd_close), color = PlayFiOrange)
                }
            },
        )
    }
}

private fun AudioSortOption.labelResId(): Int = when (this) {
    AudioSortOption.NAME_ASC -> R.string.sort_name_asc
    AudioSortOption.NAME_DESC -> R.string.sort_name_desc
    AudioSortOption.DATE_ADDED_DESC -> R.string.sort_date_newest
    AudioSortOption.DATE_ADDED_ASC -> R.string.sort_date_oldest
    AudioSortOption.DURATION_ASC -> R.string.sort_duration_shortest
    AudioSortOption.DURATION_DESC -> R.string.sort_duration_longest
    AudioSortOption.ARTIST_ASC -> R.string.sort_artist_asc
    AudioSortOption.ARTIST_DESC -> R.string.sort_artist_desc
}

@Composable
private fun AudioSortControlBar(
    selectedOption: AudioSortOption,
    onOptionSelected: (AudioSortOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.testTag("audio_sort_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.sort_label),
            style = MaterialTheme.typography.labelMedium,
            color = PlayFiSecondaryText,
        )

        Box {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .minimumInteractiveComponentSize()
                    .clickable { menuExpanded = true }
                    .testTag("audio_sort_button"),
                shape = RoundedCornerShape(8.dp),
                color = PlayFiCardSurface,
                border = BorderStroke(1.dp, PlayFiBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                        contentDescription = stringResource(R.string.sort_cd),
                        tint = PlayFiOrange,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(selectedOption.labelResId()),
                        style = MaterialTheme.typography.labelLarge,
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("audio_sort_current_label"),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        tint = PlayFiSecondaryText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = PlayFiElevatedSurface,
                modifier = Modifier.testTag("audio_sort_menu"),
            ) {
                AudioSortOption.entries.forEach { option ->
                    val isSelected = option == selectedOption
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(option.labelResId()),
                                color = if (isSelected) PlayFiOrange else PlayFiWhite,
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PlayFiOrange,
                                )
                            }
                        } else {
                            null
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = if (isSelected) PlayFiOrange else PlayFiWhite,
                            trailingIconColor = PlayFiOrange,
                        ),
                        onClick = {
                            menuExpanded = false
                            onOptionSelected(option)
                        },
                        modifier = Modifier.testTag("audio_sort_option_${option.name.lowercase()}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioLibraryHeader(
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
                        text = stringResource(R.string.audio_library_title),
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
                        .testTag("audio_library_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.drawer_refresh),
                        tint = PlayFiWhite,
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)
        }
    }
}

@Composable
private fun AudioLibraryTrackRow(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    isPlaying: Boolean,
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
            .testTag("audio_library_track_row"),
        shape = RoundedCornerShape(8.dp),
        color = if (isPlaying) PlayFiElevatedSurface else PlayFiCardSurface,
        border = BorderStroke(
            width = if (isPlaying) 1.5.dp else 1.dp,
            color = if (isPlaying) PlayFiOrange else PlayFiBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceMediaThumbnail(
                uriString = audio.uriString,
                isVideo = false,
                repository = repository,
                albumArtUriString = audio.albumArtUriString,
                shape = RoundedCornerShape(6.dp),
                contentDescription = audio.title,
                placeholderIconSize = 22.dp,
                modifier = Modifier.size(56.dp),
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = audio.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isPlaying) PlayFiOrange else PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = audio.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(audio.formattedDuration, audio.formatLabel)
                        .filter { it.isNotBlank() }
                        .joinToString("  •  "),
                    style = PlayFiMonoTextStyle,
                    color = if (isPlaying) PlayFiOrange else PlayFiSecondaryText,
                )
            }

            if (isPlaying) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.badge_playing),
                    tint = PlayFiOrange,
                    modifier = Modifier.size(20.dp),
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_item_three_dot_menu"),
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
                        text = { Text(stringResource(R.string.menu_track_info)) },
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
private fun PlaylistCardItem(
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
            .testTag("playlist_card_item"),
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
                    text = "${playlist.trackUris.size} track(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                )
            }
            if (!playlist.isReadOnly) {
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
}

@Composable
private fun AlbumCardItem(
    group: AudioAlbumGroup,
    repository: DeviceMediaRepository,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("album_card_item"),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceMediaThumbnail(
                uriString = group.fallbackAudioUri,
                isVideo = false,
                repository = repository,
                albumArtUriString = group.albumArtUriString,
                shape = RoundedCornerShape(6.dp),
                contentDescription = group.albumName,
                placeholderIconSize = 22.dp,
                modifier = Modifier.size(52.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.albumName,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${group.artistName}  •  ${group.trackCount} track(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.Album,
                contentDescription = null,
                tint = PlayFiSecondaryText,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ArtistCardItem(
    group: AudioArtistGroup,
    repository: DeviceMediaRepository,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("artist_card_item"),
        shape = RoundedCornerShape(8.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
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
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = PlayFiOrange,
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.artistName,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayFiWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${group.albumCount} album(s)  •  ${group.trackCount} track(s)",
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
private fun FolderCardItem(
    group: AudioFolderGroup,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag("folder_card_item"),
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
                    text = "${group.folderPath}  •  ${group.trackCount} track(s)",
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
private fun StorageBannerRow(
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
private fun DrillDownHeader(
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
private fun AudioPermissionCard(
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
                text = stringResource(R.string.perm_audio_title),
                style = MaterialTheme.typography.titleSmall,
                color = PlayFiWhite,
            )
            Text(
                text = stringResource(R.string.perm_audio_body),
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
                    .testTag("audio_permission_grant_button"),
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
private fun PlaylistNameDialog(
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
private fun AddTrackToPlaylistDialog(
    track: AudioMediaItem,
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
                    text = track.title,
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
