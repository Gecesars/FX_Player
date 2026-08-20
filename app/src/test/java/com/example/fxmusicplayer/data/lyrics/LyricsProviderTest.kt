package com.example.fxmusicplayer.data.lyrics

import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsProviderTest {
    @Test
    fun matchingAcceptsAccentsAndSmallDurationDifference() {
        val candidate = LyricsCandidate(
            id = 1,
            title = "Será",
            artist = "Legião Urbana",
            album = "Legião Urbana",
            durationSeconds = 150L,
            plainLyrics = "texto",
            syncedLyrics = "",
            instrumental = false,
        )
        assertTrue(LrclibProvider.candidateScore("Sera", "Legiao Urbana", 152_000L, candidate) > 0.85)
    }

    @Test
    fun matchingRejectsDifferentSongOrArtist() {
        val candidate = LyricsCandidate(
            id = 2,
            title = "Faroeste Caboclo",
            artist = "Legião Urbana",
            album = "Que País É Este",
            durationSeconds = 540L,
            plainLyrics = "texto",
            syncedLyrics = "",
            instrumental = false,
        )
        assertTrue(LrclibProvider.candidateScore("Tempo Perdido", "Capital Inicial", 300_000L, candidate) == 0.0)
    }
}
