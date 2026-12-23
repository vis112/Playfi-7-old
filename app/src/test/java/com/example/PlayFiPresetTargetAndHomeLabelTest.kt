package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.CustomAudioFxPresetRepository
import com.example.core.data.PresetMutationResult
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.CustomPresetTarget
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.feature.home.PlayFiLibraryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class PlayFiPresetTargetAndHomeLabelTest {

    @get:Rule
    val composeRule = androidx.compose.ui.test.junit4.createEmptyComposeRule()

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
        PlayFiAudioPlaybackHost.clearForApplication(app)
        CustomAudioFxPresetRepository.closeForTest(app)
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        app.filesDir.resolve("datastore").deleteRecursively()
        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)
    }

    @After
    fun tearDown() {
        PlayFiAudioPlaybackHost.clearForApplication(app)
        CustomAudioFxPresetRepository.closeForTest(app)
    }

    @Test
    fun `repository persists For Video For Audio and For Both targets and preserves target on duplicate`() = runBlocking {
        val repo = CustomAudioFxPresetRepository(app)

        val videoRes = repo.saveNewPreset(
            name = "Cinema Voice",
            settings = AudioFxSettings(inputGainDb = 2.0f, trebleBoostEnabled = true),
            target = CustomPresetTarget.VIDEO,
        )
        val audioRes = repo.saveNewPreset(
            name = "Deep Bass",
            settings = AudioFxSettings(bassBoostEnabled = true, bassBoostStrength = 800),
            target = CustomPresetTarget.AUDIO,
        )
        val bothRes = repo.saveNewPreset(
            name = "All Purpose",
            settings = AudioFxSettings(trebleBoostEnabled = true, trebleBoostStrength = 650),
            target = CustomPresetTarget.BOTH,
        )

        assertTrue(videoRes is PresetMutationResult.Success)
        assertTrue(audioRes is PresetMutationResult.Success)
        assertTrue(bothRes is PresetMutationResult.Success)

        val videoPreset = (videoRes as PresetMutationResult.Success).affectedPreset!!
        val dupVideo = repo.duplicatePreset(videoPreset.id) as PresetMutationResult.Success
        assertEquals(CustomPresetTarget.VIDEO, dupVideo.affectedPreset!!.target)

        CustomAudioFxPresetRepository.closeForTest(app)
        val reloadedRepo = CustomAudioFxPresetRepository(app)
        val reloaded = reloadedRepo.loadPersistedState().customPresets

        assertEquals(CustomPresetTarget.VIDEO, reloaded.first { it.name == "Cinema Voice" }.target)
        assertEquals(CustomPresetTarget.VIDEO, reloaded.first { it.name == "Cinema Voice (Copy)" }.target)
        assertEquals(CustomPresetTarget.AUDIO, reloaded.first { it.name == "Deep Bass" }.target)
        assertEquals(CustomPresetTarget.BOTH, reloaded.first { it.name == "All Purpose" }.target)
    }

    @Test
    fun `applying Video-only and Audio-only custom presets scopes DSP settings to target engine`() = runBlocking {
        val vm = PlayFiLibraryViewModel(app)
        vm.awaitAudioFxPresetsIdle()

        // Create Audio-only preset with bassBoost=780, inputGainDb=5.0f
        vm.setInputGainDb(5.0f)
        vm.setBassBoostStrength(780)
        val audioSave = vm.saveCurrentAsCustomPresetAndAwait(
            name = "Music Punch",
            target = CustomPresetTarget.AUDIO,
        ) as PresetMutationResult.Success

        // Tweak sliders and save Video-only preset with bassBoost=120, inputGainDb=1.0f
        vm.setBassBoostStrength(120)
        vm.setInputGainDb(1.0f)
        val videoSave = vm.saveCurrentAsCustomPresetAndAwait(
            name = "Movie Dialogue",
            target = CustomPresetTarget.VIDEO,
        ) as PresetMutationResult.Success

        val dspEngine = vm.getActiveDspEngineForTest()

        // Apply Audio-only preset -> updates Audio DSP to 780 while keeping Video DSP at 120
        vm.applyCustomAudioFxPreset(audioSave.affectedPreset!!.id)
        vm.awaitAudioFxPresetsIdle()
        assertEquals(780, dspEngine.currentAudioAppliedSettings().bassBoostStrength)
        assertEquals(5.0f, dspEngine.currentAudioAppliedSettings().inputGainDb, 0.01f)
        assertEquals(120, dspEngine.currentVideoAppliedSettings().bassBoostStrength)
        assertEquals(1.0f, dspEngine.currentVideoAppliedSettings().inputGainDb, 0.01f)
        assertNotEquals(
            dspEngine.currentAudioAppliedSettings().bassBoostStrength,
            dspEngine.currentVideoAppliedSettings().bassBoostStrength,
        )

        // Apply Video-only preset -> updates Video DSP to 120 and keeps Audio DSP intact at 780
        vm.applyCustomAudioFxPreset(videoSave.affectedPreset!!.id)
        vm.awaitAudioFxPresetsIdle()
        assertEquals(120, dspEngine.currentVideoAppliedSettings().bassBoostStrength)
        assertEquals(780, dspEngine.currentAudioAppliedSettings().bassBoostStrength)

        // Built-in standby preset applies cleanly
        vm.selectAudioFxPreset(AudioFxPreset.ROCK)
        vm.awaitAudioFxPresetsIdle()
        assertEquals(AudioFxPreset.ROCK, dspEngine.currentAudioAppliedSettings().equalizerPreset)
    }

    @Test
    fun `AudioFx Save and Create dialogs show For Video For Audio For Both options and persist selection`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("home_audiofx_button").fetchSemanticsNodes().isNotEmpty()
            }
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }

            composeRule.onNodeWithTag("home_audiofx_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_my_presets_section"))
            composeRule.waitForIdle()

            // Open Save Preset dialog -> verify all 3 target options are visible
            composeRule.onNodeWithTag("audiofx_save_preset_button").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audiofx_preset_target_selector").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_preset_target_video").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_preset_target_audio").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_preset_target_both").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextInput("Theater Clear")
            composeRule.onNodeWithTag("audiofx_preset_target_video").performClick()
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any {
                    it.name == "Theater Clear" && it.target == CustomPresetTarget.VIDEO
                }
            }
            composeRule.waitForIdle()

            val theaterId = vm.uiState.value.customAudioFxPresets.first { it.name == "Theater Clear" }.id
            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_custom_preset_item_$theaterId"))
            composeRule.onNodeWithTag("audiofx_custom_preset_target_badge_$theaterId", useUnmergedTree = true)
                .assertIsDisplayed()

            // Open Create New dialog -> verify all 3 target options and select For Audio
            composeRule.onNodeWithTag("audiofx_create_preset_button").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audiofx_preset_target_video").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_preset_target_audio").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_preset_target_both").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextInput("Studio Earphones")
            composeRule.onNodeWithTag("audiofx_preset_target_audio").performClick()
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()

            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any {
                    it.name == "Studio Earphones" && it.target == CustomPresetTarget.AUDIO
                }
            }
            composeRule.waitForIdle()

            val audioId = vm.uiState.value.customAudioFxPresets.first { it.name == "Studio Earphones" }.id
            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_custom_preset_item_$audioId"))
            composeRule.onNodeWithTag("audiofx_custom_preset_target_badge_$audioId", useUnmergedTree = true)
                .assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_active_preset_indicator").assertTextEquals("Studio Earphones")
        }
    }

    @Test
    fun `home featured video label reads Recently Add instead of Continue Watching`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
                vm.dismissStartupBranding()
                vm.refreshLibrary()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce && vm.uiState.value.featuredVideo != null
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithText("Recently Add").assertIsDisplayed()
            composeRule.onNodeWithText("Continue Watching").assertDoesNotExist()
        }
    }

    @Test
    fun `video playback resume restores saved position clears on completion and obeys settings toggle`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
                vm.dismissStartupBranding()
                vm.refreshLibrary()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce && vm.uiState.value.allVideos.isNotEmpty()
            }
            composeRule.waitForIdle()

            val targetVideo = vm.uiState.value.allVideos.first()
            assertTrue(vm.uiState.value.isVideoResumeEnabled)

            // 1. Open video, advance playback to 42_000ms, dismiss, and verify reopening resumes at 42_000ms
            scenario.onActivity {
                vm.onVideoSelected(targetVideo)
                vm.updateVideoPlaybackState(isPlaying = true, positionMs = 42_000L, durationMs = 180_000L)
                vm.dismissVideoPlayer()
            }
            composeRule.waitForIdle()
            assertEquals(42_000L, vm.repository.getVideoResumePositionMs(targetVideo.uriString))

            scenario.onActivity {
                vm.onVideoSelected(targetVideo)
            }
            composeRule.waitForIdle()
            assertEquals(42_000L, vm.uiState.value.videoPositionMs)

            // 2. Completing video clears its saved resume position so next open starts from 0ms
            scenario.onActivity {
                vm.onVideoPlaybackCompleted(targetVideo.uriString)
                vm.dismissVideoPlayer()
            }
            composeRule.waitForIdle()
            assertEquals(0L, vm.repository.getVideoResumePositionMs(targetVideo.uriString))

            scenario.onActivity {
                vm.onVideoSelected(targetVideo)
            }
            composeRule.waitForIdle()
            assertEquals(0L, vm.uiState.value.videoPositionMs)

            // 3. Save a new position (55_000ms), dismiss, toggle Video Playback Resume OFF in Settings UI
            scenario.onActivity {
                vm.updateVideoPlaybackState(isPlaying = true, positionMs = 55_000L, durationMs = 180_000L)
                vm.dismissVideoPlayer()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_settings").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_video_resume_switch"))
            composeRule.onNodeWithTag("settings_video_resume_switch")
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsOn()
                .performClick()
            composeRule.waitForIdle()

            assertFalse(vm.uiState.value.isVideoResumeEnabled)
            assertFalse(vm.repository.isVideoResumeEnabled())
            composeRule.onNodeWithTag("settings_video_resume_switch").assertIsOff()

            // Reopening video while setting is OFF starts at 0ms
            scenario.onActivity {
                vm.onVideoSelected(targetVideo)
            }
            composeRule.waitForIdle()
            assertEquals(0L, vm.uiState.value.videoPositionMs)
        }
    }

    @Test
    fun `audio playback resume restores saved position across track switches cold restart completion and settings toggle`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
                vm.dismissStartupBranding()
                vm.refreshLibrary()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce && vm.uiState.value.allAudios.size >= 2
            }
            composeRule.waitForIdle()

            val firstTrack = vm.uiState.value.allAudios[0]
            val secondTrack = vm.uiState.value.allAudios[1]
            assertTrue(vm.uiState.value.isAudioResumeEnabled)

            // 1. Play first track, seek to 48_000ms, switch to second track, then re-select first track -> resumes at 48_000ms
            scenario.onActivity {
                vm.onAudioSelected(firstTrack, queue = vm.uiState.value.allAudios, queueLabel = "All")
                vm.seekAudioTo(48_000L)
            }
            composeRule.waitForIdle()
            assertEquals(48_000L, vm.repository.getAudioResumePositionMs(firstTrack.uriString))

            scenario.onActivity {
                vm.onAudioSelected(secondTrack, queue = vm.uiState.value.allAudios, queueLabel = "All")
            }
            composeRule.waitForIdle()
            assertEquals(secondTrack.uriString, vm.uiState.value.activeAudio?.uriString)

            scenario.onActivity {
                vm.onAudioSelected(firstTrack, forceRestart = false, queue = vm.uiState.value.allAudios, queueLabel = "All")
            }
            composeRule.waitForIdle()
            assertEquals(48_000L, vm.uiState.value.audioPositionMs)

            // 2. Completing track clears its saved resume position so re-opening starts at 0ms
            scenario.onActivity {
                vm.simulateAudioTrackCompletedForTest(firstTrack.uriString)
            }
            composeRule.waitForIdle()
            assertEquals(0L, vm.repository.getAudioResumePositionMs(firstTrack.uriString))

            // 3. Stop audio so Settings viewport is full height, toggle Audio Playback Resume OFF -> re-select starts at 0ms
            scenario.onActivity {
                vm.onAudioSelected(firstTrack, queue = vm.uiState.value.allAudios, queueLabel = "All")
                vm.seekAudioTo(52_000L)
                vm.stopAudioPlayback()
            }
            composeRule.waitForIdle()
            assertEquals(52_000L, vm.repository.getAudioResumePositionMs(firstTrack.uriString))

            composeRule.onNodeWithTag("home_menu_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("drawer_item_settings").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("settings_list")
                .performScrollToNode(hasTestTag("settings_audio_resume_switch"))
            composeRule.onNodeWithTag("settings_audio_resume_switch")
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsOn()
                .performClick()
            composeRule.waitForIdle()

            assertFalse(vm.uiState.value.isAudioResumeEnabled)
            assertFalse(vm.repository.isAudioResumeEnabled())
            composeRule.onNodeWithTag("settings_audio_resume_switch").assertIsOff()

            scenario.onActivity {
                vm.onAudioSelected(firstTrack, forceRestart = false)
                vm.stopAudioPlayback()
            }
            composeRule.waitForIdle()
            assertEquals(0L, vm.uiState.value.audioPositionMs)

            // 4. Re-enable resume, save 52_000ms on firstTrack, stop, then simulate cold ViewModel/host restart
            composeRule.onNodeWithTag("settings_audio_resume_switch").performClick()
            composeRule.waitForIdle()
            assertTrue(vm.uiState.value.isAudioResumeEnabled)

            scenario.onActivity {
                vm.onAudioSelected(firstTrack, queue = vm.uiState.value.allAudios, queueLabel = "All")
                vm.seekAudioTo(52_000L)
                vm.stopAudioPlayback()
            }
            composeRule.waitForIdle()
            assertEquals(52_000L, vm.repository.getAudioResumePositionMs(firstTrack.uriString))
        }

        PlayFiAudioPlaybackHost.clearForApplication(app)
        val coldVm = PlayFiLibraryViewModel(app)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            coldVm.uiState.value.hasLoadedOnce && coldVm.uiState.value.allAudios.isNotEmpty()
        }
        assertEquals(coldVm.uiState.value.allAudios[0].uriString, coldVm.uiState.value.activeAudio?.uriString)
        assertEquals(52_000L, coldVm.uiState.value.audioPositionMs)
        assertFalse(coldVm.uiState.value.hasAudioPlaybackStarted)
    }
}
