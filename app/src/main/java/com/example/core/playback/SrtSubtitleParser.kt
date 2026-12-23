package com.example.core.playback

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable

@Immutable
data class SrtSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

object SrtSubtitleParser {

    private val TIME_LINE_REGEX = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""",
    )
    private val HTML_TAG_REGEX = Regex("<[^>]+>")

    fun parse(rawContent: String): List<SrtSubtitleCue> {
        if (rawContent.isBlank()) return emptyList()
        val normalized = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val blocks = normalized.split(Regex("\n\\s*\n"))
        val cues = mutableListOf<SrtSubtitleCue>()

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue

            val timeLineIndex = lines.indexOfFirst { TIME_LINE_REGEX.containsMatchIn(it) }
            if (timeLineIndex < 0) continue

            val match = TIME_LINE_REGEX.find(lines[timeLineIndex]) ?: continue
            val startMs = parseTimestampMs(
                hours = match.groupValues[1],
                minutes = match.groupValues[2],
                seconds = match.groupValues[3],
                millis = match.groupValues[4],
            )
            val endMs = parseTimestampMs(
                hours = match.groupValues[5],
                minutes = match.groupValues[6],
                seconds = match.groupValues[7],
                millis = match.groupValues[8],
            )
            if (endMs <= startMs) continue

            val textLines = lines.drop(timeLineIndex + 1)
                .map { HTML_TAG_REGEX.replace(it, "").trim() }
                .filter { it.isNotEmpty() }
            if (textLines.isEmpty()) continue

            cues += SrtSubtitleCue(
                startMs = startMs,
                endMs = endMs,
                text = textLines.joinToString("\n"),
            )
        }

        return cues.sortedBy { it.startMs }
    }

    fun loadFromUri(context: Context, uri: Uri): List<SrtSubtitleCue> = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            parse(reader.readText())
        }.orEmpty()
    }.getOrDefault(emptyList())

    fun findActiveText(cues: List<SrtSubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        val active = cues.filter { positionMs in it.startMs..it.endMs }
        if (active.isEmpty()) return null
        return active.joinToString("\n") { it.text }
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "subtitle.srt"
    }

    private fun parseTimestampMs(
        hours: String,
        minutes: String,
        seconds: String,
        millis: String,
    ): Long {
        val h = hours.toLongOrNull() ?: 0L
        val m = minutes.toLongOrNull() ?: 0L
        val s = seconds.toLongOrNull() ?: 0L
        val ms = millis.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + ms
    }
}
