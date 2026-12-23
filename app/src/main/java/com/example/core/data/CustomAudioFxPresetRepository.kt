package com.example.core.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.audia.dsp.AudiaDSP
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxPresetValidator
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.CustomAudioFxPreset
import com.example.core.model.CustomPresetTarget
import com.example.core.model.PresetNameValidationResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class PersistedAudioFxPresetState(
    val customPresets: List<CustomAudioFxPreset> = emptyList(),
    val activeCustomPresetId: String? = null,
    val isPresetModified: Boolean = false,
    val lastAppliedSettings: AudioFxSettings? = null,
    val activeVideoCustomPresetId: String? = null,
    val isVideoPresetModified: Boolean = false,
    val lastAppliedVideoSettings: AudioFxSettings? = null,
)

sealed interface PresetMutationResult {
    data class Success(
        val presets: List<CustomAudioFxPreset>,
        val affectedPreset: CustomAudioFxPreset?,
        val activeCustomPresetId: String?,
        val isPresetModified: Boolean,
    ) : PresetMutationResult

    data class Failure(val reason: String) : PresetMutationResult
}

/**
 * DataStore-backed repository for user-created AudioFX presets and active preset selection.
 * Preserves every DSP parameter, EQ band, toggle, and reverb/EQ preset safely across
 * app restarts and device reboots while protecting all built-in presets from modification.
 */
class CustomAudioFxPresetRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore: DataStore<Preferences> = getOrCreateDataStore(appContext)

    val stateFlow: Flow<PersistedAudioFxPresetState> = dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs -> parsePersistedState(prefs) }

    suspend fun loadPersistedState(): PersistedAudioFxPresetState = stateFlow.first()

    suspend fun saveNewPreset(
        name: String,
        settings: AudioFxSettings,
        target: CustomPresetTarget = CustomPresetTarget.BOTH,
        disambiguateOnDuplicate: Boolean = false,
        setAsActive: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): PresetMutationResult {
        val sanitizedSettings = AudioFxPresetValidator.sanitizeSettings(settings)
        var outcome: PresetMutationResult = PresetMutationResult.Failure("Unable to save preset.")

        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val existing = currentState.customPresets
            val resolvedName: String = if (disambiguateOnDuplicate) {
                val baseValidation = AudioFxPresetValidator.validatePresetName(
                    rawName = name,
                    existingCustomPresets = existing,
                    allowOverwriteMatch = true,
                )
                when (baseValidation) {
                    is PresetNameValidationResult.Invalid -> {
                        outcome = PresetMutationResult.Failure(baseValidation.message)
                        return@edit
                    }
                    is PresetNameValidationResult.Valid -> {
                        if (baseValidation.conflictingCustomPreset != null) {
                            AudioFxPresetValidator.generateDisambiguatedName(
                                baseName = baseValidation.normalizedName,
                                existingCustomPresets = existing,
                            )
                        } else {
                            baseValidation.normalizedName
                        }
                    }
                }
            } else {
                when (
                    val validation = AudioFxPresetValidator.validatePresetName(
                        rawName = name,
                        existingCustomPresets = existing,
                        allowOverwriteMatch = false,
                    )
                ) {
                    is PresetNameValidationResult.Invalid -> {
                        outcome = PresetMutationResult.Failure(validation.message)
                        return@edit
                    }
                    is PresetNameValidationResult.Valid -> validation.normalizedName
                }
            }

            val created = CustomAudioFxPreset(
                id = AudioFxPresetValidator.generateUniquePresetId(existing),
                name = resolvedName,
                settings = sanitizedSettings,
                target = target,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            )
            val updatedList = (listOf(created) + existing).distinctBy { it.id }
            val appliesToAudio = setAsActive && (target == CustomPresetTarget.AUDIO || target == CustomPresetTarget.BOTH)
            val appliesToVideo = setAsActive && (target == CustomPresetTarget.VIDEO || target == CustomPresetTarget.BOTH)

            val nextActiveId = if (appliesToAudio) created.id else currentState.activeCustomPresetId
            val nextModified = if (appliesToAudio) false else currentState.isPresetModified
            val nextAudioSettings = if (appliesToAudio) sanitizedSettings else currentState.lastAppliedSettings

            val nextVideoActiveId = if (appliesToVideo) created.id else currentState.activeVideoCustomPresetId
            val nextVideoModified = if (appliesToVideo) false else currentState.isVideoPresetModified
            val nextVideoSettings = if (appliesToVideo) sanitizedSettings else currentState.lastAppliedVideoSettings

            writeStateToPrefs(
                prefs = prefs,
                presets = updatedList,
                activeCustomPresetId = nextActiveId,
                isPresetModified = nextModified,
                activeSettings = nextAudioSettings,
                activeVideoCustomPresetId = nextVideoActiveId,
                isVideoPresetModified = nextVideoModified,
                activeVideoSettings = nextVideoSettings,
            )
            outcome = PresetMutationResult.Success(
                presets = updatedList,
                affectedPreset = created,
                activeCustomPresetId = if (setAsActive && target == CustomPresetTarget.VIDEO) {
                    created.id
                } else {
                    nextActiveId
                },
                isPresetModified = if (setAsActive) false else nextModified,
            )
        }
        return outcome
    }

    suspend fun updatePreset(
        presetId: String,
        settings: AudioFxSettings,
        target: CustomPresetTarget? = null,
        setAsActive: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): PresetMutationResult {
        if (AudioFxPresetValidator.isBuiltInPresetId(presetId)) {
            return PresetMutationResult.Failure("Built-in presets are protected and cannot be modified.")
        }
        val sanitizedSettings = AudioFxPresetValidator.sanitizeSettings(settings)
        var outcome: PresetMutationResult = PresetMutationResult.Failure("Preset not found.")

        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val existingPreset = currentState.customPresets.firstOrNull { it.id == presetId }
            if (existingPreset == null) {
                outcome = PresetMutationResult.Failure("Saved preset no longer exists.")
                return@edit
            }
            val resolvedTarget = target ?: existingPreset.target
            val updatedItem = existingPreset.copy(
                settings = sanitizedSettings,
                target = resolvedTarget,
                updatedAtMs = nowMs,
            )
            val updatedList = currentState.customPresets.map {
                if (it.id == presetId) updatedItem else it
            }
            val appliesToAudio = setAsActive && (resolvedTarget == CustomPresetTarget.AUDIO || resolvedTarget == CustomPresetTarget.BOTH)
            val appliesToVideo = setAsActive && (resolvedTarget == CustomPresetTarget.VIDEO || resolvedTarget == CustomPresetTarget.BOTH)

            val nextActiveId = if (appliesToAudio) updatedItem.id else currentState.activeCustomPresetId
            val nextModified = if (appliesToAudio) false else currentState.isPresetModified
            val nextAudioSettings = if (appliesToAudio) sanitizedSettings else currentState.lastAppliedSettings

            val nextVideoActiveId = if (appliesToVideo) updatedItem.id else currentState.activeVideoCustomPresetId
            val nextVideoModified = if (appliesToVideo) false else currentState.isVideoPresetModified
            val nextVideoSettings = if (appliesToVideo) sanitizedSettings else currentState.lastAppliedVideoSettings

            writeStateToPrefs(
                prefs = prefs,
                presets = updatedList,
                activeCustomPresetId = nextActiveId,
                isPresetModified = nextModified,
                activeSettings = nextAudioSettings,
                activeVideoCustomPresetId = nextVideoActiveId,
                isVideoPresetModified = nextVideoModified,
                activeVideoSettings = nextVideoSettings,
            )
            outcome = PresetMutationResult.Success(
                presets = updatedList,
                affectedPreset = updatedItem,
                activeCustomPresetId = if (setAsActive && resolvedTarget == CustomPresetTarget.VIDEO) {
                    updatedItem.id
                } else {
                    nextActiveId
                },
                isPresetModified = if (setAsActive) false else nextModified,
            )
        }
        return outcome
    }

    suspend fun renamePreset(
        presetId: String,
        newName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PresetMutationResult {
        if (AudioFxPresetValidator.isBuiltInPresetId(presetId)) {
            return PresetMutationResult.Failure("Built-in presets are protected and cannot be renamed.")
        }
        var outcome: PresetMutationResult = PresetMutationResult.Failure("Preset not found.")

        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val target = currentState.customPresets.firstOrNull { it.id == presetId }
            if (target == null) {
                outcome = PresetMutationResult.Failure("Saved preset no longer exists.")
                return@edit
            }
            val validation = AudioFxPresetValidator.validatePresetName(
                rawName = newName,
                existingCustomPresets = currentState.customPresets,
                excludePresetId = presetId,
                allowOverwriteMatch = false,
            )
            if (validation is PresetNameValidationResult.Invalid) {
                outcome = PresetMutationResult.Failure(validation.message)
                return@edit
            }
            val normalizedName = (validation as PresetNameValidationResult.Valid).normalizedName
            val renamed = target.copy(
                name = normalizedName,
                updatedAtMs = nowMs,
            )
            val updatedList = currentState.customPresets.map {
                if (it.id == presetId) renamed else it
            }
            writeStateToPrefs(
                prefs = prefs,
                presets = updatedList,
                activeCustomPresetId = currentState.activeCustomPresetId,
                isPresetModified = currentState.isPresetModified,
                activeSettings = currentState.lastAppliedSettings,
                activeVideoCustomPresetId = currentState.activeVideoCustomPresetId,
                isVideoPresetModified = currentState.isVideoPresetModified,
                activeVideoSettings = currentState.lastAppliedVideoSettings,
            )
            outcome = PresetMutationResult.Success(
                presets = updatedList,
                affectedPreset = renamed,
                activeCustomPresetId = currentState.activeCustomPresetId,
                isPresetModified = currentState.isPresetModified,
            )
        }
        return outcome
    }

    suspend fun duplicatePreset(
        presetId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PresetMutationResult {
        if (AudioFxPresetValidator.isBuiltInPresetId(presetId)) {
            return PresetMutationResult.Failure("Use Create New to build a custom preset from a built-in profile.")
        }
        var outcome: PresetMutationResult = PresetMutationResult.Failure("Preset not found.")

        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val source = currentState.customPresets.firstOrNull { it.id == presetId }
            if (source == null) {
                outcome = PresetMutationResult.Failure("Saved preset no longer exists.")
                return@edit
            }
            val copyName = AudioFxPresetValidator.generateUniqueCopyName(
                baseName = source.name,
                existingCustomPresets = currentState.customPresets,
            )
            val duplicate = CustomAudioFxPreset(
                id = AudioFxPresetValidator.generateUniquePresetId(currentState.customPresets),
                name = copyName,
                settings = AudioFxPresetValidator.sanitizeSettings(source.settings),
                target = source.target,
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
            )
            val sourceIndex = currentState.customPresets.indexOfFirst { it.id == presetId }
            val mutable = currentState.customPresets.toMutableList()
            val insertIndex = if (sourceIndex >= 0) (sourceIndex + 1).coerceAtMost(mutable.size) else 0
            mutable.add(insertIndex, duplicate)
            val updatedList = mutable.distinctBy { it.id }

            writeStateToPrefs(
                prefs = prefs,
                presets = updatedList,
                activeCustomPresetId = currentState.activeCustomPresetId,
                isPresetModified = currentState.isPresetModified,
                activeSettings = currentState.lastAppliedSettings,
                activeVideoCustomPresetId = currentState.activeVideoCustomPresetId,
                isVideoPresetModified = currentState.isVideoPresetModified,
                activeVideoSettings = currentState.lastAppliedVideoSettings,
            )
            outcome = PresetMutationResult.Success(
                presets = updatedList,
                affectedPreset = duplicate,
                activeCustomPresetId = currentState.activeCustomPresetId,
                isPresetModified = currentState.isPresetModified,
            )
        }
        return outcome
    }

    suspend fun deletePreset(presetId: String): PresetMutationResult {
        if (AudioFxPresetValidator.isBuiltInPresetId(presetId)) {
            return PresetMutationResult.Failure("Built-in presets are protected and cannot be deleted.")
        }
        var outcome: PresetMutationResult = PresetMutationResult.Failure("Preset not found.")

        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val existed = currentState.customPresets.any { it.id == presetId }
            if (!existed) {
                outcome = PresetMutationResult.Failure("Saved preset no longer exists.")
                return@edit
            }
            val updatedList = currentState.customPresets.filterNot { it.id == presetId }
            val wasActive = currentState.activeCustomPresetId == presetId
            val nextActiveId = if (wasActive) null else currentState.activeCustomPresetId
            val nextModified = if (wasActive) true else currentState.isPresetModified
            val wasVideoActive = currentState.activeVideoCustomPresetId == presetId
            val nextVideoActiveId = if (wasVideoActive) null else currentState.activeVideoCustomPresetId
            val nextVideoModified = if (wasVideoActive) true else currentState.isVideoPresetModified

            writeStateToPrefs(
                prefs = prefs,
                presets = updatedList,
                activeCustomPresetId = nextActiveId,
                isPresetModified = nextModified,
                activeSettings = currentState.lastAppliedSettings,
                activeVideoCustomPresetId = nextVideoActiveId,
                isVideoPresetModified = nextVideoModified,
                activeVideoSettings = currentState.lastAppliedVideoSettings,
            )
            outcome = PresetMutationResult.Success(
                presets = updatedList,
                affectedPreset = null,
                activeCustomPresetId = nextActiveId,
                isPresetModified = nextModified,
            )
        }
        return outcome
    }

    suspend fun saveActiveSelectionAndSettings(
        activeCustomPresetId: String?,
        isPresetModified: Boolean,
        settings: AudioFxSettings,
        activeVideoCustomPresetId: String? = null,
        isVideoPresetModified: Boolean = isPresetModified,
        videoSettings: AudioFxSettings? = null,
    ) {
        val sanitizedSettings = AudioFxPresetValidator.sanitizeSettings(settings)
        val sanitizedVideoSettings = videoSettings?.let(AudioFxPresetValidator::sanitizeSettings)
        dataStore.edit { prefs ->
            val currentState = parsePersistedState(prefs)
            val resolvedActiveId = activeCustomPresetId?.takeIf { id ->
                currentState.customPresets.any { it.id == id }
            }
            val resolvedVideoActiveId = activeVideoCustomPresetId?.takeIf { id ->
                currentState.customPresets.any { it.id == id }
            }
            writeStateToPrefs(
                prefs = prefs,
                presets = currentState.customPresets,
                activeCustomPresetId = resolvedActiveId,
                isPresetModified = isPresetModified,
                activeSettings = sanitizedSettings,
                activeVideoCustomPresetId = resolvedVideoActiveId,
                isVideoPresetModified = isVideoPresetModified,
                activeVideoSettings = sanitizedVideoSettings ?: currentState.lastAppliedVideoSettings,
            )
        }
    }

    private fun writeStateToPrefs(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        presets: List<CustomAudioFxPreset>,
        activeCustomPresetId: String?,
        isPresetModified: Boolean,
        activeSettings: AudioFxSettings?,
        activeVideoCustomPresetId: String?,
        isVideoPresetModified: Boolean,
        activeVideoSettings: AudioFxSettings?,
    ) {
        prefs[KEY_CUSTOM_PRESETS_JSON] = encodePresetsJson(presets)
        if (activeCustomPresetId != null && presets.any { it.id == activeCustomPresetId }) {
            prefs[KEY_ACTIVE_CUSTOM_PRESET_ID] = activeCustomPresetId
        } else {
            prefs.remove(KEY_ACTIVE_CUSTOM_PRESET_ID)
        }
        prefs[KEY_IS_PRESET_MODIFIED] = isPresetModified
        if (activeSettings != null) {
            prefs[KEY_LAST_APPLIED_SETTINGS_JSON] = encodeAudioFxSettingsJson(activeSettings).toString()
        }
        if (activeVideoCustomPresetId != null && presets.any { it.id == activeVideoCustomPresetId }) {
            prefs[KEY_ACTIVE_VIDEO_CUSTOM_PRESET_ID] = activeVideoCustomPresetId
        } else {
            prefs.remove(KEY_ACTIVE_VIDEO_CUSTOM_PRESET_ID)
        }
        prefs[KEY_IS_VIDEO_PRESET_MODIFIED] = isVideoPresetModified
        if (activeVideoSettings != null) {
            prefs[KEY_LAST_APPLIED_VIDEO_SETTINGS_JSON] = encodeAudioFxSettingsJson(activeVideoSettings).toString()
        }
    }

    private fun parsePersistedState(prefs: Preferences): PersistedAudioFxPresetState {
        val presets = decodePresetsJson(prefs[KEY_CUSTOM_PRESETS_JSON])
        val rawActiveId = prefs[KEY_ACTIVE_CUSTOM_PRESET_ID]
        val validActiveId = rawActiveId?.takeIf { id -> presets.any { it.id == id } }
        val isModified = prefs[KEY_IS_PRESET_MODIFIED] ?: false
        val lastSettings = prefs[KEY_LAST_APPLIED_SETTINGS_JSON]?.let { raw ->
            runCatching { decodeAudioFxSettingsJson(JSONObject(raw)) }.getOrNull()
        }
        val rawVideoActiveId = prefs[KEY_ACTIVE_VIDEO_CUSTOM_PRESET_ID]
        val validVideoActiveId = rawVideoActiveId?.takeIf { id -> presets.any { it.id == id } }
        val isVideoModified = prefs[KEY_IS_VIDEO_PRESET_MODIFIED] ?: isModified
        val lastVideoSettings = prefs[KEY_LAST_APPLIED_VIDEO_SETTINGS_JSON]?.let { raw ->
            runCatching { decodeAudioFxSettingsJson(JSONObject(raw)) }.getOrNull()
        }
        return PersistedAudioFxPresetState(
            customPresets = presets,
            activeCustomPresetId = validActiveId,
            isPresetModified = isModified,
            lastAppliedSettings = lastSettings,
            activeVideoCustomPresetId = validVideoActiveId,
            isVideoPresetModified = isVideoModified,
            lastAppliedVideoSettings = lastVideoSettings,
        )
    }

    private fun encodePresetsJson(presets: List<CustomAudioFxPreset>): String {
        val array = JSONArray()
        presets.distinctBy { it.id }.forEach { preset ->
            val sanitized = AudioFxPresetValidator.sanitizeSettings(preset.settings)
            val obj = JSONObject().apply {
                put("id", preset.id)
                put("name", AudioFxPresetValidator.normalizePresetName(preset.name))
                put("target", preset.target.name)
                put("createdAtMs", preset.createdAtMs)
                put("updatedAtMs", preset.updatedAtMs)
                put("settings", encodeAudioFxSettingsJson(sanitized))
            }
            array.put(obj)
        }
        return array.toString()
    }

    private fun decodePresetsJson(raw: String?): List<CustomAudioFxPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val seenIds = HashSet<String>()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val rawId = obj.optString("id", "").trim()
                    val rawName = AudioFxPresetValidator.normalizePresetName(obj.optString("name", ""))
                    if (rawId.isEmpty() ||
                        rawName.isEmpty() ||
                        AudioFxPresetValidator.isBuiltInPresetId(rawId) ||
                        !seenIds.add(rawId)
                    ) {
                        continue
                    }
                    val settingsObj = obj.optJSONObject("settings") ?: continue
                    val settings = decodeAudioFxSettingsJson(settingsObj)
                    val rawTarget = obj.optString("target", CustomPresetTarget.BOTH.name)
                    val target = CustomPresetTarget.entries.firstOrNull { it.name == rawTarget }
                        ?: CustomPresetTarget.BOTH
                    val created = obj.optLong("createdAtMs", 0L).coerceAtLeast(0L)
                    val updated = obj.optLong("updatedAtMs", created).coerceAtLeast(created)
                    add(
                        CustomAudioFxPreset(
                            id = rawId,
                            name = rawName.take(AudioFxPresetValidator.MAX_PRESET_NAME_LENGTH),
                            settings = settings,
                            target = target,
                            createdAtMs = created,
                            updatedAtMs = updated,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun resampleLegacyEqBands(values: List<Int>, sourceFrequencies: FloatArray): List<Int> {
        val targetFrequencies = AudiaDSP.EQ_CENTER_FREQUENCIES_HZ
        return targetFrequencies.map { targetHz ->
            if (targetHz <= sourceFrequencies.first()) return@map values.firstOrNull() ?: 0
            if (targetHz >= sourceFrequencies.last()) return@map values.lastOrNull() ?: 0
            var upper = 1
            while (upper < sourceFrequencies.size && sourceFrequencies[upper] < targetHz) upper++
            val lower = upper - 1
            val loHz = sourceFrequencies[lower]
            val hiHz = sourceFrequencies[upper]
            val t = kotlin.math.ln(targetHz / loHz) / kotlin.math.ln(hiHz / loHz)
            val lo = values.getOrElse(lower) { 0 }
            val hi = values.getOrElse(upper) { 0 }
            (lo + (hi - lo) * t).roundToInt().coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB)
        }
    }

    private fun encodeAudioFxSettingsJson(settings: AudioFxSettings): JSONObject {
        val safe = AudioFxPresetValidator.sanitizeSettings(settings)
        return JSONObject().apply {
            put("eqFrequencySchemaVersion", 2)
            put("equalizerEnabled", safe.equalizerEnabled)
            put("equalizerPreset", safe.equalizerPreset.name)
            put("eqBandLevelsMb", JSONArray(safe.eqBandLevelsMb))
            put("bassBoostEnabled", safe.bassBoostEnabled)
            put("bassBoostStrength", safe.bassBoostStrength)
            put("bassSubFrequencyEnabled", safe.bassSubFrequencyEnabled)
            put("bassSubVolumeEnabled", safe.bassSubVolumeEnabled)
            put("bassSubFrequencyHz", safe.bassSubFrequencyHz.toDouble())
            put("trebleBoostEnabled", safe.trebleBoostEnabled)
            put("trebleBoostStrength", safe.trebleBoostStrength)
            put("stereoControlEnabled", safe.stereoControlEnabled)
            put("stereoBalance", safe.stereoBalance.toDouble())
            put("stereoVolumeScale", safe.stereoVolumeScale.toDouble())
            put("stereoMonoMode", safe.stereoMonoMode)
            put("reverbEnabled", safe.reverbEnabled)
            put("reverbPreset", safe.reverbPreset.name)
            put("reverbSendLevel", safe.reverbSendLevel.toDouble())
            put("reverbDistancePercent", safe.reverbDistancePercent.toDouble())
            put("reverbSpreadPercent", safe.reverbSpreadPercent.toDouble())
            put("reverbSpreadEnabled", safe.reverbSpreadEnabled)
            put("inputGainDb", safe.inputGainDb.toDouble())
        }
    }

    private fun decodeAudioFxSettingsJson(obj: JSONObject): AudioFxSettings {
        val presetName = obj.optString("equalizerPreset", AudioFxPreset.FLAT.name)
        val eqPreset = AudioFxPreset.fromPersistedName(presetName)
        val bandsJson = obj.optJSONArray("eqBandLevelsMb")
        val rawBands = if (bandsJson != null && bandsJson.length() > 0) {
            (0 until bandsJson.length()).map { bandsJson.optInt(it, 0).coerceIn(AudiaDSP.EQ_MIN_GAIN_MB, AudiaDSP.EQ_MAX_GAIN_MB) }
        } else {
            eqPreset.eqOffsetsMb
        }
        val eqFrequencySchemaVersion = obj.optInt("eqFrequencySchemaVersion", 1)
        val bands = if (bandsJson == null || bandsJson.length() == 0) {
            List(AudiaDSP.EQ_BAND_COUNT) { eqPreset.eqOffsetsMb.getOrElse(it) { 0 } }
        } else when {
            rawBands.size == AudiaDSP.EQ_BAND_COUNT && eqFrequencySchemaVersion >= 2 -> rawBands
            rawBands.size == 15 -> resampleLegacyEqBands(rawBands, floatArrayOf(25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f))
            rawBands.size == 11 -> resampleLegacyEqBands(rawBands, floatArrayOf(20f, 32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f))
            rawBands.size == 10 -> resampleLegacyEqBands(rawBands, floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f))
            else -> List(AudiaDSP.EQ_BAND_COUNT) { rawBands.getOrElse(it) { 0 } }
        }
        val reverbName = obj.optString("reverbPreset", AudioFxReverbPreset.MEDIUM_ROOM.name)
        val reverbPreset = AudioFxReverbPreset.entries.firstOrNull { it.name == reverbName }
            ?: AudioFxReverbPreset.MEDIUM_ROOM
        return AudioFxPresetValidator.sanitizeSettings(
            AudioFxSettings(
                equalizerEnabled = obj.optBoolean("equalizerEnabled", true),
                equalizerPreset = eqPreset,
                eqBandLevelsMb = bands,
                bassBoostEnabled = obj.optBoolean("bassBoostEnabled", false),
                bassBoostStrength = obj.optInt("bassBoostStrength", 0),
                bassSubFrequencyEnabled = obj.optBoolean("bassSubFrequencyEnabled", true),
                bassSubVolumeEnabled = obj.optBoolean("bassSubVolumeEnabled", true),
                bassSubFrequencyHz = obj.optDouble("bassSubFrequencyHz", 32.0).toFloat().coerceIn(20f, 60f),
                trebleBoostEnabled = obj.optBoolean("trebleBoostEnabled", false),
                trebleBoostStrength = obj.optInt("trebleBoostStrength", 400),
                stereoControlEnabled = obj.optBoolean("stereoControlEnabled", false),
                stereoBalance = obj.optDouble("stereoBalance", 0.0).toFloat(),
                stereoVolumeScale = obj.optDouble("stereoVolumeScale", 1.0).toFloat(),
                stereoMonoMode = obj.optBoolean("stereoMonoMode", false),
                reverbEnabled = obj.optBoolean("reverbEnabled", false),
                reverbPreset = reverbPreset,
                reverbSendLevel = obj.optDouble("reverbSendLevel", 0.65).toFloat(),
                reverbDistancePercent = obj.optDouble("reverbDistancePercent", 40.0).toFloat(),
                reverbSpreadPercent = obj.optDouble("reverbSpreadPercent", 70.0).toFloat(),
                reverbSpreadEnabled = obj.optBoolean("reverbSpreadEnabled", true),
                inputGainDb = obj.optDouble("inputGainDb", -4.0).toFloat(),
            ),
        )
    }

    companion object {
        private const val DATASTORE_FILE_NAME = "playfi_custom_audiofx_presets"
        private val KEY_CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        private val KEY_ACTIVE_CUSTOM_PRESET_ID = stringPreferencesKey("active_custom_preset_id")
        private val KEY_IS_PRESET_MODIFIED = booleanPreferencesKey("is_preset_modified")
        private val KEY_LAST_APPLIED_SETTINGS_JSON = stringPreferencesKey("last_applied_settings_json")
        private val KEY_ACTIVE_VIDEO_CUSTOM_PRESET_ID = stringPreferencesKey("active_video_custom_preset_id")
        private val KEY_IS_VIDEO_PRESET_MODIFIED = booleanPreferencesKey("is_video_preset_modified")
        private val KEY_LAST_APPLIED_VIDEO_SETTINGS_JSON = stringPreferencesKey("last_applied_video_settings_json")

        private data class DataStoreHolder(
            val dataStore: DataStore<Preferences>,
            val scope: CoroutineScope,
        )

        private val dataStoresByPath = ConcurrentHashMap<String, DataStoreHolder>()

        private fun getOrCreateDataStore(context: Context): DataStore<Preferences> {
            val targetFile = context.applicationContext.preferencesDataStoreFile(DATASTORE_FILE_NAME)
            val key = targetFile.canonicalPath
            return dataStoresByPath.computeIfAbsent(key) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val store = PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { targetFile },
                )
                DataStoreHolder(store, scope)
            }.dataStore
        }

        @VisibleForTesting
        fun closeForTest(context: Context) {
            val targetFile = context.applicationContext.preferencesDataStoreFile(DATASTORE_FILE_NAME)
            val key = targetFile.canonicalPath
            val holder = dataStoresByPath.remove(key) ?: return
            runBlocking {
                holder.scope.coroutineContext[Job]?.cancelAndJoin()
            }
        }
    }
}
