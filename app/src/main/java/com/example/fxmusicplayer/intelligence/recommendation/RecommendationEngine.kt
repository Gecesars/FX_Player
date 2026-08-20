package com.example.fxmusicplayer.intelligence.recommendation

import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import com.example.fxmusicplayer.intelligence.model.FlowScore
import com.example.fxmusicplayer.intelligence.model.FxFlowMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

data class RecommendationCandidate(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
)

object SonicSimilarity {
    fun score(first: AudioAnalysisEntity?, second: AudioAnalysisEntity?): Double {
        if (first == null || second == null || first.status != "READY" || second.status != "READY") return 0.0
        val distances = mutableListOf<Double>()
        normalizedDistance(first.bpm, second.bpm, 80.0, tempoAware = true)?.let(distances::add)
        normalizedDistance(first.energyScore, second.energyScore, 1.0)?.let(distances::add)
        normalizedDistance(first.brightnessScore, second.brightnessScore, 1.0)?.let(distances::add)
        normalizedDistance(first.dynamicScore, second.dynamicScore, 1.0)?.let(distances::add)
        normalizedDistance(first.integratedLufs, second.integratedLufs, 18.0)?.let(distances::add)
        val firstBands = first.bandEnergy()
        val secondBands = second.bandEnergy()
        for (index in 0 until 5) normalizedDistance(firstBands[index], secondBands[index], 0.5)?.let(distances::add)
        keyDistance(first.musicalKey, second.musicalKey)?.let(distances::add)
        return if (distances.isEmpty()) 0.0 else (1.0 - distances.average()).coerceIn(0.0, 1.0)
    }

    private fun normalizedDistance(
        first: Double?,
        second: Double?,
        scale: Double,
        tempoAware: Boolean = false,
    ): Double? {
        if (first == null || second == null) return null
        var difference = abs(first - second)
        if (tempoAware) {
            difference = min(difference, min(abs(first * 2.0 - second), abs(first - second * 2.0)))
        }
        return (difference / scale).coerceIn(0.0, 1.0)
    }

    private fun keyDistance(first: String?, second: String?): Double? {
        val firstPitch = pitchClass(first) ?: return null
        val secondPitch = pitchClass(second) ?: return null
        val direct = abs(firstPitch - secondPitch)
        return min(direct, 12 - direct) / 6.0
    }

    private fun pitchClass(value: String?): Int? {
        val token = value?.substringBefore(' ') ?: return null
        return listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
            .indexOf(token).takeIf { it >= 0 }
    }
}

class RecommendationEngine {
    fun buildFlow(
        mode: FxFlowMode,
        candidates: List<RecommendationCandidate>,
        seedTrackKey: String?,
        analyses: Map<String, AudioAnalysisEntity>,
        preferences: Map<String, TrackPreferenceEntity>,
        recentTrackKeys: List<String>,
        variety: Int,
        discovery: Int,
        allowArtistRepeat: Boolean,
        now: Long = System.currentTimeMillis(),
    ): List<FlowScore> {
        val seed = seedTrackKey?.let(analyses::get)
        val recentSet = recentTrackKeys.take(30).toSet()
        val recentArtists = candidates.filter { it.trackKey in recentTrackKeys.take(4) }
            .map { normalize(it.artist) }.toSet()
        return candidates.asSequence()
            .filter { it.trackKey != seedTrackKey }
            .map { candidate ->
                val analysis = analyses[candidate.trackKey]
                val preference = preferences[candidate.trackKey]
                val sonic = SonicSimilarity.score(seed, analysis)
                val metadata = metadataSimilarity(
                    candidates.firstOrNull { it.trackKey == seedTrackKey },
                    candidate,
                )
                val affinity = preference?.learnedAffinity ?: 0.45
                val novelty = novelty(preference, now)
                val modeFit = modeFit(mode, candidate, analysis, preference, now)
                val repetitionPenalty = if (candidate.trackKey in recentSet) 0.55 else 0.0
                val artistPenalty = if (!allowArtistRepeat && normalize(candidate.artist) in recentArtists) 0.30 else 0.0
                val skipPenalty = preference?.let {
                    if (it.playCount == 0) 0.0 else (it.skipCount.toDouble() / it.playCount).coerceIn(0.0, 1.0) * 0.45
                } ?: 0.0
                val varietyFactor = variety.coerceIn(0, 100) / 100.0
                val discoveryFactor = discovery.coerceIn(0, 100) / 100.0
                val deterministicJitter = stableUnit(candidate.trackKey) * varietyFactor * 0.10
                val score = (
                    sonic * (0.31 - varietyFactor * 0.10) +
                        metadata * 0.16 +
                        affinity * (0.24 - discoveryFactor * 0.10) +
                        novelty * (0.10 + discoveryFactor * 0.18) +
                        modeFit * 0.24 +
                        deterministicJitter -
                        repetitionPenalty - artistPenalty - skipPenalty
                    ).coerceIn(-1.0, 1.5)
                FlowScore(
                    trackKey = candidate.trackKey,
                    score = score,
                    explanation = explanation(mode, sonic, affinity, novelty, modeFit),
                )
            }
            .sortedWith(compareByDescending<FlowScore>(FlowScore::score).thenBy(FlowScore::trackKey))
            .toList()
    }

    fun rediscover(
        candidates: List<RecommendationCandidate>,
        preferences: Map<String, TrackPreferenceEntity>,
        now: Long = System.currentTimeMillis(),
    ): List<FlowScore> = candidates.mapNotNull { candidate ->
        val preference = preferences[candidate.trackKey] ?: return@mapNotNull null
        if (preference.playCount == 0 || preference.lastPlayedAt == 0L) return@mapNotNull null
        val days = ((now - preference.lastPlayedAt).coerceAtLeast(0L) / DAY_MS.toDouble())
        val timeFactor = (1.0 - exp(-days / 120.0)).coerceIn(0.0, 1.0)
        val rarity = 1.0 / (1.0 + ln(1.0 + preference.playCount))
        val skipQuality = 1.0 - (
            preference.skipCount.toDouble() / preference.playCount.coerceAtLeast(1).toDouble()
            ).coerceIn(0.0, 1.0)
        FlowScore(
            candidate.trackKey,
            preference.learnedAffinity * timeFactor * (0.6 + rarity * 0.4) * skipQuality,
            "Afinidade histórica e ${days.toInt()} dias sem tocar",
        )
    }.sortedByDescending(FlowScore::score)

    private fun metadataSimilarity(first: RecommendationCandidate?, second: RecommendationCandidate): Double {
        if (first == null) return 0.0
        var score = 0.0
        if (normalize(first.artist) == normalize(second.artist)) score += 0.45
        if (normalize(first.genre) == normalize(second.genre)) score += 0.35
        if (first.year > 0 && second.year > 0) score += (1.0 - abs(first.year - second.year) / 30.0).coerceIn(0.0, 1.0) * 0.20
        return score
    }

    private fun novelty(preference: TrackPreferenceEntity?, now: Long): Double {
        if (preference == null || preference.playCount == 0) return 1.0
        val days = (now - preference.lastPlayedAt).coerceAtLeast(0L) / DAY_MS.toDouble()
        return (1.0 - exp(-days / 45.0)).coerceIn(0.0, 1.0)
    }

    private fun modeFit(
        mode: FxFlowMode,
        candidate: RecommendationCandidate,
        analysis: AudioAnalysisEntity?,
        preference: TrackPreferenceEntity?,
        now: Long,
    ): Double = when (mode) {
        FxFlowMode.RELAX -> 1.0 - abs((analysis?.energyScore ?: 0.45) - 0.30)
        FxFlowMode.DRIVE -> 1.0 - abs((analysis?.energyScore ?: 0.55) - 0.65)
        FxFlowMode.ENERGY -> analysis?.energyScore ?: 0.5
        FxFlowMode.CONTINUOUS_ROCK -> if (normalize(candidate.genre).contains("rock")) 1.0 else 0.2
        FxFlowMode.NOSTALGIA -> if (candidate.year in 1900..2009) ((2015 - candidate.year) / 50.0).coerceIn(0.0, 1.0) else 0.2
        FxFlowMode.REDISCOVER -> novelty(preference, now)
        FxFlowMode.SURPRISE -> stableUnit(candidate.trackKey)
    }

    private fun explanation(mode: FxFlowMode, sonic: Double, affinity: Double, novelty: Double, fit: Double): String =
        "${mode.label}: semelhança ${(sonic * 100).toInt()}%, afinidade ${(affinity * 100).toInt()}%, " +
            "novidade ${(novelty * 100).toInt()}%, contexto ${(fit * 100).toInt()}%"

    private fun stableUnit(value: String): Double = (value.hashCode().toUInt().toLong() % 10_000L) / 10_000.0

    private fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}

fun AudioAnalysisEntity.bandEnergy(): List<Double?> = listOf(
    lowEnergy,
    lowMidEnergy,
    midEnergy,
    highMidEnergy,
    highEnergy,
)
