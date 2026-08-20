package com.example.fxmusicplayer.audio.analysis.dsp

import java.security.MessageDigest
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SonicDnaResult(
    val sampleRate: Int,
    val channels: Int,
    val integratedLufs: Double?,
    val loudnessRangeLu: Double?,
    val truePeakDbtp: Double?,
    val rmsDbfs: Double?,
    val crestFactorDb: Double?,
    val bpm: Double?,
    val bpmConfidence: Double?,
    val musicalKey: String?,
    val keyConfidence: Double?,
    val bandEnergy: List<Double>,
    val spectralCentroid: Double?,
    val spectralRolloff: Double?,
    val spectralFlatness: Double?,
    val zeroCrossingRate: Double?,
    val introSilenceMs: Long,
    val outroSilenceMs: Long,
    val energyScore: Double?,
    val brightnessScore: Double?,
    val dynamicScore: Double?,
    val perceptualFingerprint: String,
    val measurementMethod: String,
)

class SonicDnaAnalyzer(
    private val sampleRate: Int,
    private val channels: Int,
) {
    init {
        require(sampleRate in 8_000..384_000) { "Unsupported sample rate: $sampleRate" }
        require(channels in 1..8) { "Unsupported channel count: $channels" }
    }

    private val kWeighting = Array(channels) { KWeightingFilter(sampleRate.toDouble()) }
    private val truePeak = Array(channels) { TruePeakEstimator() }
    private val hopFrames = max(1, sampleRate / 10)
    private val silenceFrameFrames = max(1, sampleRate / 20)
    private val loudnessHopEnergies = mutableListOf<Double>()
    private val silenceFrameDb = mutableListOf<Double>()
    private var currentHopEnergy = 0.0
    private var currentHopFrames = 0
    private var currentSilenceEnergy = 0.0
    private var currentSilenceFrames = 0
    private var totalSquare = 0.0
    private var totalSamples = 0L
    private var totalMonoSamples = 0L
    private var zeroCrossings = 0L
    private var previousMono = 0.0
    private var hasPreviousMono = false
    private var resampleAccumulator = 0
    private val spectrum = SpectrumAccumulator(ANALYSIS_SAMPLE_RATE)

    fun accept(interleavedSamples: FloatArray) {
        var offset = 0
        while (offset + channels <= interleavedSamples.size) {
            var mono = 0.0
            var weightedFrameEnergy = 0.0
            for (channel in 0 until channels) {
                val sample = interleavedSamples[offset + channel].toDouble()
                mono += sample
                totalSquare += sample * sample
                totalSamples++
                val weighted = kWeighting[channel].process(sample)
                val channelWeight = if (channel in 3..4 && channels >= 5) 1.41 else 1.0
                weightedFrameEnergy += channelWeight * weighted * weighted
                truePeak[channel].accept(sample)
            }
            mono /= channels.toDouble()
            currentHopEnergy += weightedFrameEnergy
            currentHopFrames++
            if (currentHopFrames >= hopFrames) flushLoudnessHop()

            currentSilenceEnergy += mono * mono
            currentSilenceFrames++
            if (currentSilenceFrames >= silenceFrameFrames) flushSilenceFrame()

            if (hasPreviousMono && (mono >= 0.0) != (previousMono >= 0.0)) zeroCrossings++
            previousMono = mono
            hasPreviousMono = true
            totalMonoSamples++

            resampleAccumulator += ANALYSIS_SAMPLE_RATE
            while (resampleAccumulator >= sampleRate) {
                spectrum.accept(mono)
                resampleAccumulator -= sampleRate
            }
            offset += channels
        }
    }

    fun finish(): SonicDnaResult {
        if (currentHopFrames > 0) flushLoudnessHop()
        if (currentSilenceFrames > 0) flushSilenceFrame()
        spectrum.finish()

        val integratedLufs = integratedLoudness(loudnessHopEnergies)
        val loudnessRange = loudnessRange(loudnessHopEnergies, integratedLufs)
        val rms = if (totalSamples == 0L) null else sqrt(totalSquare / totalSamples.toDouble())
        val rmsDb = rms?.takeIf { it > EPSILON }?.let(::amplitudeToDb)
        val peak = truePeak.maxOfOrNull(TruePeakEstimator::peak)?.takeIf { it > EPSILON }
        val peakDb = peak?.let(::amplitudeToDb)
        val crest = if (peakDb != null && rmsDb != null) peakDb - rmsDb else null
        val spectral = spectrum.result()
        val silenceThreshold = max(-60.0, (rmsDb ?: -60.0) - 35.0)
        val introFrames = silenceFrameDb.indexOfFirst { it > silenceThreshold }
            .let { if (it < 0) silenceFrameDb.size else it }
        val outroFrames = silenceFrameDb.indexOfLast { it > silenceThreshold }
            .let { if (it < 0) silenceFrameDb.size else silenceFrameDb.lastIndex - it }
        val zcr = if (totalMonoSamples <= 1L) null else {
            zeroCrossings.toDouble() / (totalMonoSamples - 1L).toDouble()
        }
        val energy = integratedLufs?.let { ((it + 35.0) / 25.0).coerceIn(0.0, 1.0) }
        val brightness = spectral.centroid?.let { (it / 6_000.0).coerceIn(0.0, 1.0) }
        val dynamic = crest?.let { (it / 20.0).coerceIn(0.0, 1.0) }

        return SonicDnaResult(
            sampleRate = sampleRate,
            channels = channels,
            integratedLufs = integratedLufs,
            loudnessRangeLu = loudnessRange,
            truePeakDbtp = peakDb,
            rmsDbfs = rmsDb,
            crestFactorDb = crest,
            bpm = spectral.bpm,
            bpmConfidence = spectral.bpmConfidence,
            musicalKey = spectral.key,
            keyConfidence = spectral.keyConfidence,
            bandEnergy = spectral.bandEnergy,
            spectralCentroid = spectral.centroid,
            spectralRolloff = spectral.rolloff,
            spectralFlatness = spectral.flatness,
            zeroCrossingRate = zcr,
            introSilenceMs = introFrames * SILENCE_FRAME_MS,
            outroSilenceMs = outroFrames * SILENCE_FRAME_MS,
            energyScore = energy,
            brightnessScore = brightness,
            dynamicScore = dynamic,
            perceptualFingerprint = spectral.fingerprint,
            measurementMethod = "ITU-R BS.1770 K-weighted gating; 4x windowed-sinc true peak; FFT/Hann v1",
        )
    }

    private fun flushLoudnessHop() {
        loudnessHopEnergies += currentHopEnergy / currentHopFrames.toDouble()
        currentHopEnergy = 0.0
        currentHopFrames = 0
    }

    private fun flushSilenceFrame() {
        val rms = sqrt(currentSilenceEnergy / currentSilenceFrames.toDouble())
        silenceFrameDb += if (rms <= EPSILON) -120.0 else amplitudeToDb(rms)
        currentSilenceEnergy = 0.0
        currentSilenceFrames = 0
    }

    private fun integratedLoudness(hops: List<Double>): Double? {
        val blocks = slidingEnergy(hops, 4, 1)
        if (blocks.isEmpty()) return null
        val aboveAbsolute = blocks.filter { energyToLufs(it) >= -70.0 }
        if (aboveAbsolute.isEmpty()) return null
        val preliminary = energyToLufs(aboveAbsolute.average())
        val relativeGate = preliminary - 10.0
        val gated = aboveAbsolute.filter { energyToLufs(it) >= relativeGate }
        return gated.takeIf(List<Double>::isNotEmpty)?.average()?.let(::energyToLufs)
    }

    private fun loudnessRange(hops: List<Double>, integrated: Double?): Double? {
        if (integrated == null) return null
        val shortTerm = slidingEnergy(hops, 30, 10)
            .map(::energyToLufs)
            .filter { it >= -70.0 && it >= integrated - 20.0 }
            .sorted()
        if (shortTerm.size < 2) return null
        return percentile(shortTerm, 0.95) - percentile(shortTerm, 0.10)
    }

    private fun slidingEnergy(values: List<Double>, window: Int, step: Int): List<Double> {
        if (values.size < window) return if (values.isEmpty()) emptyList() else listOf(values.average())
        val result = mutableListOf<Double>()
        var index = 0
        while (index + window <= values.size) {
            result += values.subList(index, index + window).average()
            index += step
        }
        return result
    }

    private fun percentile(sorted: List<Double>, fraction: Double): Double {
        val position = fraction.coerceIn(0.0, 1.0) * (sorted.size - 1)
        val lower = position.toInt()
        val upper = min(sorted.lastIndex, lower + 1)
        val blend = position - lower
        return sorted[lower] * (1.0 - blend) + sorted[upper] * blend
    }

    private fun energyToLufs(energy: Double): Double =
        if (energy <= EPSILON) -120.0 else -0.691 + 10.0 * log10(energy)

    private fun amplitudeToDb(amplitude: Double): Double = 20.0 * log10(amplitude)

    private companion object {
        const val ANALYSIS_SAMPLE_RATE = 24_000
        const val SILENCE_FRAME_MS = 50L
        const val EPSILON = 1e-12
    }
}

private data class SpectralResult(
    val bandEnergy: List<Double>,
    val centroid: Double?,
    val rolloff: Double?,
    val flatness: Double?,
    val bpm: Double?,
    val bpmConfidence: Double?,
    val key: String?,
    val keyConfidence: Double?,
    val fingerprint: String,
)

private class SpectrumAccumulator(private val sampleRate: Int) {
    private val window = DoubleArray(FFT_SIZE)
    private val hann = FastFourierTransform.hann(FFT_SIZE)
    private var windowCount = 0
    private var previousMagnitude: DoubleArray? = null
    private val bandTotals = DoubleArray(5)
    private val chroma = DoubleArray(12)
    private val onsetFlux = mutableListOf<Double>()
    private val peakTokens = mutableListOf<String>()
    private var centroidTotal = 0.0
    private var rolloffTotal = 0.0
    private var flatnessTotal = 0.0
    private var frames = 0

    fun accept(sample: Double) {
        window[windowCount++] = sample
        if (windowCount == FFT_SIZE) {
            processFrame()
            window.copyInto(window, 0, HOP_SIZE, FFT_SIZE)
            windowCount = FFT_SIZE - HOP_SIZE
        }
    }

    fun finish() = Unit

    fun result(): SpectralResult {
        val totalBandEnergy = bandTotals.sum()
        val normalizedBands = if (totalBandEnergy <= 0.0) {
            List(5) { 0.0 }
        } else {
            bandTotals.map { it / totalBandEnergy }
        }
        val rhythm = estimateBpm(onsetFlux, sampleRate.toDouble() / HOP_SIZE.toDouble())
        val tonal = estimateKey(chroma)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(peakTokens.take(2_000).joinToString("|").toByteArray())
            .joinToString("") { "%02x".format(it) }
        return SpectralResult(
            bandEnergy = normalizedBands,
            centroid = if (frames == 0) null else centroidTotal / frames,
            rolloff = if (frames == 0) null else rolloffTotal / frames,
            flatness = if (frames == 0) null else flatnessTotal / frames,
            bpm = rhythm.first,
            bpmConfidence = rhythm.second,
            key = tonal.first,
            keyConfidence = tonal.second,
            fingerprint = digest,
        )
    }

    private fun processFrame() {
        val transformed = DoubleArray(FFT_SIZE) { index -> window[index] * hann[index] }
        val power = FastFourierTransform.powerSpectrum(transformed)
        val magnitude = DoubleArray(power.size) { sqrt(power[it]) }
        val binHz = sampleRate.toDouble() / FFT_SIZE.toDouble()
        var magnitudeSum = 0.0
        var weightedFrequency = 0.0
        var totalPower = 0.0
        var logMagnitude = 0.0
        var usefulBins = 0
        for (bin in 1 until power.size) {
            val frequency = bin * binHz
            val band = when {
                frequency < 120.0 -> 0
                frequency < 500.0 -> 1
                frequency < 2_000.0 -> 2
                frequency < 6_000.0 -> 3
                else -> 4
            }
            bandTotals[band] += power[bin]
            magnitudeSum += magnitude[bin]
            weightedFrequency += frequency * magnitude[bin]
            totalPower += power[bin]
            logMagnitude += ln(magnitude[bin] + 1e-12)
            usefulBins++
            if (frequency in 40.0..5_000.0 && power[bin] > 0.0) {
                val midi = (69.0 + 12.0 * log2(frequency / 440.0)).roundToInt()
                chroma[((midi % 12) + 12) % 12] += sqrt(power[bin])
            }
        }
        centroidTotal += if (magnitudeSum > 0.0) weightedFrequency / magnitudeSum else 0.0
        var cumulative = 0.0
        val threshold = totalPower * 0.85
        var rolloff = 0.0
        for (bin in 1 until power.size) {
            cumulative += power[bin]
            if (cumulative >= threshold) {
                rolloff = bin * binHz
                break
            }
        }
        rolloffTotal += rolloff
        val arithmeticMean = if (usefulBins == 0) 0.0 else magnitudeSum / usefulBins
        val geometricMean = if (usefulBins == 0) 0.0 else exp(logMagnitude / usefulBins)
        flatnessTotal += if (arithmeticMean > 0.0) geometricMean / arithmeticMean else 0.0

        val previous = previousMagnitude
        val flux = if (previous == null) 0.0 else magnitude.indices.sumOf { index ->
            max(0.0, magnitude[index] - previous[index])
        } / (magnitudeSum + 1e-12)
        onsetFlux += flux
        previousMagnitude = magnitude

        magnitude.indices.asSequence()
            .filter { it > 2 }
            .sortedByDescending { power[it] }
            .take(3)
            .forEach { bin -> peakTokens += "${frames / 4}:$bin" }
        frames++
    }

    private fun estimateBpm(fluxValues: List<Double>, frameRate: Double): Pair<Double?, Double?> {
        if (fluxValues.size < 32) return null to null
        val mean = fluxValues.average()
        val centered = DoubleArray(fluxValues.size) { (fluxValues[it] - mean).coerceAtLeast(0.0) }
        val energy = centered.sumOf { it * it }
        if (energy <= 1e-12) return null to null
        var bestLag = 0
        var bestCorrelation = 0.0
        val minimumLag = (frameRate * 60.0 / 220.0).roundToInt().coerceAtLeast(1)
        val maximumLag = (frameRate * 60.0 / 55.0).roundToInt().coerceAtMost(centered.lastIndex)
        for (lag in minimumLag..maximumLag) {
            var correlation = 0.0
            for (index in lag until centered.size) {
                correlation += centered[index] * centered[index - lag]
            }
            correlation /= energy
            if (correlation > bestCorrelation) {
                bestCorrelation = correlation
                bestLag = lag
            }
        }
        val confidence = bestCorrelation.coerceIn(0.0, 1.0)
        val bestBpm = if (bestLag > 0) frameRate * 60.0 / bestLag.toDouble() else 0.0
        return bestBpm.takeIf { confidence >= 0.08 } to confidence
    }

    private fun estimateKey(values: DoubleArray): Pair<String?, Double?> {
        val total = values.sum()
        if (total <= 1e-9) return null to null
        val normalized = values.map { it / total }
        val major = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
        val minor = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)
        var bestScore = Double.NEGATIVE_INFINITY
        var secondScore = Double.NEGATIVE_INFINITY
        var bestLabel = ""
        val names = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
        for (root in 0 until 12) {
            for ((profile, mode) in listOf(major to "maior", minor to "menor")) {
                var score = 0.0
                for (pitch in 0 until 12) score += normalized[pitch] * profile[(pitch - root + 12) % 12]
                if (score > bestScore) {
                    secondScore = bestScore
                    bestScore = score
                    bestLabel = "${names[root]} $mode"
                } else if (score > secondScore) {
                    secondScore = score
                }
            }
        }
        val confidence = ((bestScore - secondScore) / abs(bestScore).coerceAtLeast(1e-9) * 5.0)
            .coerceIn(0.0, 1.0)
        return bestLabel.takeIf { confidence >= 0.08 } to confidence
    }

    private fun log2(value: Double): Double = ln(value) / ln(2.0)

    private companion object {
        const val FFT_SIZE = 2_048
        const val HOP_SIZE = 1_024
    }
}

private class KWeightingFilter(sampleRate: Double) {
    private val shelf = Biquad.highShelf(sampleRate, 1_681.974450955533, 3.999843853973347, 0.7071752369554196)
    private val highPass = Biquad.highPass(sampleRate, 38.13547087602444, 0.5003270373238773)

    fun process(sample: Double): Double = highPass.process(shelf.process(sample))
}

private class Biquad(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun process(input: Double): Double {
        val output = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = input
        y2 = y1
        y1 = output
        return output
    }

    companion object {
        fun highPass(sampleRate: Double, frequency: Double, q: Double): Biquad {
            val omega = 2.0 * PI * frequency / sampleRate
            val alpha = sin(omega) / (2.0 * q)
            val b0 = (1.0 + cos(omega)) / 2.0
            val b1 = -(1.0 + cos(omega))
            val b2 = b0
            val a0 = 1.0 + alpha
            return Biquad(b0 / a0, b1 / a0, b2 / a0, -2.0 * cos(omega) / a0, (1.0 - alpha) / a0)
        }

        fun highShelf(sampleRate: Double, frequency: Double, gainDb: Double, q: Double): Biquad {
            val amplitude = 10.0.pow(gainDb / 40.0)
            val omega = 2.0 * PI * frequency / sampleRate
            val alpha = sin(omega) / (2.0 * q)
            val beta = 2.0 * sqrt(amplitude) * alpha
            val cosine = cos(omega)
            val b0 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine + beta)
            val b1 = -2.0 * amplitude * ((amplitude - 1.0) + (amplitude + 1.0) * cosine)
            val b2 = amplitude * ((amplitude + 1.0) + (amplitude - 1.0) * cosine - beta)
            val a0 = (amplitude + 1.0) - (amplitude - 1.0) * cosine + beta
            val a1 = 2.0 * ((amplitude - 1.0) - (amplitude + 1.0) * cosine)
            val a2 = (amplitude + 1.0) - (amplitude - 1.0) * cosine - beta
            return Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
        }
    }
}

private class TruePeakEstimator {
    private val samples = ArrayDeque<Double>(8)
    var peak: Double = 0.0
        private set

    fun accept(sample: Double) {
        peak = max(peak, abs(sample))
        samples.addLast(sample)
        if (samples.size < 8) return
        val values = samples.toDoubleArray()
        for (phase in 1..3) {
            val position = 3.0 + phase / 4.0
            var interpolated = 0.0
            for (index in values.indices) {
                val distance = position - index.toDouble()
                interpolated += values[index] * lanczos(distance, 4.0)
            }
            peak = max(peak, abs(interpolated))
        }
        samples.removeFirst()
    }

    private fun lanczos(value: Double, radius: Double): Double {
        if (abs(value) < 1e-12) return 1.0
        if (abs(value) >= radius) return 0.0
        val first = sin(PI * value) / (PI * value)
        val second = sin(PI * value / radius) / (PI * value / radius)
        return first * second
    }
}
