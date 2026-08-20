package com.example.fxmusicplayer.data.lyrics

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val plainLyrics: String,
    val syncedLyrics: String,
    val provider: String,
    val sourceUrl: String,
    val status: String,
    val instrumental: Boolean,
    val fetchedAt: Long,
    val retryAfter: Long,
    val lastError: String,
)

data class LyricsLine(
    val timestampMs: Long?,
    val text: String,
)

data class LyricsDocument(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val lines: List<LyricsLine>,
    val plainLyrics: String,
    val syncedLyrics: String,
    val provider: String,
    val sourceUrl: String,
    val status: String,
    val instrumental: Boolean,
    val fetchedAt: Long,
    val lastError: String,
) {
    val isSynchronized: Boolean get() = lines.any { it.timestampMs != null }
    val hasLyrics: Boolean get() = lines.any { it.text.isNotBlank() }
}

object LrcParser {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offset = Regex("^\\[offset:([+-]?\\d+)]$", RegexOption.IGNORE_CASE)
    private val metadata = Regex("^\\[(ar|al|ti|au|by|re|ve|length):.*]$", RegexOption.IGNORE_CASE)

    fun parse(syncedLyrics: String, plainLyrics: String = ""): List<LyricsLine> {
        var offsetMs = 0L
        val timed = mutableListOf<LyricsLine>()
        syncedLyrics.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd()
            offset.matchEntire(line.trim())?.groupValues?.getOrNull(1)?.toLongOrNull()?.let {
                offsetMs = it
                return@forEach
            }
            if (metadata.matches(line.trim())) return@forEach
            val matches = timestamp.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = timestamp.replace(line, "").trim()
            matches.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fraction = match.groupValues[3]
                val fractionMs = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100L
                    2 -> fraction.toLong() * 10L
                    else -> fraction.take(3).padEnd(3, '0').toLong()
                }
                timed += LyricsLine(
                    timestampMs = (minutes * 60_000L + seconds * 1_000L + fractionMs + offsetMs)
                        .coerceAtLeast(0L),
                    text = text,
                )
            }
        }
        if (timed.isNotEmpty()) {
            return timed.sortedBy { it.timestampMs }.distinctBy { it.timestampMs to it.text }
        }
        val source = plainLyrics.ifBlank { syncedLyrics }
        return source.lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .map { LyricsLine(timestampMs = null, text = it) }
            .toList()
    }

    fun activeLineIndex(lines: List<LyricsLine>, positionMs: Long): Int {
        if (lines.none { it.timestampMs != null }) return -1
        return lines.indexOfLast { line ->
            line.timestampMs?.let { it <= positionMs.coerceAtLeast(0L) } == true
        }
    }
}

internal fun LyricsEntity.toDocument(): LyricsDocument = LyricsDocument(
    trackKey = trackKey,
    title = title,
    artist = artist,
    album = album,
    lines = LrcParser.parse(syncedLyrics, plainLyrics),
    plainLyrics = plainLyrics,
    syncedLyrics = syncedLyrics,
    provider = provider,
    sourceUrl = sourceUrl,
    status = status,
    instrumental = instrumental,
    fetchedAt = fetchedAt,
    lastError = lastError,
)

object LyricsStatus {
    const val LOADING = "LOADING"
    const val READY = "READY"
    const val INSTRUMENTAL = "INSTRUMENTAL"
    const val NOT_FOUND = "NOT_FOUND"
    const val ERROR = "ERROR"
}
