package com.example.fxmusicplayer.audio.analysis.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object FastFourierTransform {
    fun powerSpectrum(samples: DoubleArray): DoubleArray {
        require(samples.size > 1 && samples.size and (samples.size - 1) == 0) {
            "FFT size must be a power of two"
        }
        val size = samples.size
        val real = samples.copyOf()
        val imaginary = DoubleArray(size)
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val realValue = real[i]
                real[i] = real[j]
                real[j] = realValue
                val imaginaryValue = imaginary[i]
                imaginary[i] = imaginary[j]
                imaginary[j] = imaginaryValue
            }
        }

        var length = 2
        while (length <= size) {
            val angle = -2.0 * PI / length.toDouble()
            val rootReal = cos(angle)
            val rootImaginary = sin(angle)
            var offset = 0
            while (offset < size) {
                var weightReal = 1.0
                var weightImaginary = 0.0
                for (index in 0 until length / 2) {
                    val even = offset + index
                    val odd = even + length / 2
                    val oddReal = real[odd] * weightReal - imaginary[odd] * weightImaginary
                    val oddImaginary = real[odd] * weightImaginary + imaginary[odd] * weightReal
                    real[odd] = real[even] - oddReal
                    imaginary[odd] = imaginary[even] - oddImaginary
                    real[even] += oddReal
                    imaginary[even] += oddImaginary
                    val nextWeightReal = weightReal * rootReal - weightImaginary * rootImaginary
                    weightImaginary = weightReal * rootImaginary + weightImaginary * rootReal
                    weightReal = nextWeightReal
                }
                offset += length
            }
            length = length shl 1
        }
        return DoubleArray(size / 2 + 1) { index ->
            real[index] * real[index] + imaginary[index] * imaginary[index]
        }
    }

    fun hann(size: Int): DoubleArray = DoubleArray(size) { index ->
        0.5 - 0.5 * cos(2.0 * PI * index.toDouble() / (size - 1).coerceAtLeast(1))
    }
}
