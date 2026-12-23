package com.example.feature.audiofx

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.CustomAudioFxPreset
import com.example.core.model.CustomPresetTarget
import com.example.core.model.CustomPresetTemplate
import com.example.core.model.DspPlaybackTarget
import com.example.feature.home.PlayFiLibraryUiState
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiDisabled
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class AudioFxActions(
    val onEqualizerToggle: (Boolean) -> Unit,
    val onSelectPreset: (AudioFxPreset) -> Unit,
    val onBandLevelChange: (bandIndex: Int, levelMb: Int) -> Unit,
    val onSubFrequencyToggle: (Boolean) -> Unit,
    val onSubVolumeToggle: (Boolean) -> Unit,
    val onSubFrequencyChange: (Float) -> Unit,
    val onInputGainChange: (Float) -> Unit,
    val onBassBoostToggle: (Boolean) -> Unit,
    val onBassBoostStrengthChange: (Int) -> Unit,
    val onTrebleBoostToggle: (Boolean) -> Unit,
    val onTrebleBoostStrengthChange: (Int) -> Unit,
    val onStereoControlToggle: (Boolean) -> Unit,
    val onStereoBalanceChange: (Float) -> Unit,
    val onStereoVolumeScaleChange: (Float) -> Unit,
    val onStereoMonoModeToggle: (Boolean) -> Unit = {},
    val onReverbToggle: (Boolean) -> Unit,
    val onSelectReverbPreset: (AudioFxReverbPreset) -> Unit,
    val onReverbSendLevelChange: (Float) -> Unit,
    val onReverbDistanceChange: (Float) -> Unit,
    val onReverbSpreadChange: (Float) -> Unit,
    val onReverbSpreadToggle: (Boolean) -> Unit,
    val onResetAll: () -> Unit,
    val onContinuousEditChange: (Boolean) -> Unit = {},
    val onApplyCustomPreset: (presetId: String) -> Unit = {},
    val onSaveCurrentPreset: (
        name: String,
        target: CustomPresetTarget,
        disambiguateOnDuplicate: Boolean,
    ) -> Unit = { _, _, _ -> },
    val onCreateNewPreset: (
        name: String,
        template: CustomPresetTemplate,
        builtInBaseline: AudioFxPreset?,
        target: CustomPresetTarget,
        disambiguateOnDuplicate: Boolean,
    ) -> Unit = { _, _, _, _, _ -> },
    val onUpdateCustomPreset: (presetId: String) -> Unit = {},
    val onOverwritePresetWithSettings: (presetId: String, settings: AudioFxSettings) -> Unit = { _, _ -> },
    val onRenameCustomPreset: (presetId: String, newName: String) -> Unit = { _, _ -> },
    val onDuplicateCustomPreset: (presetId: String) -> Unit = {},
    val onDeleteCustomPreset: (presetId: String) -> Unit = {},
)

@Composable
fun AudioFxScreen(
    uiState: PlayFiLibraryUiState,
    actions: AudioFxActions,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val dialogController = rememberMyPresetsDialogController()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        AudioFxTopBar(
            activeTarget = uiState.activeDspTarget,
            activeCount = uiState.effectiveAudioFxSettings.activeModuleCount,
            onBackClick = onBackClick,
            onResetClick = actions.onResetAll,
        )

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        ),
                    )
                    .testTag("audiofx_modules_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 16.dp,
                    bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                audioFxModuleItems(
                    settings = uiState.effectiveAudioFxSettings,
                    customPresets = uiState.customAudioFxPresets,
                    activeDspTarget = uiState.activeDspTarget,
                    activeCustomPresetId = uiState.effectiveActiveCustomPresetId,
                    isPresetModified = uiState.effectiveIsAudioFxPresetModified,
                    activeAudioCustomPresetId = uiState.activeCustomAudioFxPresetId,
                    isAudioPresetModified = uiState.isAudioFxPresetModified,
                    activeVideoCustomPresetId = uiState.activeVideoCustomAudioFxPresetId,
                    isVideoPresetModified = uiState.isVideoAudioFxPresetModified,
                    activePresetIndicator = uiState.activeAudioFxPresetIndicator,
                    eqBandLabels = uiState.eqBandLabels,
                    eqMinLevelMb = uiState.eqMinLevelMb,
                    eqMaxLevelMb = uiState.eqMaxLevelMb,
                    dialogController = dialogController,
                    actions = actions,
                )
            }
        }
    }

    AudioFxPresetDialogsHost(
        dialogController = dialogController,
        customPresets = uiState.customAudioFxPresets,
        actions = actions,
    )
}

@Composable
fun AudioFxCompactSheetList(
    uiState: PlayFiLibraryUiState,
    actions: AudioFxActions,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val dialogController = rememberMyPresetsDialogController()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.audiofx_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = PlayFiWhite,
                )
                Text(
                    text = "${dspTargetLabel(uiState.activeDspTarget)} • ${uiState.activeAudioFxPresetIndicator}",
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayFiOrange,
                )
            }
            TextButton(
                onClick = actions.onResetAll,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.audiofx_reset),
                    color = PlayFiOrange,
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            audioFxModuleItems(
                settings = uiState.effectiveAudioFxSettings,
                customPresets = uiState.customAudioFxPresets,
                activeDspTarget = uiState.activeDspTarget,
                activeCustomPresetId = uiState.effectiveActiveCustomPresetId,
                isPresetModified = uiState.effectiveIsAudioFxPresetModified,
                activeAudioCustomPresetId = uiState.activeCustomAudioFxPresetId,
                isAudioPresetModified = uiState.isAudioFxPresetModified,
                activeVideoCustomPresetId = uiState.activeVideoCustomAudioFxPresetId,
                isVideoPresetModified = uiState.isVideoAudioFxPresetModified,
                activePresetIndicator = uiState.activeAudioFxPresetIndicator,
                eqBandLabels = uiState.eqBandLabels,
                eqMinLevelMb = uiState.eqMinLevelMb,
                eqMaxLevelMb = uiState.eqMaxLevelMb,
                dialogController = dialogController,
                actions = actions,
            )
        }
    }

    AudioFxPresetDialogsHost(
        dialogController = dialogController,
        customPresets = uiState.customAudioFxPresets,
        actions = actions,
    )
}

@Composable
private fun AudioFxTopBar(
    activeTarget: DspPlaybackTarget,
    activeCount: Int,
    onBackClick: () -> Unit,
    onResetClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PlayFiSecondaryBlack,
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
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audiofx_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = PlayFiWhite,
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.audiofx_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = PlayFiWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PlayFiCardSurface,
                            border = BorderStroke(1.dp, PlayFiBorder),
                        ) {
                            Text(
                                text = "$activeCount/5",
                                style = PlayFiMonoTextStyle,
                                color = PlayFiOrange,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = dspTargetLabel(activeTarget),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activeTarget == DspPlaybackTarget.STANDBY) {
                            PlayFiSecondaryText
                        } else {
                            PlayFiOrange
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                TextButton(
                    onClick = onResetClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audiofx_reset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = PlayFiOrange,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.audiofx_reset),
                        style = MaterialTheme.typography.labelLarge,
                        color = PlayFiOrange,
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)
        }
    }
}

private fun LazyListScope.audioFxModuleItems(
    settings: AudioFxSettings,
    customPresets: List<CustomAudioFxPreset>,
    activeDspTarget: DspPlaybackTarget,
    activeCustomPresetId: String?,
    isPresetModified: Boolean,
    activeAudioCustomPresetId: String?,
    isAudioPresetModified: Boolean,
    activeVideoCustomPresetId: String?,
    isVideoPresetModified: Boolean,
    activePresetIndicator: String,
    eqBandLabels: List<String>,
    eqMinLevelMb: Int,
    eqMaxLevelMb: Int,
    dialogController: MyPresetsDialogController,
    actions: AudioFxActions,
) {
    // 1. Master Gain — after the effects chain, independent from EQ.
    item(key = "fx_input_gain") {
        AudioFxModuleCard(
            title = "Gain",
            subtitle = "Master output level · −20 dB to +20 dB",
            icon = Icons.Rounded.GraphicEq,
            enabled = true,
            onToggle = {},
            switchTestTag = "audiofx_switch_gain",
            showSwitch = false,
        ) {
            FxLabeledSliderRow(
                label = "Gain",
                valueText = String.format(Locale.US, "%+.1f dB", settings.inputGainDb),
                value = settings.inputGainDb,
                valueRange = -20f..20f,
                enabled = true,
                onValueChange = actions.onInputGainChange,
                sliderTestTag = "audiofx_slider_input_gain",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
        }
    }

    // 2. Equalizer
    item(key = "fx_equalizer") {
        EqualizerModuleCard(
            enabled = settings.equalizerEnabled,
            preset = settings.equalizerPreset,
            activeCustomPresetId = activeCustomPresetId,
            isPresetModified = isPresetModified,
            activePresetIndicator = activePresetIndicator,
            bandLabels = eqBandLabels,
            bandLevelsMb = settings.eqBandLevelsMb,
            minMb = eqMinLevelMb,
            maxMb = eqMaxLevelMb,
            onToggle = actions.onEqualizerToggle,
            onSelectPreset = actions.onSelectPreset,
            onBandLevelChange = actions.onBandLevelChange,
            onContinuousEditChange = actions.onContinuousEditChange,
        )
    }

    // 3. My Presets (user-customizable saved AudioFX profiles; built-in presets protected)
    item(key = "fx_my_presets") {
        MyPresetsSectionCard(
            customPresets = customPresets,
            activeDspTarget = activeDspTarget,
            activeCustomPresetId = activeCustomPresetId,
            isPresetModified = isPresetModified,
            activeAudioCustomPresetId = activeAudioCustomPresetId,
            isAudioPresetModified = isAudioPresetModified,
            activeVideoCustomPresetId = activeVideoCustomPresetId,
            isVideoPresetModified = isVideoPresetModified,
            activePresetIndicator = activePresetIndicator,
            dialogController = dialogController,
            actions = actions,
        )
    }

    // 4. Reverb
    item(key = "fx_reverb") {
        val mixPercent = (settings.reverbSendLevel * 100f).roundToInt()
        AudioFxModuleCard(
            title = stringResource(R.string.audiofx_module_reverb),
            subtitle = stringResource(R.string.audiofx_module_reverb_desc),
            icon = Icons.Rounded.Waves,
            enabled = settings.reverbEnabled,
            onToggle = actions.onReverbToggle,
            switchTestTag = "audiofx_switch_reverb",
        ) {
            Text(
                text = stringResource(R.string.audiofx_label_reverb_space),
                style = MaterialTheme.typography.labelLarge,
                color = PlayFiSecondaryText,
                modifier = Modifier.alpha(if (settings.reverbEnabled) 1f else 0.5f),
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    items = AudioFxReverbPreset.entries,
                    key = { it.name },
                ) { option ->
                    val selected = option == settings.reverbPreset
                    FilterChip(
                        selected = selected,
                        enabled = settings.reverbEnabled,
                        onClick = { actions.onSelectReverbPreset(option) },
                        label = {
                            Text(
                                text = option.title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PlayFiOrange,
                            selectedLabelColor = PlayFiWhite,
                            containerColor = PlayFiCardSurface,
                            labelColor = PlayFiSecondaryText,
                            disabledContainerColor = PlayFiCardSurface,
                            disabledLabelColor = PlayFiDisabled,
                            disabledSelectedContainerColor = PlayFiDisabled,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = settings.reverbEnabled,
                            selected = selected,
                            borderColor = PlayFiBorder,
                            selectedBorderColor = PlayFiOrange,
                            disabledBorderColor = PlayFiBorder,
                        ),
                    )
                }
            }
            FxLabeledSliderRow(
                label = "Volume",
                valueText = "$mixPercent%",
                value = settings.reverbSendLevel,
                valueRange = 0f..1f,
                enabled = settings.reverbEnabled,
                onValueChange = actions.onReverbSendLevelChange,
                sliderTestTag = "audiofx_slider_reverb_intensity",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
            FxLabeledSliderRow(
                label = "Distance",
                valueText = "${settings.reverbDistancePercent.roundToInt()}%",
                value = settings.reverbDistancePercent,
                valueRange = 0f..100f,
                enabled = settings.reverbEnabled,
                onValueChange = actions.onReverbDistanceChange,
                sliderTestTag = "audiofx_slider_reverb_distance",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
            FxLabeledSliderRow(
                label = "Spread",
                valueText = "${settings.reverbSpreadPercent.roundToInt()}%",
                value = settings.reverbSpreadPercent,
                valueRange = 0f..100f,
                enabled = settings.reverbEnabled,
                onValueChange = actions.onReverbSpreadChange,
                sliderTestTag = "audiofx_slider_reverb_spread",
                onContinuousEditChange = actions.onContinuousEditChange,
            )

        }
    }

    // 5. Sub Bass Boost
    item(key = "fx_bass_boost") {
        val bassDb = settings.bassBoostStrength.coerceIn(0, 1000) * 20f / 1000f
        AudioFxModuleCard(
            title = stringResource(R.string.audiofx_module_bass),
            subtitle = "Mono sub-bass only · 20–60 Hz · 0 to +20 dB",
            icon = Icons.Rounded.Speaker,
            enabled = settings.bassBoostEnabled,
            onToggle = actions.onBassBoostToggle,
            switchTestTag = "audiofx_switch_bass",
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sub Frequency", style = MaterialTheme.typography.labelLarge, color = PlayFiWhite)
                Switch(checked = settings.bassSubFrequencyEnabled, enabled = settings.bassBoostEnabled,
                    onCheckedChange = actions.onSubFrequencyToggle, colors = playFiSwitchColors(),
                    modifier = Modifier.testTag("audiofx_switch_sub_frequency"))
            }
            FxLabeledSliderRow(
                label = "Sub Frequency",
                valueText = "${settings.bassSubFrequencyHz.roundToInt()} Hz",
                value = settings.bassSubFrequencyHz,
                valueRange = 20f..60f,
                enabled = settings.bassBoostEnabled && settings.bassSubFrequencyEnabled,
                onValueChange = actions.onSubFrequencyChange,
                sliderTestTag = "audiofx_slider_sub_frequency",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sub Volume", style = MaterialTheme.typography.labelLarge, color = PlayFiWhite)
                Switch(checked = settings.bassSubVolumeEnabled, enabled = settings.bassBoostEnabled,
                    onCheckedChange = actions.onSubVolumeToggle, colors = playFiSwitchColors(),
                    modifier = Modifier.testTag("audiofx_switch_sub_volume"))
            }
            FxLabeledSliderRow(
                label = "Sub Volume",
                valueText = String.format(Locale.US, "+%.1f dB", bassDb),
                value = settings.bassBoostStrength.toFloat(),
                valueRange = 0f..1000f,
                enabled = settings.bassBoostEnabled && settings.bassSubVolumeEnabled,
                onValueChange = { actions.onBassBoostStrengthChange(it.roundToInt()) },
                sliderTestTag = "audiofx_slider_sub_volume",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
        }
    }


    // 7. Treble Boost
    item(key = "fx_treble_boost") {
        val gainDb = (settings.trebleBoostStrength / 1000f) * 12.0f
        val percent = (settings.trebleBoostStrength / 10f).roundToInt()
        AudioFxModuleCard(
            title = stringResource(R.string.audiofx_module_treble),
            subtitle = stringResource(R.string.audiofx_module_treble_desc),
            icon = Icons.Rounded.GraphicEq,
            enabled = settings.trebleBoostEnabled,
            onToggle = actions.onTrebleBoostToggle,
            switchTestTag = "audiofx_switch_treble",
        ) {
            FxLabeledSliderRow(
                label = stringResource(R.string.audiofx_label_treble_intensity),
                valueText = String.format(Locale.US, "+%.1f dB (%d%%)", gainDb, percent),
                value = settings.trebleBoostStrength.toFloat(),
                valueRange = 0f..1000f,
                enabled = settings.trebleBoostEnabled,
                onValueChange = { actions.onTrebleBoostStrengthChange(it.roundToInt()) },
                sliderTestTag = "audiofx_slider_treble",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
        }
    }

    // 8. Stereo Control
    item(key = "fx_stereo_control") {
        val balanceText = formatStereoBalance(settings.stereoBalance)
        val gainPercent = (settings.stereoVolumeScale * 100f).roundToInt()
        AudioFxModuleCard(
            title = stringResource(R.string.audiofx_module_stereo),
            subtitle = stringResource(R.string.audiofx_module_stereo_desc),
            icon = Icons.Rounded.Headphones,
            enabled = settings.stereoControlEnabled,
            onToggle = actions.onStereoControlToggle,
            switchTestTag = "audiofx_switch_stereo",
        ) {
            FxLabeledSliderRow(
                label = stringResource(R.string.audiofx_label_stereo_balance),
                valueText = balanceText,
                value = settings.stereoBalance,
                valueRange = -1f..1f,
                enabled = settings.stereoControlEnabled,
                onValueChange = actions.onStereoBalanceChange,
                sliderTestTag = "audiofx_slider_stereo_balance",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (settings.stereoControlEnabled) 1f else 0.45f)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.audiofx_label_left),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.audiofx_label_center),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.audiofx_label_right),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FxLabeledSliderRow(
                label = stringResource(R.string.audiofx_label_stereo_gain),
                valueText = "$gainPercent%",
                value = settings.stereoVolumeScale,
                valueRange = 0.2f..1.0f,
                enabled = settings.stereoControlEnabled,
                onValueChange = actions.onStereoVolumeScaleChange,
                sliderTestTag = "audiofx_slider_stereo_gain",
                onContinuousEditChange = actions.onContinuousEditChange,
            )
            HorizontalDivider(
                thickness = 1.dp,
                color = PlayFiBorder,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (settings.stereoControlEnabled) 1f else 0.45f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.audiofx_label_mono_mode),
                        style = MaterialTheme.typography.labelLarge,
                        color = PlayFiWhite,
                    )
                    Text(
                        text = stringResource(R.string.audiofx_label_mono_mode_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayFiSecondaryText,
                    )
                }
                Switch(
                    checked = settings.stereoMonoMode,
                    enabled = settings.stereoControlEnabled,
                    onCheckedChange = actions.onStereoMonoModeToggle,
                    colors = playFiSwitchColors(),
                    modifier = Modifier.testTag("audiofx_switch_mono_mode"),
                )
            }
        }
    }


    // 8. Output Protection status footer
    item(key = "fx_output_protection") {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("audiofx_output_protection_badge"),
            shape = RoundedCornerShape(8.dp),
            color = PlayFiCardSurface,
            border = BorderStroke(1.dp, PlayFiBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = PlayFiOrange,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.audiofx_output_protection_badge),
                    style = MaterialTheme.typography.labelLarge,
                    color = PlayFiSecondaryText,
                )
            }
        }
    }
}

@Composable
private fun EqualizerModuleCard(
    enabled: Boolean,
    preset: AudioFxPreset,
    activeCustomPresetId: String?,
    isPresetModified: Boolean,
    activePresetIndicator: String,
    bandLabels: List<String>,
    bandLevelsMb: List<Int>,
    minMb: Int,
    maxMb: Int,
    onToggle: (Boolean) -> Unit,
    onSelectPreset: (AudioFxPreset) -> Unit,
    onBandLevelChange: (bandIndex: Int, levelMb: Int) -> Unit,
    onContinuousEditChange: (Boolean) -> Unit = {},
) {
    val safeMin = minMb
    val safeMax = maxMb.coerceAtLeast(minMb + 100)
    val eqScrollState = rememberScrollState()
    val hasActiveCustom = activeCustomPresetId != null && !isPresetModified

    AudioFxModuleCard(
        title = stringResource(R.string.audiofx_module_equalizer),
        subtitle = "$activePresetIndicator • ${stringResource(R.string.audiofx_module_equalizer_desc)}",
        icon = Icons.Rounded.Equalizer,
        enabled = enabled,
        onToggle = onToggle,
        switchTestTag = "audiofx_switch_equalizer",
    ) {
        // Horizontal preset tab strip: orange fill + white text when selected
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(
                items = AudioFxPreset.entries,
                key = { it.name },
            ) { item ->
                val selected = when {
                    hasActiveCustom -> false
                    isPresetModified || preset == AudioFxPreset.CUSTOM -> item == AudioFxPreset.CUSTOM
                    else -> item == preset
                }
                val interactive = enabled && item != AudioFxPreset.CUSTOM
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        selected && enabled -> PlayFiOrange
                        else -> PlayFiCardSurface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected && enabled) PlayFiOrange else PlayFiBorder,
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = interactive) { onSelectPreset(item) }
                        .testTag("audiofx_eq_preset_${item.name.lowercase()}"),
                ) {
                    Text(
                        text = item.title.uppercase(Locale.US),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.5.sp,
                        ),
                        color = when {
                            !enabled -> PlayFiDisabled
                            selected -> PlayFiWhite
                            else -> PlayFiSecondaryText
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }

        // 11-band horizontal graphic equalizer panel
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(PlayFiBlack)
                .border(
                    width = 1.dp,
                    color = PlayFiBorder,
                    shape = RoundedCornerShape(8.dp),
                ),
        ) {
            val bandCount = bandLabels.size.coerceAtLeast(1)
            val columnWidth = maxOf(48.dp, maxWidth / bandCount)

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(eqScrollState)
                        .testTag("audiofx_eq_horizontal_rack"),
                ) {
                    bandLabels.forEachIndexed { index, label ->
                        val currentMb = bandLevelsMb.getOrElse(index) { 0 }.coerceIn(safeMin, safeMax)
                        GraphicEqBandColumn(
                            bandIndex = index,
                            label = label,
                            currentMb = currentMb,
                            minMb = safeMin,
                            maxMb = safeMax,
                            enabled = enabled,
                            showRightDivider = index < bandLabels.lastIndex,
                            onBandLevelChange = { nextMb -> onBandLevelChange(index, nextMb) },
                            onContinuousEditChange = onContinuousEditChange,
                            modifier = Modifier.width(columnWidth),
                        )
                    }
                }

                // Range/scale footer inside the EQ container
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PlayFiCardSurface)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${bandLabels.size} Bands • 32Hz–16kHz",
                        style = MaterialTheme.typography.labelSmall,
                        color = PlayFiSecondaryText,
                    )
                    Text(
                        text = "-20 dB  |  0 dB  |  +20 dB",
                        style = PlayFiMonoTextStyle.copy(fontSize = 10.sp),
                        color = if (enabled) PlayFiOrange else PlayFiDisabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphicEqBandColumn(
    bandIndex: Int,
    label: String,
    currentMb: Int,
    minMb: Int,
    maxMb: Int,
    enabled: Boolean,
    showRightDivider: Boolean,
    onBandLevelChange: (Int) -> Unit,
    onContinuousEditChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnChange by rememberUpdatedState(onBandLevelChange)
    val latestOnContinuousEdit by rememberUpdatedState(onContinuousEditChange)

    val activeBarColor = if (enabled) PlayFiOrange else PlayFiDisabled
    val centerLineColor = if (enabled) PlayFiWhite else PlayFiDisabled
    val gridLineColor = PlayFiBorder
    val inactiveSlotColor = PlayFiElevatedSurface
    val dividerColor = PlayFiBorder

    val dbValue = (currentMb / 100f).roundToInt()
    val gainDisplay = when {
        dbValue > 0 -> "+$dbValue"
        else -> "$dbValue"
    }

    fun yToMillibels(y: Float, height: Float): Int {
        if (height <= 1f) return 0
        val normFromBottom = 1f - (y / height).coerceIn(0f, 1f)
        val rawMb = minMb + normFromBottom * (maxMb - minMb)
        val stepped = ((rawMb / 100f).roundToInt() * 100).coerceIn(minMb, maxMb)
        return if (abs(stepped) <= 50) 0 else stepped
    }

    Column(
        modifier = modifier
            .height(186.dp)
            .semantics {
                contentDescription = "$label $gainDisplay dB"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = currentMb.toFloat(),
                    range = minMb.toFloat()..maxMb.toFloat(),
                )
                setProgress { targetValue ->
                    if (!latestEnabled) {
                        false
                    } else {
                        val snapped = ((targetValue / 100f).roundToInt() * 100).coerceIn(minMb, maxMb)
                        latestOnChange(snapped)
                        true
                    }
                }
            }
            .testTag("audiofx_eq_band_$bandIndex"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${gainDisplay}dB",
                style = PlayFiMonoTextStyle.copy(
                    fontSize = 10.sp,
                    fontWeight = if (dbValue != 0) FontWeight.Bold else FontWeight.Medium,
                ),
                color = when {
                    !enabled -> PlayFiDisabled
                    dbValue != 0 -> PlayFiOrange
                    else -> PlayFiSecondaryText
                },
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(bandIndex, minMb, maxMb) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture

                        var draggingVertical = false
                        var movedPastSlop = false
                        var lastEmittedMb = Int.MIN_VALUE
                        val startPos = down.position
                        var currentPointerId = down.id

                        latestOnContinuousEdit(true)
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == currentPointerId }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                currentPointerId = change.id

                                if (!change.pressed) {
                                    if (!movedPastSlop) {
                                        change.consume()
                                        val nextMb = yToMillibels(change.position.y, size.height.toFloat())
                                        latestOnChange(nextMb)
                                    }
                                    break
                                }

                                val totalDx = abs(change.position.x - startPos.x)
                                val totalDy = abs(change.position.y - startPos.y)
                                if (!movedPastSlop && (totalDx > touchSlop || totalDy > touchSlop)) {
                                    movedPastSlop = true
                                    draggingVertical = totalDy >= totalDx
                                    if (draggingVertical) {
                                        change.consume()
                                        val nextMb = yToMillibels(change.position.y, size.height.toFloat())
                                        if (nextMb != lastEmittedMb) {
                                            lastEmittedMb = nextMb
                                            latestOnChange(nextMb)
                                        }
                                    } else {
                                        break
                                    }
                                } else if (draggingVertical && change.positionChange() != Offset.Zero) {
                                    change.consume()
                                    val nextMb = yToMillibels(change.position.y, size.height.toFloat())
                                    if (nextMb != lastEmittedMb) {
                                        lastEmittedMb = nextMb
                                        latestOnChange(nextMb)
                                    }
                                }
                            }
                        } finally {
                            latestOnContinuousEdit(false)
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val centerY = h * 0.5f
                val segmentsPerHalf = 10
                val halfHeight = h * 0.5f
                val rowHeight = halfHeight / segmentsPerHalf

                for (step in -segmentsPerHalf + 1 until segmentsPerHalf) {
                    if (step == 0) continue
                    val y = centerY - step * rowHeight
                    drawLine(
                        color = gridLineColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                    )
                }

                if (showRightDivider) {
                    drawLine(
                        color = dividerColor,
                        start = Offset(w - 0.5f, 0f),
                        end = Offset(w - 0.5f, h),
                        strokeWidth = 1f,
                    )
                }

                val barMarginX = (w * 0.14f).coerceAtLeast(4f)
                val barWidth = (w - barMarginX * 2f).coerceAtLeast(8f)
                val segGap = 2.dp.toPx()
                val segHeight = (rowHeight - segGap).coerceAtLeast(2f)
                val segRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())

                val normValue = (currentMb.toFloat() / maxMb.toFloat()).coerceIn(-1f, 1f)
                val activeSegments = (abs(normValue) * segmentsPerHalf).roundToInt()

                for (i in 1..segmentsPerHalf) {
                    val topUp = centerY - i * rowHeight + segGap * 0.5f
                    drawRoundRect(
                        color = inactiveSlotColor,
                        topLeft = Offset(barMarginX, topUp),
                        size = Size(barWidth, segHeight),
                        cornerRadius = segRadius,
                    )
                    val topDown = centerY + (i - 1) * rowHeight + segGap * 0.5f
                    drawRoundRect(
                        color = inactiveSlotColor,
                        topLeft = Offset(barMarginX, topDown),
                        size = Size(barWidth, segHeight),
                        cornerRadius = segRadius,
                    )
                }

                if (normValue > 0.01f && activeSegments > 0) {
                    for (i in 1..activeSegments) {
                        val topY = centerY - i * rowHeight + segGap * 0.5f
                        drawRoundRect(
                            color = activeBarColor,
                            topLeft = Offset(barMarginX, topY),
                            size = Size(barWidth, segHeight),
                            cornerRadius = segRadius,
                        )
                    }
                } else if (normValue < -0.01f && activeSegments > 0) {
                    for (i in 1..activeSegments) {
                        val topY = centerY + (i - 1) * rowHeight + segGap * 0.5f
                        drawRoundRect(
                            color = activeBarColor,
                            topLeft = Offset(barMarginX, topY),
                            size = Size(barWidth, segHeight),
                            cornerRadius = segRadius,
                        )
                    }
                }

                drawLine(
                    color = centerLineColor,
                    start = Offset(0f, centerY),
                    end = Offset(w, centerY),
                    strokeWidth = 2.dp.toPx(),
                )
                drawRoundRect(
                    color = if (activeSegments == 0) activeBarColor else centerLineColor,
                    topLeft = Offset(barMarginX, centerY - 1.5.dp.toPx()),
                    size = Size(barWidth, 3.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = PlayFiMonoTextStyle.copy(
                    fontSize = 10.sp,
                    fontWeight = if (dbValue != 0) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (dbValue != 0 && enabled) {
                    PlayFiOrange
                } else if (!enabled) {
                    PlayFiDisabled
                } else {
                    PlayFiSecondaryText
                },
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AudioFxModuleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    switchTestTag: String,
    showSwitch: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = PlayFiCardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) PlayFiOrange else PlayFiBorder,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = PlayFiElevatedSurface,
                    border = BorderStroke(1.dp, PlayFiBorder),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (enabled) PlayFiOrange else PlayFiSecondaryText,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayFiSecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (showSwitch) Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = playFiSwitchColors(),
                    modifier = Modifier.testTag(switchTestTag),
                )
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = PlayFiBorder,
            )

            content()
        }
    }
}

@Composable
private fun FxLabeledSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    sliderTestTag: String,
    onContinuousEditChange: (Boolean) -> Unit = {},
) {
    val latestOnContinuousEdit by rememberUpdatedState(onContinuousEditChange)
    val latestEnabled by rememberUpdatedState(enabled)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = PlayFiSecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(
                text = valueText,
                style = PlayFiMonoTextStyle,
                color = if (enabled) PlayFiOrange else PlayFiDisabled,
                maxLines = 1,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = { latestOnContinuousEdit(false) },
            valueRange = valueRange,
            enabled = enabled,
            colors = playFiFxSliderColors(),
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (!latestEnabled) return@awaitEachGesture
                        latestOnContinuousEdit(true)
                        try {
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                if (ev.changes.none { it.pressed }) break
                            }
                        } finally {
                            latestOnContinuousEdit(false)
                        }
                    }
                }
                .testTag(sliderTestTag),
        )
    }
}

@Composable
private fun playFiSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = PlayFiWhite,
    checkedTrackColor = PlayFiOrange,
    checkedBorderColor = PlayFiOrange,
    uncheckedThumbColor = PlayFiSecondaryText,
    uncheckedTrackColor = PlayFiElevatedSurface,
    uncheckedBorderColor = PlayFiBorder,
    disabledCheckedThumbColor = PlayFiMutedText,
    disabledCheckedTrackColor = PlayFiDisabled,
    disabledCheckedBorderColor = PlayFiDisabled,
    disabledUncheckedThumbColor = PlayFiDisabled,
    disabledUncheckedTrackColor = PlayFiCardSurface,
    disabledUncheckedBorderColor = PlayFiBorder,
)

@Composable
private fun playFiFxSliderColors() = SliderDefaults.colors(
    thumbColor = PlayFiWhite,
    activeTrackColor = PlayFiOrange,
    inactiveTrackColor = PlayFiDisabled,
    disabledThumbColor = PlayFiMutedText,
    disabledActiveTrackColor = PlayFiDisabled,
    disabledInactiveTrackColor = PlayFiBorder,
)

@Composable
private fun dspTargetLabel(target: DspPlaybackTarget): String = when (target) {
    DspPlaybackTarget.AUDIO -> stringResource(R.string.audiofx_target_audio)
    DspPlaybackTarget.VIDEO -> stringResource(R.string.audiofx_target_video)
    DspPlaybackTarget.STANDBY -> stringResource(R.string.audiofx_target_standby)
}

private fun formatStereoBalance(balance: Float): String {
    val pct = (abs(balance) * 100f).roundToInt()
    return when {
        pct < 3 -> "Center"
        balance < 0f -> "L $pct%"
        else -> "R $pct%"
    }
}
