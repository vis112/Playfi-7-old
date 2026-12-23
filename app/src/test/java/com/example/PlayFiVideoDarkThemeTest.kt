package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoVisualAdjustments
import com.example.feature.videoplayer.VideoAspectRatioSheet
import com.example.feature.videoplayer.VideoOsdPill
import com.example.feature.videoplayer.VideoSpeedSheet
import com.example.feature.videoplayer.VideoVisualAdjustmentsSheet
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiTheme
import com.example.ui.theme.PlayFiVideoPlayerDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiVideoDarkThemeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `nested PlayFiVideoPlayerDarkTheme preserves dark PlayFi black and orange surfaces`() {
        var outerSurface: Color? = null
        var outerBackground: Color? = null
        var innerSurface: Color? = null
        var innerSurfaceVariant: Color? = null
        var innerPrimaryContainer: Color? = null
        var innerBackground: Color? = null

        composeRule.setContent {
            PlayFiTheme(darkTheme = false) {
                outerSurface = MaterialTheme.colorScheme.surface
                outerBackground = MaterialTheme.colorScheme.background

                PlayFiVideoPlayerDarkTheme {
                    innerSurface = MaterialTheme.colorScheme.surface
                    innerSurfaceVariant = MaterialTheme.colorScheme.surfaceVariant
                    innerPrimaryContainer = MaterialTheme.colorScheme.primaryContainer
                    innerBackground = MaterialTheme.colorScheme.background

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.testTag("dark_hud_probe"),
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            VideoOsdPill(
                                icon = Icons.Rounded.Speed,
                                label = "1.5x",
                            )
                        }
                    }
                }
            }
        }

        assertEquals(PlayFiCardSurface, outerSurface)
        assertEquals(PlayFiBlack, outerBackground)
        assertEquals(PlayFiBlack, innerBackground)
        assertTrue(
            "Video player HUD surface must be dark obsidian ($innerSurface)",
            innerSurface!!.luminance() < 0.08f,
        )
        assertTrue(
            "Video player action chip surfaceVariant must be dark ($innerSurfaceVariant)",
            innerSurfaceVariant!!.luminance() < 0.10f,
        )
        assertTrue(
            "Video player active primaryContainer must be dark ($innerPrimaryContainer)",
            innerPrimaryContainer!!.luminance() < 0.14f,
        )

        composeRule.onNodeWithTag("dark_hud_probe").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_osd_pill").assertIsDisplayed()
    }

    @Test
    fun `video player sheets render inside dark theme with high-contrast dark surfaces`() {
        val capturedSurfaceLuminances = mutableListOf<Float>()

        @Composable
        fun ProbeSheetContainer(content: @Composable () -> Unit) {
            PlayFiTheme(darkTheme = false) {
                PlayFiVideoPlayerDarkTheme {
                    capturedSurfaceLuminances += MaterialTheme.colorScheme.surface.luminance()
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        content()
                    }
                }
            }
        }

        composeRule.setContent {
            ProbeSheetContainer {
                VideoVisualAdjustmentsSheet(
                    adjustments = VideoVisualAdjustments(),
                    currentWindowBrightnessFallback = 0.5f,
                    onChange = {},
                    onReset = {},
                )
            }
        }
        composeRule.onNodeWithTag("video_visuals_sheet").assertIsDisplayed()
        assertTrue(capturedSurfaceLuminances.all { it < 0.08f })
    }
}
