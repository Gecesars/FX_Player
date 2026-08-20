package com.example.fxmusicplayer.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesMultipleTimestampFormatsAndFindsActiveLine() {
        val lines = LrcParser.parse(
            """
            [ar:Artista]
            [00:01.20]Primeiro verso
            [00:03:450][00:05.00]Refrão
            """.trimIndent(),
        )

        assertEquals(listOf(1_200L, 3_450L, 5_000L), lines.map { it.timestampMs })
        assertEquals(listOf("Primeiro verso", "Refrão", "Refrão"), lines.map { it.text })
        assertEquals(1, LrcParser.activeLineIndex(lines, 4_200L))
    }

    @Test
    fun appliesOffsetAndFallsBackToPlainLyrics() {
        val shifted = LrcParser.parse("[offset:-200]\n[00:01.00]Linha")
        assertEquals(800L, shifted.single().timestampMs)

        val plain = LrcParser.parse("", "Linha A\n\nLinha B")
        assertEquals(listOf("Linha A", "Linha B"), plain.map { it.text })
        assertTrue(plain.all { it.timestampMs == null })
        assertEquals(-1, LrcParser.activeLineIndex(plain, 9_000L))
    }

    @Test
    fun documentReportsSynchronizationOnlyForTimedLines() {
        val synced = LyricsEntityFixture(syncedLyrics = "[00:01.00]Olá").toDocument()
        val plain = LyricsEntityFixture(plainLyrics = "Olá").toDocument()
        assertTrue(synced.isSynchronized)
        assertFalse(plain.isSynchronized)
    }
}

private fun LyricsEntityFixture(
    plainLyrics: String = "",
    syncedLyrics: String = "",
) = LyricsEntity(
    trackKey = "track",
    title = "Título",
    artist = "Artista",
    album = "Álbum",
    durationMs = 100_000L,
    plainLyrics = plainLyrics,
    syncedLyrics = syncedLyrics,
    provider = "teste",
    sourceUrl = "",
    status = LyricsStatus.READY,
    instrumental = false,
    fetchedAt = 0L,
    retryAfter = 0L,
    lastError = "",
)
