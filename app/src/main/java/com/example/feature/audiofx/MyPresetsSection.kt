package com.example.feature.audiofx

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.CustomAudioFxPreset
import com.example.core.model.CustomPresetTarget
import com.example.core.model.CustomPresetTemplate
import com.example.core.model.DspPlaybackTarget
import com.example.core.model.PresetNameValidationResult
import com.example.core.model.toCompactPresetSummary
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiDisabled
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite

sealed interface PresetDialogState {
    data object Hidden : PresetDialogState

    data class SaveCurrent(
        val initialName: String = "",
        val initialTarget: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) : PresetDialogState

    data class CreateNew(
        val initialName: String = "",
        val template: CustomPresetTemplate = CustomPresetTemplate.CURRENT,
        val builtInBaseline: AudioFxPreset? = null,
        val initialTarget: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) : PresetDialogState

    data class Rename(val preset: CustomAudioFxPreset) : PresetDialogState

    data class ConfirmOverwriteExisting(
        val existingPreset: CustomAudioFxPreset,
        val isFromSaveOrCreateCollision: Boolean,
        val copyNameSuggestion: String? = null,
        val pendingTemplate: CustomPresetTemplate = CustomPresetTemplate.CURRENT,
        val pendingBuiltInBaseline: AudioFxPreset? = null,
        val pendingTarget: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) : PresetDialogState

    data class ConfirmDelete(val preset: CustomAudioFxPreset) : PresetDialogState
}

@Stable
class MyPresetsDialogController {
    var dialogState by mutableStateOf<PresetDialogState>(PresetDialogState.Hidden)
        private set

    fun openSaveCurrent(
        suggestedName: String = "",
        initialTarget: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) {
        dialogState = PresetDialogState.SaveCurrent(
            initialName = suggestedName,
            initialTarget = initialTarget,
        )
    }

    fun openCreateNew(
        initialTarget: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) {
        dialogState = PresetDialogState.CreateNew(initialTarget = initialTarget)
    }

    fun openRename(preset: CustomAudioFxPreset) {
        dialogState = PresetDialogState.Rename(preset)
    }

    fun openConfirmUpdate(preset: CustomAudioFxPreset) {
        dialogState = PresetDialogState.ConfirmOverwriteExisting(
            existingPreset = preset,
            isFromSaveOrCreateCollision = false,
            pendingTarget = preset.target,
        )
    }

    fun openConfirmCollisionOverwrite(
        existingPreset: CustomAudioFxPreset,
        copySuggestion: String,
        template: CustomPresetTemplate = CustomPresetTemplate.CURRENT,
        builtInBaseline: AudioFxPreset? = null,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
    ) {
        dialogState = PresetDialogState.ConfirmOverwriteExisting(
            existingPreset = existingPreset,
            isFromSaveOrCreateCollision = true,
            copyNameSuggestion = copySuggestion,
            pendingTemplate = template,
            pendingBuiltInBaseline = builtInBaseline,
            pendingTarget = target,
        )
    }

    fun openConfirmDelete(preset: CustomAudioFxPreset) {
        dialogState = PresetDialogState.ConfirmDelete(preset)
    }

    fun dismiss() {
        dialogState = PresetDialogState.Hidden
    }
}

@Composable
fun rememberMyPresetsDialogController(): MyPresetsDialogController =
    remember { MyPresetsDialogController() }

@Composable
fun MyPresetsSectionCard(
    customPresets: List<CustomAudioFxPreset>,
    activeDspTarget: DspPlaybackTarget,
    activeCustomPresetId: String?,
    isPresetModified: Boolean,
    activeAudioCustomPresetId: String?,
    isAudioPresetModified: Boolean,
    activeVideoCustomPresetId: String?,
    isVideoPresetModified: Boolean,
    activePresetIndicator: String,
    dialogController: MyPresetsDialogController,
    actions: AudioFxActions,
) {
    val hasActiveCustom = activeCustomPresetId != null && !isPresetModified

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audiofx_my_presets_section"),
        shape = RoundedCornerShape(10.dp),
        color = PlayFiCardSurface,
        shadowElevation = 0.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasActiveCustom) PlayFiOrange else PlayFiBorder,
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
                            imageVector = Icons.Rounded.Bookmarks,
                            contentDescription = null,
                            tint = if (hasActiveCustom) PlayFiOrange else PlayFiWhite,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.audiofx_my_presets_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.audiofx_my_presets_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayFiSecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = PlayFiElevatedSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (hasActiveCustom || isPresetModified) PlayFiOrange else PlayFiBorder,
                    ),
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag("audiofx_active_preset_indicator"),
                ) {
                    Text(
                        text = activePresetIndicator,
                        style = PlayFiMonoTextStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (hasActiveCustom || isPresetModified) PlayFiOrange else PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { dialogController.openSaveCurrent() },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlayFiOrange,
                        contentColor = PlayFiWhite,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("audiofx_save_preset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.audiofx_save_preset),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }

                OutlinedButton(
                    onClick = { dialogController.openCreateNew() },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, PlayFiBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = PlayFiElevatedSurface,
                        contentColor = PlayFiWhite,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("audiofx_create_preset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = PlayFiOrange,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.audiofx_create_new_preset),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)

            if (customPresets.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PlayFiBlack,
                    border = BorderStroke(1.dp, PlayFiBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audiofx_my_presets_empty"),
                ) {
                    Text(
                        text = stringResource(R.string.audiofx_my_presets_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayFiSecondaryText,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    customPresets.forEach { preset ->
                        val isSelected = isCustomPresetActive(
                            preset = preset,
                            activeDspTarget = activeDspTarget,
                            activeAudioCustomPresetId = activeAudioCustomPresetId,
                            isAudioPresetModified = isAudioPresetModified,
                            activeVideoCustomPresetId = activeVideoCustomPresetId,
                            isVideoPresetModified = isVideoPresetModified,
                        )
                        CustomPresetRowItem(
                            preset = preset,
                            isSelected = isSelected,
                            onApply = { actions.onApplyCustomPreset(preset.id) },
                            onUpdate = { dialogController.openConfirmUpdate(preset) },
                            onRename = { dialogController.openRename(preset) },
                            onDuplicate = { actions.onDuplicateCustomPreset(preset.id) },
                            onDelete = { dialogController.openConfirmDelete(preset) },
                        )
                    }
                }
            }
        }
    }
}

private fun isCustomPresetActive(
    preset: CustomAudioFxPreset,
    activeDspTarget: DspPlaybackTarget,
    activeAudioCustomPresetId: String?,
    isAudioPresetModified: Boolean,
    activeVideoCustomPresetId: String?,
    isVideoPresetModified: Boolean,
): Boolean {
    val audioMatch = preset.id == activeAudioCustomPresetId && !isAudioPresetModified
    val videoMatch = preset.id == activeVideoCustomPresetId && !isVideoPresetModified
    return when (activeDspTarget) {
        DspPlaybackTarget.VIDEO ->
            (preset.target == CustomPresetTarget.VIDEO || preset.target == CustomPresetTarget.BOTH) && videoMatch
        DspPlaybackTarget.AUDIO ->
            (preset.target == CustomPresetTarget.AUDIO || preset.target == CustomPresetTarget.BOTH) && audioMatch
        DspPlaybackTarget.STANDBY -> when (preset.target) {
            CustomPresetTarget.VIDEO -> videoMatch
            CustomPresetTarget.AUDIO -> audioMatch
            CustomPresetTarget.BOTH -> audioMatch || videoMatch
        }
    }
}

@Composable
private fun CustomPresetRowItem(
    preset: CustomAudioFxPreset,
    isSelected: Boolean,
    onApply: () -> Unit,
    onUpdate: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) PlayFiElevatedSurface else PlayFiBlack,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) PlayFiOrange else PlayFiBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onApply)
            .testTag("audiofx_custom_preset_item_${preset.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Tune,
                contentDescription = null,
                tint = if (isSelected) PlayFiOrange else PlayFiSecondaryText,
                modifier = Modifier.size(20.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = PlayFiWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    PresetTargetBadge(
                        target = preset.target,
                        presetId = preset.id,
                    )
                    if (isSelected) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = PlayFiOrange,
                        ) {
                            Text(
                                text = stringResource(R.string.audiofx_preset_active_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = PlayFiWhite,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Text(
                    text = preset.settings.toCompactPresetSummary(),
                    style = MaterialTheme.typography.labelSmall,
                    color = PlayFiSecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audiofx_custom_preset_menu_${preset.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.audiofx_preset_more_actions),
                        tint = if (isSelected) PlayFiOrange else PlayFiWhite,
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = PlayFiElevatedSurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, PlayFiBorder),
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audiofx_preset_apply)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = PlayFiWhite,
                            leadingIconColor = PlayFiOrange,
                        ),
                        onClick = {
                            menuExpanded = false
                            onApply()
                        },
                        modifier = Modifier.testTag("audiofx_custom_preset_apply_${preset.id}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audiofx_preset_update)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = PlayFiWhite,
                            leadingIconColor = PlayFiWhite,
                        ),
                        onClick = {
                            menuExpanded = false
                            onUpdate()
                        },
                        modifier = Modifier.testTag("audiofx_custom_preset_update_${preset.id}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audiofx_preset_rename)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = PlayFiWhite,
                            leadingIconColor = PlayFiWhite,
                        ),
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("audiofx_custom_preset_rename_${preset.id}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audiofx_preset_duplicate)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = PlayFiWhite,
                            leadingIconColor = PlayFiWhite,
                        ),
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        },
                        modifier = Modifier.testTag("audiofx_custom_preset_duplicate_${preset.id}"),
                    )
                    HorizontalDivider(thickness = 1.dp, color = PlayFiBorder)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.audiofx_preset_delete)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = PlayFiOrange,
                            leadingIconColor = PlayFiOrange,
                        ),
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("audiofx_custom_preset_delete_${preset.id}"),
                    )
                }
            }
        }
    }
}

@Composable
fun AudioFxPresetDialogsHost(
    dialogController: MyPresetsDialogController,
    customPresets: List<CustomAudioFxPreset>,
    actions: AudioFxActions,
) {
    when (val state = dialogController.dialogState) {
        PresetDialogState.Hidden -> Unit

        is PresetDialogState.SaveCurrent -> {
            PresetNameEntryDialog(
                title = stringResource(R.string.audiofx_preset_dialog_save_title),
                initialName = state.initialName,
                initialTarget = state.initialTarget,
                customPresets = customPresets,
                excludePresetId = null,
                allowCollisionConfirmation = true,
                showTemplatePicker = false,
                showTargetPicker = true,
                onDismiss = dialogController::dismiss,
                onConfirmValid = { cleanName, conflict, _, _, target ->
                    if (conflict != null) {
                        val copyName = AudioFxPresetValidator.generateDisambiguatedName(
                            baseName = cleanName,
                            existingCustomPresets = customPresets,
                        )
                        dialogController.openConfirmCollisionOverwrite(
                            existingPreset = conflict,
                            copySuggestion = copyName,
                            target = target,
                        )
                    } else {
                        actions.onSaveCurrentPreset(cleanName, target, false)
                        dialogController.dismiss()
                    }
                },
            )
        }

        is PresetDialogState.CreateNew -> {
            PresetNameEntryDialog(
                title = stringResource(R.string.audiofx_preset_dialog_create_title),
                initialName = state.initialName,
                initialTarget = state.initialTarget,
                customPresets = customPresets,
                excludePresetId = null,
                allowCollisionConfirmation = true,
                showTemplatePicker = true,
                showTargetPicker = true,
                onDismiss = dialogController::dismiss,
                onConfirmValid = { cleanName, conflict, template, builtInBaseline, target ->
                    if (conflict != null) {
                        val copyName = AudioFxPresetValidator.generateDisambiguatedName(
                            baseName = cleanName,
                            existingCustomPresets = customPresets,
                        )
                        dialogController.openConfirmCollisionOverwrite(
                            existingPreset = conflict,
                            copySuggestion = copyName,
                            template = template,
                            builtInBaseline = builtInBaseline,
                            target = target,
                        )
                    } else {
                        actions.onCreateNewPreset(cleanName, template, builtInBaseline, target, false)
                        dialogController.dismiss()
                    }
                },
            )
        }

        is PresetDialogState.Rename -> {
            PresetNameEntryDialog(
                title = stringResource(R.string.audiofx_preset_dialog_rename_title),
                initialName = state.preset.name,
                initialTarget = state.preset.target,
                customPresets = customPresets,
                excludePresetId = state.preset.id,
                allowCollisionConfirmation = false,
                showTemplatePicker = false,
                showTargetPicker = false,
                onDismiss = dialogController::dismiss,
                onConfirmValid = { cleanName, _, _, _, _ ->
                    actions.onRenameCustomPreset(state.preset.id, cleanName)
                    dialogController.dismiss()
                },
            )
        }

        is PresetDialogState.ConfirmOverwriteExisting -> {
            val preset = state.existingPreset
            AlertDialog(
                onDismissRequest = dialogController::dismiss,
                shape = RoundedCornerShape(10.dp),
                containerColor = PlayFiElevatedSurface,
                titleContentColor = PlayFiWhite,
                textContentColor = PlayFiSecondaryText,
                modifier = Modifier.testTag("audiofx_confirm_overwrite_dialog"),
                title = {
                    Text(
                        text = stringResource(R.string.audiofx_preset_overwrite_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                text = {
                    val message = if (state.isFromSaveOrCreateCollision) {
                        stringResource(R.string.audiofx_preset_duplicate_overwrite_message, preset.name)
                    } else {
                        stringResource(R.string.audiofx_preset_overwrite_message, preset.name)
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.isFromSaveOrCreateCollision && state.copyNameSuggestion != null) {
                            OutlinedButton(
                                onClick = {
                                    actions.onCreateNewPreset(
                                        state.copyNameSuggestion,
                                        state.pendingTemplate,
                                        state.pendingBuiltInBaseline,
                                        state.pendingTarget,
                                        true,
                                    )
                                    dialogController.dismiss()
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, PlayFiBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = PlayFiWhite,
                                    containerColor = PlayFiCardSurface,
                                ),
                                modifier = Modifier.testTag("audiofx_confirm_save_copy_button"),
                            ) {
                                Text(stringResource(R.string.audiofx_preset_save_copy))
                            }
                        }
                        Button(
                            onClick = {
                                if (state.isFromSaveOrCreateCollision &&
                                    (state.pendingBuiltInBaseline != null || state.pendingTemplate != CustomPresetTemplate.CURRENT)
                                ) {
                                    val baselineSettings = if (state.pendingBuiltInBaseline != null) {
                                        AudioFxPresetValidator.builtInBaselineSettings(state.pendingBuiltInBaseline)
                                    } else {
                                        com.example.core.model.AudioFxSettings()
                                    }
                                    actions.onOverwritePresetWithSettings(preset.id, baselineSettings)
                                } else {
                                    actions.onUpdateCustomPreset(preset.id)
                                }
                                dialogController.dismiss()
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PlayFiOrange,
                                contentColor = PlayFiWhite,
                            ),
                            modifier = Modifier.testTag("audiofx_confirm_overwrite_button"),
                        ) {
                            Text(stringResource(R.string.audiofx_preset_overwrite_confirm))
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = dialogController::dismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = PlayFiSecondaryText),
                    ) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
            )
        }

        is PresetDialogState.ConfirmDelete -> {
            val preset = state.preset
            AlertDialog(
                onDismissRequest = dialogController::dismiss,
                shape = RoundedCornerShape(10.dp),
                containerColor = PlayFiElevatedSurface,
                titleContentColor = PlayFiWhite,
                textContentColor = PlayFiSecondaryText,
                modifier = Modifier.testTag("audiofx_confirm_delete_dialog"),
                title = {
                    Text(
                        text = stringResource(R.string.audiofx_preset_delete_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.audiofx_preset_delete_message, preset.name),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            actions.onDeleteCustomPreset(preset.id)
                            dialogController.dismiss()
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PlayFiOrange,
                            contentColor = PlayFiWhite,
                        ),
                        modifier = Modifier.testTag("audiofx_confirm_delete_button"),
                    ) {
                        Text(stringResource(R.string.audiofx_preset_delete_confirm))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = dialogController::dismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = PlayFiSecondaryText),
                    ) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun PresetNameEntryDialog(
    title: String,
    initialName: String,
    initialTarget: CustomPresetTarget,
    customPresets: List<CustomAudioFxPreset>,
    excludePresetId: String?,
    allowCollisionConfirmation: Boolean,
    showTemplatePicker: Boolean,
    showTargetPicker: Boolean,
    onDismiss: () -> Unit,
    onConfirmValid: (
        cleanName: String,
        conflictingPreset: CustomAudioFxPreset?,
        template: CustomPresetTemplate,
        builtInBaseline: AudioFxPreset?,
        target: CustomPresetTarget,
    ) -> Unit,
) {
    var nameInput by remember(initialName) { mutableStateOf(initialName) }
    var attemptedSubmit by remember { mutableStateOf(false) }
    var selectedTemplate by remember { mutableStateOf(CustomPresetTemplate.CURRENT) }
    var selectedBuiltIn by remember { mutableStateOf<AudioFxPreset?>(null) }
    var selectedTarget by remember(initialTarget) { mutableStateOf(initialTarget) }

    val validation = AudioFxPresetValidator.validatePresetName(
        rawName = nameInput,
        existingCustomPresets = customPresets,
        excludePresetId = excludePresetId,
        allowOverwriteMatch = allowCollisionConfirmation,
    )
    val errorText = if (attemptedSubmit && validation is PresetNameValidationResult.Invalid) {
        validation.message
    } else if (validation is PresetNameValidationResult.Invalid && nameInput.isNotEmpty()) {
        validation.message
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = PlayFiElevatedSurface,
        titleContentColor = PlayFiWhite,
        textContentColor = PlayFiSecondaryText,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { next ->
                        nameInput = next
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.audiofx_preset_name_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.audiofx_preset_name_hint),
                            color = PlayFiMutedText,
                        )
                    },
                    isError = errorText != null,
                    supportingText = {
                        Text(
                            text = "${AudioFxPresetValidator.normalizePresetName(nameInput).length}/${AudioFxPresetValidator.MAX_PRESET_NAME_LENGTH}",
                            color = PlayFiMutedText,
                            style = PlayFiMonoTextStyle.copy(fontSize = 11.sp),
                        )
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PlayFiOrange,
                        unfocusedBorderColor = PlayFiBorder,
                        errorBorderColor = PlayFiOrange,
                        focusedLabelColor = PlayFiOrange,
                        unfocusedLabelColor = PlayFiSecondaryText,
                        focusedTextColor = PlayFiWhite,
                        unfocusedTextColor = PlayFiWhite,
                        cursorColor = PlayFiOrange,
                        focusedContainerColor = PlayFiBlack,
                        unfocusedContainerColor = PlayFiBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audiofx_preset_name_input"),
                )

                if (errorText != null) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayFiOrange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audiofx_preset_name_error"),
                    )
                }

                if (showTargetPicker) {
                    Text(
                        text = stringResource(R.string.audiofx_preset_target_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = PlayFiSecondaryText,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audiofx_preset_target_selector"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PresetTargetOptionCard(
                            label = stringResource(R.string.audiofx_preset_target_video),
                            icon = Icons.Rounded.Videocam,
                            selected = selectedTarget == CustomPresetTarget.VIDEO,
                            testTag = "audiofx_preset_target_video",
                            onClick = { selectedTarget = CustomPresetTarget.VIDEO },
                            modifier = Modifier.weight(1f),
                        )
                        PresetTargetOptionCard(
                            label = stringResource(R.string.audiofx_preset_target_audio),
                            icon = Icons.Rounded.MusicNote,
                            selected = selectedTarget == CustomPresetTarget.AUDIO,
                            testTag = "audiofx_preset_target_audio",
                            onClick = { selectedTarget = CustomPresetTarget.AUDIO },
                            modifier = Modifier.weight(1f),
                        )
                        PresetTargetOptionCard(
                            label = stringResource(R.string.audiofx_preset_target_both),
                            icon = Icons.Rounded.AllInclusive,
                            selected = selectedTarget == CustomPresetTarget.BOTH,
                            testTag = "audiofx_preset_target_both",
                            onClick = { selectedTarget = CustomPresetTarget.BOTH },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (showTemplatePicker) {
                    Text(
                        text = stringResource(R.string.audiofx_preset_template_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = PlayFiSecondaryText,
                    )
                    val builtInOptions = remember {
                        listOf(
                            AudioFxPreset.ACOUSTIC,
                            AudioFxPreset.ROCK,
                            AudioFxPreset.DANCE,
                            AudioFxPreset.POP,
                            AudioFxPreset.BASS_BOOST,
                        )
                    }
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "tpl_current") {
                            val selected = selectedBuiltIn == null && selectedTemplate == CustomPresetTemplate.CURRENT
                            PresetTemplateChip(
                                label = stringResource(R.string.audiofx_preset_template_current),
                                selected = selected,
                                testTag = "audiofx_template_current",
                                onClick = {
                                    selectedBuiltIn = null
                                    selectedTemplate = CustomPresetTemplate.CURRENT
                                },
                            )
                        }
                        item(key = "tpl_flat") {
                            val selected = selectedBuiltIn == null && selectedTemplate == CustomPresetTemplate.FLAT
                            PresetTemplateChip(
                                label = stringResource(R.string.audiofx_preset_template_flat),
                                selected = selected,
                                testTag = "audiofx_template_flat",
                                onClick = {
                                    selectedBuiltIn = null
                                    selectedTemplate = CustomPresetTemplate.FLAT
                                },
                            )
                        }
                        items(builtInOptions, key = { it.name }) { presetOption ->
                            val selected = selectedBuiltIn == presetOption
                            PresetTemplateChip(
                                label = presetOption.title,
                                selected = selected,
                                testTag = "audiofx_template_builtin_${presetOption.name.lowercase()}",
                                onClick = {
                                    selectedBuiltIn = presetOption
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    attemptedSubmit = true
                    if (validation is PresetNameValidationResult.Valid) {
                        onConfirmValid(
                            validation.normalizedName,
                            validation.conflictingCustomPreset,
                            selectedTemplate,
                            selectedBuiltIn,
                            selectedTarget,
                        )
                    }
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PlayFiOrange,
                    contentColor = PlayFiWhite,
                    disabledContainerColor = PlayFiDisabled,
                ),
                modifier = Modifier.testTag("audiofx_preset_dialog_confirm_button"),
            ) {
                Text(stringResource(R.string.dialog_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = PlayFiSecondaryText),
            ) {
                Text(stringResource(R.string.dialog_cancel))
            }
        },
    )
}

@Composable
private fun PresetTargetOptionCard(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) PlayFiOrange else PlayFiCardSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) PlayFiOrange else PlayFiBorder,
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) PlayFiWhite else PlayFiOrange,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp,
                ),
                color = if (selected) PlayFiWhite else PlayFiSecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PresetTargetBadge(
    target: CustomPresetTarget,
    presetId: String,
) {
    val (labelRes, icon) = when (target) {
        CustomPresetTarget.VIDEO -> R.string.audiofx_preset_target_video to Icons.Rounded.Videocam
        CustomPresetTarget.AUDIO -> R.string.audiofx_preset_target_audio to Icons.Rounded.MusicNote
        CustomPresetTarget.BOTH -> R.string.audiofx_preset_target_both to Icons.Rounded.AllInclusive
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = PlayFiElevatedSurface,
        border = BorderStroke(1.dp, PlayFiBorder),
        modifier = Modifier.testTag("audiofx_custom_preset_target_badge_$presetId"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PlayFiOrange,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = PlayFiSecondaryText,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PresetTemplateChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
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
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = PlayFiBorder,
            selectedBorderColor = PlayFiOrange,
        ),
        modifier = Modifier.testTag(testTag),
    )
}
