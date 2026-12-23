package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.content.Context
import android.media.session.MediaSession
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.playback.BackgroundPlaybackSnapshot
import com.example.core.playback.PlayFiPlaybackBridge
import com.example.core.playback.PlayFiPlaybackService
import com.example.feature.home.PlayFiLibraryViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class PlayFiBackgroundPlayerRobolectricTest {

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
            Manifest.permission.POST_NOTIFICATIONS,
        )
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    @Test
    fun `main PlayFi logo displays on startup and top bar while audio floats and syncs background service`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("playfi_startup_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("startup_main_logo").assertIsDisplayed()
            composeRule.onNodeWithContentDescription(app.getString(R.string.cd_playfi_brand)).assertIsDisplayed()

            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("playfi_fixed_bottom_nav").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("playfi_startup_screen").fetchSemanticsNodes().isEmpty() &&
                    vm.uiState.value.allAudios.size >= 2
            }
            composeRule.waitForIdle()

            // Squared logo removed from home page top-left corner while startup logo remains
            composeRule.onNodeWithTag("home_topbar_logo").assertDoesNotExist()
            composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()

            // Open Audio Player tab and start track, then minimize to floating background bar
            val firstTrack = vm.uiState.value.allAudios.first()
            vm.onAudioSelected(
                audio = firstTrack,
                forceRestart = true,
                queue = vm.uiState.value.allAudios,
                queueLabel = "All",
            )
            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()

            // Service snapshot synced for background playback
            val snapshot = PlayFiPlaybackService.latestSnapshot
            assertNotNull(snapshot)
            assertEquals(firstTrack.title, snapshot?.title)
            assertFalse(snapshot!!.isVideo)

            // Tap float button on AudioPlayerScreen -> returns to Home with BG floating bar visible
            composeRule.onNodeWithTag("audio_player_float_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_bg_badge", useUnmergedTree = true).assertIsDisplayed()

            // Bridge commands advance and stop background playback cleanly
            PlayFiPlaybackBridge.dispatchNext()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals("Night Drive", PlayFiPlaybackService.latestSnapshot?.title)

            PlayFiPlaybackBridge.dispatchStop()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.hasAudioPlaybackStarted)
            assertNull(PlayFiPlaybackService.latestSnapshot)
            composeRule.onNodeWithTag("mini_audio_player_bar").assertDoesNotExist()
        }
    }

    @Test
    fun `video player exposes background play toggle and mini floating PiP action`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
            }
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            composeRule.waitForIdle()

            assertTrue(vm.uiState.value.isBackgroundPlayEnabled)
            composeRule.onNodeWithTag("featured_video_card").performClick()
            composeRule.waitForIdle()

            // Background play snapshot reflects active video
            val videoSnap = PlayFiPlaybackService.latestSnapshot
            assertNotNull(videoSnap)
            assertTrue(videoSnap!!.isVideo)

            // Toggle BG Play chip off and back on
            composeRule.onNodeWithTag("video_player_bg_play_button")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.isBackgroundPlayEnabled)
            assertNull(PlayFiPlaybackService.latestSnapshot)

            composeRule.onNodeWithTag("video_player_bg_play_button")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            assertTrue(vm.uiState.value.isBackgroundPlayEnabled)
            assertNotNull(PlayFiPlaybackService.latestSnapshot)

            // Minimize to draggable floating video player and close cleanly
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_video_close_button").performClick()
            composeRule.waitForIdle()
            assertNull(PlayFiPlaybackService.latestSnapshot)
        }
    }

    @Test
    fun `active audio playback and notification controls survive activity removal from recent apps`() {
        val serviceController = Robolectric.buildService(PlayFiPlaybackService::class.java).create()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("playfi_fixed_bottom_nav").fetchSemanticsNodes().isNotEmpty()
            }
            lateinit var vm: PlayFiLibraryViewModel
            lateinit var hostActivity: MainActivity
            scenario.onActivity { activity ->
                hostActivity = activity
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.allAudios.size >= 2
            }

            val firstTrack = vm.uiState.value.allAudios.first()
            vm.onAudioSelected(
                audio = firstTrack,
                forceRestart = true,
                queue = vm.uiState.value.allAudios,
                queueLabel = "All",
            )
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals(firstTrack.title, PlayFiPlaybackService.latestSnapshot?.title)
            assertTrue(PlayFiPlaybackService.latestSnapshot?.isPlaying == true)

            // Simulate task swiped from Recent Apps (ViewModelStore cleared + Service.onTaskRemoved)
            val originalApp = vm.getApplication<Application>()
            hostActivity.viewModelStore.clear()
            serviceController.get().onTaskRemoved(null)

            // Foreground playback snapshot & bridge controls stay active without an attached ViewModel
            assertNotNull(PlayFiPlaybackService.latestSnapshot)
            assertTrue(PlayFiPlaybackService.latestSnapshot?.isPlaying == true)

            PlayFiPlaybackBridge.dispatchNext()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Night Drive", PlayFiPlaybackService.latestSnapshot?.title)

            // A fresh ViewModel instance (when user re-opens PlayFi) restores active playback state
            val restoredVm = PlayFiLibraryViewModel(originalApp)
            assertTrue(restoredVm !== vm)
            assertEquals("Night Drive", restoredVm.uiState.value.activeAudio?.title)
            assertTrue(restoredVm.uiState.value.hasAudioPlaybackStarted)

            PlayFiPlaybackBridge.dispatchStop()
            shadowOf(Looper.getMainLooper()).idle()
            serviceController.get().onTaskRemoved(null)
            assertNull(PlayFiPlaybackService.latestSnapshot)
        }
    }

    @Test
    fun `notification uses native MediaStyle with MediaSession artwork and playback actions`() {
        val serviceController = Robolectric.buildService(PlayFiPlaybackService::class.java).create()
        val service = serviceController.get()
        val snapshot = BackgroundPlaybackSnapshot(
            mediaId = "track_1",
            title = "Sad Cinematic (Full Track)",
            subtitle = "Free Royalty Free Music by Liborio",
            isPlaying = true,
            isVideo = false,
            positionMs = 8_000L,
            durationMs = 109_000L,
        )

        val notification = service.buildNotification(snapshot)
        assertEquals(
            Notification.MediaStyle::class.java.name,
            notification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertNull(notification.contentView)
        assertNull(notification.bigContentView)

        val mediaToken = notification.extras.getParcelable(
            Notification.EXTRA_MEDIA_SESSION,
            MediaSession.Token::class.java,
        )
        assertNotNull(mediaToken)
        assertNotNull(notification.getLargeIcon())
        assertEquals(
            snapshot.title,
            notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            snapshot.subtitle,
            notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )

        val actions = notification.actions
        assertNotNull(actions)
        assertEquals(4, actions.size)
        assertEquals(app.getString(R.string.notif_action_previous), actions[0].title?.toString())
        assertEquals(app.getString(R.string.notif_action_pause), actions[1].title?.toString())
        assertEquals(app.getString(R.string.notif_action_next), actions[2].title?.toString())
        assertEquals(app.getString(R.string.notif_action_stop), actions[3].title?.toString())
        actions.forEach { action ->
            assertNotNull(action.actionIntent)
            assertNotNull(action.getIcon())
        }

        val pausedNotification = service.buildNotification(snapshot.copy(isPlaying = false))
        assertEquals(
            app.getString(R.string.notif_action_play),
            pausedNotification.actions[1].title?.toString(),
        )
    }
}
