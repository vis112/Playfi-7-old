package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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
class PlayFiNavigationRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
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

        Robolectric.setupContentProvider(FakeMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    private fun launchMainActivity(): ActivityScenario<MainActivity> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
        }
        lateinit var libraryVm: com.example.feature.home.PlayFiLibraryViewModel
        scenario.onActivity { activity ->
            libraryVm = androidx.lifecycle.ViewModelProvider(activity)[com.example.feature.home.PlayFiLibraryViewModel::class.java]
            libraryVm.getApplication<Application>().applicationContext
                .getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .putString("last_played_map", SEEDED_LAST_PLAYED_MAP)
                .commit()
            libraryVm.refreshLibrary()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val state = libraryVm.uiState.value
            state.hasLoadedOnce &&
                state.allAudios.count { it.lastPlayedAtMs > 0L } == 2 &&
                state.allVideos.count { it.lastPlayedAtMs > 0L } == 2 &&
                composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        return scenario
    }

    private companion object {
        val SEEDED_LAST_PLAYED_MAP = listOf(
            "content://media/external/video/media/1|2000000",
            "content://media/external/video/media/2|1500000",
            "content://media/external/audio/media/1|2000000",
            "content://media/external/audio/media/2|1500000",
        ).joinToString("\n")
    }

    @Test
    fun `1 and 2 - app launches directly to homepage displaying recent video and audio`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("playfi_fixed_bottom_nav").assertIsDisplayed()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
            composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()
            composeRule.onNodeWithTag("home_audiofx_button").assertIsDisplayed()

            composeRule.onNodeWithTag("featured_video_card").assertIsDisplayed()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText("Midnight Horizon"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("featured_audio_card").assertIsDisplayed()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText("Solar Drift"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Solar Drift").assertIsDisplayed()
        }
    }

    @Test
    fun `3 - featured video opens the correct video player dialog and closes cleanly`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("featured_video_card").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_close_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_audiofx_button").assertIsDisplayed()
            composeRule.onAllNodesWithText("Aurora Borealis 4K").assertCountEquals(2)

            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_close_button").assertDoesNotExist()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
        }
    }

    @Test
    fun `4 - featured audio opens audio player with the exact featured track`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("featured_audio_card"))
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("featured_audio_card").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()
            composeRule.onNodeWithText("Luna Waves").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_play_pause_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_seek_slider").assertIsDisplayed()
        }
    }

    @Test
    fun `5 to 8 - fixed bottom navigation order works and preserves navigation state`() {
        launchMainActivity().use {
            val homeLeft = composeRule.onNodeWithTag("bottom_nav_home").getUnclippedBoundsInRoot().left
            val playerLeft = composeRule.onNodeWithTag("bottom_nav_audio_player").getUnclippedBoundsInRoot().left
            val audioLeft = composeRule.onNodeWithTag("bottom_nav_audio").getUnclippedBoundsInRoot().left
            val videoLeft = composeRule.onNodeWithTag("bottom_nav_video").getUnclippedBoundsInRoot().left

            assertTrue("Home must be left of Audio Player", homeLeft < playerLeft)
            assertTrue("Audio Player must be left of Audio", playerLeft < audioLeft)
            assertTrue("Audio must be left of Video", audioLeft < videoLeft)

            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithTag("audio_player_play_pause_button").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio").assertIsSelected()
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_folders"))
            composeRule.onNodeWithTag("audio_cat_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Podcasts").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_video").assertIsSelected()
            composeRule.onNodeWithTag("video_library_categories_row").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
            composeRule.onNodeWithTag("featured_video_card").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
        }
    }

    @Test
    fun `9 - all audio library categories open and track tap opens audio player`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audio_cat_all").assertIsSelected()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_recent_audios"))
            composeRule.onNodeWithTag("audio_cat_recent_audios").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Midnight Horizon"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_albums"))
            composeRule.onNodeWithTag("audio_cat_albums").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Neon Horizons"))
            composeRule.onNodeWithText("Neon Horizons").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Night Drive"))
            composeRule.onNodeWithText("Night Drive").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Violet Echo"))
            composeRule.onNodeWithText("Violet Echo").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_artists"))
            composeRule.onNodeWithTag("audio_cat_artists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Neon Sky"))
            composeRule.onNodeWithText("Neon Sky").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Violet Echo"))
            composeRule.onNodeWithText("Violet Echo").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_playlists"))
            composeRule.onNodeWithTag("audio_cat_playlists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_lib_create_playlist_button").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_folders"))
            composeRule.onNodeWithTag("audio_cat_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Podcasts"))
            composeRule.onNodeWithText("Podcasts").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Studio Session"))
            composeRule.onNodeWithText("Studio Session").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_favorites"))
            composeRule.onNodeWithTag("audio_cat_favorites").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("empty_favorites_action").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_internal_storage"))
            composeRule.onNodeWithTag("audio_cat_internal_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Midnight Horizon"))
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_external_storage"))
            composeRule.onNodeWithTag("audio_cat_external_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("SD Card Symphony"))
            composeRule.onNodeWithText("SD Card Symphony").assertIsDisplayed()

            composeRule.onAllNodesWithTag("audio_library_track_row").onFirst().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithText("SD Card Symphony").assertIsDisplayed()
        }
    }

    @Test
    fun `10 - all video library categories open and video tap opens player`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_cat_all").assertIsSelected()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_recent_videos"))
            composeRule.onNodeWithTag("video_cat_recent_videos").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_folders"))
            composeRule.onNodeWithTag("video_cat_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Camera").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Mountain Drone").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_playlists"))
            composeRule.onNodeWithTag("video_cat_playlists").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_lib_create_playlist_button").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_favorites"))
            composeRule.onNodeWithTag("video_cat_favorites").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("empty_video_favorites_action").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_internal_storage"))
            composeRule.onNodeWithTag("video_cat_internal_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()

            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_external_storage"))
            composeRule.onNodeWithTag("video_cat_external_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("SD Travel Reel").assertIsDisplayed()

            composeRule.onAllNodesWithTag("video_library_item_row").onFirst().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_close_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `11 - audiofx button opens AudioFX page from homepage and audio player`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("home_audiofx_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_switch_equalizer").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_switch_reverb"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_reverb").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()

            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_fx_shortcut").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_back_button").assertIsDisplayed()
        }
    }

    @Test
    fun `12 and 13 - side drawer opens closes navigates and system back works cleanly`() {
        launchMainActivity().use { scenario ->
            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_settings").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_settings").assertIsDisplayed()
            composeRule.onNodeWithTag("drawer_item_about").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_about").assertIsDisplayed()
            composeRule.onNodeWithTag("drawer_item_privacy").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_privacy").assertIsDisplayed()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_settings").assertIsNotDisplayed()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()

            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_settings").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("settings_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()

            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_about").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_about").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("about_back_button").assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()

            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_privacy").performScrollTo()
            composeRule.onNodeWithTag("drawer_item_privacy").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("privacy_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("privacy_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `14 - landscape rotation renders all primary screens without broken layouts`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()
            composeRule.onNodeWithTag("home_audiofx_button").assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_fixed_bottom_nav").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_play_pause_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_seek_slider").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_fx_shortcut").assertIsDisplayed()

            composeRule.onNodeWithTag("audio_player_fx_shortcut").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_back_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_switch_reverb"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_reverb").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_back_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_categories_row").assertIsDisplayed()
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_library_categories_row").assertIsDisplayed()
        }
    }

    @Test
    fun `15 - scrolling works smoothly across homepage libraries and audiofx`() {
        launchMainActivity().use {
            composeRule.onNodeWithTag("home_scroll_list").performTouchInput { swipeUp() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText("Night Drive"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Night Drive").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_internal_storage"))
            composeRule.onNodeWithTag("audio_cat_internal_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Night Drive"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Night Drive").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_library_categories_row")
                .performScrollToNode(hasTestTag("video_cat_internal_storage"))
            composeRule.onNodeWithTag("video_cat_internal_storage").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_library_list")
                .performScrollToNode(hasText("City Timelapse"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("City Timelapse").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_audiofx_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_switch_stereo"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_stereo").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_switch_stereo").assertIsDisplayed()
        }
    }
}

class FakeMediaStoreProvider : ContentProvider() {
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
            addRow(arrayOf<Any>(1L, "Aurora Borealis 4K", "aurora.mp4", 185_000L, 3840, 2160, 128_000_000L, 1_700_000_600L, "Movies/Nature", "Nature", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(2L, "Mountain Drone", "mountain.mp4", 94_000L, 1920, 1080, 42_000_000L, 1_700_000_500L, "DCIM/Camera", "Camera", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(3L, "Ocean Horizon", "ocean.mp4", 120_000L, 1920, 1080, 52_000_000L, 1_700_000_400L, "Movies/Travel", "Travel", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(4L, "Studio Session Video", "studio.mp4", 210_000L, 1280, 720, 35_000_000L, 1_700_000_300L, "Movies/Clips", "Clips", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(5L, "City Timelapse", "city.mp4", 65_000L, 1920, 1080, 28_000_000L, 1_700_000_200L, "Movies/Nature", "Nature", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(6L, "SD Travel Reel", "sd_reel.mp4", 150_000L, 1920, 1080, 64_000_000L, 1_700_000_100L, "ExternalClips", "ExternalClips", "1234-5678"))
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
            addRow(arrayOf<Any>(1L, "Midnight Horizon", "midnight.mp3", "Luna Waves", "Lunar Echoes", 1, 214_000L, 10L, 1_700_000_600L, "Music/Ambient", "Ambient", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(2L, "Solar Drift", "solar.mp3", "Kairo Beats", "Solaris", 1, 192_000L, 11L, 1_700_000_500L, "Music/Ambient", "Ambient", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(3L, "Studio Session", "studio.mp3", "Audio Host", "Podcast Archive", 1, 315_000L, 12L, 1_700_000_400L, "Podcasts", "Podcasts", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(4L, "Violet Echo", "violet.mp3", "Neon Sky", "Neon Horizons", 1, 178_000L, 13L, 1_700_000_300L, "Music/Synth", "Synth", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(5L, "Night Drive", "night_drive.mp3", "Neon Sky", "Neon Horizons", 2, 242_000L, 13L, 1_700_000_200L, "Music/Synth", "Synth", MediaStore.VOLUME_EXTERNAL_PRIMARY))
            addRow(arrayOf<Any>(6L, "SD Card Symphony", "symphony.mp3", "Philharmonic", "Concert Live", 1, 268_000L, 15L, 1_700_000_100L, "SDMusic", "SDMusic", "1234-5678"))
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
