package com.example.fxmusicplayer.intelligence.audio

import com.example.fxmusicplayer.intelligence.model.AutoEqDecision
import kotlin.math.abs
import kotlin.math.ln

object AutoEqEngine {
    private val targetDistribution = doubleArrayOf(0.20, 0.23, 0.24, 0.20, 0.13)

    fun suggest(bandEnergy: List<Double>): AutoEqDecision {
        if (bandEnergy.size != 5 || bandEnergy.sum() <= 1e-9) {
            return AutoEqDecision(List(5) { 0f }, 0.0, "Espectro insuficiente para sugerir correção")
        }
        val normalized = bandEnergy.map { it.coerceAtLeast(1e-6) / bandEnergy.sum() }
        val raw = DoubleArray(5) { index ->
            10.0 / ln(10.0) * ln(targetDistribution[index] / normalized[index])
        }
        val mean = raw.average()
        val centered = DoubleArray(5) { (raw[it] - mean).coerceIn(-4.0, 4.0) }
        val smoothed = DoubleArray(5) { index ->
            val own = centered[index] * 0.6
            val previous = centered.getOrElse(index - 1) { centered[index] } * 0.2
            val next = centered.getOrElse(index + 1) { centered[index] } * 0.2
            (own + previous + next).coerceIn(-4.0, 4.0)
        }
        val deviation = normalized.indices.sumOf { abs(normalized[it] - targetDistribution[it]) } / 2.0
        val confidence = (0.35 + deviation).coerceIn(0.0, 0.95)
        val prominent = smoothed.indices.maxByOrNull { abs(smoothed[it]) } ?: 2
        val labels = listOf("graves", "médios-graves", "médios", "médios-agudos", "agudos")
        return AutoEqDecision(
            bandCorrectionsDb = smoothed.map(Double::toFloat),
            confidence = confidence,
            explanation = "Correção moderada; maior ajuste em ${labels[prominent]}",
        )
    }

    fun applyStrength(corrections: List<Float>, strength: Int): List<Float> {
        val factor = strength.coerceIn(0, 100) / 100f
        return List(5) { index -> corrections.getOrElse(index) { 0f } * factor }
    }
}
