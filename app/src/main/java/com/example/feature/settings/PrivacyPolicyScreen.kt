package com.example.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite

private data class PrivacyPolicySection(
    val number: String,
    val title: String,
    val body: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivacyPolicyScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appInfo = remember(context) { resolveInstalledAppInfo(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val unavailableMessage = stringResource(R.string.external_intent_unavailable)

    val sections = listOf(
        PrivacyPolicySection(
            number = "01",
            title = stringResource(R.string.privacy_sec1_title),
            body = stringResource(R.string.privacy_sec1_body),
        ),
        PrivacyPolicySection(
            number = "02",
            title = stringResource(R.string.privacy_sec2_title),
            body = stringResource(R.string.privacy_sec2_body),
        ),
        PrivacyPolicySection(
            number = "03",
            title = stringResource(R.string.privacy_sec3_title),
            body = stringResource(R.string.privacy_sec3_body),
        ),
        PrivacyPolicySection(
            number = "04",
            title = stringResource(R.string.privacy_sec4_title),
            body = stringResource(R.string.privacy_sec4_body),
        ),
        PrivacyPolicySection(
            number = "05",
            title = stringResource(R.string.privacy_sec5_title),
            body = stringResource(R.string.privacy_sec5_body),
        ),
        PrivacyPolicySection(
            number = "06",
            title = stringResource(R.string.privacy_sec6_title),
            body = stringResource(R.string.privacy_sec6_body),
        ),
        PrivacyPolicySection(
            number = "07",
            title = stringResource(R.string.privacy_sec7_title),
            body = stringResource(R.string.privacy_sec7_body),
        ),
        PrivacyPolicySection(
            number = "08",
            title = stringResource(R.string.privacy_sec8_title),
            body = stringResource(R.string.privacy_sec8_body),
        ),
        PrivacyPolicySection(
            number = "09",
            title = stringResource(R.string.privacy_sec9_title),
            body = stringResource(R.string.privacy_sec9_body),
        ),
        PrivacyPolicySection(
            number = "10",
            title = stringResource(R.string.privacy_sec10_title),
            body = stringResource(R.string.privacy_sec10_body),
        ),
        PrivacyPolicySection(
            number = "11",
            title = stringResource(R.string.privacy_sec11_title),
            body = stringResource(R.string.privacy_sec11_body),
        ),
        PrivacyPolicySection(
            number = "12",
            title = stringResource(R.string.privacy_sec12_title),
            body = stringResource(R.string.privacy_sec12_body),
        ),
    )

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(PlayFiBlack),
        containerColor = PlayFiBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.navigationBars.union(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    ),
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SecondaryPageTopBar(
                title = stringResource(R.string.privacy_title),
                onBackClick = onBackClick,
                backTestTag = "privacy_back_button",
            )

            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.union(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            ),
                        )
                        .testTag("privacy_policy_list"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    item(key = "privacy_header") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.privacy_overline),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.9.sp,
                                ),
                                color = PlayFiOrange,
                            )

                            Text(
                                text = stringResource(R.string.privacy_headline),
                                style = MaterialTheme.typography.headlineSmall,
                                color = PlayFiWhite,
                            )

                            Text(
                                text = "${stringResource(R.string.privacy_last_updated)} • v${appInfo.versionName} (${appInfo.buildNumber})",
                                style = PlayFiMonoTextStyle,
                                color = PlayFiMutedText,
                                modifier = Modifier.testTag("privacy_meta_header"),
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PrivacyFactPill(text = stringResource(R.string.privacy_badge_local))
                                PrivacyFactPill(text = stringResource(R.string.privacy_badge_no_ads))
                                PrivacyFactPill(text = stringResource(R.string.privacy_badge_no_internet))
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                        }
                    }

                    itemsIndexed(
                        items = sections,
                        key = { _, section -> "privacy_${section.number}" },
                    ) { index, section ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("privacy_section_${index + 1}"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 24.dp, height = 18.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(PlayFiOrange.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = section.number,
                                        style = PlayFiMonoTextStyle.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = PlayFiOrange,
                                    )
                                }
                                Text(
                                    text = section.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PlayFiWhite,
                                )
                            }

                            Text(
                                text = section.body,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                color = PlayFiSecondaryText,
                            )

                            if (index < sections.lastIndex) {
                                Spacer(modifier = Modifier.height(6.dp))
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = PlayFiBorder.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }

                    item(key = "privacy_actions") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                            Spacer(modifier = Modifier.height(8.dp))

                            PrivacyExternalActionRow(
                                icon = Icons.Rounded.Tune,
                                label = stringResource(R.string.privacy_action_app_settings),
                                onClick = {
                                    openSystemAppDetails(
                                        context = context,
                                        snackbarHostState = snackbarHostState,
                                        scope = scope,
                                        unavailableMessage = unavailableMessage,
                                    )
                                },
                                testTag = "privacy_app_settings_link",
                            )

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = PlayFiBorder.copy(alpha = 0.65f),
                            )

                            PrivacyExternalActionRow(
                                icon = Icons.Rounded.NotificationsNone,
                                label = stringResource(R.string.privacy_action_notifications),
                                onClick = {
                                    openSystemNotificationSettings(
                                        context = context,
                                        snackbarHostState = snackbarHostState,
                                        scope = scope,
                                        unavailableMessage = unavailableMessage,
                                    )
                                },
                                testTag = "privacy_notification_settings_link",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyFactPill(text: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = PlayFiCardSurface,
        border = BorderStroke(0.5.dp, PlayFiBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(PlayFiOrange),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = PlayFiSecondaryText,
            )
        }
    }
}

@Composable
private fun PrivacyExternalActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PlayFiOrange,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = PlayFiWhite,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Launch,
            contentDescription = null,
            tint = PlayFiMutedText,
            modifier = Modifier.size(18.dp),
        )
    }
}
