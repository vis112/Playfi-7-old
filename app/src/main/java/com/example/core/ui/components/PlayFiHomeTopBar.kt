package com.example.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiWhite

/**
 * Official PlayFi homepage top bar:
 * Left: Official PlayFi logo mark.
 * Right: Search, Cast, AudioFX, and Menu icons (white default, #FF4C13 when active).
 */
@Composable
fun PlayFiHomeTopBar(
    onMenuClick: () -> Unit,
    onAudioFxClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchClick: () -> Unit = {},
    onCastClick: () -> Unit = {},
    isSearchActive: Boolean = false,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = PlayFiBlack,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.windowInsetsPadding(
                WindowInsets.statusBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PlayFiBrandLogo(
                    modifier = Modifier.size(32.dp),
                    showBadgeFrame = false,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_search_button"),
                    ) {
                        Icon(
                            imageVector = PlayFiIcons.Search,
                            contentDescription = stringResource(com.example.R.string.cd_search_media),
                            tint = if (isSearchActive) PlayFiOrange else PlayFiWhite,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onCastClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_cast_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cast,
                            contentDescription = stringResource(com.example.R.string.cd_cast_output),
                            tint = PlayFiWhite,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onAudioFxClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_audiofx_button"),
                    ) {
                        Icon(
                            imageVector = PlayFiIcons.Equalizer,
                            contentDescription = stringResource(com.example.R.string.cd_audio_fx),
                            tint = PlayFiWhite,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("home_menu_button"),
                    ) {
                        Icon(
                            imageVector = PlayFiIcons.Menu,
                            contentDescription = stringResource(com.example.R.string.cd_menu),
                            tint = PlayFiWhite,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.5.dp,
                color = PlayFiBorder.copy(alpha = 0.4f),
            )
        }
    }
}
