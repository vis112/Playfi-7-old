package com.example.ui.theme

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.R
import com.example.core.performance.DevicePerformanceProfile

private val PlayFiColorScheme = darkColorScheme(
    primary = PlayFiOrange,
    onPrimary = PlayFiWhite,
    primaryContainer = PlayFiElevatedSurface,
    onPrimaryContainer = PlayFiOrange,
    secondary = PlayFiOrange,
    onSecondary = PlayFiWhite,
    secondaryContainer = PlayFiCardSurface,
    onSecondaryContainer = PlayFiSecondaryText,
    tertiary = PlayFiWhite,
    onTertiary = PlayFiBlack,
    tertiaryContainer = PlayFiElevatedSurface,
    onTertiaryContainer = PlayFiSecondaryText,
    background = PlayFiBlack,
    onBackground = PlayFiWhite,
    surface = PlayFiCardSurface,
    onSurface = PlayFiWhite,
    surfaceVariant = PlayFiElevatedSurface,
    onSurfaceVariant = PlayFiSecondaryText,
    surfaceContainerLowest = PlayFiBlack,
    surfaceContainerLow = PlayFiSecondaryBlack,
    surfaceContainer = PlayFiCardSurface,
    surfaceContainerHigh = PlayFiElevatedSurface,
    surfaceContainerHighest = PlayFiElevatedSurface,
    outline = PlayFiDisabled,
    outlineVariant = PlayFiBorder,
    error = PlayFiOrange,
    onError = PlayFiWhite,
    errorContainer = PlayFiElevatedSurface,
    onErrorContainer = PlayFiOrange,
)

@Immutable
data class PlayFiSpacing(
    val xxxs: Dp = 2.dp,
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 40.dp,
)

@Immutable
data class PlayFiDesignTokens(
    val canvasBackground: Color = PlayFiBlack,
    val canvasSecondary: Color = PlayFiSecondaryBlack,
    val surfaceCard: Color = PlayFiCardSurface,
    val surfaceElevated: Color = PlayFiElevatedSurface,
    val primaryText: Color = PlayFiWhite,
    val secondaryText: Color = PlayFiSecondaryText,
    val mutedText: Color = PlayFiMutedText,
    val disabledControl: Color = PlayFiDisabled,
    val accentOrange: Color = PlayFiOrange,
    val cardBorder: Color = PlayFiBorder,
    val cardCornerRadius: Dp = 10.dp,
    val heroCornerRadius: Dp = 10.dp,
    val controlCornerRadius: Dp = 8.dp,
    val spacing: PlayFiSpacing = PlayFiSpacing(),
    val radius: PlayFiRadius = PlayFiRadius(),
)

val DefaultPlayFiTokens = PlayFiDesignTokens()

val LocalPlayFiSpacing = staticCompositionLocalOf { PlayFiSpacing() }

val LocalPlayFiTokens = staticCompositionLocalOf { DefaultPlayFiTokens }

val LocalPerformanceProfile = staticCompositionLocalOf { DevicePerformanceProfile() }

val MaterialTheme.playFiTokens: PlayFiDesignTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalPlayFiTokens.current

@Composable
fun PlayFiTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
    @Suppress("UNUSED_PARAMETER") useDarkSystemBars: Boolean = true,
    @Suppress("UNUSED_PARAMETER") isPureBlackWindow: Boolean = true,
    performanceProfile: DevicePerformanceProfile = DevicePerformanceProfile(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
                window.setBackgroundDrawableResource(R.color.playfi_black)
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
            onDispose {}
        }
    }

    CompositionLocalProvider(
        LocalPlayFiSpacing provides PlayFiSpacing(),
        LocalPlayFiTokens provides DefaultPlayFiTokens,
        LocalPerformanceProfile provides performanceProfile,
    ) {
        MaterialTheme(
            colorScheme = PlayFiColorScheme,
            typography = PlayFiTypography,
            shapes = PlayFiShapes,
            content = content,
        )
    }
}

@Composable
fun PlayFiVideoPlayerDarkTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalPlayFiTokens provides DefaultPlayFiTokens,
    ) {
        MaterialTheme(
            colorScheme = PlayFiColorScheme,
            typography = PlayFiTypography,
            shapes = PlayFiShapes,
            content = content,
        )
    }
}
