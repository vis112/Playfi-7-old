package com.example.core.model

import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

enum class AudioStorageLocation {
    INTERNAL,
    EXTERNAL,
}

@Immutable
data class VideoMediaItem(
    val uriString: String,
    val title: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val dateAddedSec: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    val folderName: String = "Videos",
    val folderPath: String = "Videos/",
    val storageLocation: AudioStorageLocation = AudioStorageLocation.INTERNAL,
    val volumeLabel: String = "Internal Storage",
    val formatLabel: String = "",
) {
    val recentTimestampSec: Long
        get() = maxOf(dateAddedSec, dateModifiedSec)

    val formattedDuration: String
        get() = formatMediaDuration(durationMs)

    val formattedResolution: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "HD"

    val formattedSize: String
        get() = formatFileSize(sizeBytes)
}

@Immutable
data class AudioTechnicalInfo(
    val genre: String = "",
    val bitrateKbps: Int = 0,
    val channelCount: Int = 0,
    val sizeBytes: Long = 0L,
    val formatLabel: String = "",
)

fun formatAudioChannels(channelCount: Int): String = when {
    channelCount <= 0 -> ""
    channelCount == 1 -> "Mono"
    channelCount == 2 -> "Stereo"
    channelCount == 6 -> "5.1 Ch"
    channelCount == 8 -> "7.1 Ch"
    else -> "$channelCount Ch"
}

@Immutable
data class AudioMediaItem(
    val uriString: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val dateModifiedSec: Long,
    val dateAddedSec: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    val album: String = "Unknown Album",
    val albumId: Long = 0L,
    val trackNumber: Int = 0,
    val sizeBytes: Long = 0L,
    val albumArtUriString: String? = null,
    val folderName: String = "Audio",
    val folderPath: String = "Audio/",
    val storageLocation: AudioStorageLocation = AudioStorageLocation.INTERNAL,
    val volumeLabel: String = "Internal Storage",
    val genre: String = "",
    val bitrateKbps: Int = 0,
    val channelCount: Int = 0,
    val formatLabel: String = "",
) {
    val recentTimestampSec: Long
        get() = maxOf(dateAddedSec, dateModifiedSec)

    val formattedDuration: String
        get() = formatMediaDuration(durationMs)

    val formattedSize: String
        get() = if (sizeBytes > 0L) formatFileSize(sizeBytes) else ""
}

@Immutable
data class AudioAlbumGroup(
    val albumKey: String,
    val albumName: String,
    val artistName: String,
    val albumArtUriString: String?,
    val fallbackAudioUri: String,
    val trackCount: Int,
    val totalDurationMs: Long = 0L,
    val latestDateAddedSec: Long = 0L,
    val earliestDateAddedSec: Long = 0L,
)

@Immutable
data class AudioArtistGroup(
    val artistName: String,
    val albumCount: Int,
    val trackCount: Int,
    val artworkUriString: String?,
    val fallbackAudioUri: String,
    val totalDurationMs: Long = 0L,
    val latestDateAddedSec: Long = 0L,
    val earliestDateAddedSec: Long = 0L,
)

@Immutable
data class AudioFolderGroup(
    val folderPath: String,
    val folderName: String,
    val storageLocation: AudioStorageLocation,
    val trackCount: Int,
    val artistName: String = "",
    val totalDurationMs: Long = 0L,
    val latestDateAddedSec: Long = 0L,
    val earliestDateAddedSec: Long = 0L,
)

@Immutable
data class VideoFolderGroup(
    val folderPath: String,
    val folderName: String,
    val storageLocation: AudioStorageLocation,
    val videoCount: Int,
)

enum class AudioSortOption {
    NAME_ASC,
    NAME_DESC,
    DATE_ADDED_DESC,
    DATE_ADDED_ASC,
    DURATION_ASC,
    DURATION_DESC,
    ARTIST_ASC,
    ARTIST_DESC,
}

fun AudioMediaItem.effectiveDateAddedSec(): Long = when {
    dateAddedSec > 0L -> dateAddedSec
    dateModifiedSec > 0L -> dateModifiedSec
    else -> 0L
}

private fun String.normalizedSortKey(): String = trim().lowercase(Locale.ROOT)

private fun String.isMissingArtistMetadata(): Boolean {
    val key = normalizedSortKey()
    return key.isEmpty() || key == "<unknown>" || key == "unknown artist"
}

private fun String.normalizedArtistSortKey(): String =
    if (isMissingArtistMetadata()) "" else normalizedSortKey()

fun sortAudioItems(
    items: List<AudioMediaItem>,
    option: AudioSortOption,
): List<AudioMediaItem> {
    if (items.size <= 1) return items
    return when (option) {
        AudioSortOption.NAME_ASC -> items.sortedWith(
            compareBy<AudioMediaItem> { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.NAME_DESC -> items.sortedWith(
            compareByDescending<AudioMediaItem> { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.DATE_ADDED_DESC -> items.sortedWith(
            compareByDescending<AudioMediaItem> { it.effectiveDateAddedSec() }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.DATE_ADDED_ASC -> items.sortedWith(
            compareBy<AudioMediaItem> { it.effectiveDateAddedSec() <= 0L }
                .thenBy { it.effectiveDateAddedSec() }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.DURATION_ASC -> items.sortedWith(
            compareBy<AudioMediaItem> { it.durationMs <= 0L }
                .thenBy { it.durationMs.coerceAtLeast(0L) }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.DURATION_DESC -> items.sortedWith(
            compareByDescending<AudioMediaItem> { it.durationMs.coerceAtLeast(0L) }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.ARTIST_ASC -> items.sortedWith(
            compareBy<AudioMediaItem> { it.artist.isMissingArtistMetadata() }
                .thenBy { it.artist.normalizedArtistSortKey() }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
        AudioSortOption.ARTIST_DESC -> items.sortedWith(
            compareBy<AudioMediaItem> { it.artist.isMissingArtistMetadata() }
                .thenByDescending { it.artist.normalizedArtistSortKey() }
                .thenBy { it.title.normalizedSortKey() }
                .thenBy { it.uriString },
        )
    }
}

fun sortAlbumGroups(
    groups: List<AudioAlbumGroup>,
    option: AudioSortOption,
): List<AudioAlbumGroup> {
    if (groups.size <= 1) return groups
    return when (option) {
        AudioSortOption.NAME_ASC -> groups.sortedWith(
            compareBy<AudioAlbumGroup> { it.albumName.normalizedSortKey() }.thenBy { it.albumKey },
        )
        AudioSortOption.NAME_DESC -> groups.sortedWith(
            compareByDescending<AudioAlbumGroup> { it.albumName.normalizedSortKey() }.thenBy { it.albumKey },
        )
        AudioSortOption.DATE_ADDED_DESC -> groups.sortedWith(
            compareByDescending<AudioAlbumGroup> { it.latestDateAddedSec }
                .thenBy { it.albumName.normalizedSortKey() },
        )
        AudioSortOption.DATE_ADDED_ASC -> groups.sortedWith(
            compareBy<AudioAlbumGroup> { it.earliestDateAddedSec <= 0L }
                .thenBy { it.earliestDateAddedSec }
                .thenBy { it.albumName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_ASC -> groups.sortedWith(
            compareBy<AudioAlbumGroup> { it.totalDurationMs <= 0L }
                .thenBy { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.albumName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_DESC -> groups.sortedWith(
            compareByDescending<AudioAlbumGroup> { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.albumName.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_ASC -> groups.sortedWith(
            compareBy<AudioAlbumGroup> { it.artistName.isMissingArtistMetadata() }
                .thenBy { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.albumName.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_DESC -> groups.sortedWith(
            compareBy<AudioAlbumGroup> { it.artistName.isMissingArtistMetadata() }
                .thenByDescending { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.albumName.normalizedSortKey() },
        )
    }
}

fun sortArtistGroups(
    groups: List<AudioArtistGroup>,
    option: AudioSortOption,
): List<AudioArtistGroup> {
    if (groups.size <= 1) return groups
    return when (option) {
        AudioSortOption.NAME_ASC,
        AudioSortOption.ARTIST_ASC -> groups.sortedWith(
            compareBy<AudioArtistGroup> { it.artistName.isMissingArtistMetadata() }
                .thenBy { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.artistName.normalizedSortKey() },
        )
        AudioSortOption.NAME_DESC,
        AudioSortOption.ARTIST_DESC -> groups.sortedWith(
            compareBy<AudioArtistGroup> { it.artistName.isMissingArtistMetadata() }
                .thenByDescending { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.artistName.normalizedSortKey() },
        )
        AudioSortOption.DATE_ADDED_DESC -> groups.sortedWith(
            compareByDescending<AudioArtistGroup> { it.latestDateAddedSec }
                .thenBy { it.artistName.normalizedSortKey() },
        )
        AudioSortOption.DATE_ADDED_ASC -> groups.sortedWith(
            compareBy<AudioArtistGroup> { it.earliestDateAddedSec <= 0L }
                .thenBy { it.earliestDateAddedSec }
                .thenBy { it.artistName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_ASC -> groups.sortedWith(
            compareBy<AudioArtistGroup> { it.totalDurationMs <= 0L }
                .thenBy { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.artistName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_DESC -> groups.sortedWith(
            compareByDescending<AudioArtistGroup> { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.artistName.normalizedSortKey() },
        )
    }
}

fun sortFolderGroups(
    groups: List<AudioFolderGroup>,
    option: AudioSortOption,
): List<AudioFolderGroup> {
    if (groups.size <= 1) return groups
    return when (option) {
        AudioSortOption.NAME_ASC -> groups.sortedWith(
            compareBy<AudioFolderGroup> { it.folderName.normalizedSortKey() }.thenBy { it.folderPath },
        )
        AudioSortOption.NAME_DESC -> groups.sortedWith(
            compareByDescending<AudioFolderGroup> { it.folderName.normalizedSortKey() }.thenBy { it.folderPath },
        )
        AudioSortOption.DATE_ADDED_DESC -> groups.sortedWith(
            compareByDescending<AudioFolderGroup> { it.latestDateAddedSec }
                .thenBy { it.folderName.normalizedSortKey() },
        )
        AudioSortOption.DATE_ADDED_ASC -> groups.sortedWith(
            compareBy<AudioFolderGroup> { it.earliestDateAddedSec <= 0L }
                .thenBy { it.earliestDateAddedSec }
                .thenBy { it.folderName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_ASC -> groups.sortedWith(
            compareBy<AudioFolderGroup> { it.totalDurationMs <= 0L }
                .thenBy { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.folderName.normalizedSortKey() },
        )
        AudioSortOption.DURATION_DESC -> groups.sortedWith(
            compareByDescending<AudioFolderGroup> { it.totalDurationMs.coerceAtLeast(0L) }
                .thenBy { it.folderName.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_ASC -> groups.sortedWith(
            compareBy<AudioFolderGroup> { it.artistName.isMissingArtistMetadata() }
                .thenBy { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.folderName.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_DESC -> groups.sortedWith(
            compareBy<AudioFolderGroup> { it.artistName.isMissingArtistMetadata() }
                .thenByDescending { it.artistName.normalizedArtistSortKey() }
                .thenBy { it.folderName.normalizedSortKey() },
        )
    }
}

fun sortUserPlaylists(
    playlists: List<UserPlaylist>,
    audiosByUri: Map<String, AudioMediaItem>,
    option: AudioSortOption,
): List<UserPlaylist> {
    if (playlists.size <= 1) return playlists
    fun tracksFor(pl: UserPlaylist): List<AudioMediaItem> =
        pl.trackUris.mapNotNull { audiosByUri[it] }
    return when (option) {
        AudioSortOption.NAME_ASC -> playlists.sortedWith(
            compareBy<UserPlaylist> { it.name.normalizedSortKey() }.thenBy { it.id },
        )
        AudioSortOption.NAME_DESC -> playlists.sortedWith(
            compareByDescending<UserPlaylist> { it.name.normalizedSortKey() }.thenBy { it.id },
        )
        AudioSortOption.DATE_ADDED_DESC -> playlists.sortedWith(
            compareByDescending<UserPlaylist> { pl ->
                tracksFor(pl).maxOfOrNull { it.effectiveDateAddedSec() } ?: 0L
            }.thenBy { it.name.normalizedSortKey() },
        )
        AudioSortOption.DATE_ADDED_ASC -> playlists.sortedWith(
            compareBy<UserPlaylist> { pl ->
                val minDate = tracksFor(pl).map { it.effectiveDateAddedSec() }.filter { it > 0L }.minOrNull() ?: 0L
                minDate <= 0L
            }.thenBy { pl ->
                tracksFor(pl).map { it.effectiveDateAddedSec() }.filter { it > 0L }.minOrNull() ?: 0L
            }.thenBy { it.name.normalizedSortKey() },
        )
        AudioSortOption.DURATION_ASC -> playlists.sortedWith(
            compareBy<UserPlaylist> { pl ->
                tracksFor(pl).sumOf { it.durationMs.coerceAtLeast(0L) } <= 0L
            }.thenBy { pl ->
                tracksFor(pl).sumOf { it.durationMs.coerceAtLeast(0L) }
            }.thenBy { it.name.normalizedSortKey() },
        )
        AudioSortOption.DURATION_DESC -> playlists.sortedWith(
            compareByDescending<UserPlaylist> { pl ->
                tracksFor(pl).sumOf { it.durationMs.coerceAtLeast(0L) }
            }.thenBy { it.name.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_ASC -> playlists.sortedWith(
            compareBy<UserPlaylist> { pl ->
                val artist = tracksFor(pl).firstOrNull()?.artist.orEmpty()
                artist.isMissingArtistMetadata()
            }.thenBy { pl ->
                tracksFor(pl).firstOrNull()?.artist?.normalizedArtistSortKey().orEmpty()
            }.thenBy { it.name.normalizedSortKey() },
        )
        AudioSortOption.ARTIST_DESC -> playlists.sortedWith(
            compareBy<UserPlaylist> { pl ->
                val artist = tracksFor(pl).firstOrNull()?.artist.orEmpty()
                artist.isMissingArtistMetadata()
            }.thenByDescending { pl ->
                tracksFor(pl).firstOrNull()?.artist?.normalizedArtistSortKey().orEmpty()
            }.thenBy { it.name.normalizedSortKey() },
        )
    }
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

@Immutable
data class UserPlaylist(
    val id: String,
    val name: String,
    val trackUris: List<String>,
    val isReadOnly: Boolean = false,
)

private fun expandEqPreset(values: List<Int>): List<Int> {
    if (values.size == 11) return values
    if (values.isEmpty()) return List(11) { 0 }
    val sourceHz = floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val targetHz = floatArrayOf(32f, 46f, 64f, 128f, 256f, 512f, 1000f, 2000f, 4000f, 8000f, 16000f)
    return targetHz.map { target ->
        if (target <= sourceHz.first()) return@map values.firstOrNull() ?: 0
        if (target >= sourceHz.last()) return@map values.lastOrNull() ?: 0
        var upper = 1
        while (upper < sourceHz.size && sourceHz[upper] < target) upper++
        val lower = upper - 1
        val t = ln(target / sourceHz[lower]) / ln(sourceHz[upper] / sourceHz[lower])
        val low = values.getOrElse(lower) { 0 }
        val high = values.getOrElse(upper) { 0 }
        (low + (high - low) * t).roundToInt()
    }
}

enum class AudioFxPreset(
    val title: String,
    val gainDb: Float,
    val bassBoostDb: Float,
    val eqOffsetsMb: List<Int>,
) {
    ACOUSTIC("Acoustic", -3f, 7.5f, expandEqPreset(listOf(500, 500, 400, 100, 200, 200, 300, 400, 300, 200))),
    CLASSICAL("Classical", -3f, 7.5f, expandEqPreset(listOf(400, 300, 200, 100, -200, -200, 0, 200, 300, 400))),
    DANCE("Dance", -5f, 7.5f, expandEqPreset(listOf(300, 600, 400, 0, 100, 300, 500, 400, 300, 0))),
    BASS_BOOST("Extreme BASS", -8f, 22.5f, expandEqPreset(listOf(2000, 1500, 900, 0, 200, -100, -600, -200, 0, 1400))),
    FLAT("Flat", 0f, 0f, List(11) { 0 }),
    HIP_HOP("Hip-Hop", -5f, 0f, expandEqPreset(listOf(500, 400, 100, 200, -200, -200, 100, -100, 200, 300))),
    POP("Pop", -5f, 0f, expandEqPreset(listOf(-200, -100, 0, 200, 400, 300, 200, 0, -100, -200))),
    ROCK("Rock", -5f, 8.7f, expandEqPreset(listOf(500, 400, 200, 200, 100, -100, -100, 200, 300, 500))),
    SPEAKER("Speaker", -3f, 0f, expandEqPreset(listOf(0, 0, 0, 0, 0, -300, -200, 100, 200, 300))),
    CUSTOM("Custom", 0f, 0f, List(11) { 0 });

    companion object {
        fun fromPersistedName(name: String?): AudioFxPreset = when (name?.trim()) {
            "ACOUSTIC_3D", "VOCAL" -> ACOUSTIC
            "CLASSICAL_3D" -> CLASSICAL
            "DANCE_3D" -> DANCE
            "EXTREME_BASS" -> BASS_BOOST
            "FLAT_STANDARD" -> FLAT
            "HIP_HOP_3D" -> HIP_HOP
            "POP_3D" -> POP
            "ROCK_3D", "STUDIO" -> ROCK
            else -> entries.firstOrNull { it.name == name?.trim() } ?: FLAT
        }
    }
}

enum class AudioFxReverbPreset(
    val title: String,
    val nativePreset: Short,
) {
    SMALL_ROOM("Intimate Studio", 1),
    MEDIUM_ROOM("Acoustic Wood", 2),
    LARGE_ROOM("Concert Stage", 3),
    MEDIUM_HALL("Cathedral Air", 4),
    LARGE_HALL("Cinematic Horizon", 5),
    PLATE("Velvet Bloom", 6),
}

enum class DspPlaybackTarget {
    STANDBY,
    AUDIO,
    VIDEO,
}

enum class VideoAspectRatio(val label: String) {
    ORIGINAL("Original"),
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop"),
    STRETCH("Stretch"),
}

enum class VideoOrientationMode(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
}

@Immutable
data class VideoVisualAdjustments(
    val brightness: Float = -1f, // -1f = system/auto, 0.05f..1.0f = manual window brightness
    val contrast: Float = 1.0f, // 0.5f..2.0f
    val saturation: Float = 1.0f, // 0.0f..2.0f
    val vibrance: Float = 0.0f, // -1.0f..1.0f
) {
    val hasDefaultColorShader: Boolean
        get() = kotlin.math.abs(contrast - 1.0f) < 0.01f &&
            kotlin.math.abs(saturation - 1.0f) < 0.01f &&
            kotlin.math.abs(vibrance) < 0.01f

    val isDefault: Boolean
        get() = brightness < 0f && hasDefaultColorShader
}

@Immutable
data class VideoSubtitleTrack(
    val uriString: String,
    val displayName: String,
    val enabled: Boolean = true,
)

@Immutable
data class AudioFxSettings(
    val equalizerEnabled: Boolean = true,
    val equalizerPreset: AudioFxPreset = AudioFxPreset.FLAT,
    val eqBandLevelsMb: List<Int> = List(11) { 0 },
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 0, // 0..1000 maps linearly to 0..20 dB
    val bassSubFrequencyEnabled: Boolean = true,
    val bassSubVolumeEnabled: Boolean = true,
    val bassSubFrequencyHz: Float = 32f,
    val trebleBoostEnabled: Boolean = false,
    val trebleBoostStrength: Int = 400,
    val stereoControlEnabled: Boolean = false,
    val stereoBalance: Float = 0f,
    val stereoVolumeScale: Float = 1.0f,
    val stereoMonoMode: Boolean = false,
    val reverbEnabled: Boolean = false,
    val reverbPreset: AudioFxReverbPreset = AudioFxReverbPreset.MEDIUM_ROOM,
    val reverbSendLevel: Float = 0.65f,
    val reverbDistancePercent: Float = 40f,
    val reverbSpreadPercent: Float = 70f,
    val reverbSpreadEnabled: Boolean = true,
    val inputGainDb: Float = -4f, // reference Gain control: -20..+20 dB, default -4 dB
) {
    val activeModuleCount: Int
        get() = listOf(
            equalizerEnabled,
            bassBoostEnabled,
            trebleBoostEnabled,
            stereoControlEnabled,
            reverbEnabled,
        ).count { it }
}

fun formatMediaDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatFileSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        sizeBytes >= gb -> String.format(Locale.US, "%.2f GB", sizeBytes / gb)
        sizeBytes >= mb -> String.format(Locale.US, "%.1f MB", sizeBytes / mb)
        sizeBytes >= kb -> String.format(Locale.US, "%.0f KB", sizeBytes / kb)
        else -> "$sizeBytes B"
    }
}

object MediaFormatCatalog {
    val SUPPORTED_AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3", "mp2", "mp1", "mpa", "m4a", "m4b", "m4p", "m4r", "mp4a",
        "aac", "adts", "flac", "wav", "wave", "ogg", "oga", "opus", "spx",
        "wma", "alac", "aiff", "aif", "aifc", "amr", "awb", "ac3", "ec3",
        "eac3", "dts", "dtshd", "mka", "weba", "caf", "au", "snd", "mid",
        "midi", "rmi", "kar", "ra", "ram", "ape", "wv", "tta", "mpc", "ofr",
        "dsf", "dff", "3ga", "pcm", "lpcm", "f4a",
    )

    val SUPPORTED_VIDEO_EXTENSIONS: Set<String> = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "qt", "flv", "f4v",
        "f4p", "wmv", "asf", "ts", "m2ts", "mts", "m2t", "trp", "3gp",
        "3g2", "3gpp", "mpg", "mpeg", "mpe", "m1v", "m2v", "mpv", "vob",
        "ogv", "ogm", "rm", "rmvb", "divx", "xvid", "mxf", "dv", "wtv",
        "dvr-ms", "hevc", "264", "265",
    )

    private val AUDIO_EXTENSION_LABELS: Map<String, String> = mapOf(
        "wave" to "WAV",
        "mp4a" to "M4A",
        "oga" to "OGG",
        "aif" to "AIFF",
        "aifc" to "AIFF",
        "mid" to "MIDI",
        "midi" to "MIDI",
        "rmi" to "MIDI",
        "kar" to "MIDI",
        "ec3" to "EAC3",
        "lpcm" to "PCM",
        "snd" to "AU",
    )

    private val VIDEO_EXTENSION_LABELS: Map<String, String> = mapOf(
        "qt" to "MOV",
        "m2t" to "TS",
        "3gpp" to "3GP",
        "mpe" to "MPEG",
    )

    private val AUDIO_MIME_LABELS: Map<String, String> = mapOf(
        "audio/mpeg" to "MP3",
        "audio/mp3" to "MP3",
        "audio/mpeg3" to "MP3",
        "audio/x-mpeg-3" to "MP3",
        "audio/mp2" to "MP2",
        "audio/mp4" to "M4A",
        "audio/m4a" to "M4A",
        "audio/x-m4a" to "M4A",
        "audio/mp4a-latm" to "AAC",
        "audio/aac" to "AAC",
        "audio/aac-adts" to "AAC",
        "audio/x-aac" to "AAC",
        "audio/flac" to "FLAC",
        "audio/x-flac" to "FLAC",
        "audio/wav" to "WAV",
        "audio/x-wav" to "WAV",
        "audio/vnd.wave" to "WAV",
        "audio/wave" to "WAV",
        "audio/ogg" to "OGG",
        "application/ogg" to "OGG",
        "audio/vorbis" to "OGG",
        "audio/opus" to "OPUS",
        "audio/x-opus+ogg" to "OPUS",
        "audio/alac" to "ALAC",
        "audio/x-alac" to "ALAC",
        "audio/ac3" to "AC3",
        "audio/eac3" to "EAC3",
        "audio/eac3-joc" to "EAC3",
        "audio/vnd.dts" to "DTS",
        "audio/vnd.dts.hd" to "DTS-HD",
        "audio/amr" to "AMR",
        "audio/amr-wb" to "AMR-WB",
        "audio/3gpp" to "3GP",
        "audio/3gpp2" to "3G2",
        "audio/x-ms-wma" to "WMA",
        "audio/x-matroska" to "MKA",
        "audio/matroska" to "MKA",
        "audio/webm" to "WEBM",
        "audio/aiff" to "AIFF",
        "audio/x-aiff" to "AIFF",
        "audio/midi" to "MIDI",
        "audio/x-midi" to "MIDI",
        "audio/raw" to "PCM",
        "audio/l16" to "PCM",
        "audio/x-ape" to "APE",
        "audio/x-wavpack" to "WV",
        "audio/x-caf" to "CAF",
        "audio/basic" to "AU",
        "audio/dsd" to "DSD",
        "audio/x-dsf" to "DSF",
    )

    private val VIDEO_MIME_LABELS: Map<String, String> = mapOf(
        "video/mp4" to "MP4",
        "video/mp4v-es" to "MP4",
        "video/x-m4v" to "M4V",
        "video/x-matroska" to "MKV",
        "video/matroska" to "MKV",
        "video/webm" to "WEBM",
        "video/avi" to "AVI",
        "video/x-msvideo" to "AVI",
        "video/msvideo" to "AVI",
        "video/quicktime" to "MOV",
        "video/x-flv" to "FLV",
        "video/flv" to "FLV",
        "video/x-f4v" to "F4V",
        "video/x-ms-wmv" to "WMV",
        "video/x-ms-asf" to "ASF",
        "video/mp2t" to "TS",
        "video/mp2p" to "MPEG",
        "video/mpeg" to "MPEG",
        "video/3gpp" to "3GP",
        "video/3gpp2" to "3G2",
        "video/ogg" to "OGV",
        "application/vnd.rn-realmedia" to "RM",
        "application/vnd.rn-realmedia-vbr" to "RMVB",
        "video/divx" to "DIVX",
        "video/xvid" to "XVID",
        "application/mxf" to "MXF",
        "video/dv" to "DV",
        "video/hevc" to "HEVC",
        "video/avc" to "H264",
        "video/x-vnd.on2.vp8" to "VP8",
        "video/x-vnd.on2.vp9" to "VP9",
        "video/av01" to "AV1",
    )

    fun extractExtension(fileNameOrUri: String?): String {
        if (fileNameOrUri.isNullOrBlank()) return ""
        val clean = fileNameOrUri
            .substringBefore('#')
            .substringBefore('?')
            .substringAfterLast('/')
        val dotIdx = clean.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx >= clean.lastIndex) return ""
        val ext = clean.substring(dotIdx + 1).trim().lowercase(Locale.ROOT)
        return ext.takeIf { candidate ->
            candidate.length in 2..6 && candidate.all { ch -> ch.isLetterOrDigit() || ch == '-' }
        }.orEmpty()
    }

    fun isSupportedAudioExtension(ext: String): Boolean =
        ext.lowercase(Locale.ROOT) in SUPPORTED_AUDIO_EXTENSIONS

    fun isSupportedVideoExtension(ext: String): Boolean =
        ext.lowercase(Locale.ROOT) in SUPPORTED_VIDEO_EXTENSIONS

    fun resolveAudioFormatLabel(fileName: String?, mimeType: String = ""): String {
        val ext = extractExtension(fileName)
        if (ext.isNotEmpty()) {
            return AUDIO_EXTENSION_LABELS[ext] ?: ext.uppercase(Locale.ROOT)
        }
        val normalizedMime = mimeType.trim().lowercase(Locale.ROOT)
        if (normalizedMime.isEmpty()) return ""
        AUDIO_MIME_LABELS[normalizedMime]?.let { return it }
        val subtype = normalizedMime.substringAfter('/', "").substringBefore(';').trim()
        return when {
            subtype.startsWith("x-") -> subtype.removePrefix("x-").uppercase(Locale.ROOT)
            subtype.isNotBlank() -> subtype.uppercase(Locale.ROOT)
            else -> ""
        }
    }

    fun resolveVideoFormatLabel(fileName: String?, mimeType: String = ""): String {
        val ext = extractExtension(fileName)
        if (ext.isNotEmpty()) {
            return VIDEO_EXTENSION_LABELS[ext] ?: ext.uppercase(Locale.ROOT)
        }
        val normalizedMime = mimeType.trim().lowercase(Locale.ROOT)
        if (normalizedMime.isEmpty()) return ""
        VIDEO_MIME_LABELS[normalizedMime]?.let { return it }
        val subtype = normalizedMime.substringAfter('/', "").substringBefore(';').trim()
        return when {
            subtype.startsWith("x-") -> subtype.removePrefix("x-").uppercase(Locale.ROOT)
            subtype.isNotBlank() -> subtype.uppercase(Locale.ROOT)
            else -> ""
        }
    }
}
