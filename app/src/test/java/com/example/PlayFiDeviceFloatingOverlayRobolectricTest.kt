package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.RepeatMode
import com.example.core.playback.BackgroundPlaybackSnapshot
import com.example.core.playback.PlayFiDeviceFloatingOverlayCard
import com.example.core.playback.PlayFiPlaybackBridge
import com.example.core.playback.PlayFiPlaybackService
import com.example.feature.home.PlayFiLibraryViewModel
import com.example.ui.theme.PlayFiTheme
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
class PlayFiDeviceFloatingOverlayRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun `device floating overlay card renders main player transport controls and dispatches all actions`() {
        var snapshot by mutableStateOf(
            BackgroundPlaybackSnapshot(
                mediaId = "track_1",
                title = "Midnight Echoes",
                subtitle = "PlayFi Artist",
                isPlaying = true,
                isVideo = false,
                positionMs = 77_000L,
                durationMs = 278_000L,
                isShuffleEnabled = false,
                repeatMode = RepeatMode.OFF,
            ),
        )
        var openedApp = false
        var closed = false
        var previousClicks = 0
        var nextClicks = 0
        var lastSeekMs = -1L

        composeRule.setContent {
            PlayFiTheme(darkTheme = true, useDarkSystemBars = true, isPureBlackWindow = true) {
                PlayFiDeviceFloatingOverlayCard(
                    snapshot = snapshot,
                    albumArtBitmap = null,
                    onOpenApp = { openedApp = true },
                    onClose = { closed = true },
                    onToggleShuffle = {
                        snapshot = snapshot.copy(isShuffleEnabled = !snapshot.isShuffleEnabled)
                    },
                    onPreviousClick = { previousClicks++ },
                    onTogglePlayPause = {
                        snapshot = snapshot.copy(isPlaying = !snapshot.isPlaying)
                    },
                    onNextClick = { nextClicks++ },
                    onCycleRepeatMode = {
                        snapshot = snapshot.copy(
                            repeatMode = when (snapshot.repeatMode) {
                                RepeatMode.OFF -> RepeatMode.ALL
                                RepeatMode.ALL -> RepeatMode.ONE
                                RepeatMode.ONE -> RepeatMode.OFF
                            },
                        )
                    },
                    onSeekTo = { seekMs ->
                        lastSeekMs = seekMs
                        snapshot = snapshot.copy(positionMs = seekMs)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("device_floating_player_root").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_title", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_bg_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_seek_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_current_time").assertTextEquals("1:17")
        composeRule.onNodeWithTag("device_floating_total_duration").assertTextEquals("4:38")
        composeRule.onNodeWithTag("device_floating_shuffle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_previous_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_next_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_repeat_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_expand_button").assertIsDisplayed()
        composeRule.onNodeWithTag("device_floating_close_button").assertIsDisplayed()

        composeRule.onNodeWithTag("device_floating_shuffle_button").performClick()
        assertTrue(snapshot.isShuffleEnabled)

        composeRule.onNodeWithTag("device_floating_repeat_button").performClick()
        assertEquals(RepeatMode.ALL, snapshot.repeatMode)

        composeRule.onNodeWithTag("device_floating_play_pause_button").performClick()
        assertFalse(snapshot.isPlaying)

        composeRule.onNodeWithTag("device_floating_previous_button").performClick()
        composeRule.onNodeWithTag("device_floating_next_button").performClick()
        assertEquals(1, previousClicks)
        assertEquals(1, nextClicks)

        composeRule.onNodeWithTag("device_floating_seek_slider")
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.5f)
            }
        assertEquals(139_000L, lastSeekMs)

        composeRule.onNodeWithTag("device_floating_expand_button").performClick()
        composeRule.onNodeWithTag("device_floating_close_button").performClick()
        assertTrue(openedApp)
        assertTrue(closed)
    }

    @Test
    fun `playback bridge shuffle repeat and seek sync to PlayFiPlaybackService snapshot`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
            }
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < 5_000L && vm.uiState.value.allAudios.size < 2) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
            assertTrue(vm.uiState.value.allAudios.size >= 2)

            val firstTrack = vm.uiState.value.allAudios.first()
            vm.onAudioSelected(firstTrack, forceRestart = true)
            shadowOf(Looper.getMainLooper()).idle()

            val initialSnap = PlayFiPlaybackService.latestSnapshot
            assertNotNull(initialSnap)
            assertFalse(initialSnap!!.isShuffleEnabled)
            assertEquals(RepeatMode.OFF, initialSnap.repeatMode)

            PlayFiPlaybackBridge.dispatchToggleShuffle()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(vm.uiState.value.isShuffleEnabled)
            assertTrue(PlayFiPlaybackService.latestSnapshot!!.isShuffleEnabled)

            PlayFiPlaybackBridge.dispatchCycleRepeatMode()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(RepeatMode.ALL, vm.uiState.value.repeatMode)
            assertEquals(RepeatMode.ALL, PlayFiPlaybackService.latestSnapshot!!.repeatMode)

            PlayFiPlaybackBridge.dispatchSeekTo(45_000L)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(45_000L, PlayFiPlaybackService.latestSnapshot!!.positionMs)

            PlayFiPlaybackBridge.dispatchStop()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
