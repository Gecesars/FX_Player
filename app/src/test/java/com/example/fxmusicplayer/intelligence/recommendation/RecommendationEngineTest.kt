package com.example.fxmusicplayer.intelligence.recommendation

import com.example.fxmusicplayer.intelligence.analysisFixture
import com.example.fxmusicplayer.intelligence.model.FxFlowMode
import com.example.fxmusicplayer.intelligence.preferenceFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {
    private val candidates = listOf(
        RecommendationCandidate("seed", "Seed", "Band A", "A", "Rock", 1990),
        RecommendationCandidate("similar", "Similar", "Band B", "B", "Rock", 1992),
        RecommendationCandidate("skipped", "Skipped", "Band C", "C", "Pop", 2020),
        RecommendationCandidate("old", "Old", "Band D", "D", "Rock", 1982),
    )
    private val analyses = mapOf(
        "seed" to analysisFixture("seed"),
        "similar" to analysisFixture("similar", energy = 0.62),
        "skipped" to analysisFixture("skipped", genre = "Pop", energy = 0.95),
        "old" to analysisFixture("old", year = 1982, energy = 0.4),
    )

    @Test
    fun flowDoesNotRepeatSeedAndPenalizesSkips() {
        val preferences = mapOf(
            "similar" to preferenceFixture("similar", affinity = 0.8),
            "skipped" to preferenceFixture("skipped", playCount = 5, skipCount = 5, affinity = 0.1),
        )
        val result = RecommendationEngine().buildFlow(
            FxFlowMode.ENERGY,
            candidates,
            "seed",
            analyses,
            preferences,
            recentTrackKeys = emptyList(),
            variety = 30,
            discovery = 30,
            allowArtistRepeat = false,
            now = 10_000L,
        )

        assertFalse(result.any { it.trackKey == "seed" })
        assertTrue(result.indexOfFirst { it.trackKey == "similar" } < result.indexOfFirst { it.trackKey == "skipped" })
    }

    @Test
    fun fixedCatalogProducesDeterministicOrder() {
        val engine = RecommendationEngine()
        val arguments = { engine.buildFlow(
            FxFlowMode.SURPRISE,
            candidates,
            "seed",
            analyses,
            emptyMap(),
            emptyList(),
            80,
            80,
            false,
            1_000L,
        ).map { it.trackKey } }

        assertEquals(arguments(), arguments())
    }
}
