package com.example.fxmusicplayer.intelligence.transition

import com.example.fxmusicplayer.intelligence.analysisFixture
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartTransitionPlannerTest {
    @Test
    fun sameAlbumPreservesGaplessWithoutTrimming() {
        val analysis = analysisFixture("a").copy(introSilenceMs = 2_000L, outroSilenceMs = 3_000L)
        val plan = SmartTransitionPlanner.plan(analysis, analysis.copy(trackKey = "b"), sameAlbum = true)
        assertEquals(0L, plan.skipIntroMs)
        assertEquals(0L, plan.advanceBeforeEndMs)
    }

    @Test
    fun equalPowerMidpointKeepsConstantPower() {
        val (outgoing, incoming) = SmartTransitionPlanner.equalPower(0.5)
        assertEquals(1.0 / sqrt(2.0), outgoing, 0.0001)
        assertEquals(1.0, outgoing * outgoing + incoming * incoming, 0.0001)
    }

    @Test
    fun measuredSilenceIsBounded() {
        val current = analysisFixture("a").copy(outroSilenceMs = 20_000L)
        val next = analysisFixture("b").copy(introSilenceMs = 12_000L)
        val plan = SmartTransitionPlanner.plan(current, next, sameAlbum = false)
        assertTrue(plan.skipIntroMs <= 8_000L)
        assertTrue(plan.advanceBeforeEndMs <= 8_000L)
    }
}
