package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.DspPlaybackTarget
import com.example.core.playback.PlayFiAudioController
import com.example.core.playback.PlayFiDspEngine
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
class PlayFiPlaybackSessionRobolectricTest {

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

    private fun launchReadyApp(): Pair<ActivityScenario<MainActivity>, PlayFiLibraryViewModel> {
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
    fun `repeated switching between audio and video preserves coordinated session and restores audio state`() {
        val (scenario, vm) = launchReadyApp()
        scenario.use {
            val audios = vm.uiState.value.allAudios
            val videos = vm.uiState.value.allVideos
            val synthQueue = audios.filter { it.folderName == "Synth" }
            val nightDrive = synthQueue.first { it.title == "Night Drive" }
            val firstVideo = videos[0]
            val secondVideo = videos[1]

            // Cycle 1: Play audio (before looper drains fake URI failure), seek to 45s, switch to video while playing
            vm.onAudioSelected(
                audio = nightDrive,
                forceRestart = true,
                queue = synthQueue,
                queueLabel = "Synth",
            )
            vm.seekAudioTo(45_000L)
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals(45_000L, vm.uiState.value.audioPositionMs)

            // Switch to video -> audio stops immediately, video takes DSP, position 45s & audio track preserved
            vm.onVideoSelected(firstVideo, queue = videos, queueLabel = "All")
            assertFalse(vm.uiState.value.isAudioPlaying)
            assertEquals(firstVideo.uriString, vm.uiState.value.activeVideoPlayback?.uriString)
            assertEquals(DspPlaybackTarget.VIDEO, vm.uiState.value.activeDspTarget)
            assertEquals(45_000L, vm.uiState.value.audioPositionMs)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_player_root").assertIsDisplayed()

            // Switch to another video while in video mode -> suspended audio snapshot must remain intact
            vm.playNextVideo()
            composeRule.waitForIdle()
            assertEquals(secondVideo.uriString, vm.uiState.value.activeVideoPlayback?.uriString)
            assertFalse(vm.uiState.value.isAudioPlaying)

            // Close video -> restores Night Drive, Synth queue, and resumes from 45s
            vm.dismissVideoPlayer()
            assertNull(vm.uiState.value.activeVideoPlayback)
            assertFalse(vm.uiState.value.isVideoPlaying)
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals("Synth", vm.uiState.value.queueLabel)
            assertEquals(45_000L, vm.uiState.value.audioPositionMs)
            assertTrue(vm.uiState.value.hasAudioPlaybackStarted)
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals(DspPlaybackTarget.AUDIO, vm.uiState.value.activeDspTarget)

            // Drain main looper (robolectric fake URI completes/errors asynchronously) -> audio now paused at 45s
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.isAudioPlaying)
            assertEquals(45_000L, vm.uiState.value.audioPositionMs)

            // Cycle 2: Audio is paused at 45s -> switch to video -> close video -> audio must remain PAUSED at 45s
            vm.onVideoSelected(firstVideo)
            composeRule.waitForIdle()
            assertFalse(vm.uiState.value.isAudioPlaying)
            assertEquals(DspPlaybackTarget.VIDEO, vm.uiState.value.activeDspTarget)

            vm.dismissVideoPlayer()
            composeRule.waitForIdle()
            assertNull(vm.uiState.value.activeVideoPlayback)
            assertEquals("Night Drive", vm.uiState.value.activeAudio?.title)
            assertEquals(45_000L, vm.uiState.value.audioPositionMs)
            assertTrue(vm.uiState.value.hasAudioPlaybackStarted)
            assertFalse(vm.uiState.value.isAudioPlaying)
            assertEquals(DspPlaybackTarget.STANDBY, vm.uiState.value.activeDspTarget)

            // Cycle 3: Start video, minimize it, then start another audio track -> video MUST stop & dismiss
            vm.onVideoSelected(firstVideo)
            vm.minimizeVideoPlayer()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertIsDisplayed()
            assertNotNull(vm.uiState.value.activeVideoPlayback)

            val solarDrift = audios.first { it.title == "Solar Drift" }
            vm.onAudioSelected(solarDrift, forceRestart = true, queue = audios, queueLabel = "All")
            assertNull(vm.uiState.value.activeVideoPlayback)
            assertFalse(vm.uiState.value.isVideoMinimized)
            assertFalse(vm.uiState.value.isVideoPlaying)
            assertEquals("Solar Drift", vm.uiState.value.activeAudio?.title)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("mini_video_player_root").assertDoesNotExist()
            composeRule.onNodeWithTag("mini_audio_player_bar").assertIsDisplayed()
        }
    }

    @Test
    fun `audio player always reflects active track title artwork uri progress seek and transport controls`() {
        val (scenario, vm) = launchReadyApp()
        scenario.use {
            // Select track from Audio Library -> opens Audio Player with exact track & album art URI
            composeRule.onNodeWithTag("bottom_nav_audio").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_library_list")
                .performScrollToNode(hasText("Solar Drift"))
            composeRule.onNodeWithText("Solar Drift").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("bottom_nav_audio_player").assertIsSelected()
            composeRule.onNodeWithText("Solar Drift").assertIsDisplayed()
            composeRule.onNodeWithText("Kairo Beats").assertIsDisplayed()
            assertEquals("content://media/external/audio/albumart/11", vm.uiState.value.activeAudio?.albumArtUriString)
            assertEquals(192_000L, vm.uiState.value.audioDurationMs)

            // Seek slider updates position and clamps cleanly
            composeRule.onNodeWithTag("audio_player_seek_slider")
                .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                    setProgress(0.5f)
                }
            composeRule.waitForIdle()
            assertEquals(96_000L, vm.uiState.value.audioPositionMs)
            composeRule.onNodeWithTag("audio_player_current_time").assertIsDisplayed()
            composeRule.onNodeWithText("1:36").assertIsDisplayed()

            // Play/Pause button starts playback from seeked position (doesn't wipe 96s back to 0s)
            composeRule.onNodeWithTag("audio_player_play_pause_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals(96_000L, vm.uiState.value.audioPositionMs)
            composeRule.waitForIdle()

            // Next button advances queue to Studio Session, resets progress to 0s, and starts playback
            composeRule.onNodeWithTag("audio_player_next_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            composeRule.waitForIdle()
            assertEquals("Studio Session", vm.uiState.value.activeAudio?.title)
            assertEquals("content://media/external/audio/albumart/12", vm.uiState.value.activeAudio?.albumArtUriString)
            assertEquals(0L, vm.uiState.value.audioPositionMs)
            composeRule.onNodeWithText("Studio Session").assertIsDisplayed()
            composeRule.onNodeWithText("0:00").assertIsDisplayed()

            // Previous immediately steps back to preceding track (Solar Drift) even when position > 3s and starts playback
            vm.seekAudioTo(20_000L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_previous_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals("Solar Drift", vm.uiState.value.activeAudio?.title)
            assertEquals(0L, vm.uiState.value.audioPositionMs)
            composeRule.waitForIdle()

            // Continuing Previous steps back to earlier track (SD Card Symphony) and starts playback
            composeRule.onNodeWithTag("audio_player_previous_button").performClick()
            assertTrue(vm.uiState.value.isAudioPlaying)
            assertEquals("SD Card Symphony", vm.uiState.value.activeAudio?.title)
            composeRule.waitForIdle()

            // Redesigned player removes duplicate top header and fits all controls in viewport
            composeRule.onNodeWithText(app.getString(R.string.audio_player_now_playing)).assertDoesNotExist()
            composeRule.onNodeWithTag("audio_player_shuffle_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_repeat_button").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_playlist_shortcut").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_favorite_shortcut").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_fx_shortcut").assertIsDisplayed()
            composeRule.onNodeWithTag("audio_player_more_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audio_player_more_sheet").assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_genre)).assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_folder)).assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_size)).assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_bitrate)).assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_channels)).assertIsDisplayed()
        }
    }

    @Test
    fun `rapid audio controller track switches never leave multiple tracks active simultaneously`() {
        val dspEngine = PlayFiDspEngine()
        val controller = PlayFiAudioController(app, dspEngine)
        val states = mutableListOf<Triple<String?, Boolean, Long>>()

        try {
            for (i in 1..6) {
                val uri = "content://media/external/audio/media/$i"
                controller.playOrToggle(
                    uriString = uri,
                    forceRestart = true,
                    onStateChanged = { activeUri, playing, duration ->
                        states += Triple(activeUri, playing, duration)
                    },
                )
            }
            assertTrue(controller.hasActiveTrackFor("content://media/external/audio/media/6"))
            assertFalse(controller.hasActiveTrackFor("content://media/external/audio/media/1"))

            controller.stop()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(controller.hasActiveTrack())
            assertFalse(controller.isPlaying())
        } finally {
            controller.stop()
            dspEngine.releaseAll()
        }
    }
}
