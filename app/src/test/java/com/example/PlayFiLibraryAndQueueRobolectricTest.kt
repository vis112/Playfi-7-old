package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioMediaItem
import com.example.core.model.AudioSortOption
import com.example.core.model.RepeatMode
import com.example.core.model.sortAudioItems
import com.example.core.permission.MediaPermissions
import com.example.feature.home.PlayFiLibraryViewModel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiLibraryAndQueueRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        DynamicMediaStoreProvider.resetToDefaults()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("last_played_map", SEEDED_LAST_PLAYED_MAP)
            .commit()

        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    private fun launchMainActivity(): Pair<ActivityScenario<MainActivity>, PlayFiLibraryViewModel> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("playfi_fixed_bottom_nav").fetchSemanticsNodes().isNotEmpty()
        }
        lateinit var vm: PlayFiLibraryViewModel
        scenario.onActivity { activity ->
            vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            vm.getApplication<Application>().applicationContext
                .getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .putString("last_played_map", SEEDED_LAST_PLAYED_MAP)
                .commit()
            vm.checkPermissions(refreshOnReturn = true)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            val state = vm.uiState.value
            state.hasLoadedOnce && state.allAudios.size == 6 && state.allVideos.size == 4
        }
        composeRule.waitForIdle()
        return scenario to vm
    }

    @Test
    fun `libraries open directly on All and populate Recent Albums Artists Playlists and Folders automatically`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_cat_all").assertIsSelected()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Solar Drift"))
            composeRule.onNodeWithText("Solar Drift").assertIsDisplayed()

            assertTrue(vm.uiState.value.devicePlaylists.any { it.name == "Recently Added" })
            assertTrue(vm.uiState.value.devicePlaylists.any { it.name == "Device Synth Mix" })

            composeRule.onNodeWithTag("audio_cat_recent_audios").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_cat_albums").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Neon Horizons"))
            composeRule.onNodeWithText("Neon Horizons").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_cat_artists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Neon Sky"))
            composeRule.onNodeWithText("Neon Sky").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_playlists"))
            composeRule.onNodeWithTag("audio_cat_playlists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Device Synth Mix"))
            composeRule.onNodeWithText("Device Synth Mix").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_cat_all").assertIsSelected()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()
        }
    }

    @Test
    fun `library refreshes automatically when new audio and video media are added to MediaStore`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Echoes New").assertDoesNotExist()

            DynamicMediaStoreProvider.addExtraAudio(
                id = 99L,
                title = "Aurora Echoes New",
                artist = "Nova Pulse",
                album = "Future Waves",
                dateModified = 1_800_000_000L,
            )
            DynamicMediaStoreProvider.addExtraVideo(
                id = 99L,
                title = "Fresh Drone Footage",
                dateModified = 1_800_000_000L,
            )
            vm.getApplication<Application>().contentResolver
                .notifyChange(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null)

            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
                vm.uiState.value.allAudios.any { it.title == "Aurora Echoes New" } &&
                    vm.uiState.value.allVideos.any { it.title == "Fresh Drone Footage" }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Aurora Echoes New"))
            composeRule.onNodeWithText("Aurora Echoes New").assertIsDisplayed()
        }
    }

    @Test
    fun `next and previous navigate sequentially through selected library album and playlist queues`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Midnight Horizon").performClick()
            composeRule.waitForIdle()

            assertEquals("Midnight Horizon", vm.uiState.value.activeAudio?.title)
            assertEquals(6, vm.uiState.value.playbackQueue.size)

            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("SD Card Symphony", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Solar Drift", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("audio_player_previous_button").performClick()
            composeRule.waitForIdle()
            assertEquals("SD Card Symphony", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_cat_albums").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Neon Horizons"))
            composeRule.onNodeWithText("Neon Horizons").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Violet Echo"))
            composeRule.onNodeWithText("Violet Echo").performClick()
            composeRule.waitForIdle()

            assertEquals("Violet Echo", vm.uiState.value.activeAudio?.title)
            assertEquals("Neon Horizons", vm.uiState.value.queueLabel)
            assertEquals(2, vm.uiState.value.playbackQueue.size)

            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Violet Echo", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_playlists"))
            composeRule.onNodeWithTag("audio_cat_playlists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Device Synth Mix"))
            composeRule.onNodeWithText("Device Synth Mix").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasTestTag("audio_library_track_row"))
            composeRule.onAllNodesWithTag("audio_library_track_row").onFirst().performClick()
            composeRule.waitForIdle()

            assertEquals("Device Synth Mix", vm.uiState.value.queueLabel)
            assertEquals(listOf("Night Drive", "Violet Echo"), vm.uiState.value.playbackQueue.map { it.title })
        }
    }

    @Test
    fun `shuffle repeat mode and AudioFX work cleanly with queue playback`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            val allAudios = vm.uiState.value.allAudios
            vm.onAudioSelected(
                audio = allAudios.first(),
                forceRestart = true,
                queue = allAudios,
                queueLabel = "All",
            )
            assertFalse(vm.uiState.value.isShuffleEnabled)
            assertEquals(RepeatMode.OFF, vm.uiState.value.repeatMode)

            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_shuffle_button").performClick()
            composeRule.waitForIdle()

            assertTrue(vm.uiState.value.isShuffleEnabled)
            assertEquals(allAudios.first().uriString, vm.uiState.value.playbackQueue.first().uriString)
            assertEquals(allAudios.map { it.uriString }.toSet(), vm.uiState.value.playbackQueue.map { it.uriString }.toSet())

            composeRule.onNodeWithTag("audio_player_shuffle_button").performClick()
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.isShuffleEnabled)
            assertEquals(allAudios.map { it.uriString }, vm.uiState.value.playbackQueue.map { it.uriString })

            composeRule.onNodeWithTag("audio_player_repeat_button").performClick()
            composeRule.waitForIdle()
            assertEquals(RepeatMode.ALL, vm.uiState.value.repeatMode)

            composeRule.onNodeWithTag("audio_player_repeat_button").performClick()
            composeRule.waitForIdle()
            assertEquals(RepeatMode.ONE, vm.uiState.value.repeatMode)

            composeRule.onNodeWithTag("audio_player_repeat_button").performClick()
            composeRule.waitForIdle()
            assertEquals(RepeatMode.OFF, vm.uiState.value.repeatMode)

            vm.selectAudioFxPreset(AudioFxPreset.BASS_BOOST)
            vm.setBassBoostStrength(750)
            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals(AudioFxPreset.BASS_BOOST, vm.uiState.value.audioFxPreset)
            assertEquals(750, vm.uiState.value.audioFxSettings.bassBoostStrength)
            assertNotNull(vm.uiState.value.activeAudio)
        }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `android 10 uses READ_EXTERNAL_STORAGE and shows permission cards when denied`() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertArrayEquals(
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaPermissions.getAudioPermissions(),
        )
        assertArrayEquals(
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            MediaPermissions.getVideoPermissions(),
        )
        assertFalse(MediaPermissions.hasAudioPermission(app))
        assertFalse(MediaPermissions.hasVideoPermission(app))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("playfi_fixed_bottom_nav").fetchSemanticsNodes().isNotEmpty()
            }
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_permission_grant_button").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_permission_grant_button").assertIsDisplayed()

            shadowOf(app).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
            scenario.onActivity {
                vm.checkPermissions(refreshOnReturn = true)
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasAudioPermission && vm.uiState.value.hasVideoPermission
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_permission_grant_button").assertDoesNotExist()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()
        }
    }

    @Test
    fun `track completion obeys repeat modes guards stale URIs and prevents duplicate queues`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            val allAudios = vm.uiState.value.allAudios
            assertEquals(
                listOf(
                    "Midnight Horizon",
                    "Night Drive",
                    "SD Card Symphony",
                    "Solar Drift",
                    "Studio Session",
                    "Violet Echo",
                ),
                allAudios.map { it.title },
            )
            assertFalse(vm.uiState.value.isShuffleEnabled)
            assertEquals(RepeatMode.OFF, vm.uiState.value.repeatMode)

            // Passing a queue containing duplicate entries deduplicates cleanly
            val duplicatedQueue = listOf(allAudios[0], allAudios[1], allAudios[0], allAudios[2])
            vm.onAudioSelected(
                audio = allAudios[0],
                forceRestart = true,
                queue = duplicatedQueue,
                queueLabel = "Dedup Test",
            )
            assertEquals(3, vm.uiState.value.playbackQueue.size)
            assertEquals(listOf("Midnight Horizon", "Night Drive", "SD Card Symphony"), vm.uiState.value.playbackQueue.map { it.title })

            // Stale completion for a non-active URI must not advance the active track
            vm.simulateAudioTrackCompletedForTest(allAudios[1].uriString)
            assertEquals("Midnight Horizon", vm.uiState.value.activeAudio?.title)

            // RepeatMode.OFF: completes track 0 -> advances to track 1; completes last track -> stops
            vm.simulateAudioTrackCompletedForTest(allAudios[0].uriString)
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)

            vm.onAudioSelected(audio = allAudios[2], forceRestart = true, queue = duplicatedQueue, queueLabel = "Dedup Test")
            vm.simulateAudioTrackCompletedForTest(allAudios[2].uriString)
            assertEquals("SD Card Symphony", vm.uiState.value.activeAudio?.title)
            assertFalse(vm.uiState.value.isAudioPlaying)

            // RepeatMode.ALL: completing last track wraps to first track
            vm.cycleRepeatMode()
            assertEquals(RepeatMode.ALL, vm.uiState.value.repeatMode)
            vm.simulateAudioTrackCompletedForTest(allAudios[2].uriString)
            assertEquals("Midnight Horizon", vm.uiState.value.activeAudio?.title)

            // RepeatMode.ONE: completing active track stays on same track
            vm.cycleRepeatMode()
            assertEquals(RepeatMode.ONE, vm.uiState.value.repeatMode)
            vm.simulateAudioTrackCompletedForTest(allAudios[0].uriString)
            assertEquals("Midnight Horizon", vm.uiState.value.activeAudio?.title)
        }
    }

    @Test
    fun `audio sort options sort all non-recent categories preserve playback queue and exclude recent categories`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            val initialVideos = vm.uiState.value.allVideos.map { it.uriString }
            val allAudios = vm.uiState.value.allAudios
            // Start playback of Night Drive with default All queue
            val nightDrive = allAudios.first { it.title == "Night Drive" }
            vm.onAudioSelected(audio = nightDrive, forceRestart = true, queue = allAudios, queueLabel = "All")
            val queueBeforeSort = vm.uiState.value.playbackQueue.map { it.uriString }

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()

            // Sort bar is shown on ALL with default Name - A to Z
            composeRule.onNodeWithTag("audio_sort_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_sort_button").assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.sort_name_asc)).assertIsDisplayed()

            // Open sort menu and select Duration - Longest First (Studio Session = 315s should come first)
            composeRule.onNodeWithTag("audio_sort_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_sort_option_duration_desc").performClick()
            composeRule.waitForIdle()

            assertEquals(AudioSortOption.DURATION_DESC, vm.uiState.value.sortOptionForCategory("ALL"))
            assertEquals(AudioSortOption.NAME_ASC, vm.uiState.value.sortOptionForCategory("FOLDERS"))
            composeRule.onNodeWithText(app.getString(R.string.sort_duration_longest)).assertIsDisplayed()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Studio Session"))
            composeRule.onNodeWithText("Studio Session").assertIsDisplayed()

            // Changing sort must NOT mutate active audio, playback queue, or video order
            assertEquals(nightDrive.uriString, vm.uiState.value.activeAudio?.uriString)
            assertEquals(queueBeforeSort, vm.uiState.value.playbackQueue.map { it.uriString })
            assertEquals(initialVideos, vm.uiState.value.allVideos.map { it.uriString })
            assertFalse(vm.uiState.value.isShuffleEnabled)

            // Switch to RECENT_AUDIOS: sort bar MUST NOT exist and tracks stay newest-first
            composeRule.onNodeWithTag("audio_cat_recent_audios").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_sort_bar").assertDoesNotExist()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            // Switch to PLAYLISTS -> top-level has Sort bar; Recently Added drill-down MUST NOT have Sort bar
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_playlists"))
            composeRule.onNodeWithTag("audio_cat_playlists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_sort_bar").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Recently Added"))
            composeRule.onNodeWithText("Recently Added").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_sort_bar").assertDoesNotExist()

            // Switch back to ALL and verify preference persisted in SharedPreferences
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_all"))
            composeRule.onNodeWithTag("audio_cat_all").performClick()
            composeRule.waitForIdle()
            assertEquals(
                AudioSortOption.DURATION_DESC.name,
                vm.getApplication<Application>().applicationContext
                    .getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
                    .getString("audio_sort_ALL", null),
            )
            assertEquals(
                AudioSortOption.DURATION_DESC,
                vm.repository.getAudioSortOptions(listOf("ALL", "FOLDERS"))["ALL"],
            )
            composeRule.onNodeWithText(app.getString(R.string.sort_duration_longest)).assertIsDisplayed()
        }
    }

    @Test
    fun `sortAudioItems handles all 8 options and missing metadata safely`() {
        val alpha = AudioMediaItem(
            uriString = "content://a",
            title = "Alpha Song",
            artist = "Zed Artist",
            durationMs = 200_000L,
            dateModifiedSec = 100L,
            dateAddedSec = 100L,
        )
        val beta = AudioMediaItem(
            uriString = "content://b",
            title = "Beta Song",
            artist = "Aaron Artist",
            durationMs = 120_000L,
            dateModifiedSec = 300L,
            dateAddedSec = 300L,
        )
        val missingMeta = AudioMediaItem(
            uriString = "content://c",
            title = "Gamma Missing",
            artist = "Unknown Artist",
            durationMs = 0L,
            dateModifiedSec = 0L,
            dateAddedSec = 0L,
        )
        val blankArtist = AudioMediaItem(
            uriString = "content://d",
            title = "Delta Blank",
            artist = "<unknown>",
            durationMs = 350_000L,
            dateModifiedSec = 200L,
            dateAddedSec = 0L, // falls back to dateModifiedSec = 200L
        )
        val input = listOf(beta, missingMeta, alpha, blankArtist)

        assertEquals(
            listOf("Alpha Song", "Beta Song", "Delta Blank", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.NAME_ASC).map { it.title },
        )
        assertEquals(
            listOf("Gamma Missing", "Delta Blank", "Beta Song", "Alpha Song"),
            sortAudioItems(input, AudioSortOption.NAME_DESC).map { it.title },
        )
        assertEquals(
            listOf("Beta Song", "Delta Blank", "Alpha Song", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.DATE_ADDED_DESC).map { it.title },
        )
        assertEquals(
            listOf("Alpha Song", "Delta Blank", "Beta Song", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.DATE_ADDED_ASC).map { it.title },
        )
        assertEquals(
            listOf("Beta Song", "Alpha Song", "Delta Blank", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.DURATION_ASC).map { it.title },
        )
        assertEquals(
            listOf("Delta Blank", "Alpha Song", "Beta Song", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.DURATION_DESC).map { it.title },
        )
        assertEquals(
            listOf("Beta Song", "Alpha Song", "Delta Blank", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.ARTIST_ASC).map { it.title },
        )
        assertEquals(
            listOf("Alpha Song", "Beta Song", "Delta Blank", "Gamma Missing"),
            sortAudioItems(input, AudioSortOption.ARTIST_DESC).map { it.title },
        )
    }

    private companion object {
        val SEEDED_LAST_PLAYED_MAP = listOf(
            "content://media/external/video/media/1|2000000",
            "content://media/external/video/media/2|1500000",
            "content://media/external/audio/media/1|2000000",
            "content://media/external/audio/media/2|1500000",
        ).joinToString("\n")
    }
}

class DynamicMediaStoreProvider : ContentProvider() {

    data class VideoRow(
        val id: Long,
        val title: String,
        val displayName: String,
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val sizeBytes: Long,
        val dateModified: Long,
        val relativePath: String,
        val bucket: String,
        val volumeName: String,
    )

    data class AudioRow(
        val id: Long,
        val title: String,
        val displayName: String,
        val artist: String,
        val album: String,
        val track: Int,
        val durationMs: Long,
        val albumId: Long,
        val dateModified: Long,
        val relativePath: String,
        val bucket: String,
        val volumeName: String,
    )

    companion object {
        private val videoRows = mutableListOf<VideoRow>()
        private val audioRows = mutableListOf<AudioRow>()

        fun resetToDefaults() {
            videoRows.clear()
            videoRows += listOf(
                VideoRow(1L, "Aurora Borealis 4K", "aurora.mp4", 185_000L, 3840, 2160, 128_000_000L, 1_700_000_600L, "Movies/Nature", "Nature", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                VideoRow(2L, "Mountain Drone", "mountain.mp4", 94_000L, 1920, 1080, 42_000_000L, 1_700_000_500L, "DCIM/Camera", "Camera", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                VideoRow(3L, "Ocean Horizon", "ocean.mp4", 120_000L, 1920, 1080, 52_000_000L, 1_700_000_400L, "Movies/Travel", "Travel", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                VideoRow(4L, "SD Travel Reel", "sd_reel.mp4", 150_000L, 1920, 1080, 64_000_000L, 1_700_000_100L, "ExternalClips", "ExternalClips", "1234-5678"),
            )

            audioRows.clear()
            audioRows += listOf(
                AudioRow(1L, "Midnight Horizon", "midnight.mp3", "Luna Waves", "Lunar Echoes", 1, 214_000L, 10L, 1_700_000_600L, "Music/Ambient", "Ambient", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                AudioRow(2L, "Solar Drift", "solar.mp3", "Kairo Beats", "Solaris", 1, 192_000L, 11L, 1_700_000_500L, "Music/Ambient", "Ambient", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                AudioRow(3L, "Studio Session", "studio.mp3", "Audio Host", "Podcast Archive", 1, 315_000L, 12L, 1_700_000_400L, "Podcasts", "Podcasts", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                AudioRow(4L, "Violet Echo", "violet.mp3", "Neon Sky", "Neon Horizons", 1, 178_000L, 13L, 1_700_000_300L, "Music/Synth", "Synth", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                AudioRow(5L, "Night Drive", "night_drive.mp3", "Neon Sky", "Neon Horizons", 2, 242_000L, 13L, 1_700_000_200L, "Music/Synth", "Synth", MediaStore.VOLUME_EXTERNAL_PRIMARY),
                AudioRow(6L, "SD Card Symphony", "symphony.mp3", "Philharmonic", "Concert Live", 1, 268_000L, 15L, 1_700_000_100L, "SDMusic", "SDMusic", "1234-5678"),
            )
        }

        fun addExtraAudio(
            id: Long,
            title: String,
            artist: String,
            album: String,
            dateModified: Long,
        ) {
            audioRows += AudioRow(
                id = id,
                title = title,
                displayName = "$title.mp3",
                artist = artist,
                album = album,
                track = 1,
                durationMs = 205_000L,
                albumId = 50L + id,
                dateModified = dateModified,
                relativePath = "Music/New",
                bucket = "New",
                volumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY,
            )
        }

        fun addExtraVideo(
            id: Long,
            title: String,
            dateModified: Long,
        ) {
            videoRows += VideoRow(
                id = id,
                title = title,
                displayName = "$title.mp4",
                durationMs = 132_000L,
                width = 1920,
                height = 1080,
                sizeBytes = 48_000_000L,
                dateModified = dateModified,
                relativePath = "Movies/New",
                bucket = "New",
                volumeName = MediaStore.VOLUME_EXTERNAL_PRIMARY,
            )
        }
    }

    override fun onCreate(): Boolean = true

    @Suppress("DEPRECATION")
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val path = uri.toString()
        return when {
            path.contains("/video/") -> buildVideoCursor()
            path.contains("/audio/playlists/") && path.endsWith("/members") -> buildPlaylistMembersCursor()
            path.contains("/audio/playlists") -> buildPlaylistCursor()
            path.contains("/audio/") -> buildAudioCursor()
            else -> null
        }
    }

    private fun buildVideoCursor(): Cursor {
        val cols = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.RELATIVE_PATH,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.VOLUME_NAME,
        )
        return MatrixCursor(cols).apply {
            videoRows.forEach { row ->
                addRow(
                    arrayOf<Any>(
                        row.id,
                        row.title,
                        row.displayName,
                        row.durationMs,
                        row.width,
                        row.height,
                        row.sizeBytes,
                        row.dateModified,
                        row.relativePath,
                        row.bucket,
                        row.volumeName,
                    ),
                )
            }
        }
    }

    private fun buildAudioCursor(): Cursor {
        val cols = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Audio.Media.VOLUME_NAME,
        )
        return MatrixCursor(cols).apply {
            audioRows.forEach { row ->
                addRow(
                    arrayOf<Any>(
                        row.id,
                        row.title,
                        row.displayName,
                        row.artist,
                        row.album,
                        row.track,
                        row.durationMs,
                        row.albumId,
                        row.dateModified,
                        row.relativePath,
                        row.bucket,
                        row.volumeName,
                    ),
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun buildPlaylistCursor(): Cursor {
        val cols = arrayOf(
            MediaStore.Audio.Playlists._ID,
            MediaStore.Audio.Playlists.NAME,
        )
        return MatrixCursor(cols).apply {
            addRow(arrayOf<Any>(101L, "Device Synth Mix"))
        }
    }

    @Suppress("DEPRECATION")
    private fun buildPlaylistMembersCursor(): Cursor {
        val cols = arrayOf(
            MediaStore.Audio.Playlists.Members.AUDIO_ID,
        )
        return MatrixCursor(cols).apply {
            addRow(arrayOf<Any>(4L))
            addRow(arrayOf<Any>(5L))
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
