package com.example.fxmusicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioEffectSettingsTest {
    @Test
    fun normalizationClampsUnsafeOrInvalidValues() {
        val normalized = AudioEffectSettings(
            bandLevelsDb = listOf(-50f, 50f),
            bassStrength = 5_000,
            preampDb = 40f,
            preset = "invalid",
        ).normalized()

        assertEquals(listOf(-12f, 12f, 0f, 0f, 0f), normalized.bandLevelsDb)
        assertEquals(1_000, normalized.bassStrength)
        assertEquals(12f, normalized.preampDb)
        assertEquals(EqualizerPreset.CUSTOM.name, normalized.preset)
    }

    @Test
    fun bassAndTreblePresetsAffectTheExpectedEndsOfTheSpectrum() {
        val bass = EqualizerPreset.BASS.applyTo(AudioEffectSettings())
        val treble = EqualizerPreset.TREBLE.applyTo(AudioEffectSettings())

        assertTrue(bass.bandLevelsDb.first() > bass.bandLevelsDb.last())
        assertTrue(bass.bassStrength > 0)
        assertTrue(treble.bandLevelsDb.last() > treble.bandLevelsDb.first())
        assertEquals(0, treble.bassStrength)
    }

    @Test
    fun curveUsesExactControlPointsAndInterpolatesHardwareBands() {
        val levels = listOf(-4f, -2f, 0f, 4f, 8f)

        assertEquals(-4f, AudioCurve.interpolateDb(60, levels), 0.001f)
        assertEquals(0f, AudioCurve.interpolateDb(910, levels), 0.001f)
        assertEquals(8f, AudioCurve.interpolateDb(14_000, levels), 0.001f)
        val interpolated = AudioCurve.interpolateDb(1_800, levels)
        assertTrue(interpolated > 0f && interpolated < 4f)
    }
}
