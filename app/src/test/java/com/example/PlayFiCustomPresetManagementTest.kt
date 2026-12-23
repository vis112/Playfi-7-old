package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.audia.dsp.AudiaDSP
import com.example.core.data.CustomAudioFxPresetRepository
import com.example.core.data.PresetMutationResult
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.CustomPresetTemplate
import com.example.core.model.PresetNameValidationResult
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.feature.home.PlayFiLibraryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiCustomPresetManagementTest {

    @get:Rule
    val composeRule = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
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
    }

    @After
    fun tearDown() {
        PlayFiAudioPlaybackHost.clearForApplication(app)
        CustomAudioFxPresetRepository.closeForTest(app)
    }

    private fun buildRichCustomSettings(): AudioFxSettings = AudioFxSettings(
        equalizerEnabled = true,
        equalizerPreset = AudioFxPreset.CUSTOM,
        eqBandLevelsMb = listOf(
            900, 700, 500, 200, 0,
            -200, 100, 300, 500, 700,
            800,
        ),
        bassBoostEnabled = true,
        bassBoostStrength = 760,
        trebleBoostEnabled = true,
        trebleBoostStrength = 640,
        stereoControlEnabled = true,
        stereoBalance = -0.35f,
        stereoVolumeScale = 0.85f,
        stereoMonoMode = false,
        reverbEnabled = true,
        reverbPreset = AudioFxReverbPreset.LARGE_HALL,
        reverbSendLevel = 0.78f,
        reverbDistancePercent = 66f,
        reverbSpreadPercent = 91f,
        reverbSpreadEnabled = true,
        inputGainDb = 4.5f,
    )

    private fun generateStereoTestTone(
        sampleRate: Int = 48_000,
        frames: Int = 2048,
        freqHz: Double = 60.0,
        amplitude: Float = 0.08f,
    ): FloatArray {
        val pcm = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val s = (amplitude * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
            pcm[i * 2] = s
            pcm[i * 2 + 1] = s
        }
        return pcm
    }

    private fun channelRms(pcm: FloatArray, channel: Int): Double {
        var sumSq = 0.0
        var count = 0
        var idx = channel
        while (idx < pcm.size) {
            val sample = pcm[idx].toDouble()
            sumSq += sample * sample
            count++
            idx += 2
        }
        return if (count == 0) 0.0 else sqrt(sumSq / count)
    }

    @Test
    fun `built-in presets remain protected and preset validation clamps parameters and prevents duplicates`() = runBlocking {
        val repo = CustomAudioFxPresetRepository(app)

        // Built-in preset protection against edit, rename, duplicate, delete
        assertTrue(AudioFxPresetValidator.isBuiltInPresetId("FLAT"))
        assertTrue(AudioFxPresetValidator.isBuiltInPresetId("Acoustic"))
        assertTrue(repo.updatePreset("ROCK", AudioFxSettings()) is PresetMutationResult.Failure)
        assertTrue(repo.renamePreset("FLAT", "My Flat") is PresetMutationResult.Failure)
        assertTrue(repo.duplicatePreset("ACOUSTIC") is PresetMutationResult.Failure)
        assertTrue(repo.deletePreset("BASS_BOOST") is PresetMutationResult.Failure)
        assertTrue(AudioFxPreset.entries.none { it.title.contains("3D", ignoreCase = true) || it.name.contains("3D", ignoreCase = true) })
        assertEquals(AudioFxPreset.ROCK, AudioFxPreset.fromPersistedName("ROCK_3D"))
        assertEquals(AudioFxPreset.BASS_BOOST, AudioFxPreset.fromPersistedName("EXTREME_BASS"))

        // Validation rejects empty, oversized, and built-in/Custom reserved names
        assertTrue(AudioFxPresetValidator.validatePresetName("   ", emptyList()) is PresetNameValidationResult.Invalid)
        assertTrue(
            AudioFxPresetValidator.validatePresetName("A".repeat(45), emptyList())
                is PresetNameValidationResult.Invalid,
        )
        assertTrue(AudioFxPresetValidator.validatePresetName("Custom", emptyList()) is PresetNameValidationResult.Invalid)
        assertTrue(AudioFxPresetValidator.validatePresetName("Flat", emptyList()) is PresetNameValidationResult.Invalid)

        // Parameter range sanitization clamps out-of-bounds and NaN values
        val outOfRange = AudioFxSettings(
            eqBandLevelsMb = listOf(-9999, 9999, 500), // short list + out of range
            inputGainDb = Float.NaN,
            bassBoostStrength = 5000,
            trebleBoostStrength = -50,
            stereoBalance = -5f,
            stereoVolumeScale = 0.01f,
            reverbSendLevel = 3f,
            reverbDistancePercent = Float.POSITIVE_INFINITY,
            reverbSpreadPercent = -20f,
        )
        val sanitized = AudioFxPresetValidator.sanitizeSettings(outOfRange)
        assertEquals(AudiaDSP.EQ_BAND_COUNT, sanitized.eqBandLevelsMb.size)
        assertEquals(-2000, sanitized.eqBandLevelsMb[0])
        assertEquals(2000, sanitized.eqBandLevelsMb[1])
        assertEquals(500, sanitized.eqBandLevelsMb[2])
        assertEquals(0, sanitized.eqBandLevelsMb[AudiaDSP.EQ_BAND_COUNT - 1])
        assertEquals(-4f, sanitized.inputGainDb, 0.001f)
        assertEquals(1000, sanitized.bassBoostStrength)
        assertEquals(0, sanitized.trebleBoostStrength)
        assertEquals(-1f, sanitized.stereoBalance, 0.001f)
        assertEquals(0.2f, sanitized.stereoVolumeScale, 0.001f)
        assertEquals(1f, sanitized.reverbSendLevel, 0.001f)
        assertEquals(40f, sanitized.reverbDistancePercent, 0.001f)
        assertEquals(0f, sanitized.reverbSpreadPercent, 0.001f)

        // Duplicate name detection & clean disambiguation when enabled
        val firstSave = repo.saveNewPreset("Studio Warmth", buildRichCustomSettings())
        assertTrue(firstSave is PresetMutationResult.Success)
        val strictDuplicate = repo.saveNewPreset("  studio warmth ", buildRichCustomSettings(), disambiguateOnDuplicate = false)
        assertTrue(strictDuplicate is PresetMutationResult.Failure)
        val disambiguated = repo.saveNewPreset("Studio Warmth", buildRichCustomSettings(), disambiguateOnDuplicate = true)
        assertTrue(disambiguated is PresetMutationResult.Success)
        val loaded = repo.loadPersistedState().customPresets
        assertEquals(2, loaded.size)
        assertEquals(2, loaded.map { it.id }.distinct().size)
        assertTrue(loaded.any { it.name == "Studio Warmth" })
        assertTrue(loaded.any { it.name == "Studio Warmth (2)" })
    }

    @Test
    fun `custom preset survives cold app restart and reaches active audio and video DSP engine`() = runBlocking {
        // 1. Configure full DSP settings and save custom preset
        val vm = PlayFiLibraryViewModel(app)
        vm.awaitAudioFxPresetsIdle()

        val rich = buildRichCustomSettings()
        vm.setEqualizerEnabled(rich.equalizerEnabled)
        rich.eqBandLevelsMb.forEachIndexed { idx, mb -> vm.setEqualizerBandLevel(idx, mb) }
        vm.setInputGainDb(rich.inputGainDb)
        vm.setBassBoostEnabled(rich.bassBoostEnabled)
        vm.setBassBoostStrength(rich.bassBoostStrength)
        vm.setTrebleBoostEnabled(rich.trebleBoostEnabled)
        vm.setTrebleBoostStrength(rich.trebleBoostStrength)
        vm.setStereoControlEnabled(rich.stereoControlEnabled)
        vm.setStereoBalance(rich.stereoBalance)
        vm.setStereoVolumeScale(rich.stereoVolumeScale)
        vm.setStereoMonoMode(rich.stereoMonoMode)
        vm.selectReverbPreset(rich.reverbPreset)
        vm.setReverbSendLevel(rich.reverbSendLevel)
        vm.setReverbDistance(rich.reverbDistancePercent)
        vm.setReverbSpread(rich.reverbSpreadPercent)
        vm.setReverbSpreadEnabled(rich.reverbSpreadEnabled)

        val saveResult = vm.saveCurrentAsCustomPresetAndAwait("Late Night Studio")
        assertTrue(saveResult is PresetMutationResult.Success)
        val savedPresetId = (saveResult as PresetMutationResult.Success).affectedPreset!!.id
        assertEquals("Late Night Studio", vm.uiState.value.activeAudioFxPresetIndicator)

        // Manual edit switches indicator to "Custom" WITHOUT mutating saved preset
        vm.setBassBoostStrength(150)
        vm.awaitAudioFxPresetsIdle()
        assertEquals("Custom", vm.uiState.value.activeAudioFxPresetIndicator)
        assertNull(vm.uiState.value.activeCustomAudioFxPresetId)
        assertTrue(vm.uiState.value.isAudioFxPresetModified)
        val preservedPreset = vm.uiState.value.customAudioFxPresets.first { it.id == savedPresetId }
        assertEquals(760, preservedPreset.settings.bassBoostStrength)

        // Re-apply custom preset and verify immediate active indicator & DSP snapshot
        vm.applyCustomAudioFxPreset(savedPresetId)
        vm.awaitAudioFxPresetsIdle()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(savedPresetId, vm.uiState.value.activeCustomAudioFxPresetId)
        assertEquals("Late Night Studio", vm.uiState.value.activeAudioFxPresetIndicator)
        assertEquals(760, vm.getActiveDspEngineForTest().currentAppliedSettings().bassBoostStrength)

        // 2. Simulate full cold app restart (destroy host & DataStore memory cache, keep disk files)
        PlayFiAudioPlaybackHost.clearForApplication(app)
        CustomAudioFxPresetRepository.closeForTest(app)

        val restartedVm = PlayFiLibraryViewModel(app)
        restartedVm.awaitAudioFxPresetsIdle()
        shadowOf(Looper.getMainLooper()).idle()

        val restoredState = restartedVm.uiState.value
        assertEquals(1, restoredState.customAudioFxPresets.size)
        val restoredPreset = restoredState.customAudioFxPresets.first()
        assertEquals("Late Night Studio", restoredPreset.name)
        assertEquals(savedPresetId, restoredState.activeCustomAudioFxPresetId)
        assertFalse(restoredState.isAudioFxPresetModified)
        assertEquals("Late Night Studio", restoredState.activeAudioFxPresetIndicator)
        assertEquals(rich, restoredState.audioFxSettings)

        // 3. Verify loaded settings actually reach the active audio & video DSP processing engine
        val activeEngine = restartedVm.getActiveDspEngineForTest()
        assertEquals(rich, activeEngine.currentAppliedSettings())

        activeEngine.prepareNativeAudioDsp(48_000, 2)
        activeEngine.prepareVideoAudioDsp(48_000, 2)

        val audioTone = generateStereoTestTone()
        val videoTone = generateStereoTestTone()
        val baselineRms = channelRms(audioTone, channel = 0)
        assertTrue(activeEngine.processNativeAudioPcm(audioTone, audioTone.size / 2))
        assertTrue(activeEngine.processVideoAudioPcm(videoTone, videoTone.size / 2))

        val processedAudioLeftRms = channelRms(audioTone, channel = 0)
        val processedAudioRightRms = channelRms(audioTone, channel = 1)
        val processedVideoLeftRms = channelRms(videoTone, channel = 0)

        // With +4.5dB preamp, +9dB sub-bass EQ, 76% bass boost & -0.35 left balance,
        // left channel is strongly amplified above input and exceeds right channel.
        assertTrue(
            "Expected custom preset DSP to amplify low-frequency audio signal (left=$processedAudioLeftRms, in=$baselineRms)",
            processedAudioLeftRms > baselineRms * 1.15,
        )
        assertTrue(
            "Expected stereoBalance = -0.35f to weight left channel above right channel ($processedAudioLeftRms vs $processedAudioRightRms)",
            processedAudioLeftRms > processedAudioRightRms * 1.10,
        )
        assertTrue(
            "Expected custom preset DSP to also process active video audio path ($processedVideoLeftRms vs $baselineRms)",
            processedVideoLeftRms > baselineRms * 1.15,
        )

        // Built-in presets still remain preserved and reset works atomically
        restartedVm.selectAudioFxPreset(AudioFxPreset.BASS_BOOST)
        restartedVm.awaitAudioFxPresetsIdle()
        assertNull(restartedVm.uiState.value.activeCustomAudioFxPresetId)
        assertEquals(AudioFxPreset.BASS_BOOST.title, restartedVm.uiState.value.activeAudioFxPresetIndicator)
        assertEquals(AudioFxPreset.BASS_BOOST, activeEngine.currentAppliedSettings().equalizerPreset)
    }

    @Test
    fun `updating renaming duplicating and deleting custom presets via repository and UI flow`() = runBlocking {
        val repo = CustomAudioFxPresetRepository(app)

        // Create initial preset
        val createResult = repo.saveNewPreset("Stage Rock", AudioFxPresetValidator.builtInBaselineSettings(AudioFxPreset.ROCK))
        assertTrue(createResult is PresetMutationResult.Success)
        val created = (createResult as PresetMutationResult.Success).affectedPreset!!

        // Duplicate creates distinct ID and unique name
        val dupResult = repo.duplicatePreset(created.id)
        assertTrue(dupResult is PresetMutationResult.Success)
        val duplicated = (dupResult as PresetMutationResult.Success).affectedPreset!!
        assertNotEquals(created.id, duplicated.id)
        assertEquals("Stage Rock (Copy)", duplicated.name)
        assertEquals(created.settings, duplicated.settings)

        // Rename updates name cleanly and rejects colliding name
        val renameConflict = repo.renamePreset(duplicated.id, "stage rock")
        assertTrue(renameConflict is PresetMutationResult.Failure)
        val renameOk = repo.renamePreset(duplicated.id, "Stage Rock Warm")
        assertTrue(renameOk is PresetMutationResult.Success)
        assertEquals("Stage Rock Warm", (renameOk as PresetMutationResult.Success).affectedPreset!!.name)

        // Update overwrites settings on that preset without touching sibling preset
        val modifiedSettings = buildRichCustomSettings()
        val updateOk = repo.updatePreset(duplicated.id, modifiedSettings)
        assertTrue(updateOk is PresetMutationResult.Success)
        val afterUpdate = repo.loadPersistedState().customPresets
        assertEquals(modifiedSettings, afterUpdate.first { it.id == duplicated.id }.settings)
        assertNotEquals(modifiedSettings, afterUpdate.first { it.id == created.id }.settings)

        // Delete removes target cleanly
        val deleteOk = repo.deletePreset(created.id)
        assertTrue(deleteOk is PresetMutationResult.Success)
        val remaining = repo.loadPersistedState().customPresets
        assertEquals(1, remaining.size)
        assertEquals(duplicated.id, remaining.first().id)
    }

    @Test
    fun `AudioFxScreen UI supports Save Create New Update confirmation Rename Duplicate and Delete confirmation`() {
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

            // Verify My Presets section & action buttons exist
            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_my_presets_section"))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_save_preset_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_create_preset_button").performScrollTo().assertIsDisplayed()

            // Save Preset with validation check + valid save
            composeRule.onNodeWithTag("audiofx_save_preset_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_preset_name_error").assertIsDisplayed()

            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextInput("Club Punch")
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any { it.name == "Club Punch" }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_active_preset_indicator").assertTextEquals("Club Punch")

            val savedId = vm.uiState.value.customAudioFxPresets.first { it.name == "Club Punch" }.id

            // Manual change flips indicator to Custom without changing saved preset
            vm.setBassBoostStrength(920)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_active_preset_indicator").assertTextEquals("Custom")
            assertNotEquals(920, vm.uiState.value.customAudioFxPresets.first { it.id == savedId }.settings.bassBoostStrength)

            // Update -> triggers confirmation dialog -> confirms overwrite
            composeRule.onNodeWithTag("audiofx_custom_preset_menu_$savedId").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_custom_preset_update_$savedId").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_confirm_overwrite_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_confirm_overwrite_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.firstOrNull { it.id == savedId }?.settings?.bassBoostStrength == 920
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_active_preset_indicator").assertTextEquals("Club Punch")

            // Rename via UI menu + dialog
            composeRule.onNodeWithTag("audiofx_custom_preset_menu_$savedId").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_custom_preset_rename_$savedId").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextClearance()
            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextInput("Club Punch V2")
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any { it.id == savedId && it.name == "Club Punch V2" }
            }
            composeRule.waitForIdle()

            // Duplicate via UI menu
            composeRule.onNodeWithTag("audiofx_custom_preset_menu_$savedId").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_custom_preset_duplicate_$savedId").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any { it.name == "Club Punch V2 (Copy)" }
            }
            composeRule.waitForIdle()

            // Create New Preset with template selection
            composeRule.onNodeWithTag("audiofx_create_preset_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_preset_name_input").performTextInput("Flat Night")
            composeRule.onNodeWithTag("audiofx_template_flat").performClick()
            composeRule.onNodeWithTag("audiofx_preset_dialog_confirm_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.any { it.name == "Flat Night" }
            }
            composeRule.waitForIdle()
            val flatNight = vm.uiState.value.customAudioFxPresets.first { it.name == "Flat Night" }
            assertEquals(-4f, flatNight.settings.inputGainDb, 0.001f)
            assertFalse(flatNight.settings.bassBoostEnabled)

            // Delete with confirmation dialog
            val copyId = vm.uiState.value.customAudioFxPresets.first { it.name == "Club Punch V2 (Copy)" }.id
            composeRule.onNodeWithTag("audiofx_custom_preset_menu_$copyId").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_custom_preset_delete_$copyId").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audiofx_confirm_delete_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("audiofx_confirm_delete_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.customAudioFxPresets.none { it.id == copyId }
            }
            composeRule.waitForIdle()
            assertNotNull(vm.uiState.value.customAudioFxPresets.firstOrNull { it.id == savedId })
            composeRule.onNodeWithText("Club Punch V2").assertExists()
        }
    }

    @Test
    fun `AudioFxScreen hides removed 3D and Surround controls removes 3D from presets and scales Sub Volume 0 to 20 dB`() {
        assertTrue(AudioFxPreset.entries.none { it.title.contains("3D", ignoreCase = true) || it.name.contains("3D", ignoreCase = true) })
        assertEquals(AudioFxPreset.ACOUSTIC, AudioFxPreset.fromPersistedName("ACOUSTIC_3D"))
        assertEquals(AudioFxPreset.ROCK, AudioFxPreset.fromPersistedName("ROCK_3D"))

        val dsp = com.example.core.playback.KotlinAudiaDspProcessor(sampleRate = 48_000, channelCount = 2)
        dsp.updateSettings(AudioFxSettings(bassBoostEnabled = true, bassBoostStrength = 0))
        assertEquals(0.0f, dsp.derivedBassShelfGainDb(), 0.01f)
        dsp.updateSettings(AudioFxSettings(bassBoostEnabled = true, bassBoostStrength = 500))
        assertEquals(10.0f, dsp.derivedBassShelfGainDb(), 0.01f)
        dsp.updateSettings(AudioFxSettings(bassBoostEnabled = true, bassBoostStrength = 1000))
        assertEquals(20.0f, dsp.derivedBassShelfGainDb(), 0.01f)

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

            // Active module badge is out of 5 modules (no 3D or 7.1 Surround)
            composeRule.onNodeWithText("1/5").assertIsDisplayed()
            composeRule.onAllNodesWithTag("audiofx_switch_3d_distance").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
            composeRule.onAllNodesWithTag("audiofx_switch_virtualizer").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
            composeRule.onNodeWithText("7.1 Surround").assertDoesNotExist()
            composeRule.onNodeWithText("3D").assertDoesNotExist()

            // Scroll to Bass Boost and verify 0 to +20 dB subtitle & +20.0 dB readout at 1000
            vm.setBassBoostEnabled(true)
            vm.setBassBoostStrength(1000)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("audiofx_modules_list")
                .performScrollToNode(hasTestTag("audiofx_slider_sub_volume"))
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Mono sub-bass only · 20–60 Hz · 0 to +20 dB").assertIsDisplayed()
            composeRule.onNodeWithText("+20.0 dB").assertIsDisplayed()
        }
    }
}
