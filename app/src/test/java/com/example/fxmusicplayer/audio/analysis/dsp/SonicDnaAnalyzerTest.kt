package com.example.fxmusicplayer.audio.analysis.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonicDnaAnalyzerTest {
    @Test
    fun oneKilohertzSineHasExpectedRmsAndMidSpectrum() {
        val analyzer = SonicDnaAnalyzer(SAMPLE_RATE, 2)
        feedStereo(analyzer, sine(seconds = 3, frequency = 1_000.0, amplitude = 0.5))

        val result = analyzer.finish()

        assertEquals(-9.03, result.rmsDbfs!!, 0.15)
        assertEquals(1_000.0, result.spectralCentroid!!, 180.0)
        assertTrue(result.bandEnergy[2] > result.bandEnergy[0])
        assertTrue(result.bandEnergy[2] > result.bandEnergy[4])
        assertTrue(result.truePeakDbtp!! < 0.0)
        assertTrue(result.perceptualFingerprint.length == 64)
    }

    @Test
    fun relativeSilenceDetectionFindsIntroAndOutro() {
        val analyzer = SonicDnaAnalyzer(SAMPLE_RATE, 1)
        val samples = FloatArray(SAMPLE_RATE * 7)
        val tone = sine(seconds = 2, frequency = 440.0, amplitude = 0.4)
        tone.copyInto(samples, destinationOffset = SAMPLE_RATE * 2)
        analyzer.accept(samples)

        val result = analyzer.finish()

        assertTrue(abs(result.introSilenceMs - 2_000L) <= 100L)
        assertTrue(abs(result.outroSilenceMs - 3_000L) <= 100L)
    }

    @Test
    fun clickTrackProducesTempoWithConfidence() {
        val analyzer = SonicDnaAnalyzer(SAMPLE_RATE, 1)
        val samples = FloatArray(SAMPLE_RATE * 12)
        val beatFrames = SAMPLE_RATE / 2
        for (start in samples.indices step beatFrames) {
            for (offset in 0 until 480) {
                if (start + offset < samples.size) {
                    samples[start + offset] = (0.8 * sin(2.0 * PI * 1_800.0 * offset / SAMPLE_RATE)).toFloat()
                }
            }
        }
        analyzer.accept(samples)

        val result = analyzer.finish()

        assertNotNull(result.bpm)
        assertTrue(
            "Expected 60/120 BPM, got ${result.bpm} at confidence ${result.bpmConfidence}",
            abs(result.bpm!! - 120.0) <= 3.0 || abs(result.bpm!! - 60.0) <= 3.0,
        )
        assertTrue(result.bpmConfidence!! >= 0.08)
    }

    private fun sine(seconds: Int, frequency: Double, amplitude: Double): FloatArray =
        FloatArray(SAMPLE_RATE * seconds) { frame ->
            (amplitude * sin(2.0 * PI * frequency * frame / SAMPLE_RATE)).toFloat()
        }

    private fun feedStereo(analyzer: SonicDnaAnalyzer, mono: FloatArray) {
        val stereo = FloatArray(mono.size * 2)
        mono.indices.forEach { index ->
            stereo[index * 2] = mono[index]
            stereo[index * 2 + 1] = mono[index]
        }
        stereo.asList().chunked(4_096).forEach { chunk -> analyzer.accept(chunk.toFloatArray()) }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
    }
}
