package com.example.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.ui.theme.PlayFiBlack

/**
 * Clean dominant pure-black (#000000) background canvas with no decorative graphics or gradients.
 */
@Composable
fun PlayFiFloatingBackground(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PlayFiBlack)
            .testTag("playfi_floating_background"),
    )
}
