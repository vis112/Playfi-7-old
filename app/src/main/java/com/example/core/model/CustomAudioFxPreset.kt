package com.example.core.model

import androidx.compose.runtime.Immutable
import com.audia.dsp.AudiaDSP
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

enum class CustomPresetTarget {
    VIDEO,
    AUDIO,
    BOTH,
}

/**
 * User-created AudioFX preset storing an atomic snapshot of every DSP toggle, parameter,
 * 11-band EQ curve, target scope (Video, Audio, or Both), and selected effect preset.
 */
@Immutable
data class CustomAudioFxPreset(
    val id: String,
    val name: String,
    val settings: AudioFxSettings,
    val target: CustomPresetTarget = CustomPresetTarget.BOTH,
    val createdAtMs: Long,
    val updatedAtMs: Long,
) {
    val isBuiltIn: Boolean
        get() = false
}

enum class CustomPresetTemplate(val label: String) {
    CURRENT("Current Settings"),
    FLAT("Flat Baseline"),
}

sealed interface PresetNameValidationResult {
    data class Valid(
        val normalizedName: String,
        val conflictingCustomPreset: CustomAudioFxPreset? = null,
    ) : PresetNameValidationResult

    data class Invalid(val message: String) : PresetNameValidationResult
}

object AudioFxPresetValidator {
    const val MAX_PRESET_NAME_LENGTH = 40

    private val reservedBuiltInNames: Set<String> by lazy {
        buildSet {
            AudioFxPreset.entries.forEach { preset ->
                add(preset.title.trim().lowercase(Locale.US))
                add(preset.name.trim().lowercase(Locale.US))
            }
            add("custom")
            add("custom preset")
        }
    }

    fun normalizePresetName(rawName: String): String =
        rawName.trim().replace(Regex("\\s+"), " ")

    fun validatePresetName(
        rawName: String,
        existingCustomPresets: List<CustomAudioFxPreset>,
        excludePresetId: String? = null,
        allowOverwriteMatch: Boolean = true,
    ): PresetNameValidationResult {
        val cleaned = normalizePresetName(rawName)
        if (cleaned.isEmpty()) {
            return PresetNameValidationResult.Invalid("Preset name cannot be empty.")
        }
        if (cleaned.length > MAX_PRESET_NAME_LENGTH) {
            return PresetNameValidationResult.Invalid(
                "Preset name must be $MAX_PRESET_NAME_LENGTH characters or fewer.",
            )
        }
        if (cleaned.any { it.isISOControl() }) {
            return PresetNameValidationResult.Invalid("Preset name contains invalid characters.")
        }
        val lower = cleaned.lowercase(Locale.US)
        if (lower in reservedBuiltInNames || isBuiltInPresetId(cleaned)) {
            return PresetNameValidationResult.Invalid(
                "\"$cleaned\" is a protected built-in preset name. Choose another name.",
            )
        }
        val duplicate = existingCustomPresets.firstOrNull {
            it.id != excludePresetId &&
                normalizePresetName(it.name).lowercase(Locale.US) == lower
        }
        if (duplicate != null && !allowOverwriteMatch) {
            return PresetNameValidationResult.Invalid(
                "A preset named \"${duplicate.name}\" already exists.",
            )
        }
        return PresetNameValidationResult.Valid(
            normalizedName = cleaned,
            conflictingCustomPreset = duplicate,
        )
    }

    fun isBuiltInPresetId(candidateId: String): Boolean {
        val trimmed = candidateId.trim()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("builtin_")) return true
        return AudioFxPreset.entries.any {
            it.name.equals(trimmed, ignoreCase = true) ||
                it.title.equals(trimmed, ignoreCase = true)
        }
    }

    fun generateUniquePresetId(existingCustomPresets: List<CustomAudioFxPreset>): String {
        val existingIds = existingCustomPresets.mapTo(HashSet()) { it.id }
        while (true) {
            val candidate = "custom_${UUID.randomUUID()}"
            if (candidate !in existingIds && !isBuiltInPresetId(candidate)) {
                return candidate
            }
        }
    }

    fun generateUniqueCopyName(
        baseName: String,
        existingCustomPresets: List<CustomAudioFxPreset>,
        suffixBase: String = "Copy",
    ): String {
        val cleanedBase = normalizePresetName(baseName).ifEmpty { "Preset" }
        val existingLower = existingCustomPresets.mapTo(HashSet()) {
            normalizePresetName(it.name).lowercase(Locale.US)
        }
        val maxBaseLenWithParens = (MAX_PRESET_NAME_LENGTH - suffixBase.length - 5).coerceAtLeast(8)
        val trimmedRoot = cleanedBase.take(maxBaseLenWithParens).trimEnd()
        val firstCandidate = "$trimmedRoot ($suffixBase)"
        if (firstCandidate.lowercase(Locale.US) !in existingLower &&
            firstCandidate.lowercase(Locale.US) !in reservedBuiltInNames
        ) {
            return firstCandidate
        }
        var counter = 2
        while (true) {
            val numberedSuffix = " ($suffixBase $counter)"
            val truncated = cleanedBase.take((MAX_PRESET_NAME_LENGTH - numberedSuffix.length).coerceAtLeast(6)).trimEnd()
            val candidate = "$truncated$numberedSuffix"
            val candidateLower = candidate.lowercase(Locale.US)
            if (candidateLower !in existingLower && candidateLower !in reservedBuiltInNames) {
                return candidate
            }
            counter++
        }
    }

    fun generateDisambiguatedName(
        baseName: String,
        existingCustomPresets: List<CustomAudioFxPreset>,
    ): String {
        val cleanedBase = normalizePresetName(baseName).ifEmpty { "Preset" }
        val existingLower = existingCustomPresets.mapTo(HashSet()) {
            normalizePresetName(it.name).lowercase(Locale.US)
        }
        if (cleanedBase.lowercase(Locale.US) !in existingLower &&
            cleanedBase.lowercase(Locale.US) !in reservedBuiltInNames
        ) {
            return cleanedBase.take(MAX_PRESET_NAME_LENGTH)
        }
        var counter = 2
        while (true) {
            val suffix = " ($counter)"
            val truncated = cleanedBase.take((MAX_PRESET_NAME_LENGTH - suffix.length).coerceAtLeast(6)).trimEnd()
            val candidate = "$truncated$suffix"
            val lower = candidate.lowercase(Locale.US)
            if (lower !in existingLower && lower !in reservedBuiltInNames) {
                return candidate
            }
            counter++
        }
    }

    fun sanitizeSettings(settings: AudioFxSettings): AudioFxSettings {
        val safeBands = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
            settings.eqBandLevelsMb.getOrElse(idx) { 0 }
                .coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB)
        }
        val safeInputGain = sanitizeFloat(settings.inputGainDb, -4f).coerceIn(-20f, 20f)
        val safeBalance = sanitizeFloat(settings.stereoBalance, 0f).coerceIn(-1f, 1f)
            .let { if (kotlin.math.abs(it) < 0.04f) 0f else it }
        val safeVolumeScale = sanitizeFloat(settings.stereoVolumeScale, 1.0f).coerceIn(0.2f, 1.0f)
        val safeReverbSend = sanitizeFloat(settings.reverbSendLevel, 0.65f).coerceIn(0f, 1f)
        val safeReverbDistance = sanitizeFloat(settings.reverbDistancePercent, 40f).coerceIn(0f, 100f)
        val safeReverbSpread = sanitizeFloat(settings.reverbSpreadPercent, 70f).coerceIn(0f, 100f)

        return settings.copy(
            eqBandLevelsMb = safeBands,
            bassBoostStrength = settings.bassBoostStrength.coerceIn(0, 1000),
            bassSubFrequencyHz = sanitizeFloat(settings.bassSubFrequencyHz, 32f).coerceIn(20f, 60f),
            trebleBoostStrength = settings.trebleBoostStrength.coerceIn(0, 1000),
            stereoBalance = safeBalance,
            stereoVolumeScale = safeVolumeScale,
            reverbSendLevel = safeReverbSend,
            reverbDistancePercent = safeReverbDistance,
            reverbSpreadPercent = safeReverbSpread,
            inputGainDb = safeInputGain,
        )
    }

    fun builtInBaselineSettings(preset: AudioFxPreset): AudioFxSettings {
        val effectivePreset = if (preset == AudioFxPreset.CUSTOM) AudioFxPreset.FLAT else preset
        val bands = List(AudiaDSP.EQ_BAND_COUNT) { idx ->
            effectivePreset.eqOffsetsMb.getOrElse(idx) { 0 }
                .coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB)
        }
        return AudioFxSettings(
            equalizerEnabled = true,
            equalizerPreset = effectivePreset,
            eqBandLevelsMb = bands,
            inputGainDb = effectivePreset.gainDb.coerceIn(-20f, 20f),
            bassBoostEnabled = true,
            bassBoostStrength = (effectivePreset.bassBoostDb.coerceIn(0f, 20f) / 20f * 1000f).roundToInt(),
        )
    }

    private fun sanitizeFloat(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback
}

fun AudioFxSettings.toCompactPresetSummary(): String {
    val gainText = String.format(Locale.US, "%+.1f dB", inputGainDb)
    val enabledModules = buildList {
        if (equalizerEnabled) add("EQ")
        if (reverbEnabled) add("Reverb")
        if (bassBoostEnabled) add("Bass")
        if (trebleBoostEnabled) add("Treble")
        if (stereoControlEnabled) add(if (stereoMonoMode) "Mono" else "Stereo")
    }
    val modulesLabel = if (enabledModules.isEmpty()) "Bypass" else enabledModules.joinToString(" · ")
    return "$modulesLabel • Gain $gainText"
}
