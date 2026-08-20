package com.example.fxmusicplayer.intelligence.transition

import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class TransitionPlan(
    val skipIntroMs: Long,
    val advanceBeforeEndMs: Long,
    val suggestedCrossfadeMs: Long,
    val explanation: String,
)

object SmartTransitionPlanner {
    fun plan(current: AudioAnalysisEntity?, next: AudioAnalysisEntity?, sameAlbum: Boolean): TransitionPlan {
        if (sameAlbum) return TransitionPlan(0L, 0L, 0L, "Álbum preservado em gapless")
        val intro = next?.introSilenceMs?.coerceIn(0L, 8_000L) ?: 0L
        val outro = current?.outroSilenceMs?.coerceIn(0L, 8_000L) ?: 0L
        val energyDifference = kotlin.math.abs(
            (current?.energyScore ?: 0.5) - (next?.energyScore ?: 0.5),
        )
        val crossfade = (4_500L - (energyDifference * 2_500.0).toLong()).coerceIn(1_500L, 5_000L)
        return TransitionPlan(
            skipIntroMs = intro,
            advanceBeforeEndMs = outro,
            suggestedCrossfadeMs = crossfade,
            explanation = "Silêncio medido e diferença de energia ${(energyDifference * 100).toInt()}%",
        )
    }

    fun equalPower(progress: Double): Pair<Double, Double> {
        val theta = progress.coerceIn(0.0, 1.0) * PI / 2.0
        return cos(theta) to sin(theta)
    }
}
