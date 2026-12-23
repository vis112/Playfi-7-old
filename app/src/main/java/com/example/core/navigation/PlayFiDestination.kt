package com.example.core.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.core.ui.components.PlayFiIcons

const val ROUTE_AUDIO_FX = "audio_fx"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_ABOUT = "about_playfi"
const val ROUTE_PRIVACY_POLICY = "privacy_policy"

/**
 * Exact 4-item fixed bottom navigation order:
 * 1. Home -> 2. Audio Player -> 3. Audio -> 4. Video
 */
enum class PlayFiBottomTab(
    val route: String,
    @StringRes val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        route = "home",
        labelResId = R.string.nav_home,
        selectedIcon = PlayFiIcons.Home,
        unselectedIcon = PlayFiIcons.HomeOutlined,
        testTag = "bottom_nav_home",
    ),
    AUDIO_PLAYER(
        route = "audio_player",
        labelResId = R.string.nav_audio_player,
        selectedIcon = PlayFiIcons.Headphones,
        unselectedIcon = PlayFiIcons.Headphones,
        testTag = "bottom_nav_audio_player",
    ),
    AUDIO(
        route = "audio",
        labelResId = R.string.nav_audio,
        selectedIcon = PlayFiIcons.AudioNote,
        unselectedIcon = PlayFiIcons.AudioNote,
        testTag = "bottom_nav_audio",
    ),
    VIDEO(
        route = "video",
        labelResId = R.string.nav_video,
        selectedIcon = PlayFiIcons.VideoPlay,
        unselectedIcon = PlayFiIcons.VideoPlay,
        testTag = "bottom_nav_video",
    ),
}
