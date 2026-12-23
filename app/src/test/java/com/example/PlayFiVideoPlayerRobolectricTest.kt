package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Looper
import android.provider.MediaStore
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.core.view.WindowCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoSubtitleTrack
import com.example.feature.home.PlayFiLibraryViewModel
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

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiVideoPlayerRobolectricTest {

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
        app.deleteSharedPreferences("playfi_media_state")
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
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
            vm.checkPermissions(refreshOnReturn = true)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            vm.uiState.value.hasLoadedOnce && vm.uiState.value.allVideos.isNotEmpty()
        }
        composeRule.waitForIdle()
        return scenario to vm
    }

    @Test
    fun `recent category in audio and video libraries sorts by device recency not last played`() {
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .putString(
                "last_played_map",
                listOf(
                    "content://media/external/audio/media/6|9999999999999",
                    "content://media/external/video/media/4|9999999999999",
                ).joinToString("\n"),
            )
            .commit()

        DynamicMediaStoreProvider.addExtraAudio(
            id = 88L,
            title = "Newest Device Track",
            artist = "Device Artist",
            album = "Device Album",
            dateModified = 1_900_000_000L,
        )
        DynamicMediaStoreProvider.addExtraVideo(
            id = 88L,
            title = "Newest Device Clip",
            dateModified = 1_900_000_000L,
        )

        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_cat_recent_audios").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Newest Device Track"))
            val newAudioTop = composeRule.onNodeWithText("Newest Device Track").getUnclippedBoundsInRoot().top
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("SD Card Symphony"))
            val oldPlayedAudioTop = composeRule.onNodeWithText("SD Card Symphony").getUnclippedBoundsInRoot().top
            assertTrue("Newest device audio must appear above older played audio in Recent", newAudioTop < oldPlayedAudioTop)

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_cat_recent_videos").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_library_list")
                .performScrollToNode(hasText("Newest Device Clip"))
            val newVideoTop = composeRule.onNodeWithText("Newest Device Clip").getUnclippedBoundsInRoot().top
            composeRule.onNodeWithTag("video_library_list")
                .performScrollToNode(hasText("SD Travel Reel"))
            val oldPlayedVideoTop = composeRule.onNodeWithText("SD Travel Reel").getUnclippedBoundsInRoot().top
            assertTrue("Newest device video must appear above older played video in Recent", newVideoTop < oldPlayedVideoTop)
        }
    }

    @Test
    fun `video player supports transport queue next previous seek 10s skip speed aspect ratio and touch lock`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_play_pause_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_previous_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_next_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_rewind_10s_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_forward_10s_button").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_seek_slider").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_current_time").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_duration_time").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_play_pause_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_play_pause_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:10").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_rewind_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:00").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_seek_slider")
                .performSemanticsAction(SemanticsActions.SetProgress) { action ->
                    action(65_000f)
                }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("1:05").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Mountain Drone", vm.uiState.value.activeVideoPlayback?.title)

            composeRule.onNodeWithTag("video_player_previous_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Aurora Borealis 4K", vm.uiState.value.activeVideoPlayback?.title)

            composeRule.onNodeWithTag("video_player_speed_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_speed_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_speed_chip_1_5").performClick()
            composeRule.waitForIdle()
            assertEquals(1.5f, vm.uiState.value.videoPlaybackSpeed, 0.01f)
            composeRule.onNodeWithTag("video_speed_chip_0_25").performClick()
            composeRule.waitForIdle()
            assertEquals(0.25f, vm.uiState.value.videoPlaybackSpeed, 0.01f)
            composeRule.onNodeWithTag("video_speed_chip_2_0").performClick()
            composeRule.waitForIdle()
            assertEquals(2.0f, vm.uiState.value.videoPlaybackSpeed, 0.01f)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_aspect_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_aspect_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_aspect_chip_fill").performClick()
            composeRule.waitForIdle()
            assertEquals(VideoAspectRatio.FILL, vm.uiState.value.videoAspectRatio)
            composeRule.onNodeWithTag("video_aspect_chip_crop").performClick()
            composeRule.waitForIdle()
            assertEquals(VideoAspectRatio.CROP, vm.uiState.value.videoAspectRatio)
            composeRule.onNodeWithTag("video_aspect_chip_stretch").performClick()
            composeRule.waitForIdle()
            assertEquals(VideoAspectRatio.STRETCH, vm.uiState.value.videoAspectRatio)
            composeRule.onNodeWithTag("video_aspect_chip_fit").performClick()
            composeRule.waitForIdle()
            assertEquals(VideoAspectRatio.FIT, vm.uiState.value.videoAspectRatio)
            composeRule.onNodeWithTag("video_aspect_chip_original").performClick()
            composeRule.waitForIdle()
            assertEquals(VideoAspectRatio.ORIGINAL, vm.uiState.value.videoAspectRatio)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_touch_lock_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_play_pause_button").assertDoesNotExist()
            composeRule.onNodeWithTag("video_player_gesture_surface").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_unlock_touch_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_play_pause_button").assertIsDisplayed()
        }
    }

    @Test
    fun `video player adjusts brightness contrast saturation vibrance orientation fullscreen volume subtitles and audiofx`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_visuals_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_visuals_sheet").assertIsDisplayed()

            composeRule.onNodeWithTag("video_slider_brightness")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(0.85f) }
            composeRule.onNodeWithTag("video_slider_contrast")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(1.45f) }
            composeRule.onNodeWithTag("video_slider_saturation")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(1.60f) }
            composeRule.onNodeWithTag("video_slider_vibrance")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(0.65f) }
            composeRule.waitForIdle()

            val visuals = vm.uiState.value.videoVisualAdjustments
            assertEquals(0.85f, visuals.brightness, 0.02f)
            assertEquals(1.45f, visuals.contrast, 0.02f)
            assertEquals(1.60f, visuals.saturation, 0.02f)
            assertEquals(0.65f, visuals.vibrance, 0.02f)
            scenario.onActivity { activity ->
                assertEquals(0.85f, activity.window.attributes.screenBrightness, 0.02f)
            }

            composeRule.onNodeWithTag("video_visual_reset_button").performClick()
            composeRule.waitForIdle()
            assertTrue(vm.uiState.value.videoVisualAdjustments.isDefault)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_rotate_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
            }

            composeRule.onNodeWithTag("video_player_orientation_lock_button").performClick()
            composeRule.waitForIdle()
            assertTrue(vm.uiState.value.videoOrientationLocked)
            composeRule.onNodeWithTag("video_player_orientation_lock_button").performClick()
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.videoOrientationLocked)

            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_volume_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_volume_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_volume_mute_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            vm.setVideoSubtitleTrack(
                VideoSubtitleTrack(
                    uriString = "content://subtitles/sample.srt",
                    displayName = "sample.srt",
                    enabled = true,
                ),
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_subtitles_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_subtitles_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_subtitle_loaded_name").assertIsDisplayed()
            composeRule.onNodeWithTag("video_subtitles_toggle_switch").performClick()
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.activeVideoSubtitle!!.enabled)
            composeRule.onNodeWithTag("video_subtitles_clear_button").performClick()
            composeRule.waitForIdle()
            assertEquals(null, vm.uiState.value.activeVideoSubtitle)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_audiofx_button").performClick()
            composeRule.waitForIdle()
            assertEquals(com.example.core.model.DspPlaybackTarget.VIDEO, vm.uiState.value.activeDspTarget)
            composeRule.onNodeWithText(app.getString(R.string.audiofx_target_video)).assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_eq_horizontal_rack").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_eq_band_2")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(1400f) }
            composeRule.waitForIdle()
            assertEquals(1400, vm.uiState.value.audioFxSettings.eqBandLevelsMb[2])
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertDoesNotExist()
            assertEquals(com.example.core.model.DspPlaybackTarget.STANDBY, vm.uiState.value.activeDspTarget)
            scenario.onActivity { activity ->
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
            }
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `landscape video HUD never overlaps controls or status navigation and cutout safe areas`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            var density = 1f
            fun dispatchSimulatedLandscapeInsets() {
                scenario.onActivity { activity ->
                    density = activity.resources.displayMetrics.density
                    val decor = activity.window.decorView
                    val statusPx = (24 * density).toInt()
                    val navRightPx = (48 * density).toInt()
                    val navBottomPx = (20 * density).toInt()
                    val cutoutLeftPx = (36 * density).toInt()
                    val simulated = WindowInsetsCompat.Builder()
                        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, navRightPx, navBottomPx))
                        .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                        .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, navRightPx, navBottomPx))
                        .setDisplayCutout(
                            DisplayCutoutCompat(
                                Insets.of(cutoutLeftPx, 0, 0, 0),
                                android.graphics.Rect(0, 100, cutoutLeftPx, 220),
                                null,
                                null,
                                null,
                                Insets.NONE,
                            ),
                        )
                        .build()
                    fun dispatchInsetsRecursively(target: View) {
                        ViewCompat.dispatchApplyWindowInsets(target, simulated)
                        if (target is ViewGroup) {
                            for (i in 0 until target.childCount) {
                                dispatchInsetsRecursively(target.getChildAt(i))
                            }
                        }
                    }
                    val contentRoot = decor.findViewById<ViewGroup>(android.R.id.content) ?: decor
                    dispatchInsetsRecursively(contentRoot)
                }
                composeRule.waitForIdle()
            }

            fun assertLandscapeHudSafeAndNonOverlapping() {
                val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
                val topBar = composeRule.onNodeWithTag("video_player_top_bar").getUnclippedBoundsInRoot()
                val centerControls = composeRule.onNodeWithTag("video_player_center_controls").getUnclippedBoundsInRoot()
                val bottomDock = composeRule.onNodeWithTag("video_player_bottom_dock").getUnclippedBoundsInRoot()

                composeRule.onNodeWithTag("video_player_top_bar").assertIsDisplayed()
                composeRule.onNodeWithTag("video_player_center_controls").assertIsDisplayed()
                composeRule.onNodeWithTag("video_player_bottom_dock").assertIsDisplayed()

                assertTrue(
                    "Top bar bottom (${topBar.bottom}) must stay above center controls top (${centerControls.top})",
                    topBar.bottom <= centerControls.top,
                )
                assertTrue(
                    "Center controls bottom (${centerControls.bottom}) must stay above bottom dock top (${bottomDock.top})",
                    centerControls.bottom <= bottomDock.top,
                )
                assertTrue(
                    "Top bar (${topBar.top}) must respect status bar inset",
                    topBar.top.value >= 24f - 1f,
                )
                assertTrue(
                    "Top bar (${topBar.left}) must respect left cutout inset",
                    topBar.left.value >= 36f - 1f,
                )
                assertTrue(
                    "Top bar (${topBar.right}) must respect right navigation bar inset (root=${rootBounds.right})",
                    topBar.right.value <= rootBounds.right.value - 48f + 1f,
                )
                assertTrue(
                    "Bottom dock (${bottomDock.bottom}) must respect bottom navigation bar inset (root=${rootBounds.bottom})",
                    bottomDock.bottom.value <= rootBounds.bottom.value - 20f + 1f,
                )
                assertTrue(
                    "Bottom dock (${bottomDock.left}) must respect left cutout inset",
                    bottomDock.left.value >= 36f - 1f,
                )
                assertTrue(
                    "Bottom dock (${bottomDock.right}) must respect right navigation bar inset (root=${rootBounds.right})",
                    bottomDock.right.value <= rootBounds.right.value - 48f + 1f,
                )
            }

            dispatchSimulatedLandscapeInsets()
            assertLandscapeHudSafeAndNonOverlapping()

            // Toggle immersive fullscreen and ensure safe insets still hold
            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            dispatchSimulatedLandscapeInsets()
            assertLandscapeHudSafeAndNonOverlapping()
        }
    }

    @Test
    fun `video player synchronizes smart previous single item queue volume mute hardware broadcast and subtitle position`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (maxVol / 2).coerceAtLeast(1), 0)

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            // Seek forward twice (+20s) -> Previous (>3s) restarts current video to 0:00
            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:20").assertIsDisplayed()

            composeRule.onNodeWithTag("video_player_previous_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Aurora Borealis 4K", vm.uiState.value.activeVideoPlayback?.title)
            composeRule.onNodeWithText("0:00").assertIsDisplayed()

            // Clicking Previous at 0:00 moves to previous item in multi-item queue
            composeRule.onNodeWithTag("video_player_previous_button").performClick()
            composeRule.waitForIdle()
            assertEquals("SD Travel Reel", vm.uiState.value.activeVideoPlayback?.title)

            // Single-item queue: Next restarts cleanly instead of being dead/disabled
            val single = vm.uiState.value.allVideos.first()
            vm.onVideoSelected(single, queue = listOf(single), queueLabel = "Single")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:10").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals(single.title, vm.uiState.value.activeVideoPlayback?.title)
            composeRule.onNodeWithText("0:00").assertIsDisplayed()

            // Subtitles toggle keeps current playback seek position intact
            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:10").assertIsDisplayed()
            vm.setVideoSubtitleTrack(
                VideoSubtitleTrack(
                    uriString = "content://subtitles/sample.srt",
                    displayName = "sample.srt",
                    enabled = true,
                ),
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_subtitles_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_subtitles_toggle_switch").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:10").assertIsDisplayed()

            // Volume sheet slider + mute + external system volume broadcast synchronization
            composeRule.onNodeWithTag("video_player_volume_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_slider_volume")
                .performSemanticsAction(SemanticsActions.SetProgress) { it(0.6f) }
            composeRule.waitForIdle()
            assertTrue(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0)

            composeRule.onNodeWithTag("video_volume_mute_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_volume_sheet_percentage").assertTextEquals("0%")

            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
            app.sendBroadcast(Intent("android.media.VOLUME_CHANGED_ACTION"))
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_volume_sheet_percentage").assertTextEquals("100%")
        }
    }

    private fun findAllPlayerViews(root: View): List<PlayerView> {
        val result = mutableListOf<PlayerView>()
        if (root is PlayerView) {
            result += root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                result += findAllPlayerViews(root.getChildAt(i))
            }
        }
        return result
    }

    private fun assertBlackEdgeToEdgePlayerWindow(activity: MainActivity) {
        val decor = activity.window.decorView
        val bg = decor.background as? ColorDrawable
        assertEquals("Window background must be pure black during video playback", Color.BLACK, bg?.color)

        val controller = WindowCompat.getInsetsController(activity.window, decor)
        assertFalse("Status bar icons must be light on dark video backdrop", controller.isAppearanceLightStatusBars)
        assertFalse("Nav bar icons must be light on dark video backdrop", controller.isAppearanceLightNavigationBars)

        val playerViews = findAllPlayerViews(decor)
        assertTrue("Expected inflated Media3 PlayerView in window", playerViews.isNotEmpty())
        val pv = playerViews.last()
        assertTrue(
            "Full PlayerView must use SurfaceView for hardware-accelerated zero-copy video rendering",
            pv.videoSurfaceView is SurfaceView,
        )
        assertEquals(
            "PlayerView background must be black for letterbox/pillarbox regions",
            Color.BLACK,
            (pv.background as? ColorDrawable)?.color,
        )
        val shutterView = pv.findViewById<View>(androidx.media3.ui.R.id.exo_shutter)
        assertEquals(
            "Media3 shutter view must be black to prevent white loading flashes",
            Color.BLACK,
            (shutterView?.background as? ColorDrawable)?.color,
        )
        val contentFrame = pv.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
        assertEquals(
            "Media3 content frame must be black for letterbox/pillarbox regions",
            Color.BLACK,
            (contentFrame?.background as? ColorDrawable)?.color,
        )
        assertNoWhiteViewBackgrounds(decor, activity.getColor(R.color.playfi_white))
    }

    private fun assertNoWhiteViewBackgrounds(root: View, playFiWhite: Int) {
        val bg = root.background as? ColorDrawable
        if (bg != null && bg.alpha > 0) {
            assertFalse(
                "View ${root.javaClass.simpleName} inside video player must not have white background",
                bg.color == Color.WHITE || bg.color == playFiWhite,
            )
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                assertNoWhiteViewBackgrounds(root.getChildAt(i), playFiWhite)
            }
        }
    }

    private fun assertNormalPlayFiBlackWindow(activity: MainActivity) {
        val decor = activity.window.decorView
        val bg = decor.background as? ColorDrawable
        assertEquals(
            "Normal PlayFi screens must use pure black window background",
            activity.getColor(R.color.playfi_black),
            bg?.color,
        )
        val controller = WindowCompat.getInsetsController(activity.window, decor)
        assertFalse("PlayFi black screens must use light status bar icons", controller.isAppearanceLightStatusBars)
        assertFalse("PlayFi black screens must use light nav bar icons", controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun `portrait video renders edge to edge on black SurfaceView surface and restores black PlayFi theme on minimize and close`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            scenario.onActivity { assertNormalPlayFiBlackWindow(it) }

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_floating_background").assertDoesNotExist()

            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val playerBounds = composeRule.onNodeWithTag("video_player_root").getUnclippedBoundsInRoot()
            assertEquals(rootBounds.left.value, playerBounds.left.value, 0.5f)
            assertEquals(rootBounds.top.value, playerBounds.top.value, 0.5f)
            assertEquals(rootBounds.right.value, playerBounds.right.value, 0.5f)
            assertEquals(rootBounds.bottom.value, playerBounds.bottom.value, 0.5f)

            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            // Minimize to floating mini player -> PlayFi black theme returns & mini player uses TextureView
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            scenario.onActivity { activity ->
                assertNormalPlayFiBlackWindow(activity)
                val miniPlayerView = findAllPlayerViews(activity.window.decorView).last()
                assertTrue(
                    "Mini video player must preserve TextureView for rounded draggable clipping",
                    miniPlayerView.videoSurfaceView is TextureView,
                )
            }

            // Expand back -> black edge-to-edge surface returns cleanly
            composeRule.onNodeWithTag("mini_video_expand_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()
            composeRule.onNodeWithTag("playfi_floating_background").assertDoesNotExist()
            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            // Close -> PlayFi black theme restored
            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertDoesNotExist()
            composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
            scenario.onActivity { assertNormalPlayFiBlackWindow(it) }
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `landscape and fullscreen video transitions preserve black surface aspect modes and overlay controls`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val playerBounds = composeRule.onNodeWithTag("video_player_root").getUnclippedBoundsInRoot()
            assertEquals(rootBounds.left.value, playerBounds.left.value, 0.5f)
            assertEquals(rootBounds.top.value, playerBounds.top.value, 0.5f)
            assertEquals(rootBounds.right.value, playerBounds.right.value, 0.5f)
            assertEquals(rootBounds.bottom.value, playerBounds.bottom.value, 0.5f)

            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            // Verify aspect ratio options apply cleanly onto black SurfaceView PlayerView
            composeRule.onNodeWithTag("video_player_aspect_button").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("video_aspect_chip_fill").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val pv = findAllPlayerViews(activity.window.decorView).last()
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, pv.resizeMode)
                assertBlackEdgeToEdgePlayerWindow(activity)
            }

            composeRule.onNodeWithTag("video_aspect_chip_stretch").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val pv = findAllPlayerViews(activity.window.decorView).last()
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FILL, pv.resizeMode)
            }

            composeRule.onNodeWithTag("video_aspect_chip_fit").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val pv = findAllPlayerViews(activity.window.decorView).last()
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, pv.resizeMode)
            }
            composeRule.onNodeWithTag("video_aspect_chip_original").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val pv = findAllPlayerViews(activity.window.decorView).last()
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, pv.resizeMode)
            }

            // Dismiss aspect sheet and confirm immersive black surface + controls overlay still work
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_play_pause_button").assertIsDisplayed()
            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            // Toggle fullscreen button off and back on
            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }
        }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q], qualifiers = "w840dp-h360dp-land")
    fun `android 10 landscape fullscreen preserves cached safe HUD insets and avoids bar overlap even when system bars collapse`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            lateinit var latestApi29Insets: WindowInsetsCompat
            fun dispatchApi29Insets(statusTopDp: Int, navRightDp: Int, navBottomDp: Int, cutoutLeftDp: Int) {
                scenario.onActivity { activity ->
                    val density = activity.resources.displayMetrics.density
                    val statusPx = (statusTopDp * density).toInt()
                    val navRightPx = (navRightDp * density).toInt()
                    val navBottomPx = (navBottomDp * density).toInt()
                    val cutoutLeftPx = (cutoutLeftDp * density).toInt()
                    val cutoutCompat = DisplayCutoutCompat(
                        Insets.of(cutoutLeftPx, 0, 0, 0),
                        android.graphics.Rect(0, 80, cutoutLeftPx, 200),
                        null,
                        null,
                        null,
                        Insets.NONE,
                    )
                    @Suppress("DEPRECATION")
                    val insets = WindowInsetsCompat.Builder()
                        .setSystemWindowInsets(Insets.of(0, statusPx, navRightPx, navBottomPx))
                        .setStableInsets(Insets.of(0, statusPx, navRightPx, navBottomPx))
                        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, navRightPx, navBottomPx))
                        .setDisplayCutout(cutoutCompat)
                        .build()
                    latestApi29Insets = insets
                    val contentRoot = activity.window.decorView.findViewById<ViewGroup>(android.R.id.content)
                        ?: activity.window.decorView

                    // On Android 10 (API 29), ViewCompat.toWindowInsetsCompat(..., view) reads
                    // view.getRootWindowInsets() from View.mAttachInfo / ViewRootImpl for DisplayCutout.
                    runCatching {
                        val attachInfoField = View::class.java.getDeclaredField("mAttachInfo").apply {
                            isAccessible = true
                        }
                        val attachInfo = attachInfoField.get(contentRoot)
                        if (attachInfo != null) {
                            attachInfo.javaClass.getDeclaredField("mContentInsets").apply {
                                isAccessible = true
                                (get(attachInfo) as? android.graphics.Rect)?.set(0, statusPx, navRightPx, navBottomPx)
                            }
                            if (statusPx > 0 || navRightPx > 0 || navBottomPx > 0) {
                                attachInfo.javaClass.getDeclaredField("mStableInsets").apply {
                                    isAccessible = true
                                    (get(attachInfo) as? android.graphics.Rect)?.set(0, statusPx, navRightPx, navBottomPx)
                                }
                            }
                            val cutoutWrapper = attachInfo.javaClass.getDeclaredField("mDisplayCutout").apply {
                                isAccessible = true
                            }.get(attachInfo)
                            insets.toWindowInsets()?.displayCutout?.let { platformCutout ->
                                cutoutWrapper?.javaClass?.getMethod("set", android.view.DisplayCutout::class.java)
                                    ?.invoke(cutoutWrapper, platformCutout)
                            }
                            val viewRootImpl = attachInfo.javaClass.getDeclaredField("mViewRootImpl").apply {
                                isAccessible = true
                            }.get(attachInfo)
                            viewRootImpl?.javaClass?.getDeclaredField("mLastWindowInsets")?.apply {
                                isAccessible = true
                                set(viewRootImpl, insets.toWindowInsets())
                            }
                        }
                    }

                    ViewCompat.setOnApplyWindowInsetsListener(contentRoot) { view, _ ->
                        val effective = latestApi29Insets
                        if (view is ViewGroup) {
                            for (i in 0 until view.childCount) {
                                ViewCompat.dispatchApplyWindowInsets(view.getChildAt(i), effective)
                            }
                        }
                        WindowInsetsCompat.CONSUMED
                    }
                    fun dispatchRecursively(target: View) {
                        ViewCompat.dispatchApplyWindowInsets(target, insets)
                        if (target is ViewGroup) {
                            for (i in 0 until target.childCount) {
                                dispatchRecursively(target.getChildAt(i))
                            }
                        }
                    }
                    dispatchRecursively(contentRoot)
                }
                composeRule.waitForIdle()
            }

            // 1) Initial visible bar & cutout insets while on PlayFi library before fullscreen video hides bars
            dispatchApi29Insets(statusTopDp = 24, navRightDp = 48, navBottomDp = 20, cutoutLeftDp = 36)

            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            // 2) Simulate Android 10 immersive fullscreen collapsing systemBars to 0x0
            dispatchApi29Insets(statusTopDp = 0, navRightDp = 0, navBottomDp = 0, cutoutLeftDp = 36)

            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()
            val topBar = composeRule.onNodeWithTag("video_player_top_bar").getUnclippedBoundsInRoot()
            val centerControls = composeRule.onNodeWithTag("video_player_center_controls").getUnclippedBoundsInRoot()
            val bottomDock = composeRule.onNodeWithTag("video_player_bottom_dock").getUnclippedBoundsInRoot()

            assertTrue(topBar.bottom <= centerControls.top)
            assertTrue(centerControls.bottom <= bottomDock.top)
            assertTrue("Cached Android 10 top bar inset must stay >= 24dp (was ${topBar.top})", topBar.top.value >= 24f - 1f)
            assertTrue("Cached Android 10 right nav inset must stay >= 48dp", topBar.right.value <= rootBounds.right.value - 48f + 1f)
            assertTrue("Cached Android 10 bottom nav inset must stay >= 20dp", bottomDock.bottom.value <= rootBounds.bottom.value - 20f + 1f)
            assertTrue("Cutout left inset must stay >= 36dp", bottomDock.left.value >= 36f - 1f)

            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }
        }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `android 10 video player supports SurfaceView black background speed volume smart previous mini player and audio video switching`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            // Start audio track first
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Midnight Horizon").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                vm.uiState.value.activeAudio?.title == "Midnight Horizon" &&
                    vm.uiState.value.hasAudioPlaybackStarted
            }

            // Switch to video -> coordinated session pauses audio and starts video cleanly on SurfaceView + black background
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            assertFalse("Audio playback must pause when video starts", vm.uiState.value.isAudioPlaying)
            assertEquals("Aurora Borealis 4K", vm.uiState.value.activeVideoPlayback?.title)
            scenario.onActivity { assertBlackEdgeToEdgePlayerWindow(it) }

            // Seek forward -> Smart Previous >3s restarts in place WITHOUT bumping session id
            val initialSessionId = vm.uiState.value.videoPlaybackSessionId
            composeRule.onNodeWithTag("video_player_forward_10s_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("0:10").assertIsDisplayed()
            composeRule.onNodeWithTag("video_player_previous_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Aurora Borealis 4K", vm.uiState.value.activeVideoPlayback?.title)
            assertEquals(initialSessionId, vm.uiState.value.videoPlaybackSessionId)
            composeRule.onNodeWithText("0:00").assertIsDisplayed()

            // Next advances queue cleanly
            composeRule.onNodeWithTag("video_player_next_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Mountain Drone", vm.uiState.value.activeVideoPlayback?.title)

            // Playback speed & volume controls work on API 29
            composeRule.onNodeWithTag("video_player_speed_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_speed_chip_1_5").performClick()
            composeRule.waitForIdle()
            assertEquals(1.5f, vm.uiState.value.videoPlaybackSpeed, 0.01f)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            // Minimize to mini player -> restores black & orange PlayFi theme
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            scenario.onActivity { assertNormalPlayFiBlackWindow(it) }

            // Switch back to audio -> clears video session and resumes audio on PlayFi theme
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Midnight Horizon").performTouchInput {
                click(Offset(8f, centerY))
            }
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                vm.uiState.value.activeVideoPlayback == null &&
                    vm.uiState.value.activeAudio?.title == "Midnight Horizon" &&
                    vm.uiState.value.hasAudioPlaybackStarted
            }
            composeRule.waitForIdle()
            assertEquals(null, vm.uiState.value.activeVideoPlayback)
            assertTrue(vm.uiState.value.hasAudioPlaybackStarted)
            scenario.onActivity { assertNormalPlayFiBlackWindow(it) }
        }
    }

    @Test
    fun `compact floating video popups preserve original aspect ratio and playback without recreating or resizing video surface`() {
        val (scenario, vm) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            assertEquals(VideoAspectRatio.ORIGINAL, vm.uiState.value.videoAspectRatio)
            val initialSessionId = vm.uiState.value.videoPlaybackSessionId
            lateinit var initialPlayerView: PlayerView
            var initialWidth = 0
            var initialHeight = 0
            scenario.onActivity { activity ->
                initialPlayerView = findAllPlayerViews(activity.window.decorView).last()
                initialWidth = initialPlayerView.width
                initialHeight = initialPlayerView.height
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, initialPlayerView.resizeMode)
            }

            fun verifyPopupCompactAndPlaybackPreserved(
                openButtonTag: String,
                sheetTag: String,
                closeButtonTag: String,
                maxAllowedWidthDp: Float,
                maxAllowedHeightDp: Float,
            ) {
                composeRule.onNodeWithTag(openButtonTag).performScrollTo().performClick()
                composeRule.waitForIdle()

                composeRule.onNodeWithTag(sheetTag).assertIsDisplayed()
                val popupBounds = composeRule.onNodeWithTag("video_popup_container").getUnclippedBoundsInRoot()
                val popupWidth = popupBounds.right.value - popupBounds.left.value
                val popupHeight = popupBounds.bottom.value - popupBounds.top.value
                assertTrue(
                    "Popup $sheetTag width $popupWidth must be <= $maxAllowedWidthDp dp",
                    popupWidth <= maxAllowedWidthDp + 1f,
                )
                val extraDiag = if (sheetTag == "video_visuals_sheet") {
                    val cell = composeRule.onNodeWithTag("video_visual_cell_brightness").getUnclippedBoundsInRoot()
                    val slider = composeRule.onNodeWithTag("video_slider_brightness").getUnclippedBoundsInRoot()
                    " (cellH=${cell.bottom.value - cell.top.value}, sliderH=${slider.bottom.value - slider.top.value})"
                } else {
                    ""
                }
                assertTrue(
                    "Popup $sheetTag height $popupHeight$extraDiag must be <= $maxAllowedHeightDp dp",
                    popupHeight <= maxAllowedHeightDp + 1f,
                )

                scenario.onActivity { activity ->
                    val currentPv = findAllPlayerViews(activity.window.decorView).last()
                    assertTrue("PlayerView instance must not be recreated when opening $sheetTag", currentPv === initialPlayerView)
                    assertEquals(initialWidth, currentPv.width)
                    assertEquals(initialHeight, currentPv.height)
                    assertEquals(initialSessionId, vm.uiState.value.videoPlaybackSessionId)
                }

                composeRule.onNodeWithTag(closeButtonTag).performClick()
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("video_popup_container").assertDoesNotExist()
            }

            verifyPopupCompactAndPlaybackPreserved(
                openButtonTag = "video_player_visuals_button",
                sheetTag = "video_visuals_sheet",
                closeButtonTag = "video_visual_close_button",
                maxAllowedWidthDp = 380f,
                maxAllowedHeightDp = 280f,
            )
            verifyPopupCompactAndPlaybackPreserved(
                openButtonTag = "video_player_aspect_button",
                sheetTag = "video_aspect_sheet",
                closeButtonTag = "video_aspect_close_button",
                maxAllowedWidthDp = 320f,
                maxAllowedHeightDp = 160f,
            )
            verifyPopupCompactAndPlaybackPreserved(
                openButtonTag = "video_player_speed_button",
                sheetTag = "video_speed_sheet",
                closeButtonTag = "video_speed_close_button",
                maxAllowedWidthDp = 320f,
                maxAllowedHeightDp = 160f,
            )
            verifyPopupCompactAndPlaybackPreserved(
                openButtonTag = "video_player_volume_button",
                sheetTag = "video_volume_sheet",
                closeButtonTag = "video_volume_close_button",
                maxAllowedWidthDp = 280f,
                maxAllowedHeightDp = 120f,
            )
            verifyPopupCompactAndPlaybackPreserved(
                openButtonTag = "video_player_subtitles_button",
                sheetTag = "video_subtitles_sheet",
                closeButtonTag = "video_subtitles_close_button",
                maxAllowedWidthDp = 310f,
                maxAllowedHeightDp = 160f,
            )

            // Scrim tap dismisses popup cleanly without resizing video
            composeRule.onNodeWithTag("video_player_aspect_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_aspect_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_popup_scrim").performTouchInput {
                click(Offset(10f, 10f))
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_popup_container").assertDoesNotExist()
            scenario.onActivity { activity ->
                val currentPv = findAllPlayerViews(activity.window.decorView).last()
                assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, currentPv.resizeMode)
            }
        }
    }

    @Test
    @Config(qualifiers = "w840dp-h360dp-land")
    fun `landscape floating video popups stay centered compact and use two column visuals layout`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            val rootBounds = composeRule.onRoot().getUnclippedBoundsInRoot()

            composeRule.onNodeWithTag("video_player_visuals_button").performScrollTo().performClick()
            composeRule.waitForIdle()

            val container = composeRule.onNodeWithTag("video_popup_container").getUnclippedBoundsInRoot()
            val containerWidth = container.right.value - container.left.value
            val containerHeight = container.bottom.value - container.top.value
            assertTrue("Landscape visuals popup width $containerWidth must be <= 380dp", containerWidth <= 380f + 1f)
            assertTrue("Landscape visuals popup height $containerHeight must be <= 220dp", containerHeight <= 220f + 1f)

            val containerCenterX = (container.left.value + container.right.value) / 2f
            val rootCenterX = (rootBounds.left.value + rootBounds.right.value) / 2f
            assertTrue("Landscape popup must stay centered", kotlin.math.abs(containerCenterX - rootCenterX) < 32f)

            val brightnessBounds = composeRule.onNodeWithTag("video_visual_cell_brightness").getUnclippedBoundsInRoot()
            val contrastBounds = composeRule.onNodeWithTag("video_visual_cell_contrast").getUnclippedBoundsInRoot()
            val saturationBounds = composeRule.onNodeWithTag("video_visual_cell_saturation").getUnclippedBoundsInRoot()
            val vibranceBounds = composeRule.onNodeWithTag("video_visual_cell_vibrance").getUnclippedBoundsInRoot()

            assertTrue("Brightness and Contrast must share row 1 in 2-column landscape layout", brightnessBounds.right <= contrastBounds.left)
            assertTrue("Saturation and Vibrance must share row 2 in 2-column landscape layout", saturationBounds.right <= vibranceBounds.left)
            assertTrue("Row 2 must sit cleanly below Row 1", brightnessBounds.bottom.value <= saturationBounds.top.value + 1f)

            composeRule.onNodeWithTag("video_visual_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_popup_container").assertDoesNotExist()
        }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `fullscreen video hides system bars across orientation focus and HUD toggles and restores on exit or minimize`() {
        @Suppress("DEPRECATION")
        fun hasImmersiveHiddenFlags(decor: View): Boolean {
            val flags = decor.systemUiVisibility
            val required = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            return (flags and required) == required
        }

        @Suppress("DEPRECATION")
        fun hasVisibleSystemBarFlags(decor: View): Boolean {
            val flags = decor.systemUiVisibility
            return (flags and View.SYSTEM_UI_FLAG_FULLSCREEN) == 0 &&
                (flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) == 0
        }

        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                val decor = activity.window.decorView
                assertTrue(
                    "System bars must be hidden in immersive mode when video playback starts",
                    hasImmersiveHiddenFlags(decor),
                )
            }

            // Simulate landscape configuration change & window focus gain -> system bars must stay hidden
            scenario.onActivity { activity ->
                val landConfig = android.content.res.Configuration(activity.resources.configuration).apply {
                    orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
                }
                activity.onConfigurationChanged(landConfig)
                activity.onWindowFocusChanged(true)
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must remain hidden after orientation change and focus gain",
                    hasImmersiveHiddenFlags(activity.window.decorView),
                )
            }

            // Hide HUD controls (watching pure video) -> system bars must remain hidden
            composeRule.onNodeWithTag("video_player_gesture_surface").performTouchInput {
                click(Offset(12f, centerY))
            }
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_top_bar").assertDoesNotExist()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must remain hidden when HUD controls are hidden",
                    hasImmersiveHiddenFlags(activity.window.decorView),
                )
            }

            // Show HUD controls and toggle fullscreen OFF -> system bars must be restored
            composeRule.onNodeWithTag("video_player_gesture_surface").performTouchInput {
                click(Offset(12f, centerY))
            }
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must be shown when exiting fullscreen toggle",
                    hasVisibleSystemBarFlags(activity.window.decorView),
                )
            }

            // Toggle fullscreen back ON -> system bars must hide again
            composeRule.onNodeWithTag("video_player_fullscreen_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must hide again when re-entering fullscreen",
                    hasImmersiveHiddenFlags(activity.window.decorView),
                )
            }

            // Minimize to mini player -> system bars must be restored
            composeRule.onNodeWithTag("video_player_minimize_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must be shown when minimizing to mini video player",
                    hasVisibleSystemBarFlags(activity.window.decorView),
                )
            }

            // Expand back -> system bars must hide again
            composeRule.onNodeWithTag("mini_video_expand_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must hide again when expanding from mini video player",
                    hasImmersiveHiddenFlags(activity.window.decorView),
                )
            }

            // Close player -> system bars must be restored
            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(
                    "System bars must be restored when video player closes",
                    hasVisibleSystemBarFlags(activity.window.decorView),
                )
            }
        }
    }

    @Test
    @Config(sdk = [36])
    fun `api 36 video player maintains transient swipe immersive bars across rotation focus and HUD toggles`() {
        val (scenario, _) = launchMainActivity()
        scenario.use {
            composeRule.onNodeWithTag("bottom_nav_video").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Aurora Borealis 4K").performClick()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertEquals(
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                    controller.systemBarsBehavior,
                )
            }

            scenario.onActivity { activity ->
                val landConfig = android.content.res.Configuration(activity.resources.configuration).apply {
                    orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
                }
                activity.onConfigurationChanged(landConfig)
                activity.onWindowFocusChanged(true)
                shadowOf(Looper.getMainLooper()).idle()
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertEquals(
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                    controller.systemBarsBehavior,
                )
            }

            composeRule.onNodeWithTag("video_player_gesture_surface").performTouchInput {
                click(Offset(12f, centerY))
            }
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_top_bar").assertDoesNotExist()
            scenario.onActivity { activity ->
                shadowOf(Looper.getMainLooper()).idle()
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                assertEquals(
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                    controller.systemBarsBehavior,
                )
            }

            composeRule.onNodeWithTag("video_player_gesture_surface").performTouchInput {
                click(Offset(12f, centerY))
            }
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_close_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertDoesNotExist()
        }
    }
}
