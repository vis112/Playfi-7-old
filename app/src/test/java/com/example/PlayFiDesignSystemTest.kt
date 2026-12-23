package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.core.ui.components.PlayFiBrandLogo
import com.example.core.ui.components.PlayFiCard
import com.example.core.ui.components.PlayFiFloatingBackground
import com.example.core.ui.components.PlayFiGradientButton
import com.example.core.ui.components.PlayFiGradientCircleButton
import com.example.core.ui.components.PlayFiHomeTopBar
import com.example.core.ui.components.PlayFiIcons
import com.example.core.ui.components.PlayFiPillBadge
import com.example.core.ui.components.PlayFiSectionHeader
import com.example.core.ui.components.PlayFiWordmark
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiDisabled
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiTheme
import com.example.ui.theme.PlayFiWhite
import com.example.ui.theme.playFiTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiDesignSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = maxOf(fg.luminance(), bg.luminance())
        val l2 = minOf(fg.luminance(), bg.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    @Test
    fun `default PlayFiTheme aligns with official black white grey and orange brand tokens`() {
        var scheme: ColorScheme? = null
        var tokenBg: Color? = null
        var tokenPrimaryText: Color? = null
        var tokenSecondaryText: Color? = null
        var tokenPrimaryAccent: Color? = null
        var tokenBorder: Color? = null
        var tokenElevated: Color? = null

        composeRule.setContent {
            PlayFiTheme {
                scheme = MaterialTheme.colorScheme
                tokenBg = MaterialTheme.playFiTokens.canvasBackground
                tokenPrimaryText = MaterialTheme.playFiTokens.primaryText
                tokenSecondaryText = MaterialTheme.playFiTokens.secondaryText
                tokenPrimaryAccent = MaterialTheme.playFiTokens.accentOrange
                tokenBorder = MaterialTheme.playFiTokens.cardBorder
                tokenElevated = MaterialTheme.playFiTokens.surfaceElevated
            }
        }

        val s = scheme!!
        assertEquals(PlayFiBlack, s.background)
        assertEquals(PlayFiBlack, tokenBg)
        assertEquals(PlayFiCardSurface, s.surface)
        assertEquals(PlayFiElevatedSurface, s.surfaceVariant)
        assertEquals(PlayFiElevatedSurface, tokenElevated)
        assertEquals(PlayFiElevatedSurface, s.primaryContainer)
        assertEquals(PlayFiWhite, s.onBackground)
        assertEquals(PlayFiWhite, s.onSurface)
        assertEquals(PlayFiWhite, tokenPrimaryText)
        assertEquals(PlayFiSecondaryText, s.onSurfaceVariant)
        assertEquals(PlayFiSecondaryText, tokenSecondaryText)
        assertEquals(PlayFiOrange, s.primary)
        assertEquals(PlayFiOrange, tokenPrimaryAccent)
        assertEquals(PlayFiBorder, tokenBorder)

        assertEquals("Primary background must be pure black", 0f, s.background.luminance(), 0.0001f)
        assertTrue("Primary text on black background must meet AAA contrast", contrastRatio(PlayFiWhite, s.background) >= 15.0f)
        assertTrue("Primary text on card surface must meet AAA contrast", contrastRatio(PlayFiWhite, s.surface) >= 15.0f)
        assertTrue("Secondary text on card surface must meet AA contrast", contrastRatio(PlayFiSecondaryText, s.surface) >= 7.0f)
        assertTrue("White text on #FF4C13 orange button/tab must remain clear and readable", contrastRatio(PlayFiWhite, PlayFiOrange) >= 3.3f)

        val palette = listOf(
            PlayFiOrange,
            PlayFiBlack,
            PlayFiSecondaryBlack,
            PlayFiCardSurface,
            PlayFiElevatedSurface,
            PlayFiWhite,
            PlayFiSecondaryText,
            PlayFiMutedText,
            PlayFiBorder,
            PlayFiDisabled,
        )
        assertTrue(palette.all { it.alpha == 1f })
    }

    @Test
    fun `shared PlayFi components custom icons wordmark and brand logo render cleanly under official tokens`() {
        var searchClicks = 0
        var castClicks = 0
        var menuClicks = 0
        var fxClicks = 0
        var ctaClicks = 0
        var playClicks = 0
        var seeAllClicks = 0

        composeRule.setContent {
            PlayFiTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    PlayFiFloatingBackground()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlayFiHomeTopBar(
                            onMenuClick = { menuClicks++ },
                            onAudioFxClick = { fxClicks++ },
                            onSearchClick = { searchClicks++ },
                            onCastClick = { castClicks++ },
                        )
                        PlayFiSectionHeader(
                            title = "Recent Audios",
                            actionText = "See All",
                            onActionClick = { seeAllClicks++ },
                        )
                        PlayFiCard(
                            highlighted = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shared_playfi_card"),
                        ) {
                            PlayFiBrandLogo(modifier = Modifier.size(44.dp))
                            PlayFiWordmark()
                            PlayFiPillBadge(text = "Lossless DSP", highlighted = true)
                            Text(
                                text = "Midnight Pulse",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.playFiTokens.primaryText,
                            )
                            Text(
                                text = "Synthwave • 03:45",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.playFiTokens.secondaryText,
                            )
                            PlayFiGradientButton(
                                text = "Listen Now",
                                icon = PlayFiIcons.Play,
                                onClick = { ctaClicks++ },
                                modifier = Modifier.testTag("shared_gradient_button"),
                            )
                            PlayFiGradientCircleButton(
                                icon = PlayFiIcons.Pause,
                                contentDescription = "Pause",
                                onClick = { playClicks++ },
                                modifier = Modifier.testTag("shared_circle_button"),
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("playfi_floating_background").assertIsDisplayed()
        composeRule.onNodeWithTag("home_search_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_cast_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_menu_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("home_audiofx_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Recent Audios").assertIsDisplayed()
        composeRule.onNodeWithText("See All").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("shared_playfi_card").assertIsDisplayed()
        composeRule.onNodeWithText("Lossless DSP").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Pulse").assertIsDisplayed()
        composeRule.onNodeWithTag("shared_gradient_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("shared_circle_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed()

        assertEquals(1, searchClicks)
        assertEquals(1, castClicks)
        assertEquals(1, menuClicks)
        assertEquals(1, fxClicks)
        assertEquals(1, seeAllClicks)
        assertEquals(1, ctaClicks)
        assertEquals(1, playClicks)
    }
}
