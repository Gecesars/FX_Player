package com.example.fxmusicplayer.intelligence.semantic

import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import com.example.fxmusicplayer.intelligence.recommendation.RecommendationCandidate
import com.example.fxmusicplayer.intelligence.recommendation.SonicSimilarity
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class SemanticResult(val trackKey: String, val score: Double, val explanation: String)

object LocalSemanticSearch {
    fun search(
        query: String,
        candidates: List<RecommendationCandidate>,
        analyses: Map<String, AudioAnalysisEntity>,
        preferences: Map<String, TrackPreferenceEntity>,
        favoriteKeys: Set<String>,
        currentTrackKey: String?,
        now: Long = System.currentTimeMillis(),
    ): List<SemanticResult> {
        val normalizedQuery = normalize(query)
        val uniqueCandidates = candidates.distinctBy(RecommendationCandidate::trackKey)
        if (normalizedQuery.isBlank()) {
            return uniqueCandidates.map { SemanticResult(it.trackKey, 0.0, "biblioteca") }
        }
        val decade = Regex("""anos? (\d{2}|\d{4})""").find(normalizedQuery)?.groupValues?.get(1)?.toIntOrNull()?.let {
            if (it < 100) 1900 + it else it
        }
        val wantsCalm = listOf("calma", "calmo", "tranquila", "tranquilo", "relaxar").any(normalizedQuery::contains)
        val wantsEnergy = listOf("energia", "energetica", "agitad", "treino", "dirigir").any(normalizedQuery::contains)
        val wantsForgotten = listOf("esquecida", "nao ouco", "meses", "redescobrir").any(normalizedQuery::contains)
        val wantsFavorite = normalizedQuery.contains("favorit")
        val wantsUnheard = normalizedQuery.contains("nao ouvida") || normalizedQuery.contains("nunca ouvi")
        val wantsSimilar = normalizedQuery.contains("parecid") || normalizedQuery.contains("semelhante")
        val wantsRecent = listOf("recente", "recentemente", "ultimamente", "essa semana")
            .any(normalizedQuery::contains)
        val requestedBpm = Regex("""\b(\d{2,3})\s*bpm\b""")
            .find(normalizedQuery)
            ?.groupValues
            ?.get(1)
            ?.toDoubleOrNull()
            ?.takeIf { it in 40.0..240.0 }
        val contentTokens = normalizedQuery.split(' ')
            .filter { it.length > 2 && it !in STOP_WORDS }
        val currentAnalysis = currentTrackKey?.let(analyses::get)
        return uniqueCandidates.mapNotNull { candidate ->
            val analysis = analyses[candidate.trackKey]
            val preference = preferences[candidate.trackKey]
            if (decade != null && candidate.year !in decade until decade + 10) return@mapNotNull null
            if (wantsFavorite && candidate.trackKey !in favoriteKeys) return@mapNotNull null
            if (wantsUnheard && (preference?.playCount ?: 0) > 0) return@mapNotNull null
            if (wantsRecent && (preference?.lastPlayedAt ?: 0L) <= 0L) return@mapNotNull null
            val corpus = normalize("${candidate.title} ${candidate.artist} ${candidate.album} ${candidate.genre} ${candidate.year}")
            val textMatches = contentTokens.count(corpus::contains)
            var score = textMatches * 0.35
            val explanations = mutableListOf<String>()
            if (textMatches > 0) explanations += "$textMatches termos nos metadados"
            if (wantsCalm) {
                val fit = 1.0 - (analysis?.energyScore ?: 0.5)
                score += fit * 0.8
                explanations += "energia baixa estimada"
            }
            if (wantsEnergy) {
                val fit = analysis?.energyScore ?: 0.5
                score += fit * 0.8
                explanations += "energia alta estimada"
            }
            if (wantsForgotten && preference?.lastPlayedAt != null && preference.lastPlayedAt > 0) {
                val days = (now - preference.lastPlayedAt).coerceAtLeast(0L) / 86_400_000.0
                score += (days / 365.0).coerceIn(0.0, 1.0)
                explanations += "${days.toInt()} dias sem tocar"
            }
            if (wantsSimilar && currentAnalysis != null) {
                val similarity = SonicSimilarity.score(currentAnalysis, analysis)
                score += similarity
                explanations += "${(similarity * 100).toInt()}% de semelhança sonora"
            }
            if (wantsRecent) {
                val days = (now - (preference?.lastPlayedAt ?: 0L)).coerceAtLeast(0L) / 86_400_000.0
                if (days > RECENT_WINDOW_DAYS) return@mapNotNull null
                score += (1.0 - days / RECENT_WINDOW_DAYS).coerceIn(0.0, 1.0)
                explanations += "tocada ha ${days.toInt()} dias"
            }
            if (requestedBpm != null) {
                val bpm = analysis?.bpm ?: return@mapNotNull null
                val distance = minOf(
                    abs(bpm - requestedBpm),
                    abs(bpm * 2.0 - requestedBpm),
                    abs(bpm - requestedBpm * 2.0),
                )
                if (distance > BPM_TOLERANCE) return@mapNotNull null
                score += (1.0 - distance / BPM_TOLERANCE).coerceIn(0.0, 1.0)
                explanations += "${bpm.toInt()} BPM analisados"
            }
            if (normalizedQuery.contains("dinamic")) {
                score += analysis?.dynamicScore ?: 0.0
                explanations += "dinâmica analisada"
            }
            if (normalizedQuery.contains("menos agitad") && currentAnalysis != null && analysis?.energyScore != null) {
                val currentEnergy = currentAnalysis.energyScore ?: 0.5
                if (analysis.energyScore >= currentEnergy) return@mapNotNull null
                score += abs(currentEnergy - analysis.energyScore)
            }
            if (contentTokens.isNotEmpty() && textMatches == 0 &&
                !wantsCalm && !wantsEnergy && !wantsForgotten && !wantsSimilar && !wantsFavorite &&
                !wantsUnheard && !wantsRecent && requestedBpm == null
            ) return@mapNotNull null
            SemanticResult(candidate.trackKey, score, explanations.joinToString("; ").ifBlank { "consulta local" })
        }.sortedWith(compareByDescending<SemanticResult>(SemanticResult::score).thenBy(SemanticResult::trackKey))
    }

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    private val STOP_WORDS = setOf(
        "para", "com", "mais", "menos", "musica", "musicas", "faixa", "faixas", "algo",
        "parecida", "parecido", "semelhante", "anos", "que", "nao", "uma", "das", "dos",
        "calma", "calmo", "tranquila", "tranquilo", "energia", "energetica", "agitadas",
        "bpm", "recente", "recentemente", "ultimamente", "essa", "semana", "tocada", "tocadas",
    )

    private const val RECENT_WINDOW_DAYS = 30.0
    private const val BPM_TOLERANCE = 8.0
}
