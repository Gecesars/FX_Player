package com.example.fxmusicplayer.intelligence.semantic

import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import com.example.fxmusicplayer.intelligence.analysisFixture
import com.example.fxmusicplayer.intelligence.recommendation.RecommendationCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSemanticSearchTest {
    private val tracks = listOf(
        RecommendationCandidate("rock80", "Tempo Perdido", "Legião Urbana", "Dois", "Rock", 1986),
        RecommendationCandidate("pop20", "Nova", "Artista", "Álbum", "Pop", 2022),
    )

    @Test
    fun understandsDecadeGenreAndCalmIntentOffline() {
        val result = LocalSemanticSearch.search(
            "rock dos anos 80 tranquilo",
            tracks,
            analyses = mapOf(
                "rock80" to analysisFixture("rock80", genre = "Rock", year = 1986, energy = 0.25),
                "pop20" to analysisFixture("pop20", genre = "Pop", year = 2022, energy = 0.8),
            ),
            preferences = emptyMap(),
            favoriteKeys = emptySet(),
            currentTrackKey = null,
        )

        assertEquals(listOf("rock80"), result.map { it.trackKey })
        assertTrue(result.first().explanation.contains("energia baixa"))
    }

    @Test
    fun favoriteFilterDoesNotNeedNetworkOrAnalysis() {
        val result = LocalSemanticSearch.search(
            "favoritas",
            tracks,
            analyses = emptyMap(),
            preferences = emptyMap(),
            favoriteKeys = setOf("pop20"),
            currentTrackKey = null,
        )
        assertEquals(listOf("pop20"), result.map { it.trackKey })
    }

    @Test
    fun duplicateCatalogRowsProduceOnlyOneStableResult() {
        val result = LocalSemanticSearch.search(
            "tempo",
            candidates = tracks + tracks.first(),
            analyses = emptyMap(),
            preferences = emptyMap(),
            favoriteKeys = emptySet(),
            currentTrackKey = null,
        )

        assertEquals(listOf("rock80"), result.map { it.trackKey })
    }

    @Test
    fun filtersByMeasuredBpmAndRecentHistory() {
        val now = 1_800_000_000_000L
        val result = LocalSemanticSearch.search(
            "tocadas recentemente com 120 bpm",
            tracks,
            analyses = mapOf(
                "rock80" to analysisFixture("rock80").copy(bpm = 119.0),
                "pop20" to analysisFixture("pop20").copy(bpm = 92.0),
            ),
            preferences = mapOf(
                "rock80" to preference("rock80", now - 3 * 86_400_000L),
                "pop20" to preference("pop20", now - 2 * 86_400_000L),
            ),
            favoriteKeys = emptySet(),
            currentTrackKey = null,
            now = now,
        )

        assertEquals(listOf("rock80"), result.map { it.trackKey })
        assertTrue(result.first().explanation.contains("119 BPM"))
    }

    private fun preference(trackKey: String, lastPlayedAt: Long) = TrackPreferenceEntity(
        trackKey = trackKey,
        playCount = 1,
        skipCount = 0,
        completionRate = 1.0,
        lastPlayedAt = lastPlayedAt,
        firstPlayedAt = lastPlayedAt,
        favoriteScore = 0.0,
        learnedAffinity = 0.5,
        updatedAt = lastPlayedAt,
    )
}
