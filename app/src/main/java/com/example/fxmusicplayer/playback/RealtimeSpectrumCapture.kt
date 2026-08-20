package com.example.fxmusicplayer.playback

import android.media.audiofx.Visualizer
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

data class SpectrumFrame(
    val bands: List<Float> = List(DEFAULT_BAND_COUNT) { 0f },
    val bass: Float = 0f,
    val mids: Float = 0f,
    val treble: Float = 0f,
    val overall: Float = 0f,
    val samplingRateHz: Int = 0,
    val captureSize: Int = 0,
    val active: Boolean = false,
    val error: String? = null,
    val capturedAtNanos: Long = 0L,
) {
    companion object {
        const val DEFAULT_BAND_COUNT = 64
    }
}

internal class SpectrumFftProcessor(
    private val bandCount: Int = SpectrumFrame.DEFAULT_BAND_COUNT,
    private val minimumFrequencyHz: Double = 45.0,
    private val maximumFrequencyHz: Double = 18_000.0,
) {
    private val smoothed = FloatArray(bandCount)

    @Synchronized
    fun process(fft: ByteArray, samplingRateMilliHz: Int): SpectrumFrame {
        if (fft.size < 4 || samplingRateMilliHz <= 0) {
            return SpectrumFrame(error = "A captura FFT retornou dados inválidos")
        }
        val samplingRateHz = samplingRateMilliHz / 1_000.0
        val highestFrequency = min(maximumFrequencyHz, samplingRateHz / 2.0)
        if (highestFrequency <= minimumFrequencyHz) {
            return SpectrumFrame(error = "A taxa de amostragem do visualizador é incompatível")
        }

        val levels = FloatArray(bandCount)
        val logRange = ln(highestFrequency / minimumFrequencyHz)
        val binCount = fft.size / 2
        for (bin in 1 until binCount) {
            val frequency = bin * samplingRateHz / fft.size
            if (frequency < minimumFrequencyHz || frequency > highestFrequency) continue
            val realIndex = bin * 2
            val imaginaryIndex = realIndex + 1
            if (imaginaryIndex >= fft.size) break
            val real = fft[realIndex].toInt().toDouble()
            val imaginary = fft[imaginaryIndex].toInt().toDouble()
            val magnitude = hypot(real, imaginary)
            val db = 20.0 * log10(max(magnitude / MAXIMUM_FFT_MAGNITUDE, MINIMUM_LINEAR_LEVEL))
            val normalized = ((db - DB_FLOOR) / -DB_FLOOR).toFloat().coerceIn(0f, 1f)
            val band = (
                ln(frequency / minimumFrequencyHz) / logRange * bandCount
            ).toInt().coerceIn(0, bandCount - 1)
            levels[band] = max(levels[band], normalized)
        }

        fillSparseBands(levels)
        for (index in levels.indices) {
            val target = levels[index].let { if (it < NOISE_GATE) 0f else it }
            val coefficient = if (target >= smoothed[index]) ATTACK else RELEASE
            smoothed[index] += (target - smoothed[index]) * coefficient
            if (smoothed[index] < MINIMUM_VISIBLE_LEVEL) smoothed[index] = 0f
        }
        val bands = smoothed.map { it.coerceIn(0f, 1f) }
        return SpectrumFrame(
            bands = bands,
            bass = energyForRange(bands, samplingRateHz, highestFrequency, 45.0, 250.0),
            mids = energyForRange(bands, samplingRateHz, highestFrequency, 250.0, 4_000.0),
            treble = energyForRange(bands, samplingRateHz, highestFrequency, 4_000.0, highestFrequency),
            overall = bands.average().toFloat().coerceIn(0f, 1f),
            samplingRateHz = samplingRateHz.toInt(),
            captureSize = fft.size,
            active = true,
            capturedAtNanos = System.nanoTime(),
        )
    }

    @Synchronized
    fun reset() {
        smoothed.fill(0f)
    }

    private fun fillSparseBands(levels: FloatArray) {
        for (index in levels.indices) {
            if (levels[index] > 0f) continue
            val left = levels.getOrElse(index - 1) { 0f }
            val right = levels.getOrElse(index + 1) { 0f }
            levels[index] = max(left, right) * INTERPOLATION_DECAY
        }
    }

    private fun energyForRange(
        bands: List<Float>,
        samplingRateHz: Double,
        highestFrequency: Double,
        startHz: Double,
        endHz: Double,
    ): Float {
        if (bands.isEmpty()) return 0f
        val effectiveHigh = min(highestFrequency, samplingRateHz / 2.0)
        val logRange = ln(effectiveHigh / minimumFrequencyHz)
        val selected = bands.filterIndexed { index, _ ->
            val center = minimumFrequencyHz *
                kotlin.math.exp((index + 0.5) / bands.size * logRange)
            center >= startHz && center < endHz
        }
        if (selected.isEmpty()) return 0f
        return selected.average().toFloat().coerceIn(0f, 1f)
    }

    private companion object {
        const val MAXIMUM_FFT_MAGNITUDE = 181.0
        const val MINIMUM_LINEAR_LEVEL = 0.0001
        const val DB_FLOOR = -54.0
        const val ATTACK = 0.68f
        const val RELEASE = 0.18f
        const val NOISE_GATE = 0.035f
        const val MINIMUM_VISIBLE_LEVEL = 0.006f
        const val INTERPOLATION_DECAY = 0.72f
    }
}

internal class RealtimeSpectrumCapture(
    private val onFrame: (SpectrumFrame) -> Unit,
) {
    private val processor = SpectrumFftProcessor()
    private var visualizer: Visualizer? = null

    fun start(audioSessionId: Int): Result<Unit> = runCatching {
        require(audioSessionId > 0) { "A sessão de áudio ainda não está disponível" }
        stop()
        val instance = Visualizer(audioSessionId)
        try {
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = min(TARGET_CAPTURE_SIZE, range.last()).coerceAtLeast(range.first())
            instance.captureSize = captureSize
            instance.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
            val listenerResult = instance.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer,
                        waveform: ByteArray,
                        samplingRate: Int,
                    ) = Unit

                    override fun onFftDataCapture(
                        visualizer: Visualizer,
                        fft: ByteArray,
                        samplingRate: Int,
                    ) {
                        onFrame(processor.process(fft, samplingRate))
                    }
                },
                Visualizer.getMaxCaptureRate(),
                false,
                true,
            )
            check(listenerResult == Visualizer.SUCCESS) {
                "O dispositivo recusou a captura do espectro ($listenerResult)"
            }
            instance.enabled = true
            visualizer = instance
            onFrame(
                SpectrumFrame(
                    active = true,
                    samplingRateHz = instance.samplingRate / 1_000,
                    captureSize = captureSize,
                ),
            )
        } catch (error: Throwable) {
            runCatching { instance.release() }
            throw error
        }
    }

    fun stop() {
        val current = visualizer
        visualizer = null
        runCatching { current?.enabled = false }
        runCatching { current?.setDataCaptureListener(null, 0, false, false) }
        runCatching { current?.release() }
        processor.reset()
    }

    private companion object {
        const val TARGET_CAPTURE_SIZE = 1_024
    }
}
