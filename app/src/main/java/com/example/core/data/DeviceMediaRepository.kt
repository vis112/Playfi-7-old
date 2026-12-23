package com.example.core.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.example.R
import com.example.core.model.AudioFxPreset
import com.example.core.model.AudioFxReverbPreset
import com.example.core.model.AudioFxSettings
import com.example.core.model.AudioMediaItem
import com.example.core.model.AudioTechnicalInfo
import com.example.core.model.AudioSortOption
import com.example.core.model.AudioStorageLocation
import java.util.concurrent.ConcurrentHashMap
import com.example.core.model.MediaFormatCatalog
import com.example.core.model.RepeatMode
import com.example.core.model.UserPlaylist
import com.example.core.model.VideoAspectRatio
import com.example.core.model.VideoMediaItem
import com.example.core.model.VideoVisualAdjustments
import com.example.core.model.sortAudioItems
import com.example.core.playback.VideoColorMath
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Reads actual device audio/video metadata, playlists, and thumbnails via MediaStore
 * and StorageManager volumes.
 */
class DeviceMediaRepository(private val context: Context) {

    private val prefs
        get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val thumbnailCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private val audioTechInfoCache = ConcurrentHashMap<String, AudioTechnicalInfo>()

    @Volatile
    private var lastSavedFxSettings: AudioFxSettings? = null

    data class SavedAudioSession(
        val uriString: String,
        val queueUris: List<String>,
        val queueLabel: String,
    )

    suspend fun loadDeviceMedia(): Pair<List<VideoMediaItem>, List<AudioMediaItem>> =
        withContext(Dispatchers.IO) {
            val lastPlayedMap = readLastPlayedMap()
            val videosByUri = linkedMapOf<String, VideoMediaItem>()
            val audiosByUri = linkedMapOf<String, AudioMediaItem>()

            queryMediaStoreVideos(lastPlayedMap).forEach { videosByUri[it.uriString] = it }
            queryMediaStoreAudios(lastPlayedMap).forEach { audiosByUri[it.uriString] = it }
            querySupplementaryMediaFiles(
                lastPlayedMap = lastPlayedMap,
                videosByUri = videosByUri,
                audiosByUri = audiosByUri,
            )

            val sortedVideos = videosByUri.values.sortedWith(
                compareByDescending<VideoMediaItem> { it.recentTimestampSec }
                    .thenBy { it.title.lowercase() },
            )
            val sortedAudios = sortAudioItems(
                items = audiosByUri.values.toList(),
                option = AudioSortOption.NAME_ASC,
            )

            sortedVideos to sortedAudios
        }

    @Suppress("DEPRECATION")
    suspend fun loadMediaStorePlaylists(audios: List<AudioMediaItem>): List<UserPlaylist> =
        withContext(Dispatchers.IO) {
            val availableByUri = audios.associateBy { it.uriString }
            val result = mutableListOf<UserPlaylist>()
            runCatching {
                val projection = arrayOf(
                    MediaStore.Audio.Playlists._ID,
                    MediaStore.Audio.Playlists.NAME,
                )
                context.contentResolver.query(
                    MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${MediaStore.Audio.Playlists.NAME} ASC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.Audio.Playlists._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.Audio.Playlists.NAME)
                    if (idCol < 0 || nameCol < 0) return@use
                    while (cursor.moveToNext()) {
                        val playlistId = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol)?.trim().orEmpty()
                        if (name.isBlank()) continue
                        val memberUris = queryPlaylistMemberUris(playlistId, availableByUri)
                        if (memberUris.isNotEmpty()) {
                            result += UserPlaylist(
                                id = "mediastore_$playlistId",
                                name = name,
                                trackUris = memberUris,
                                isReadOnly = true,
                            )
                        }
                    }
                }
            }
            result
        }

    @Suppress("DEPRECATION")
    private fun queryPlaylistMemberUris(
        playlistId: Long,
        availableByUri: Map<String, AudioMediaItem>,
    ): List<String> {
        val uris = mutableListOf<String>()
        runCatching {
            val membersUri = MediaStore.Audio.Playlists.Members.getContentUri("external", playlistId)
            val projection = arrayOf(MediaStore.Audio.Playlists.Members.AUDIO_ID)
            context.contentResolver.query(
                membersUri,
                projection,
                null,
                null,
                "${MediaStore.Audio.Playlists.Members.PLAY_ORDER} ASC",
            )?.use { cursor ->
                val audioIdCol = cursor.getColumnIndex(MediaStore.Audio.Playlists.Members.AUDIO_ID)
                if (audioIdCol < 0) return@use
                while (cursor.moveToNext()) {
                    val audioId = cursor.getLong(audioIdCol)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        audioId,
                    ).toString()
                    if (availableByUri.containsKey(uri)) {
                        uris += uri
                    }
                }
            }
        }
        return uris.distinct()
    }

    fun getExternalStorageVolumeLabels(): List<String> {
        return runCatching {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                ?: return emptyList()
            storageManager.storageVolumes
                .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
                .mapNotNull { volume ->
                    runCatching { volume.getDescription(context) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                }
        }.getOrDefault(emptyList())
    }

    fun markMediaPlayed(uriString: String) {
        val now = System.currentTimeMillis()
        val map = readLastPlayedMap().toMutableMap()
        map[uriString] = now
        val encoded = map.entries.joinToString("\n") { "${it.key}|${it.value}" }
        prefs.edit().putString(KEY_LAST_PLAYED_MAP, encoded).apply()
    }

    fun clearPlaybackHistory() {
        prefs.edit()
            .remove(KEY_LAST_PLAYED_MAP)
            .remove(KEY_VIDEO_RESUME_POSITIONS_JSON)
            .remove(KEY_AUDIO_RESUME_POSITIONS_JSON)
            .remove(KEY_LAST_AUDIO_SESSION_JSON)
            .apply()
    }

    fun getSavedAudioFxPreset(): AudioFxPreset {
        val name = prefs.getString(KEY_AUDIO_FX_PRESET, AudioFxPreset.FLAT.name)
        return AudioFxPreset.fromPersistedName(name)
    }

    fun saveAudioFxPreset(preset: AudioFxPreset) {
        prefs.edit().putString(KEY_AUDIO_FX_PRESET, preset.name).apply()
    }

    fun getAudioFxSettings(): AudioFxSettings {
        val raw = prefs.getString(KEY_AUDIO_FX_SETTINGS_JSON, null)
        if (raw.isNullOrBlank()) {
            if (!prefs.contains(KEY_AUDIO_FX_PRESET)) return AudioFxSettings()
            val legacyPreset = getSavedAudioFxPreset()
            return AudioFxSettings(
                equalizerEnabled = true,
                equalizerPreset = legacyPreset,
                eqBandLevelsMb = legacyPreset.eqOffsetsMb,
                bassBoostEnabled = true,
                bassBoostStrength = (legacyPreset.bassBoostDb.coerceIn(0f, 20f) / 20f * 1000f).roundToInt(),
                inputGainDb = legacyPreset.gainDb.coerceIn(-20f, 20f),
            )
        }
        return runCatching {
            val obj = JSONObject(raw)
            val presetName = obj.optString("equalizerPreset", AudioFxPreset.FLAT.name)
            val preset = AudioFxPreset.fromPersistedName(presetName)
            val bandsJson = obj.optJSONArray("eqBandLevelsMb")
            val rawBands = if (bandsJson != null && bandsJson.length() > 0) {
                (0 until bandsJson.length()).map {
                    bandsJson.optInt(it, 0).coerceIn(
                        com.audia.dsp.AudiaDSP.EQ_MIN_GAIN_MB,
                        com.audia.dsp.AudiaDSP.EQ_MAX_GAIN_MB,
                    )
                }
            } else {
                preset.eqOffsetsMb
            }
            val eqFrequencySchemaVersion = obj.optInt("eqFrequencySchemaVersion", 1)
            val bands = when {
                rawBands.size == com.audia.dsp.AudiaDSP.EQ_BAND_COUNT && eqFrequencySchemaVersion >= 2 -> rawBands
                bandsJson == null && preset != AudioFxPreset.CUSTOM -> preset.eqOffsetsMb
                rawBands.size == 23 -> resampleLegacyEqBands(
                    rawBands,
                    floatArrayOf(20f, 30f, 40f, 50f, 60f, 100f, 150f, 200f, 250f, 300f, 350f, 400f, 450f, 500f, 550f, 1000f, 2000f, 3000f, 4000f, 5000f, 10000f, 15000f, 20000f),
                )
                rawBands.size == 10 -> resampleLegacyEqBands(
                    rawBands,
                    floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f),
                )
                rawBands.size == 15 -> resampleLegacyEqBands(
                    rawBands,
                    floatArrayOf(25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f),
                )
                rawBands.size == 11 -> resampleLegacyEqBands(
                    rawBands,
                    floatArrayOf(20f, 32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f),
                )
                else -> List(com.audia.dsp.AudiaDSP.EQ_BAND_COUNT) { idx -> rawBands.getOrElse(idx) { 0 } }
            }
            val schemaVersion = obj.optInt("audioFxSchemaVersion", 1)
            val storedBassStrength = obj.optInt("bassBoostStrength", 0)
            val migratedBassStrength = if (schemaVersion < 3 && storedBassStrength == 300) 0 else storedBassStrength
            val bassStrengthSliderValue = if (schemaVersion >= 2) {
                migratedBassStrength.coerceIn(0, 1000)
            } else {
                (migratedBassStrength.coerceIn(0, 1000) * 0.3f).roundToInt()
            }
            val reverbName = obj.optString("reverbPreset", AudioFxReverbPreset.MEDIUM_ROOM.name)
            val reverbPreset = AudioFxReverbPreset.entries.firstOrNull { it.name == reverbName }
                ?: AudioFxReverbPreset.MEDIUM_ROOM
            AudioFxSettings(
                equalizerEnabled = obj.optBoolean("equalizerEnabled", true),
                equalizerPreset = preset,
                eqBandLevelsMb = bands,
                bassBoostEnabled = obj.optBoolean("bassBoostEnabled", false),
                bassBoostStrength = bassStrengthSliderValue,
                bassSubFrequencyEnabled = obj.optBoolean("bassSubFrequencyEnabled", true),
                bassSubVolumeEnabled = obj.optBoolean("bassSubVolumeEnabled", true),
                bassSubFrequencyHz = obj.optDouble("bassSubFrequencyHz", 32.0).toFloat().coerceIn(20f, 60f),
                trebleBoostEnabled = obj.optBoolean("trebleBoostEnabled", false),
                trebleBoostStrength = obj.optInt("trebleBoostStrength", 400).coerceIn(0, 1000),
                stereoControlEnabled = obj.optBoolean("stereoControlEnabled", false),
                stereoBalance = obj.optDouble("stereoBalance", 0.0).toFloat().coerceIn(-1f, 1f),
                stereoVolumeScale = obj.optDouble("stereoVolumeScale", 1.0).toFloat().coerceIn(0.2f, 1f),
                stereoMonoMode = obj.optBoolean("stereoMonoMode", false),
                reverbEnabled = obj.optBoolean("reverbEnabled", false),
                reverbPreset = reverbPreset,
                reverbSendLevel = obj.optDouble("reverbSendLevel", 0.65).toFloat().coerceIn(0f, 1f),
                reverbDistancePercent = obj.optDouble("reverbDistancePercent", 40.0).toFloat().coerceIn(0f, 100f),
                reverbSpreadPercent = obj.optDouble("reverbSpreadPercent", 70.0).toFloat().coerceIn(0f, 100f),
                reverbSpreadEnabled = obj.optBoolean("reverbSpreadEnabled", true),
                inputGainDb = obj.optDouble("inputGainDb", -4.0).toFloat().coerceIn(-20f, 20f),
            )
        }.getOrDefault(AudioFxSettings())
    }

    private fun resampleLegacyEqBands(values: List<Int>, sourceFrequencies: FloatArray): List<Int> {
        val targetFrequencies = com.audia.dsp.AudiaDSP.EQ_CENTER_FREQUENCIES_HZ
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
            (lo + (hi - lo) * t).roundToInt().coerceIn(
                com.audia.dsp.AudiaDSP.EQ_MIN_GAIN_MB,
                com.audia.dsp.AudiaDSP.EQ_MAX_GAIN_MB,
            )
        }
    }

    fun saveAudioFxSettings(settings: AudioFxSettings) {
        if (settings == lastSavedFxSettings && prefs.contains(KEY_AUDIO_FX_SETTINGS_JSON)) {
            return
        }
        val obj = JSONObject().apply {
            put("audioFxSchemaVersion", 3)
            put("eqFrequencySchemaVersion", 2)
            put("equalizerEnabled", settings.equalizerEnabled)
            put("equalizerPreset", settings.equalizerPreset.name)
            put("eqBandLevelsMb", JSONArray(settings.eqBandLevelsMb))
            put("bassBoostEnabled", settings.bassBoostEnabled)
            put("bassBoostStrength", settings.bassBoostStrength)
            put("bassSubFrequencyEnabled", settings.bassSubFrequencyEnabled)
            put("bassSubVolumeEnabled", settings.bassSubVolumeEnabled)
            put("bassSubFrequencyHz", settings.bassSubFrequencyHz.toDouble())
            put("trebleBoostEnabled", settings.trebleBoostEnabled)
            put("trebleBoostStrength", settings.trebleBoostStrength)
            put("stereoControlEnabled", settings.stereoControlEnabled)
            put("stereoBalance", settings.stereoBalance.toDouble())
            put("stereoVolumeScale", settings.stereoVolumeScale.toDouble())
            put("stereoMonoMode", settings.stereoMonoMode)
            put("reverbEnabled", settings.reverbEnabled)
            put("reverbPreset", settings.reverbPreset.name)
            put("reverbSendLevel", settings.reverbSendLevel.toDouble())
            put("reverbDistancePercent", settings.reverbDistancePercent.toDouble())
            put("reverbSpreadPercent", settings.reverbSpreadPercent.toDouble())
            put("reverbSpreadEnabled", settings.reverbSpreadEnabled)
            put("inputGainDb", settings.inputGainDb.toDouble())
        }
        prefs.edit()
            .putString(KEY_AUDIO_FX_SETTINGS_JSON, obj.toString())
            .putString(KEY_AUDIO_FX_PRESET, settings.equalizerPreset.name)
            .apply()
        lastSavedFxSettings = settings
    }

    fun isShuffleEnabled(): Boolean = prefs.getBoolean(KEY_SHUFFLE_ENABLED, false)

    fun saveShuffleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHUFFLE_ENABLED, enabled).apply()
    }

    fun getRepeatMode(): RepeatMode {
        val raw = prefs.getString(KEY_REPEAT_MODE, RepeatMode.OFF.name)
        return RepeatMode.entries.firstOrNull { it.name == raw } ?: RepeatMode.OFF
    }

    fun saveRepeatMode(mode: RepeatMode) {
        prefs.edit().putString(KEY_REPEAT_MODE, mode.name).apply()
    }

    fun getAudioSortOptions(categoryKeys: List<String>): Map<String, AudioSortOption> {
        return categoryKeys
            .filterNot { it == RECENT_AUDIO_CATEGORY_KEY }
            .associateWith { key ->
                val raw = prefs.getString("$KEY_AUDIO_SORT_PREFIX$key", AudioSortOption.NAME_ASC.name)
                AudioSortOption.entries.firstOrNull { it.name == raw } ?: AudioSortOption.NAME_ASC
            }
    }

    fun saveAudioSortOption(categoryKey: String, option: AudioSortOption) {
        if (categoryKey == RECENT_AUDIO_CATEGORY_KEY) return
        prefs.edit().putString("$KEY_AUDIO_SORT_PREFIX$categoryKey", option.name).apply()
    }

    fun getVideoAspectRatio(): VideoAspectRatio {
        val raw = prefs.getString(KEY_VIDEO_ASPECT_RATIO, VideoAspectRatio.ORIGINAL.name)
        return VideoAspectRatio.entries.firstOrNull { it.name == raw } ?: VideoAspectRatio.ORIGINAL
    }

    fun saveVideoAspectRatio(aspectRatio: VideoAspectRatio) {
        prefs.edit().putString(KEY_VIDEO_ASPECT_RATIO, aspectRatio.name).apply()
    }

    fun getVideoPlaybackSpeed(): Float {
        return prefs.getFloat(KEY_VIDEO_PLAYBACK_SPEED, 1.0f).coerceIn(0.25f, 2.0f)
    }

    fun saveVideoPlaybackSpeed(speed: Float) {
        prefs.edit().putFloat(KEY_VIDEO_PLAYBACK_SPEED, speed.coerceIn(0.25f, 2.0f)).apply()
    }

    fun isVideoOrientationLocked(): Boolean = prefs.getBoolean(KEY_VIDEO_ORIENTATION_LOCKED, false)

    fun saveVideoOrientationLocked(locked: Boolean) {
        prefs.edit().putBoolean(KEY_VIDEO_ORIENTATION_LOCKED, locked).apply()
    }

    fun isBackgroundPlayEnabled(): Boolean = prefs.getBoolean(KEY_BACKGROUND_PLAY_ENABLED, true)

    fun saveBackgroundPlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BACKGROUND_PLAY_ENABLED, enabled).apply()
    }

    fun isDeviceFloatingPlayerEnabled(): Boolean = prefs.getBoolean(KEY_DEVICE_FLOATING_PLAYER_ENABLED, true)

    fun saveDeviceFloatingPlayerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEVICE_FLOATING_PLAYER_ENABLED, enabled).apply()
    }

    fun isVideoResumeEnabled(): Boolean = prefs.getBoolean(KEY_VIDEO_RESUME_ENABLED, true)

    fun saveVideoResumeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIDEO_RESUME_ENABLED, enabled).apply()
    }

    fun getVideoResumePositionMs(uriString: String): Long {
        if (uriString.isBlank()) return 0L
        val raw = prefs.getString(KEY_VIDEO_RESUME_POSITIONS_JSON, null) ?: return 0L
        return runCatching {
            JSONObject(raw).optLong(uriString, 0L).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun saveVideoResumePositionMs(
        uriString: String,
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        if (uriString.isBlank()) return
        val safePos = positionMs.coerceAtLeast(0L)
        val completedNearEnd = durationMs > 3_000L && safePos >= (durationMs - VIDEO_RESUME_END_MARGIN_MS)
        if (safePos < VIDEO_RESUME_MIN_POSITION_MS || completedNearEnd) {
            clearVideoResumePosition(uriString)
            return
        }
        val obj = runCatching {
            val raw = prefs.getString(KEY_VIDEO_RESUME_POSITIONS_JSON, null)
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        }.getOrElse { JSONObject() }
        obj.put(uriString, safePos)
        // Bound stored history to at most 200 distinct video URIs
        if (obj.length() > MAX_VIDEO_RESUME_ENTRIES) {
            val keysToRemove = mutableListOf<String>()
            val iter = obj.keys()
            var excess = obj.length() - MAX_VIDEO_RESUME_ENTRIES
            while (iter.hasNext() && excess > 0) {
                val key = iter.next()
                if (key != uriString) {
                    keysToRemove.add(key)
                    excess--
                }
            }
            keysToRemove.forEach { obj.remove(it) }
        }
        prefs.edit().putString(KEY_VIDEO_RESUME_POSITIONS_JSON, obj.toString()).apply()
    }

    fun clearVideoResumePosition(uriString: String) {
        if (uriString.isBlank()) return
        val raw = prefs.getString(KEY_VIDEO_RESUME_POSITIONS_JSON, null) ?: return
        runCatching {
            val obj = JSONObject(raw)
            if (obj.has(uriString)) {
                obj.remove(uriString)
                prefs.edit().putString(KEY_VIDEO_RESUME_POSITIONS_JSON, obj.toString()).apply()
            }
        }
    }

    fun isAudioResumeEnabled(): Boolean = prefs.getBoolean(KEY_AUDIO_RESUME_ENABLED, true)

    fun saveAudioResumeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUDIO_RESUME_ENABLED, enabled).apply()
    }

    fun getAudioResumePositionMs(uriString: String): Long {
        if (uriString.isBlank()) return 0L
        val raw = prefs.getString(KEY_AUDIO_RESUME_POSITIONS_JSON, null) ?: return 0L
        return runCatching {
            JSONObject(raw).optLong(uriString, 0L).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun saveAudioResumePositionMs(
        uriString: String,
        positionMs: Long,
        durationMs: Long = 0L,
    ) {
        if (uriString.isBlank()) return
        val safePos = positionMs.coerceAtLeast(0L)
        val completedNearEnd = durationMs > 3_000L && safePos >= (durationMs - AUDIO_RESUME_END_MARGIN_MS)
        if (safePos < AUDIO_RESUME_MIN_POSITION_MS || completedNearEnd) {
            clearAudioResumePosition(uriString)
            return
        }
        val obj = runCatching {
            val raw = prefs.getString(KEY_AUDIO_RESUME_POSITIONS_JSON, null)
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        }.getOrElse { JSONObject() }
        obj.put(uriString, safePos)
        if (obj.length() > MAX_AUDIO_RESUME_ENTRIES) {
            val keysToRemove = mutableListOf<String>()
            val iter = obj.keys()
            var excess = obj.length() - MAX_AUDIO_RESUME_ENTRIES
            while (iter.hasNext() && excess > 0) {
                val key = iter.next()
                if (key != uriString) {
                    keysToRemove.add(key)
                    excess--
                }
            }
            keysToRemove.forEach { obj.remove(it) }
        }
        prefs.edit().putString(KEY_AUDIO_RESUME_POSITIONS_JSON, obj.toString()).apply()
    }

    fun clearAudioResumePosition(uriString: String) {
        if (uriString.isBlank()) return
        val raw = prefs.getString(KEY_AUDIO_RESUME_POSITIONS_JSON, null) ?: return
        runCatching {
            val obj = JSONObject(raw)
            if (obj.has(uriString)) {
                obj.remove(uriString)
                prefs.edit().putString(KEY_AUDIO_RESUME_POSITIONS_JSON, obj.toString()).apply()
            }
        }
    }

    fun getLastAudioSession(): SavedAudioSession? {
        val raw = prefs.getString(KEY_LAST_AUDIO_SESSION_JSON, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val uri = obj.optString("uriString", "").trim()
            if (uri.isBlank()) return@runCatching null
            val queueArray = obj.optJSONArray("queueUris") ?: JSONArray()
            val queueUris = buildList {
                for (i in 0 until queueArray.length()) {
                    val item = queueArray.optString(i, "").trim()
                    if (item.isNotBlank()) add(item)
                }
            }
            val queueLabel = obj.optString("queueLabel", "")
            SavedAudioSession(
                uriString = uri,
                queueUris = queueUris,
                queueLabel = queueLabel,
            )
        }.getOrNull()
    }

    fun saveLastAudioSession(
        uriString: String,
        queueUris: List<String>,
        queueLabel: String,
    ) {
        if (uriString.isBlank()) return
        val obj = JSONObject().apply {
            put("uriString", uriString)
            put("queueUris", JSONArray(queueUris.distinct().take(MAX_LAST_AUDIO_QUEUE_ENTRIES)))
            put("queueLabel", queueLabel)
        }
        prefs.edit().putString(KEY_LAST_AUDIO_SESSION_JSON, obj.toString()).apply()
    }

    fun clearLastAudioSession() {
        prefs.edit().remove(KEY_LAST_AUDIO_SESSION_JSON).apply()
    }

    fun getVideoVisualAdjustments(): VideoVisualAdjustments {
        val raw = prefs.getString(KEY_VIDEO_VISUALS_JSON, null) ?: return VideoVisualAdjustments()
        return runCatching {
            val obj = JSONObject(raw)
            VideoColorMath.sanitize(
                VideoVisualAdjustments(
                    brightness = -1f, // Keep window brightness under active session control
                    contrast = obj.optDouble("contrast", 1.0).toFloat(),
                    saturation = obj.optDouble("saturation", 1.0).toFloat(),
                    vibrance = obj.optDouble("vibrance", 0.0).toFloat(),
                ),
            )
        }.getOrDefault(VideoVisualAdjustments())
    }

    fun saveVideoVisualAdjustments(adjustments: VideoVisualAdjustments) {
        val safe = VideoColorMath.sanitize(adjustments)
        val obj = JSONObject().apply {
            put("contrast", safe.contrast.toDouble())
            put("saturation", safe.saturation.toDouble())
            put("vibrance", safe.vibrance.toDouble())
        }
        prefs.edit().putString(KEY_VIDEO_VISUALS_JSON, obj.toString()).apply()
    }

    fun getFavoriteAudioUris(): Set<String> =
        prefs.getStringSet(KEY_FAVORITE_AUDIOS, emptySet()).orEmpty().toSet()

    fun toggleFavoriteAudio(uriString: String): Set<String> {
        val next = getFavoriteAudioUris().toMutableSet()
        if (!next.add(uriString)) {
            next.remove(uriString)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_AUDIOS, next).apply()
        return next
    }

    fun getFavoriteVideoUris(): Set<String> =
        prefs.getStringSet(KEY_FAVORITE_VIDEOS, emptySet()).orEmpty().toSet()

    fun toggleFavoriteVideo(uriString: String): Set<String> {
        val next = getFavoriteVideoUris().toMutableSet()
        if (!next.add(uriString)) {
            next.remove(uriString)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_VIDEOS, next).apply()
        return next
    }

    fun getPlaylists(): List<UserPlaylist> = readPlaylistsFromKey(KEY_PLAYLISTS_JSON)

    fun getVideoPlaylists(): List<UserPlaylist> = readPlaylistsFromKey(KEY_VIDEO_PLAYLISTS_JSON)

    fun createPlaylist(name: String, initialTrackUri: String? = null): List<UserPlaylist> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return getPlaylists()
        val current = getPlaylists().toMutableList()
        val tracks = if (initialTrackUri != null) listOf(initialTrackUri) else emptyList()
        current.add(UserPlaylist(id = UUID.randomUUID().toString(), name = cleanName, trackUris = tracks))
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, current)
        return current
    }

    fun createVideoPlaylist(name: String, initialVideoUri: String? = null): List<UserPlaylist> {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return getVideoPlaylists()
        val current = getVideoPlaylists().toMutableList()
        val items = if (initialVideoUri != null) listOf(initialVideoUri) else emptyList()
        current.add(UserPlaylist(id = UUID.randomUUID().toString(), name = cleanName, trackUris = items))
        savePlaylistsToKey(KEY_VIDEO_PLAYLISTS_JSON, current)
        return current
    }

    fun renamePlaylist(playlistId: String, newName: String): List<UserPlaylist> {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return getPlaylists()
        val updated = getPlaylists().map { if (it.id == playlistId) it.copy(name = cleanName) else it }
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, updated)
        return updated
    }

    fun renameVideoPlaylist(playlistId: String, newName: String): List<UserPlaylist> {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return getVideoPlaylists()
        val updated = getVideoPlaylists().map { if (it.id == playlistId) it.copy(name = cleanName) else it }
        savePlaylistsToKey(KEY_VIDEO_PLAYLISTS_JSON, updated)
        return updated
    }

    fun deletePlaylist(playlistId: String): List<UserPlaylist> {
        val updated = getPlaylists().filterNot { it.id == playlistId }
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, updated)
        return updated
    }

    fun deleteVideoPlaylist(playlistId: String): List<UserPlaylist> {
        val updated = getVideoPlaylists().filterNot { it.id == playlistId }
        savePlaylistsToKey(KEY_VIDEO_PLAYLISTS_JSON, updated)
        return updated
    }

    fun toggleTrackInPlaylist(playlistId: String, trackUri: String): List<UserPlaylist> {
        val updated = getPlaylists().map { playlist ->
            if (playlist.id != playlistId) {
                playlist
            } else {
                val nextTracks = if (trackUri in playlist.trackUris) {
                    playlist.trackUris.filterNot { it == trackUri }
                } else {
                    playlist.trackUris + trackUri
                }
                playlist.copy(trackUris = nextTracks)
            }
        }
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, updated)
        return updated
    }

    fun addTrackToPlaylist(playlistId: String, trackUri: String): List<UserPlaylist> {
        val updated = getPlaylists().map { playlist ->
            if (playlist.id != playlistId || trackUri in playlist.trackUris) {
                playlist
            } else {
                playlist.copy(trackUris = playlist.trackUris + trackUri)
            }
        }
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, updated)
        return updated
    }

    fun addVideoToPlaylist(playlistId: String, videoUri: String): List<UserPlaylist> {
        val updated = getVideoPlaylists().map { playlist ->
            if (playlist.id != playlistId || videoUri in playlist.trackUris) {
                playlist
            } else {
                playlist.copy(trackUris = playlist.trackUris + videoUri)
            }
        }
        savePlaylistsToKey(KEY_VIDEO_PLAYLISTS_JSON, updated)
        return updated
    }

    fun removeTrackFromPlaylist(playlistId: String, trackUri: String): List<UserPlaylist> {
        val updated = getPlaylists().map { playlist ->
            if (playlist.id != playlistId) playlist else playlist.copy(
                trackUris = playlist.trackUris.filterNot { it == trackUri },
            )
        }
        savePlaylistsToKey(KEY_PLAYLISTS_JSON, updated)
        return updated
    }

    fun removeVideoFromPlaylist(playlistId: String, videoUri: String): List<UserPlaylist> {
        val updated = getVideoPlaylists().map { playlist ->
            if (playlist.id != playlistId) playlist else playlist.copy(
                trackUris = playlist.trackUris.filterNot { it == videoUri },
            )
        }
        savePlaylistsToKey(KEY_VIDEO_PLAYLISTS_JSON, updated)
        return updated
    }

    private fun readPlaylistsFromKey(key: String): List<UserPlaylist> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val tracksJson = obj.optJSONArray("tracks") ?: JSONArray()
                    val tracks = buildList {
                        for (j in 0 until tracksJson.length()) {
                            add(tracksJson.getString(j))
                        }
                    }
                    add(
                        UserPlaylist(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            trackUris = tracks,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun savePlaylistsToKey(key: String, playlists: List<UserPlaylist>) {
        val array = JSONArray()
        playlists.forEach { playlist ->
            val obj = JSONObject().apply {
                put("id", playlist.id)
                put("name", playlist.name)
                put("tracks", JSONArray(playlist.trackUris))
            }
            array.put(obj)
        }
        prefs.edit().putString(key, array.toString()).apply()
    }

    suspend fun loadThumbnail(
        uriString: String,
        isVideo: Boolean,
        maxPx: Int,
        albumArtUriString: String? = null,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${uriString}_${maxPx}_$isVideo"
        thumbnailCache.get(cacheKey)?.let { return@withContext it }

        val uri = Uri.parse(uriString)
        val resolver = context.contentResolver

        val bitmap: Bitmap? = if (isVideo) {
            runCatching {
                resolver.loadThumbnail(uri, Size(maxPx, (maxPx * 9) / 16), null)
            }.getOrNull() ?: extractVideoFrameFallback(uri, maxPx)
        } else {
            val artUri = albumArtUriString?.let(Uri::parse)
            (artUri?.let {
                runCatching { resolver.loadThumbnail(it, Size(maxPx, maxPx), null) }.getOrNull()
            }) ?: extractAudioArtworkFallback(uri, maxPx)
                ?: runCatching { resolver.loadThumbnail(uri, Size(maxPx, maxPx), null) }.getOrNull()
        }

        if (bitmap != null) {
            thumbnailCache.put(cacheKey, bitmap)
        }
        bitmap
    }

    suspend fun loadAudioTechnicalInfo(audio: AudioMediaItem): AudioTechnicalInfo =
        withContext(Dispatchers.IO) {
            audioTechInfoCache[audio.uriString]?.let { return@withContext it }

            var resolvedGenre = audio.genre.trim()
            var resolvedBitrateKbps = audio.bitrateKbps
            var resolvedChannelCount = audio.channelCount
            var resolvedSizeBytes = audio.sizeBytes
            var resolvedFormatLabel = audio.formatLabel.trim()

            val uri = runCatching { Uri.parse(audio.uriString) }.getOrNull()
            if (uri != null) {
                if (resolvedFormatLabel.isBlank()) {
                    val mimeFromResolver = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                    resolvedFormatLabel = MediaFormatCatalog.resolveAudioFormatLabel(
                        fileName = uri.lastPathSegment,
                        mimeType = mimeFromResolver,
                    )
                }

                if (resolvedSizeBytes <= 0L) {
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                            if (afd.length > 0L) {
                                resolvedSizeBytes = afd.length
                            }
                        }
                    }
                }

                if (resolvedGenre.isBlank() || resolvedBitrateKbps <= 0) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        if (resolvedGenre.isBlank()) {
                            resolvedGenre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                                ?.trim()
                                ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                                .orEmpty()
                        }
                        if (resolvedBitrateKbps <= 0) {
                            val rawBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                                ?.toLongOrNull() ?: 0L
                            if (rawBps > 0L) {
                                resolvedBitrateKbps = if (rawBps > 1000L) (rawBps / 1000L).toInt() else rawBps.toInt()
                            }
                        }
                    } catch (_: Exception) {
                        // Ignore inaccessible content URIs cleanly
                    } finally {
                        runCatching { retriever.release() }
                    }
                }

                if (resolvedChannelCount <= 0 || resolvedBitrateKbps <= 0 || resolvedFormatLabel.isBlank()) {
                    val extractor = MediaExtractor()
                    try {
                        extractor.setDataSource(context, uri, null)
                        for (index in 0 until extractor.trackCount) {
                            val format = extractor.getTrackFormat(index)
                            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                            if (mime.startsWith("audio/")) {
                                if (resolvedFormatLabel.isBlank()) {
                                    resolvedFormatLabel = MediaFormatCatalog.resolveAudioFormatLabel(
                                        fileName = uri.lastPathSegment,
                                        mimeType = mime,
                                    )
                                }
                                if (resolvedChannelCount <= 0 && format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    resolvedChannelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                        .coerceAtLeast(0)
                                }
                                if (resolvedBitrateKbps <= 0 && format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                                    val bps = format.getInteger(MediaFormat.KEY_BIT_RATE)
                                    if (bps > 0) {
                                        resolvedBitrateKbps = if (bps > 1000) bps / 1000 else bps
                                    }
                                }
                                break
                            }
                        }
                    } catch (_: Exception) {
                        // Ignore unsupported formats or Robolectric URIs cleanly
                    } finally {
                        runCatching { extractor.release() }
                    }
                }

                if (resolvedBitrateKbps <= 0 && resolvedSizeBytes > 0L && audio.durationMs > 0L) {
                    val approxKbps = ((resolvedSizeBytes * 8.0) / audio.durationMs).roundToInt()
                    if (approxKbps in 16..10000) {
                        resolvedBitrateKbps = approxKbps
                    }
                }
            }

            AudioTechnicalInfo(
                genre = resolvedGenre,
                bitrateKbps = resolvedBitrateKbps,
                channelCount = resolvedChannelCount,
                sizeBytes = resolvedSizeBytes,
                formatLabel = resolvedFormatLabel,
            ).also { info ->
                audioTechInfoCache[audio.uriString] = info
            }
        }

    private fun openMediaCursorWithFallback(
        contentUri: Uri,
        attempts: List<Pair<Array<String>, String?>>,
    ): android.database.Cursor? {
        val resolver = context.contentResolver
        for ((projection, sortOrder) in attempts) {
            val cursor = runCatching {
                resolver.query(contentUri, projection, null, null, sortOrder)
            }.getOrNull()
            if (cursor != null) {
                return cursor
            }
        }
        return null
    }

    private fun queryMediaStoreVideos(lastPlayedMap: Map<String, Long>): List<VideoMediaItem> {
        val items = mutableListOf<VideoMediaItem>()
        val fullProjection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Video.Media.VOLUME_NAME)
                add(MediaStore.Video.Media.IS_PENDING)
            }
        }.toTypedArray()
        val baselineProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.MIME_TYPE,
        )
        val minimalProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
        )
        val attempts = listOf(
            fullProjection to "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media.DATE_MODIFIED} DESC",
            baselineProjection to "${MediaStore.Video.Media.DATE_MODIFIED} DESC",
            minimalProjection to null,
        )
        openMediaCursorWithFallback(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, attempts)?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
            if (idCol < 0) return@use
            val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
            val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
            val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
            val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                -1
            }
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            } else {
                -1
            }
            val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME)
            } else {
                -1
            }
            val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.IS_PENDING)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                runCatching {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) != 0) return@runCatching null

                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id,
                    ).toString()
                    val rawTitle = titleCol.takeIf { it >= 0 }?.let(cursor::getString)
                    val rawName = nameCol.takeIf { it >= 0 }?.let(cursor::getString)
                    val mimeType = mimeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    val formatLabel = MediaFormatCatalog.resolveVideoFormatLabel(rawName, mimeType)
                    val relPath = relPathCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.trim('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Movies"
                    val bucket = bucketCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() }
                        ?: relPath.substringAfterLast('/')
                    val volumeName = volumeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    val isExternalVolume = volumeName.isNotBlank() &&
                        volumeName != MediaStore.VOLUME_EXTERNAL_PRIMARY &&
                        volumeName != MediaStore.VOLUME_INTERNAL

                    VideoMediaItem(
                        uriString = uri,
                        title = cleanDisplayTitle(rawTitle, rawName),
                        durationMs = durationCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        width = widthCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                        height = heightCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                        sizeBytes = sizeCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        dateModifiedSec = dateCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        dateAddedSec = dateAddedCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        lastPlayedAtMs = lastPlayedMap[uri] ?: 0L,
                        folderName = bucket,
                        folderPath = relPath,
                        storageLocation = if (isExternalVolume) {
                            AudioStorageLocation.EXTERNAL
                        } else {
                            AudioStorageLocation.INTERNAL
                        },
                        volumeLabel = if (isExternalVolume) {
                            "External ($volumeName)"
                        } else {
                            "Internal Storage"
                        },
                        formatLabel = formatLabel,
                    )
                }.getOrNull()?.let(items::add)
            }
        }
        return items
    }

    private fun queryMediaStoreAudios(lastPlayedMap: Map<String, Long>): List<AudioMediaItem> {
        val items = mutableListOf<AudioMediaItem>()
        val fullProjection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.VOLUME_NAME)
                add(MediaStore.Audio.Media.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.BITRATE)
                add(MediaStore.Audio.Media.GENRE)
            }
        }.toTypedArray()
        val baselineProjection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
        )
        val minimalProjection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
        )
        val attempts = listOf(
            fullProjection to "${MediaStore.Audio.Media.DATE_ADDED} DESC, ${MediaStore.Audio.Media.DATE_MODIFIED} DESC",
            baselineProjection to "${MediaStore.Audio.Media.DATE_MODIFIED} DESC",
            minimalProjection to null,
        )
        openMediaCursorWithFallback(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, attempts)?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
            if (idCol < 0) return@use
            val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val dateCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                -1
            }
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            } else {
                -1
            }
            val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            } else {
                -1
            }
            val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.IS_PENDING)
            } else {
                -1
            }
            val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
            } else {
                -1
            }
            val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                runCatching {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) != 0) return@runCatching null

                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id,
                    ).toString()
                    val rawTitle = titleCol.takeIf { it >= 0 }?.let(cursor::getString)
                    val rawName = nameCol.takeIf { it >= 0 }?.let(cursor::getString)
                    val artist = artistCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: context.getString(R.string.unknown_artist)
                    val albumId = albumIdCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val albumArtUri = albumId.takeIf { it > 0L }?.let {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            it,
                        ).toString()
                    }
                    val relPath = relPathCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.trim('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "Music"
                    val bucket = bucketCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() }
                        ?: relPath.substringAfterLast('/')
                    val album = albumCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        ?: bucket.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.unknown_album)
                    val rawTrack = trackCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0
                    val trackNumber = if (rawTrack > 0) rawTrack % 1000 else 0
                    val sizeBytes = sizeCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val rawBitrate = bitrateCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0
                    val bitrateKbps = when {
                        rawBitrate > 1000 -> rawBitrate / 1000
                        rawBitrate > 0 -> rawBitrate
                        else -> 0
                    }
                    val genre = genreCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        .orEmpty()
                    val mimeType = mimeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    val formatLabel = MediaFormatCatalog.resolveAudioFormatLabel(rawName, mimeType)
                    val volumeName = volumeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    val isExternalVolume = volumeName.isNotBlank() &&
                        volumeName != MediaStore.VOLUME_EXTERNAL_PRIMARY &&
                        volumeName != MediaStore.VOLUME_INTERNAL

                    AudioMediaItem(
                        uriString = uri,
                        title = cleanDisplayTitle(rawTitle, rawName),
                        artist = artist,
                        durationMs = durationCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        dateModifiedSec = dateCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        dateAddedSec = dateAddedCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                        lastPlayedAtMs = lastPlayedMap[uri] ?: 0L,
                        album = album,
                        albumId = albumId,
                        trackNumber = trackNumber,
                        sizeBytes = sizeBytes,
                        albumArtUriString = albumArtUri,
                        folderName = bucket,
                        folderPath = relPath,
                        storageLocation = if (isExternalVolume) {
                            AudioStorageLocation.EXTERNAL
                        } else {
                            AudioStorageLocation.INTERNAL
                        },
                        volumeLabel = if (isExternalVolume) {
                            "External ($volumeName)"
                        } else {
                            "Internal Storage"
                        },
                        genre = genre,
                        bitrateKbps = bitrateKbps,
                        formatLabel = formatLabel,
                    )
                }.getOrNull()?.let(items::add)
            }
        }
        return items
    }

    /**
     * Indexes additional audio/video container formats from MediaStore.Files
     * (e.g., MKV, AVI, FLV, WMV, MOV, TS, RMVB, VOB, MKA, OPUS, ALAC, AC3, DTS, APE, WV, AIFF)
     * that older or strict MediaStore scanners leave out of MediaStore.Audio/Video tables.
     */
    private fun querySupplementaryMediaFiles(
        lastPlayedMap: Map<String, Long>,
        videosByUri: MutableMap<String, VideoMediaItem>,
        audiosByUri: MutableMap<String, AudioMediaItem>,
    ) {
        val existingVideoIds = videosByUri.keys.mapNotNull { uri ->
            uri.substringAfterLast('/').toLongOrNull()
        }.toHashSet()
        val existingAudioIds = audiosByUri.keys.mapNotNull { uri ->
            uri.substringAfterLast('/').toLongOrNull()
        }.toHashSet()
        val existingVideoSignatures = videosByUri.values.map {
            "${it.folderPath.lowercase(Locale.ROOT)}|${it.title.lowercase(Locale.ROOT)}|${it.sizeBytes}"
        }.toHashSet()
        val existingAudioSignatures = audiosByUri.values.map {
            "${it.folderPath.lowercase(Locale.ROOT)}|${it.title.lowercase(Locale.ROOT)}|${it.sizeBytes}"
        }.toHashSet()

        val filesUri = MediaStore.Files.getContentUri("external")
        val fullProjection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.TITLE)
            add(MediaStore.Files.FileColumns.DISPLAY_NAME)
            add(MediaStore.Files.FileColumns.MEDIA_TYPE)
            add(MediaStore.Files.FileColumns.MIME_TYPE)
            add(MediaStore.Files.FileColumns.SIZE)
            add(MediaStore.Files.FileColumns.DATE_MODIFIED)
            add(MediaStore.Files.FileColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DURATION)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.VOLUME_NAME)
                add(MediaStore.MediaColumns.IS_PENDING)
            }
        }.toTypedArray()
        val baselineProjection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.TITLE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_ADDED,
        )
        val attempts = listOf(
            fullProjection to "${MediaStore.Files.FileColumns.DATE_ADDED} DESC, ${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
            baselineProjection to "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
        )

        openMediaCursorWithFallback(filesUri, attempts)?.use { cursor ->
            val idCol = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
            if (idCol < 0) return@use
            val titleCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE)
            val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val mediaTypeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            val dateCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
            val durationCol = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
            val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                -1
            }
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            } else {
                -1
            }
            val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
            } else {
                -1
            }
            val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                runCatching {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) != 0) return@runCatching
                    val rawName = nameCol.takeIf { it >= 0 }?.let(cursor::getString)?.trim()
                    if (rawName.isNullOrBlank()) return@runCatching
                    val mimeType = mimeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    if (mimeType.equals("vnd.android.document/directory", ignoreCase = true)) {
                        return@runCatching
                    }

                    val sizeBytes = sizeCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val mediaType = mediaTypeCol.takeIf { it >= 0 }?.let(cursor::getInt)
                        ?: MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
                    val ext = MediaFormatCatalog.extractExtension(rawName)

                    val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO ||
                        mimeType.startsWith("video/", ignoreCase = true) ||
                        MediaFormatCatalog.isSupportedVideoExtension(ext)
                    val isAudio = !isVideo && (
                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO ||
                            mimeType.startsWith("audio/", ignoreCase = true) ||
                            MediaFormatCatalog.isSupportedAudioExtension(ext)
                        )
                    if (!isVideo && !isAudio) return@runCatching
                    if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_NONE && sizeBytes <= 0L) {
                        return@runCatching
                    }

                    val id = cursor.getLong(idCol)
                    val rawTitle = titleCol.takeIf { it >= 0 }?.let(cursor::getString)
                    val title = cleanDisplayTitle(rawTitle, rawName)
                    val defaultFolder = if (isVideo) "Movies" else "Music"
                    val relPath = relPathCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.trim('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: defaultFolder
                    val bucket = bucketCol.takeIf { it >= 0 }?.let(cursor::getString)
                        ?.takeIf { it.isNotBlank() }
                        ?: relPath.substringAfterLast('/')
                    val volumeName = volumeCol.takeIf { it >= 0 }?.let(cursor::getString).orEmpty()
                    val isExternalVolume = volumeName.isNotBlank() &&
                        volumeName != MediaStore.VOLUME_EXTERNAL_PRIMARY &&
                        volumeName != MediaStore.VOLUME_INTERNAL
                    val storageLocation = if (isExternalVolume) {
                        AudioStorageLocation.EXTERNAL
                    } else {
                        AudioStorageLocation.INTERNAL
                    }
                    val volumeLabel = if (isExternalVolume) {
                        "External ($volumeName)"
                    } else {
                        "Internal Storage"
                    }
                    val durationMs = durationCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val dateModifiedSec = dateCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val dateAddedSec = dateAddedCol.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
                    val sig = "${relPath.lowercase(Locale.ROOT)}|${title.lowercase(Locale.ROOT)}|$sizeBytes"

                    if (isVideo) {
                        if (id in existingVideoIds || sig in existingVideoSignatures) return@runCatching
                        val videoUri = ContentUris.withAppendedId(filesUri, id).toString()
                        if (videosByUri.containsKey(videoUri)) return@runCatching
                        videosByUri[videoUri] = VideoMediaItem(
                            uriString = videoUri,
                            title = title,
                            durationMs = durationMs,
                            width = widthCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                            height = heightCol.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                            sizeBytes = sizeBytes,
                            dateModifiedSec = dateModifiedSec,
                            dateAddedSec = dateAddedSec,
                            lastPlayedAtMs = lastPlayedMap[videoUri] ?: 0L,
                            folderName = bucket,
                            folderPath = relPath,
                            storageLocation = storageLocation,
                            volumeLabel = volumeLabel,
                            formatLabel = MediaFormatCatalog.resolveVideoFormatLabel(rawName, mimeType),
                        )
                        existingVideoIds.add(id)
                        existingVideoSignatures.add(sig)
                    } else {
                        if (id in existingAudioIds || sig in existingAudioSignatures) return@runCatching
                        val audioUri = ContentUris.withAppendedId(filesUri, id).toString()
                        if (audiosByUri.containsKey(audioUri)) return@runCatching
                        audiosByUri[audioUri] = AudioMediaItem(
                            uriString = audioUri,
                            title = title,
                            artist = context.getString(R.string.unknown_artist),
                            durationMs = durationMs,
                            dateModifiedSec = dateModifiedSec,
                            dateAddedSec = dateAddedSec,
                            lastPlayedAtMs = lastPlayedMap[audioUri] ?: 0L,
                            album = bucket.takeIf { it.isNotBlank() } ?: context.getString(R.string.unknown_album),
                            sizeBytes = sizeBytes,
                            folderName = bucket,
                            folderPath = relPath,
                            storageLocation = storageLocation,
                            volumeLabel = volumeLabel,
                            formatLabel = MediaFormatCatalog.resolveAudioFormatLabel(rawName, mimeType),
                        )
                        existingAudioIds.add(id)
                        existingAudioSignatures.add(sig)
                    }
                }
            }
        }
    }

    private fun extractVideoFrameFallback(uri: Uri, maxPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            scaleBitmapToFit(frame, maxPx)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractAudioArtworkFallback(uri: Uri, maxPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            decodeSampledBitmap(bytes, maxPx)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > reqSize || bounds.outHeight / sampleSize > reqSize) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun scaleBitmapToFit(source: Bitmap, maxPx: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxPx && height <= maxPx) return source
        val ratio = minOf(maxPx.toFloat() / width, maxPx.toFloat() / height)
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled != source) {
            source.recycle()
        }
        return scaled
    }

    private fun cleanDisplayTitle(metaTitle: String?, fileName: String?): String {
        val candidate = metaTitle
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            ?: fileName?.let { File(it).nameWithoutExtension }?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.untitled_media)
        return candidate.trim()
    }

    private fun readLastPlayedMap(): Map<String, Long> {
        val raw = prefs.getString(KEY_LAST_PLAYED_MAP, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return buildMap {
            raw.lineSequence().forEach { line ->
                val idx = line.lastIndexOf('|')
                if (idx > 0) {
                    val key = line.substring(0, idx)
                    val value = line.substring(idx + 1).toLongOrNull()
                    if (value != null) put(key, value)
                }
            }
        }
    }

    internal companion object {
        const val PREFS_NAME = "playfi_media_state"
        const val KEY_LAST_PLAYED_MAP = "last_played_map"
        const val KEY_AUDIO_FX_PRESET = "audio_fx_preset"
        const val KEY_AUDIO_FX_SETTINGS_JSON = "audio_fx_settings_json"
        const val KEY_SHUFFLE_ENABLED = "shuffle_enabled"
        const val KEY_REPEAT_MODE = "repeat_mode"
        const val KEY_FAVORITE_AUDIOS = "favorite_audio_uris"
        const val KEY_FAVORITE_VIDEOS = "favorite_video_uris"
        const val KEY_PLAYLISTS_JSON = "user_playlists_json"
        const val KEY_VIDEO_PLAYLISTS_JSON = "user_video_playlists_json"
        const val KEY_VIDEO_ASPECT_RATIO = "video_aspect_ratio"
        const val KEY_VIDEO_PLAYBACK_SPEED = "video_playback_speed"
        const val KEY_VIDEO_ORIENTATION_LOCKED = "video_orientation_locked"
        const val KEY_VIDEO_VISUALS_JSON = "video_visuals_json"
        const val KEY_BACKGROUND_PLAY_ENABLED = "background_play_enabled"
        const val KEY_DEVICE_FLOATING_PLAYER_ENABLED = "device_floating_player_enabled"
        const val KEY_VIDEO_RESUME_ENABLED = "video_resume_enabled"
        const val KEY_VIDEO_RESUME_POSITIONS_JSON = "video_resume_positions_json"
        const val KEY_AUDIO_RESUME_ENABLED = "audio_resume_enabled"
        const val KEY_AUDIO_RESUME_POSITIONS_JSON = "audio_resume_positions_json"
        const val KEY_LAST_AUDIO_SESSION_JSON = "last_audio_session_json"
        const val KEY_AUDIO_SORT_PREFIX = "audio_sort_"
        const val RECENT_AUDIO_CATEGORY_KEY = "RECENT_AUDIOS"
        const val VIDEO_RESUME_MIN_POSITION_MS = 1_500L
        const val VIDEO_RESUME_END_MARGIN_MS = 2_000L
        const val MAX_VIDEO_RESUME_ENTRIES = 200
        const val AUDIO_RESUME_MIN_POSITION_MS = 1_500L
        const val AUDIO_RESUME_END_MARGIN_MS = 2_000L
        const val MAX_AUDIO_RESUME_ENTRIES = 200
        const val MAX_LAST_AUDIO_QUEUE_ENTRIES = 250
    }
}
