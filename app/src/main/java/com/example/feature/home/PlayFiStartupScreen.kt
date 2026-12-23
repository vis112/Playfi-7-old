package com.example.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ui.components.PlayFiBrandLogo
import com.example.ui.theme.LocalPerformanceProfile
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText

/**
 * Startup branding presentation rendered over [com.example.core.ui.components.PlayFiFloatingBackground].
 * Displays the PlayFi emblem, tagline, and non-blocking initialization progress indicator.
 */
@Composable
fun PlayFiStartupScreen(
    modifier: Modifier = Modifier,
) {
    val perf = LocalPerformanceProfile.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp)
            .testTag("playfi_startup_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PlayFiBrandLogo(
                modifier = Modifier
                    .size(124.dp)
                    .testTag("startup_main_logo"),
                iconSize = 124.dp,
                showBadgeFrame = false,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.startup_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = PlayFiSecondaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("startup_tagline"),
            )

            Spacer(modifier = Modifier.height(28.dp))

            if (perf.enableRichAnimations) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .width(160.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("startup_progress_indicator"),
                    color = PlayFiOrange,
                    trackColor = PlayFiBorder,
                    strokeCap = StrokeCap.Round,
                )
            } else {
                LinearProgressIndicator(
                    progress = { 0.85f },
                    modifier = Modifier
                        .width(160.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag("startup_progress_indicator"),
                    color = PlayFiOrange,
                    trackColor = PlayFiBorder,
                    strokeCap = StrokeCap.Round,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.startup_dsp_ready),
                style = MaterialTheme.typography.labelMedium,
                color = PlayFiMutedText,
                textAlign = TextAlign.Center,
            )
        }
    }
}
