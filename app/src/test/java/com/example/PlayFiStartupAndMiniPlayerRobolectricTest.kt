package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.MediaStore
import android.util.Rational
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.navigation.PlayFiNavigationShell
import com.example.core.performance.rememberDevicePerformanceProfile
import com.example.feature.home.PlayFiLibraryViewModel
import com.example.ui.theme.PlayFiTheme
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
class PlayFiStartupAndMiniPlayerRobolectricTest {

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
            .commit()
        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    @Test
    fun `startup branding displays PlayFi tagline and smoothly transitions to Home with single media scan`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 2_000) {
                composeRule.onAllNodesWithTag("playfi_startup_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_startup_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("startup_main_logo").assertIsDisplayed()
            composeRule.onNodeWithTag("startup_tagline").assertIsDisplayed()
            composeRule.onNodeWithTag("startup_progress_indicator").assertIsDisplayed()
            composeRule.onNodeWithText("PlayFi").assertDoesNotExist()
            composeRule.onNodeWithText(".Cinematic Reverb . Original Bass . Equaliser").assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.startup_tagline)).assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_fixed_bottom_nav").assertDoesNotExist()

            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }

            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("playfi_fixed_bottom_nav").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("playfi_startup_screen").fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            composeRule.onNodeWithText("PlayFi").assertIsNotDisplayed()
            composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed()
            composeRule.onNodeWithTag("home_audiofx_button").assertIsDisplayed()
            composeRule.onNodeWithTag("featured_video_card").assertIsDisplayed()

            // Verify single startup scan without redundant scans across tab switches
            assertEquals(1, vm.getMediaScanCountForTest())
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            assertEquals(1, vm.getMediaScanCountForTest())
        }
    }

    @Test
    fun `mini video player supports minimize drag play pause cross-screen playback expand and close`() {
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

            // Launch full video player
            composeRule.onNodeWithTag("featured_video_card").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_minimize_button").assertIsDisplayed()

            // Minimize into floating mini window
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_root").assertDoesNotExist()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_video_expand_button").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_video_close_button").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_video_play_pause_button").assertIsDisplayed()
            assertTrue(vm.uiState.value.isVideoMinimized)
            assertNotNull(vm.uiState.value.activeVideoPlayback)

            // Playback persists while navigating across all bottom tabs
            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            assertNotNull(vm.uiState.value.activeVideoPlayback)

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio").assertIsSelected()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_video").assertIsSelected()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()

            // Toggle Play/Pause from mini window
            composeRule.onNodeWithTag("mini_video_play_pause_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_play_pause_button").performClick()
            composeRule.waitForIdle()

            // Drag mini player and verify position updates while staying within container bounds
            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val beforeBounds = composeRule.onNodeWithTag("mini_video_player_root").getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("mini_video_player_root").performTouchInput {
                down(center)
                moveBy(Offset(-140f, -220f))
                up()
            }
            composeRule.waitForIdle()
            val afterBounds = composeRule.onNodeWithTag("mini_video_player_root").getUnclippedBoundsInRoot()
            assertTrue(afterBounds.left < beforeBounds.left)
            assertTrue(afterBounds.top < beforeBounds.top)
            assertTrue(afterBounds.left >= rootBounds.left)
            assertTrue(afterBounds.top >= rootBounds.top)
            assertTrue(afterBounds.right <= rootBounds.right)
            assertTrue(afterBounds.bottom <= rootBounds.bottom)

            // Expand back to full player
            composeRule.onNodeWithTag("mini_video_expand_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertDoesNotExist()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
            assertFalse(vm.uiState.value.isVideoMinimized)

            // Minimize again and close via mini close button
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertDoesNotExist()
            assertNull(vm.uiState.value.activeVideoPlayback)
        }
    }

    @Test
    fun `pip button respects supportsPip and PiP mode renders control-free surface`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            var pipRequested = false
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce && vm.uiState.value.allVideos.isNotEmpty()
            }
            vm.dismissStartupBranding()
            vm.onVideoSelected(vm.uiState.value.allVideos.first())

            // Case 1: supportsPip = true renders PiP button and invokes callback
            scenario.onActivity { activity ->
                activity.setContent {
                    val profile = rememberDevicePerformanceProfile()
                    PlayFiTheme(darkTheme = false, performanceProfile = profile) {
                        PlayFiNavigationShell(
                            libraryViewModel = vm,
                            isInPictureInPictureMode = false,
                            supportsPip = true,
                            onRequestPip = { pipRequested = true },
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_pip_button").assertIsDisplayed().performClick()
            assertTrue(pipRequested)

            // Case 2: isInPictureInPictureMode = true renders control-free PiP video surface
            scenario.onActivity { activity ->
                activity.setContent {
                    val profile = rememberDevicePerformanceProfile()
                    PlayFiTheme(darkTheme = false, performanceProfile = profile) {
                        PlayFiNavigationShell(
                            libraryViewModel = vm,
                            isInPictureInPictureMode = true,
                            supportsPip = true,
                        )
                    }
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("pip_video_player").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_root").assertDoesNotExist()
            composeRule.onNodeWithTag("playfi_fixed_bottom_nav").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `landscape mini video player drags within safe bounds and supports play pause expand and close`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("featured_video_card").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_video_play_pause_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_play_pause_button").performClick()
            composeRule.waitForIdle()

            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val miniBoundsBefore = composeRule.onNodeWithTag("mini_video_player_root").getUnclippedBoundsInRoot()
            assertTrue(miniBoundsBefore.left >= rootBounds.left)
            assertTrue(miniBoundsBefore.top >= rootBounds.top)
            assertTrue(miniBoundsBefore.right <= rootBounds.right)
            assertTrue(miniBoundsBefore.bottom <= rootBounds.bottom)

            composeRule.onNodeWithTag("mini_video_player_root").performTouchInput {
                down(center)
                moveBy(Offset(-160f, -90f))
                up()
            }
            composeRule.waitForIdle()
            val miniBoundsAfter = composeRule.onNodeWithTag("mini_video_player_root").getUnclippedBoundsInRoot()
            assertTrue(miniBoundsAfter.left < miniBoundsBefore.left)
            assertTrue(miniBoundsAfter.left >= rootBounds.left)
            assertTrue(miniBoundsAfter.top >= rootBounds.top)
            assertTrue(miniBoundsAfter.right <= rootBounds.right)
            assertTrue(miniBoundsAfter.bottom <= rootBounds.bottom)

            composeRule.onNodeWithTag("mini_video_expand_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertDoesNotExist()
        }
    }

    @Test
    fun `pip clampPipAspectRatio enforces Android PiP bounds and remote broadcast toggles playback`() {
        assertEquals(Rational(100, 238), MainActivity.clampPipAspectRatio(Rational(1, 5)))
        assertEquals(Rational(238, 100), MainActivity.clampPipAspectRatio(Rational(5, 1)))
        assertEquals(Rational(16, 9), MainActivity.clampPipAspectRatio(Rational(16, 9)))
        assertEquals(Rational(16, 9), MainActivity.clampPipAspectRatio(Rational(0, 0)))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce && vm.uiState.value.allVideos.isNotEmpty()
            }
            vm.dismissStartupBranding()
            vm.onVideoSelected(vm.uiState.value.allVideos.first())
            composeRule.waitForIdle()

            // Dispatch PiP play/pause broadcast twice and verify player survives cleanly
            app.sendBroadcast(Intent(MainActivity.ACTION_PIP_PLAY_PAUSE).setPackage(app.packageName))
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            app.sendBroadcast(Intent(MainActivity.ACTION_PIP_PLAY_PAUSE).setPackage(app.packageName))
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
        }
    }

    @Test
    fun `floating background audio mini player persists across screens and controls playback`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty() &&
                    vm.uiState.value.allAudios.size >= 2
            }
            composeRule.waitForIdle()

            // Before starting audio, floating background audio bar is hidden
            composeRule.onNodeWithTag("mini_audio_player_bar").assertDoesNotExist()

            // Start playing first audio track via ViewModel
            val firstTrack = vm.uiState.value.allAudios.first()
            vm.onAudioSelected(
                audio = firstTrack,
                forceRestart = true,
                queue = vm.uiState.value.allAudios,
                queueLabel = "All",
            )
            composeRule.waitForIdle()

            // Visible on Home, Audio Library, Video Library, and AudioFX secondary screen
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_previous_button", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_play_pause_button", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_next_button", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_close_button", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()

            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_audiofx_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_back_button").performClick()
            composeRule.waitForIdle()

            // Play/Pause, Next, and Previous work from compact in-app mini bar
            composeRule.onNodeWithTag("mini_audio_play_pause_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_next_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)

            composeRule.onNodeWithTag("mini_audio_previous_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            assertEquals(firstTrack.title, vm.uiState.value.activeAudio?.title)

            // Tapping header opens full Audio Player (where mini bar hides cleanly)
            composeRule.onNodeWithTag("mini_audio_player_title", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertDoesNotExist()
            composeRule.onNodeWithTag("audio_player_device_float_button").assertIsDisplayed()

            // Return to Home and close/stop compact inside-app mini audio bar
            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("mini_audio_close_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertDoesNotExist()
            assertFalse(vm.uiState.value.hasAudioPlaybackStarted)
            assertFalse(vm.uiState.value.isAudioPlaying)
        }
    }
}
