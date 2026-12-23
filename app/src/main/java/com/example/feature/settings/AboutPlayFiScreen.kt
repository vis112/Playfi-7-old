package com.example.feature.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PrivacyTip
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.R
import com.example.core.ui.components.PlayFiBrandLogo
import com.example.core.ui.components.PlayFiIcons
import com.example.core.ui.components.PlayFiWordmark
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val buildNumber: Long,
)

internal fun resolveInstalledAppInfo(context: Context): InstalledAppInfo {
    val packageName = context.packageName.ifBlank { BuildConfig.APPLICATION_ID }
    val packageInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
    }.getOrNull()

    val versionName = packageInfo?.versionName
        ?.takeIf { it.isNotBlank() }
        ?: BuildConfig.VERSION_NAME
    val buildNumber = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
        ?: BuildConfig.VERSION_CODE.toLong()

    return InstalledAppInfo(
        packageName = packageName,
        versionName = versionName,
        buildNumber = buildNumber,
    )
}

internal fun openSystemAppDetails(
    context: Context,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    unavailableMessage: String,
) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    launchExternalIntent(context, intent, snackbarHostState, scope, unavailableMessage)
}

internal fun openSystemNotificationSettings(
    context: Context,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    unavailableMessage: String,
) {
    val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    val launched = launchExternalIntent(
        context = context,
        intent = notifIntent,
        snackbarHostState = null,
        scope = scope,
        unavailableMessage = unavailableMessage,
    )
    if (!launched) {
        openSystemAppDetails(context, snackbarHostState, scope, unavailableMessage)
    }
}

internal fun openExternalUrl(
    context: Context,
    url: String,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    unavailableMessage: String,
) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    launchExternalIntent(context, intent, snackbarHostState, scope, unavailableMessage)
}

internal fun openSupportEmail(
    context: Context,
    email: String,
    subject: String,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    unavailableMessage: String,
) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
        putExtra(Intent.EXTRA_SUBJECT, subject)
    }
    launchExternalIntent(context, intent, snackbarHostState, scope, unavailableMessage)
}

private fun launchExternalIntent(
    context: Context,
    intent: Intent,
    snackbarHostState: SnackbarHostState?,
    scope: CoroutineScope,
    unavailableMessage: String,
): Boolean {
    return runCatching {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrElse {
        snackbarHostState?.let { host ->
            scope.launch { host.showSnackbar(unavailableMessage) }
        }
        false
    }
}

@Composable
fun AboutPlayFiScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPrivacyPolicy: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appInfo = remember(context) { resolveInstalledAppInfo(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val unavailableMessage = stringResource(R.string.external_intent_unavailable)
    val configuredWebsiteUrl = stringResource(R.string.about_website_url).trim()
    val configuredSupportEmail = stringResource(R.string.about_support_email).trim()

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
                title = stringResource(R.string.about_title),
                onBackClick = onBackClick,
                backTestTag = "about_back_button",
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
                        .testTag("about_content_list"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    item(key = "about_hero") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                PlayFiBrandLogo(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .testTag("about_brand_logo"),
                                    iconSize = 68.dp,
                                    showBadgeFrame = false,
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    PlayFiWordmark(
                                        style = MaterialTheme.typography.headlineMedium,
                                        modifier = Modifier.testTag("about_app_name"),
                                    )
                                    Text(
                                        text = stringResource(R.string.about_tagline),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PlayFiSecondaryText,
                                    )
                                    Surface(
                                        color = PlayFiCardSurface,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.about_version_format,
                                                appInfo.versionName,
                                                appInfo.buildNumber,
                                            ),
                                            style = PlayFiMonoTextStyle,
                                            color = PlayFiOrange,
                                            modifier = Modifier
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .testTag("about_version_text"),
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stringResource(R.string.about_description),
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                color = PlayFiSecondaryText,
                            )
                        }
                    }

                    item(key = "about_divider_1") {
                        HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                    }

                    item(key = "about_features") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            AboutSectionOverline(text = stringResource(R.string.about_section_features))

                            AboutFeatureRow(
                                icon = PlayFiIcons.AudioNote,
                                title = stringResource(R.string.about_feature_audio_title),
                                description = stringResource(R.string.about_feature_audio_desc),
                            )
                            AboutFeatureRow(
                                icon = PlayFiIcons.VideoPlay,
                                title = stringResource(R.string.about_feature_video_title),
                                description = stringResource(R.string.about_feature_video_desc),
                            )
                            AboutFeatureRow(
                                icon = PlayFiIcons.Equalizer,
                                title = stringResource(R.string.about_feature_dsp_title),
                                description = stringResource(R.string.about_feature_dsp_desc),
                            )
                            AboutFeatureRow(
                                icon = Icons.Rounded.Devices,
                                title = stringResource(R.string.about_feature_local_title),
                                description = stringResource(R.string.about_feature_local_desc),
                            )
                        }
                    }

                    item(key = "about_divider_2") {
                        HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                    }

                    item(key = "about_details_header") {
                        AboutSectionOverline(text = stringResource(R.string.about_section_details))
                    }
                    item(key = "about_detail_app") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_app_name),
                                value = stringResource(R.string.app_name),
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_version") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_version),
                                value = appInfo.versionName,
                                valueTestTag = "about_detail_version",
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_build") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_build),
                                value = appInfo.buildNumber.toString(),
                                isMono = true,
                                valueTestTag = "about_detail_build",
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_package") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_package),
                                value = appInfo.packageName,
                                isMono = true,
                                valueTestTag = "about_detail_package",
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_platform") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_platform),
                                value = stringResource(R.string.about_value_platform),
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_device") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutDetailRow(
                                label = stringResource(R.string.about_label_device),
                                value = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            )
                            AboutDetailDivider()
                        }
                    }
                    item(key = "about_detail_engine") {
                        AboutDetailRow(
                            label = stringResource(R.string.about_label_engine),
                            value = stringResource(R.string.about_value_engine),
                        )
                    }

                    item(key = "about_divider_3") {
                        HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                    }

                    item(key = "about_support_header") {
                        AboutSectionOverline(text = stringResource(R.string.about_section_support))
                    }

                    if (onOpenPrivacyPolicy != null) {
                        item(key = "about_action_privacy") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AboutActionLinkRow(
                                    icon = Icons.Rounded.PrivacyTip,
                                    title = stringResource(R.string.about_action_privacy_title),
                                    subtitle = stringResource(R.string.about_action_privacy_desc),
                                    trailingIcon = PlayFiIcons.ChevronRight,
                                    onClick = onOpenPrivacyPolicy,
                                    testTag = "about_privacy_link",
                                )
                                AboutDetailDivider()
                            }
                        }
                    }

                    item(key = "about_action_app_info") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AboutActionLinkRow(
                                icon = Icons.Rounded.Tune,
                                title = stringResource(R.string.about_action_app_info_title),
                                subtitle = stringResource(R.string.about_action_app_info_desc),
                                trailingIcon = Icons.AutoMirrored.Rounded.Launch,
                                onClick = {
                                    openSystemAppDetails(
                                        context = context,
                                        snackbarHostState = snackbarHostState,
                                        scope = scope,
                                        unavailableMessage = unavailableMessage,
                                    )
                                },
                                testTag = "about_app_settings_link",
                            )
                            AboutDetailDivider()
                        }
                    }

                    item(key = "about_action_notifications") {
                        AboutActionLinkRow(
                            icon = Icons.Rounded.NotificationsNone,
                            title = stringResource(R.string.about_action_notifications_title),
                            subtitle = stringResource(R.string.about_action_notifications_desc),
                            trailingIcon = Icons.AutoMirrored.Rounded.Launch,
                            onClick = {
                                openSystemNotificationSettings(
                                    context = context,
                                    snackbarHostState = snackbarHostState,
                                    scope = scope,
                                    unavailableMessage = unavailableMessage,
                                )
                            },
                            testTag = "about_notification_settings_link",
                        )
                    }

                    if (configuredWebsiteUrl.isNotEmpty()) {
                        item(key = "about_action_website") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AboutDetailDivider()
                                AboutActionLinkRow(
                                    icon = Icons.Rounded.Language,
                                    title = stringResource(R.string.about_action_website_title),
                                    subtitle = configuredWebsiteUrl,
                                    trailingIcon = Icons.AutoMirrored.Rounded.Launch,
                                    onClick = {
                                        openExternalUrl(
                                            context = context,
                                            url = configuredWebsiteUrl,
                                            snackbarHostState = snackbarHostState,
                                            scope = scope,
                                            unavailableMessage = unavailableMessage,
                                        )
                                    },
                                    testTag = "about_website_link",
                                )
                            }
                        }
                    }

                    if (configuredSupportEmail.isNotEmpty()) {
                        item(key = "about_action_support_email") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AboutDetailDivider()
                                AboutActionLinkRow(
                                    icon = Icons.Rounded.Email,
                                    title = stringResource(R.string.about_action_support_email_title),
                                    subtitle = configuredSupportEmail,
                                    trailingIcon = Icons.AutoMirrored.Rounded.Launch,
                                    onClick = {
                                        openSupportEmail(
                                            context = context,
                                            email = configuredSupportEmail,
                                            subject = "PlayFi v${appInfo.versionName} (${appInfo.buildNumber})",
                                            snackbarHostState = snackbarHostState,
                                            scope = scope,
                                            unavailableMessage = unavailableMessage,
                                        )
                                    },
                                    testTag = "about_support_email_link",
                                )
                            }
                        }
                    }

                    item(key = "about_support_note") {
                        Text(
                            text = stringResource(R.string.about_support_note),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = PlayFiMutedText,
                        )
                    }

                    item(key = "about_copyright") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HorizontalDivider(thickness = 0.5.dp, color = PlayFiBorder)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.about_copyright),
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayFiMutedText,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("about_copyright_text"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSectionOverline(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.9.sp,
        ),
        color = PlayFiOrange,
    )
}

@Composable
private fun AboutFeatureRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PlayFiOrange,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PlayFiWhite,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = PlayFiSecondaryText,
            )
        }
    }
}

@Composable
private fun AboutDetailRow(
    label: String,
    value: String,
    isMono: Boolean = false,
    valueTestTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = PlayFiSecondaryText,
            modifier = Modifier.weight(0.44f),
        )
        Text(
            text = value,
            style = if (isMono) PlayFiMonoTextStyle else MaterialTheme.typography.titleSmall,
            color = PlayFiWhite,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(0.56f)
                .then(if (valueTestTag != null) Modifier.testTag(valueTestTag) else Modifier),
        )
    }
}

@Composable
private fun AboutActionLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingIcon: ImageVector,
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
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = PlayFiOrange,
            modifier = Modifier.size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PlayFiWhite,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PlayFiSecondaryText,
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = PlayFiMutedText,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun AboutDetailDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = PlayFiBorder.copy(alpha = 0.65f),
    )
}
