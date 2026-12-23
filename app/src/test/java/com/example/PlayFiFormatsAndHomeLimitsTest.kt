package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.MediaFormatCatalog
import com.example.core.playback.PlayFiAudioPlaybackHost
import com.example.feature.home.PlayFiLibraryViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayFiFormatsAndHomeLimitsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        PlayFiAudioPlaybackHost.clearForApplication(app)
        DynamicMediaStoreProvider.resetToDefaults()
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        PlayFiAudioPlaybackHost.clearForApplication(app)
        app.getSharedPreferences("playfi_media_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `format catalog recognizes comprehensive audio and video containers and mime types`() {
        val audioExpectations = listOf(
            Triple("track.mp3", null, "MP3"),
            Triple("master.flac", "audio/flac", "FLAC"),
            Triple("voice.opus", "audio/opus", "OPUS"),
            Triple("album.mka", "audio/x-matroska", "MKA"),
            Triple("studio.alac", null, "ALAC"),
            Triple("cinema.ac3", "audio/ac3", "AC3"),
            Triple("cinema.eac3", "audio/eac3", "EAC3"),
            Triple("surround.dts", "audio/vnd.dts", "DTS"),
            Triple("uncompressed.wav", "audio/wav", "WAV"),
            Triple("apple.aiff", "audio/aiff", "AIFF"),
            Triple("vorbis.ogg", "audio/ogg", "OGG"),
            Triple("windows.wma", "audio/x-ms-wma", "WMA"),
            Triple("monkey.ape", null, "APE"),
            Triple("wavpack.wv", null, "WV"),
            Triple("memo.amr", "audio/amr", "AMR"),
            Triple("score.mid", "audio/midi", "MIDI"),
            Triple("single.m4a", "audio/mp4", "M4A"),
            Triple("stream.aac", "audio/aac", "AAC"),
            Triple("noext", "audio/opus", "OPUS"),
        )
        audioExpectations.forEach { (name, mime, expected) ->
            assertEquals(
                "Audio format mismatch for $name / $mime",
                expected,
                MediaFormatCatalog.resolveAudioFormatLabel(fileName = name, mimeType = mime.orEmpty()),
            )
        }

        val videoExpectations = listOf(
            Triple("clip.mp4", "video/mp4", "MP4"),
            Triple("movie.mkv", "video/x-matroska", "MKV"),
            Triple("stream.webm", "video/webm", "WEBM"),
            Triple("legacy.avi", "video/x-msvideo", "AVI"),
            Triple("camera.mov", "video/quicktime", "MOV"),
            Triple("flash.flv", "video/x-flv", "FLV"),
            Triple("windows.wmv", "video/x-ms-wmv", "WMV"),
            Triple("broadcast.ts", "video/mp2ts", "TS"),
            Triple("bluray.m2ts", null, "M2TS"),
            Triple("mobile.3gp", "video/3gpp", "3GP"),
            Triple("archive.mpg", "video/mpeg", "MPG"),
            Triple("archive.mpeg", "video/mpeg", "MPEG"),
            Triple("dvd.vob", null, "VOB"),
            Triple("theora.ogv", "video/ogg", "OGV"),
            Triple("real.rmvb", null, "RMVB"),
            Triple("master.mxf", null, "MXF"),
            Triple("noext", "video/x-matroska", "MKV"),
        )
        videoExpectations.forEach { (name, mime, expected) ->
            assertEquals(
                "Video format mismatch for $name / $mime",
                expected,
                MediaFormatCatalog.resolveVideoFormatLabel(fileName = name, mimeType = mime.orEmpty()),
            )
        }
    }

    @Test
    fun `repository indexes extended audio and video formats from MediaStore Files and deduplicates`() {
        Robolectric.setupContentProvider(ExtendedFilesMediaStoreProvider::class.java, MediaStore.AUTHORITY)
        val repository = DeviceMediaRepository(app)
        val (videos, audios) = runBlocking { repository.loadDeviceMedia() }

        val videoLabels = videos.associate { it.title to it.formatLabel }
        assertEquals("MP4", videoLabels["Standard Clip"])
        assertEquals("MKV", videoLabels["Matroska Feature"])
        assertEquals("AVI", videoLabels["Vintage Avi"])
        // Duplicate entry in MediaStore.Files must not duplicate Standard Clip
        assertEquals(3, videos.size)

        val audioLabels = audios.associate { it.title to it.formatLabel }
        assertEquals("MP3", audioLabels["Standard Song"])
        assertEquals("FLAC", audioLabels["Lossless Master"])
        assertEquals("OPUS", audioLabels["Opus Podcast"])
        assertEquals("MKA", audioLabels["Matroska Audio"])
        assertEquals(4, audios.size)
    }

    @Test
    fun `home caps recent videos and audios at 12 with Show All routing to recent library and shows formats`() {
        Robolectric.setupContentProvider(DynamicMediaStoreProvider::class.java, MediaStore.AUTHORITY)

        // Default has 4 videos (1 featured + 3 recent). Add 12 more videos => 16 total (1 featured + 15 recent > 12 cap).
        for (i in 1..12) {
            DynamicMediaStoreProvider.addExtraVideo(
                id = 500L + i,
                title = "Extra Video $i",
                dateModified = 1_600_000_000L + i,
            )
        }
        // Default has 6 audios (1 featured + 5 recent). Add 10 more audios => 16 total (1 featured + 15 recent > 11 cap).
        for (i in 1..10) {
            DynamicMediaStoreProvider.addExtraAudio(
                id = 600L + i,
                title = "Extra Audio $i",
                artist = "Format Artist $i",
                album = "Format Album $i",
                dateModified = 1_600_000_000L + i,
            )
        }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.use {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodesWithTag("featured_video_card").fetchSemanticsNodes().isNotEmpty()
            }
            lateinit var vm: PlayFiLibraryViewModel
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity)[PlayFiLibraryViewModel::class.java]
                vm.refreshLibrary()
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                shadowOf(Looper.getMainLooper()).idle()
                vm.uiState.value.hasLoadedOnce &&
                    vm.uiState.value.allVideos.size == 16 &&
                    vm.uiState.value.allAudios.size == 16
            }
            composeRule.waitForIdle()

            // Video format MP4 is visible on Home (Continue Watching & Recent Videos)
            composeRule.onAllNodesWithText("MP4").onFirst().assertIsDisplayed()

            // Scroll through Recent Videos to the Show All button
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("recent_videos_show_all"))
            composeRule.onNodeWithTag("recent_videos_show_all").assertIsDisplayed()
            assertEquals(15, vm.uiState.value.recentVideos.size)
            // Recent videos displayed on Home are strictly capped at 12 (the oldest Extra Video 1..3 are excluded)
            composeRule.onAllNodesWithText("Extra Video 1").assertCountEquals(0)
            composeRule.onAllNodesWithText("Extra Video 2").assertCountEquals(0)
            composeRule.onAllNodesWithText("Extra Video 3").assertCountEquals(0)

            // Scroll to Recent Audios Show All button
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("recent_audios_show_all"))
            composeRule.onNodeWithTag("recent_audios_show_all").assertIsDisplayed()
            assertEquals(15, vm.uiState.value.recentAudios.size)
            // Recent audios displayed on Home are strictly capped at 12 (1 lead + 11 compact; Extra Audio 1..4 excluded)
            composeRule.onAllNodesWithText("Extra Audio 1").assertCountEquals(0)
            composeRule.onAllNodesWithText("Extra Audio 4").assertCountEquals(0)

            // Audio format MP3 is visible on Home
            composeRule.onAllNodesWithText("MP3").onFirst().assertIsDisplayed()

            // Click Show All on Recent Audios -> opens Audio Library on Recent category
            composeRule.onNodeWithTag("recent_audios_show_all").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_audio").assertIsSelected()
            composeRule.onNodeWithTag("audio_cat_recent_audios").assertIsSelected()

            // Return to Home and click Show All on Recent Videos -> opens Video Library on Recent category
            composeRule.onNodeWithTag("bottom_nav_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_scroll_list")
                .performScrollToNode(hasTestTag("recent_videos_show_all"))
            composeRule.onNodeWithTag("recent_videos_show_all").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bottom_nav_video").assertIsSelected()
            composeRule.onNodeWithTag("video_cat_recent_videos").assertIsSelected()

            // Open Audio Player and verify format is shown in meta area and Track Details sheet
            composeRule.onNodeWithTag("bottom_nav_audio_player").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_queue_meta").assertIsDisplayed()
            val metaTextNodes = composeRule.onAllNodesWithText("MP3", substring = true).fetchSemanticsNodes()
            assertTrue("Expected format label MP3 in audio player meta area", metaTextNodes.isNotEmpty())

            composeRule.onNodeWithTag("audio_player_more_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("audio_player_more_sheet").assertIsDisplayed()
            composeRule.onNodeWithText(app.getString(R.string.player_detail_format)).assertIsDisplayed()
            composeRule.onAllNodesWithText("MP3").onFirst().assertIsDisplayed()
        }
    }
}

class ExtendedFilesMediaStoreProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    @Suppress("DEPRECATION")
    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val path = uri.toString()
        return when {
            path.contains("/video/") -> MatrixCursor(
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.TITLE,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED,
                    MediaStore.Video.Media.RELATIVE_PATH,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Video.Media.VOLUME_NAME,
                ),
            ).apply {
                addRow(
                    arrayOf<Any>(
                        1L,
                        "Standard Clip",
                        "standard_clip.mp4",
                        "video/mp4",
                        60_000L,
                        1920,
                        1080,
                        12_000_000L,
                        1_700_000_100L,
                        "Movies",
                        "Movies",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
            }

            path.contains("/audio/") -> MatrixCursor(
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.MIME_TYPE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATE_MODIFIED,
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Audio.Media.VOLUME_NAME,
                ),
            ).apply {
                addRow(
                    arrayOf<Any>(
                        10L,
                        "Standard Song",
                        "standard_song.mp3",
                        "audio/mpeg",
                        "Studio One",
                        "Singles",
                        180_000L,
                        1_700_000_100L,
                        "Music",
                        "Music",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
            }

            path.contains("/file") -> MatrixCursor(
                arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.MediaColumns.TITLE,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.DURATION,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
                    MediaStore.MediaColumns.VOLUME_NAME,
                ),
            ).apply {
                // Duplicate standard clip & song (should deduplicate cleanly)
                addRow(
                    arrayOf<Any>(
                        1L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO,
                        "Standard Clip",
                        "standard_clip.mp4",
                        "video/mp4",
                        60_000L,
                        1920,
                        1080,
                        12_000_000L,
                        1_700_000_100L,
                        "Movies",
                        "Movies",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
                // Supplementary MKV & AVI videos categorized as NONE in MediaStore.Files
                addRow(
                    arrayOf<Any>(
                        101L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE,
                        "Matroska Feature",
                        "feature_film.mkv",
                        "video/x-matroska",
                        240_000L,
                        1920,
                        1080,
                        95_000_000L,
                        1_700_000_200L,
                        "Movies/MKV",
                        "MKV",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
                addRow(
                    arrayOf<Any>(
                        102L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE,
                        "Vintage Avi",
                        "vintage_reel.avi",
                        "video/x-msvideo",
                        90_000L,
                        1280,
                        720,
                        25_000_000L,
                        1_700_000_150L,
                        "Movies/Archive",
                        "Archive",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
                // Supplementary FLAC, OPUS, MKA audio files
                addRow(
                    arrayOf<Any>(
                        201L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO,
                        "Lossless Master",
                        "lossless_master.flac",
                        "audio/flac",
                        210_000L,
                        0,
                        0,
                        32_000_000L,
                        1_700_000_300L,
                        "Music/HiRes",
                        "HiRes",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
                addRow(
                    arrayOf<Any>(
                        202L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE,
                        "Opus Podcast",
                        "opus_episode.opus",
                        "audio/opus",
                        600_000L,
                        0,
                        0,
                        8_000_000L,
                        1_700_000_250L,
                        "Podcasts",
                        "Podcasts",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
                addRow(
                    arrayOf<Any>(
                        203L,
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE,
                        "Matroska Audio",
                        "concert.mka",
                        "audio/x-matroska",
                        300_000L,
                        0,
                        0,
                        18_000_000L,
                        1_700_000_200L,
                        "Music/Concerts",
                        "Concerts",
                        MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    ),
                )
            }

            else -> null
        }
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
