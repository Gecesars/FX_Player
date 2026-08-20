package com.example.fxmusicplayer.intelligence.audio

import com.example.fxmusicplayer.intelligence.model.GainDecision
import com.example.fxmusicplayer.intelligence.model.SmartGainMode
import kotlin.math.max
import kotlin.math.min

object GainSafetyCalculator {
    private const val TRUE_PEAK_LIMIT_DBTP = -1.0
    private const val TECHNICAL_MARGIN_DB = 0.75

    fun calculate(
        mode: SmartGainMode,
        integratedLufs: Double?,
        truePeakDbtp: Double?,
        maximumEqBoostDb: Double,
        userPreampDb: Double,
        albumReferenceLufs: Double? = null,
    ): GainDecision {
        if (mode == SmartGainMode.OFF || integratedLufs == null || truePeakDbtp == null) {
            return GainDecision(0.0, 0.0, 0.0, 0.0, 0.0, "Sonic DNA indisponível ou SmartGain desligado")
        }
        val target = if (mode == SmartGainMode.ALBUM) {
            albumReferenceLufs ?: mode.targetLufs!!
        } else {
            mode.targetLufs!!
        }
        val desired = target - integratedLufs
        val eqReserve = max(0.0, maximumEqBoostDb) + TECHNICAL_MARGIN_DB
        val peakLimited = TRUE_PEAK_LIMIT_DBTP - truePeakDbtp - eqReserve - max(0.0, userPreampDb)
        val positiveLimit = when (mode) {
            SmartGainMode.NORMAL -> 6.0
            SmartGainMode.STRONG -> 9.0
            SmartGainMode.MAX_SAFE -> 12.0
            SmartGainMode.ALBUM -> 6.0
            SmartGainMode.OFF -> 0.0
        }
        val safe = min(desired, peakLimited).coerceIn(-12.0, positiveLimit)
        val remaining = (peakLimited - safe).coerceAtLeast(0.0)
        val reason = when {
            safe < desired - 0.05 -> "Ganho reduzido para proteger true peak e reserva do EQ"
            mode == SmartGainMode.ALBUM && albumReferenceLufs != null -> "Relação de volume do álbum preservada"
            else -> "Alvo de loudness aplicado dentro do headroom"
        }
        return GainDecision(desired, peakLimited, eqReserve, safe, remaining, reason)
    }
}
