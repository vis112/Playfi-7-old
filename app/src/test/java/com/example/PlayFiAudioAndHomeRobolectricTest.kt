package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.DeviceMediaRepository
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.feature.home.PlayFiLibraryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowToast
import java.time.Duration

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiAudioAndHomeRobolectricTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        PlayFiAudioPlaybackHost.clearForApplication(app)
        DynamicMediaStoreProvider.resetToDefaults()
        ShadowToast.reset()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        // Deliberately mark older SD card items as last played to verify Home ignores played history.
        val olderPlayedMap = listOf(
            "content://media/external/video/media/4|9000000000",
            "content://media/external/audio/media/6|9000000000",
        ).joinToString("\n")
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putString("last_played_map", olderPlayedMap)
            .commit()

        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    @After
    fun tearDown() {
        PlayFiAudioPlaybackHost.clearForApplication(app)
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun launchReadyHome(): Pair<ActivityScenario<MainActivity>, PlayFiLibraryViewModel> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
        }
        lateinit var vm: PlayFiLibraryViewModel
        scenario.onActivity { activity ->
            vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            vm.refreshLibrary()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.hasLoadedOnce &&
                vm.uiState.value.allAudios.size == 6 &&
                vm.uiState.value.allVideos.size == 4
        }
        composeRule.waitForIdle()
        return scenario to vm
    }

    @Test
    fun `home featured cards always show recently added MediaStore media not previously played media`() {
        val (scenario, vm) = launchReadyHome()
        scenario.use {
            // Even though older SD Card Symphony / SD Travel Reel were played, Home features newest added items
            assertEquals("Aurora Borealis 4K", vm.uiState.value.featuredVideo?.title)
            assertEquals("Midnight Horizon", vm.uiState.value.featuredAudio?.title)
            composeRule.onNodeWithText(app.getString(R.string.section_continue_watching)).assertIsDisplayed()
            composeRule.onNodeWithText("Aurora Borealis 4K").assertIsDisplayed()
            composeRule.onAllNodesWithText("3840×2160").onFirst().assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.badge_last_played)).assertDoesNotExist()
            composeRule.onNodeWithText(app.getString(R.string.badge_recently_added)).assertDoesNotExist()

            // Play a different older audio track & older video track -> Home featured items must NOT switch
            val nightDrive = vm.uiState.value.allAudios.first { it.title == "Night Drive" }
            val oceanVideo = vm.uiState.value.allVideos.first { it.title == "Ocean Horizon" }
            vm.onAudioSelected(nightDrive, forceRestart = true)
            vm.onVideoSelected(oceanVideo)
            vm.dismissVideoPlayer()
            composeRule.waitForIdle()

            assertEquals("Aurora Borealis 4K", vm.uiState.value.featuredVideo?.title)
            assertEquals("Midnight Horizon", vm.uiState.value.featuredAudio?.title)

            // Add brand new media to MediaStore -> Home automatically updates featured cards to the newest media
            DynamicMediaStoreProvider.addExtraAudio(
                id = 101L,
                title = "Brand New Track",
                artist = "Studio Echo",
                album = "Fresh Cuts",
                dateModified = 1_900_000_000L,
            )
            DynamicMediaStoreProvider.addExtraVideo(
                id = 101L,
                title = "Brand New Clip",
                dateModified = 1_900_000_000L,
            )
            app.contentResolver.notifyChange(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
                vm.uiState.value.featuredAudio?.title == "Brand New Track" &&
                    vm.uiState.value.featuredVideo?.title == "Brand New Clip"
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Brand New Clip").assertIsDisplayed()
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText("Brand New Track"))
            composeRule.onNodeWithText("Brand New Track").assertIsDisplayed()
            composeRule.onNodeWithText("Studio Echo").assertIsDisplayed()
        }
    }

    @Test
    fun `home play buttons and audio player previous and next queue navigation work cleanly`() {
        val (scenario, vm) = launchReadyHome()
        scenario.use {
            // Tap Home featured audio play button -> starts featured track and queues Home recently-added list
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("featured_audio_play_button"))
            composeRule.onNodeWithTag("featured_audio_play_button").performClick()
            composeRule.waitForIdle()

            assertEquals("Midnight Horizon", vm.uiState.value.activeAudio?.title)
            assertTrue(vm.uiState.value.hasAudioPlaybackStarted)
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()

            // Mini audio Next button follows Home recently-added queue -> Solar Drift
            composeRule.onNodeWithTag("mini_audio_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Solar Drift", vm.uiState.value.activeAudio?.title)

            // Navigate to Audio Library -> Folders -> Synth -> play Night Drive
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_categories_row")
                .performScrollToNode(hasTestTag("audio_cat_folders"))
            composeRule.onNodeWithTag("audio_cat_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Synth"))
            composeRule.onNodeWithText("Synth").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Night Drive"))
            composeRule.onNodeWithText("Night Drive").performClick()
            composeRule.waitForIdle()

            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals("Synth", vm.uiState.value.queueLabel)
            assertEquals(listOf("Night Drive", "Violet Echo"), vm.uiState.value.playbackQueue.map { it.title })
            composeRule.onNodeWithTag("audio_player_queue_meta").assertIsDisplayed()

            // Scrub past 3s -> Previous immediately plays preceding track in active folder queue (Violet Echo) and starts playback
            vm.seekAudioTo(45_000L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_previous_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals("Violet Echo", vm.uiState.value.activeAudio?.title)
            assertEquals(0L, vm.uiState.value.audioPositionMs)
            assertEquals("Synth", vm.uiState.value.queueLabel)
            composeRule.waitForIdle()

            // Second Previous continues stepping backward in active folder queue to Night Drive
            composeRule.onNodeWithTag("audio_player_previous_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals("Synth", vm.uiState.value.queueLabel)
            composeRule.waitForIdle()

            // Favorite shortcut fits within viewport without scrolling and toggles cleanly
            composeRule.onNodeWithTag("audio_player_favorite_shortcut")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()
            assertTrue(vm.uiState.value.isCurrentAudioFavorite)
            composeRule.onNodeWithText(app.getString(R.string.action_favorited))
                .assertIsDisplayed()
            // Restore unfavorited state so subsequent tests start cleanly
            composeRule.onNodeWithTag("audio_player_favorite_shortcut").performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `double press back on Home shows confirmation toast and exits only on second press within 2 seconds`() {
        val (scenario, _) = launchReadyHome()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_home").assertIsSelected()

            // First back press on Home shows confirmation toast and does NOT finish
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
            }
            composeRule.waitForIdle()
            assertEquals(app.getString(R.string.press_back_again_to_exit), ShadowToast.getTextOfLatestToast())

            // Wait > 2000ms -> back timer expires, so next back press shows toast again without exiting
            ShadowSystemClock.advanceBy(Duration.ofMillis(2_500))
            ShadowToast.reset()
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
            }
            composeRule.waitForIdle()
            assertEquals(app.getString(R.string.press_back_again_to_exit), ShadowToast.getTextOfLatestToast())

            // Second back press within 2000ms finishes the Activity
            ShadowSystemClock.advanceBy(Duration.ofMillis(600))
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                assertTrue(activity.isFinishing)
            }
        }
    }

    @Test
    fun `home search cast sheet and quick shortcuts audio video audiofx library work cleanly`() {
        val (scenario, _) = launchReadyHome()
        scenario.use {
            // Search button opens inline search field and filters media
            composeRule.onNodeWithTag("home_search_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_search_field").assertIsDisplayed().performTextInput("Solar")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Solar Drift").assertIsDisplayed()
            // Close search
            composeRule.onNodeWithTag("home_search_button").performClick()
            composeRule.waitForIdle()

            // Cast button opens audio output / cast sheet
            composeRule.onNodeWithTag("home_cast_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_cast_sheet").assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            // Verify all 4 shortcuts render and Library opens Library sheet
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("home_shortcuts_row"))
            composeRule.onNodeWithTag("home_shortcut_audio").assertIsDisplayed()
            composeRule.onNodeWithTag("home_shortcut_video").assertIsDisplayed()
            composeRule.onNodeWithTag("home_shortcut_audiofx").assertIsDisplayed()
            composeRule.onNodeWithTag("home_shortcut_library").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_library_sheet").assertIsDisplayed()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            // Shortcut Audio navigates to Audio Library tab
            composeRule.onNodeWithTag("home_shortcut_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio").assertIsSelected()
        }
    }

    @Test
    fun `home renders recent videos recent audios with metadata and favorite audios section`() {
        val (scenario, vm) = launchReadyHome()
        scenario.use {
            // Section headings present in order with no redundant subheadings
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(app.getString(R.string.section_recent_videos)))
            composeRule.onNodeWithText(app.getString(R.string.section_recent_videos)).assertIsDisplayed()

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(app.getString(R.string.section_recent_audios)))
            composeRule.onNodeWithText(app.getString(R.string.section_recent_audios)).assertIsDisplayed()
            composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()
            composeRule.onNodeWithText("Luna Waves").assertIsDisplayed()
            composeRule.onAllNodesWithText("MP3").onFirst().assertIsDisplayed()

            // Scroll to Favorite Audios and verify empty state hint initially
            assertEquals(emptySet<String>(), vm.uiState.value.favoriteUris)
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("favorite_audios_empty_hint"))
            composeRule.onNodeWithText(app.getString(R.string.section_favorite_audios)).assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_audios_empty_hint").assertIsDisplayed()

            // Mark Solar Drift as favorite and verify it appears in Favorite Audios with heart indicator
            val solarDrift = vm.uiState.value.allAudios.first { it.title == "Solar Drift" }
            vm.toggleFavoriteAudio(solarDrift.uriString)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("favorite_audio_item"))
            composeRule.onNodeWithTag("favorite_audio_item").assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_audio_indicator").assertIsDisplayed()
        }
    }

    @Test
    fun `device media repository falls back cleanly when MediaProvider rejects extended audio or video columns`() {
        Robolectric.setupContentProvider(StrictColumnMediaStoreProvider::class.java, MediaStore.AUTHORITY)
        val repository = DeviceMediaRepository(app)
        val (videos, audios) = runBlocking { repository.loadDeviceMedia() }

        assertEquals(1, videos.size)
        assertEquals("Strict Provider Clip", videos.first().title)
        assertEquals(1, audios.size)
        assertEquals("Strict Provider Track", audios.first().title)
        assertEquals("Studio Strict", audios.first().artist)
    }

    @Test
    fun `home screen renders full multi-line titles without ellipsis truncation`() {
        val longHeroVideoTitle = "Ultra Long Documentary Title About Alpine Glacier Expeditions And Winter Acoustic Soundscapes Part Two"
        val longLeadVideoTitle = "Extended Scenic Drone Tour Through Fjords And Northern Coastal Valleys In Full High Definition"
        val longListVideoTitle = "Compact List Video Entry With A Very Descriptive Multi Word File Title That Wraps Naturally"
        val longLeadAudioTitle = "Symphonic Ambient Movement No Four Recorded Live At The Grand Acoustic Hall With Spatial Microphones"
        val longListAudioTitle = "Late Night Analog Synthesizer Improvisation Session Recorded Straight To Tape Master Edition"

        DynamicMediaStoreProvider.addExtraVideo(
            id = 203L,
            title = longHeroVideoTitle,
            dateModified = 2_100_000_000L,
        )
        DynamicMediaStoreProvider.addExtraVideo(
            id = 202L,
            title = longLeadVideoTitle,
            dateModified = 2_050_000_000L,
        )
        DynamicMediaStoreProvider.addExtraVideo(
            id = 201L,
            title = longListVideoTitle,
            dateModified = 2_000_000_000L,
        )
        DynamicMediaStoreProvider.addExtraAudio(
            id = 202L,
            title = longLeadAudioTitle,
            artist = "Orchestra Prime",
            album = "Spatial Works",
            dateModified = 2_100_000_000L,
        )
        DynamicMediaStoreProvider.addExtraAudio(
            id = 201L,
            title = longListAudioTitle,
            artist = "Analog Lab",
            album = "Tape Sessions",
            dateModified = 2_050_000_000L,
        )

        val (scenario, vm) = launchReadyHomeWithMinimumCounts(minAudios = 8, minVideos = 7)
        scenario.use {
            val favoriteTrack = vm.uiState.value.allAudios.first { it.title == longListAudioTitle }
            vm.toggleFavoriteAudio(favoriteTrack.uriString)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(longHeroVideoTitle))
            composeRule.onNodeWithText(longHeroVideoTitle).assertIsDisplayed()
            composeRule.onNodeWithText(longHeroVideoTitle, useUnmergedTree = true)
                .assertFullUnclippedTitle("Hero video title", longHeroVideoTitle)

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(longLeadVideoTitle))
            composeRule.onNodeWithText(longLeadVideoTitle).assertIsDisplayed()
            composeRule.onNodeWithText(longLeadVideoTitle, useUnmergedTree = true)
                .assertFullUnclippedTitle("Lead video title", longLeadVideoTitle)

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(longListVideoTitle))
            composeRule.onNodeWithText(longListVideoTitle).assertIsDisplayed()
            composeRule.onNodeWithText(longListVideoTitle, useUnmergedTree = true)
                .assertFullUnclippedTitle("List video title", longListVideoTitle)

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(longLeadAudioTitle))
            composeRule.onNodeWithText(longLeadAudioTitle).assertIsDisplayed()
            composeRule.onNodeWithText(longLeadAudioTitle, useUnmergedTree = true)
                .assertFullUnclippedTitle("Lead audio title", longLeadAudioTitle)

            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasText(longListAudioTitle))
            val listAndFavNodes = composeRule
                .onAllNodesWithText(longListAudioTitle, useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue(listAndFavNodes.isNotEmpty())
            composeRule.onAllNodesWithText(longListAudioTitle, useUnmergedTree = true)
                .onFirst()
                .assertFullUnclippedTitle("List audio title", longListAudioTitle)
            if (listAndFavNodes.size > 1) {
                composeRule.onAllNodesWithText(longListAudioTitle, useUnmergedTree = true)[1]
                    .assertFullUnclippedTitle("Favorite audio title", longListAudioTitle)
            }
        }
    }

    private fun launchReadyHomeWithMinimumCounts(
        minAudios: Int,
        minVideos: Int,
    ): Pair<ActivityScenario<MainActivity>, PlayFiLibraryViewModel> {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
        }
        lateinit var vm: PlayFiLibraryViewModel
        scenario.onActivity { activity ->
            vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            vm.refreshLibrary()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.hasLoadedOnce &&
                vm.uiState.value.allAudios.size >= minAudios &&
                vm.uiState.value.allVideos.size >= minVideos
        }
        composeRule.waitForIdle()
        return scenario to vm
    }

    private fun SemanticsNodeInteraction.assertFullUnclippedTitle(
        label: String,
        expectedTitle: String,
    ) {
        val results = mutableListOf<TextLayoutResult>()
        val node = fetchSemanticsNode()
        val action = node.config.getOrElse(SemanticsActions.GetTextLayoutResult) {
            error("Node does not expose GetTextLayoutResult")
        }
        action.action?.invoke(results)
        assertTrue("Expected non-empty TextLayoutResult for $label", results.isNotEmpty())
        results.forEach { layout ->
            assertEquals(
                "$label must render exact full title",
                expectedTitle,
                layout.layoutInput.text.text,
            )
            assertEquals(
                "$label must allow unlimited lines",
                Int.MAX_VALUE,
                layout.layoutInput.maxLines,
            )
            assertFalse(
                "$label must not use ellipsis truncation",
                layout.layoutInput.overflow == androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            assertFalse(
                "$label must not overflow vertically",
                layout.didOverflowHeight,
            )
        }
    }
}

class StrictColumnMediaStoreProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val forbiddenColumns = setOf(
            MediaStore.Audio.Media.BITRATE,
            MediaStore.Audio.Media.GENRE,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.IS_PENDING,
        )
        if (projection != null && projection.any { it in forbiddenColumns }) {
            throw IllegalArgumentException("Unsupported extended column in strict MediaProvider")
        }
        val path = uri.toString()
        return when {
            path.contains("/video/") -> MatrixCursor(
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.TITLE,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                ),
            ).apply {
                addRow(arrayOf<Any>(11L, "Strict Provider Clip", "strict_clip.mp4", 65_000L))
            }
            path.contains("/audio/") -> MatrixCursor(
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                ),
            ).apply {
                addRow(arrayOf<Any>(22L, "Strict Provider Track", "strict_track.mp3", "Studio Strict", "Baseline Album", 180_000L))
            }
            else -> null
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
