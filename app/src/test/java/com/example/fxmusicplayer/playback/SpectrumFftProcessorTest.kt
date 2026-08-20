package com.example.fxmusicplayer.playback

import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumFftProcessorTest {
    @Test
    fun `silence produces a finite empty spectrum`() {
        val frame = SpectrumFftProcessor().process(ByteArray(1_024), 48_000_000)

        assertTrue(frame.active)
        assertEquals(64, frame.bands.size)
        assertTrue(frame.bands.all { it == 0f })
        assertEquals(0f, frame.overall)
    }

    @Test
    fun `one kilohertz fft peak lands in its logarithmic frequency band`() {
        val fft = ByteArray(1_024)
        val bin = (1_000.0 * fft.size / 48_000.0).toInt()
        fft[bin * 2] = 120
        val frame = SpectrumFftProcessor().process(fft, 48_000_000)

        val strongestBand = frame.bands.indices.maxBy { frame.bands[it] }
        val expectedBand = (
            ln(1_000.0 / 45.0) / ln(18_000.0 / 45.0) * frame.bands.size
        ).toInt()
        assertTrue(strongestBand in (expectedBand - 1)..(expectedBand + 1))
        assertTrue(frame.mids > frame.bass)
        assertTrue(frame.mids > frame.treble)
    }

    @Test
    fun `attack is fast and release is gradual without leaving valid range`() {
        val processor = SpectrumFftProcessor()
        val loudFft = ByteArray(1_024).apply { this[42] = 127 }
        val attacked = processor.process(loudFft, 48_000_000)
        val released = processor.process(ByteArray(1_024), 48_000_000)

        assertTrue(attacked.bands.max() > 0.5f)
        assertTrue(released.bands.max() in 0f..attacked.bands.max())
        assertTrue(released.bands.all { it.isFinite() && it in 0f..1f })
    }

    @Test
    fun `invalid capture is reported instead of crashing`() {
        val frame = SpectrumFftProcessor().process(ByteArray(2), 0)

        assertTrue(!frame.active)
        assertTrue(frame.error?.isNotBlank() == true)
    }
}
