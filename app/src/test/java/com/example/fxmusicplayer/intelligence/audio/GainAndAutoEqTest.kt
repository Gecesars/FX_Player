package com.example.fxmusicplayer.intelligence.audio

import com.example.fxmusicplayer.intelligence.model.SmartGainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GainAndAutoEqTest {
    @Test
    fun smartGainNeverExceedsPeakHeadroomAfterEqAndPreamp() {
        val decision = GainSafetyCalculator.calculate(
            mode = SmartGainMode.MAX_SAFE,
            integratedLufs = -24.0,
            truePeakDbtp = -2.0,
            maximumEqBoostDb = 4.0,
            userPreampDb = 2.0,
        )

        assertTrue(decision.finalSafeGainDb <= decision.peakLimitedGainDb)
        assertEquals(-5.75, decision.finalSafeGainDb, 0.001)
    }

    @Test
    fun quietTrackWithHeadroomGetsPositiveGain() {
        val decision = GainSafetyCalculator.calculate(
            SmartGainMode.NORMAL,
            integratedLufs = -22.0,
            truePeakDbtp = -10.0,
            maximumEqBoostDb = 1.0,
            userPreampDb = 0.0,
        )

        assertEquals(6.0, decision.finalSafeGainDb, 0.001)
    }

    @Test
    fun autoEqIsModerateAndStrengthIsLinear() {
        val decision = AutoEqEngine.suggest(listOf(0.55, 0.20, 0.12, 0.08, 0.05))
        assertTrue(decision.bandCorrectionsDb.all { it in -4f..4f })
        val half = AutoEqEngine.applyStrength(decision.bandCorrectionsDb, 50)
        decision.bandCorrectionsDb.indices.forEach { index ->
            assertEquals(decision.bandCorrectionsDb[index] / 2f, half[index], 0.001f)
        }
    }
}
