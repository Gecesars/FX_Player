package com.example.fxmusicplayer.intelligence.doctor

import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.intelligence.recommendation.SonicSimilarity
import java.security.MessageDigest
import java.time.Year
import java.util.Locale
import kotlin.math.abs

data class DoctorTrack(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val displayName: String,
    val format: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val sourceFingerprint: String,
    val accessible: Boolean,
    val year: Int = 0,
    val hasArtwork: Boolean? = null,
)

data class DoctorIssue(
    val issueId: String,
    val trackKey: String,
    val relatedTrackKey: String?,
    val type: String,
    val severity: String,
    val confidence: Double,
    val message: String,
    val recommendation: String,
)

object LibraryDoctorEngine {
    fun inspect(
        tracks: List<DoctorTrack>,
        analyses: Map<String, AudioAnalysisEntity>,
        currentYear: Int = Year.now().value,
    ): List<DoctorIssue> {
        val issues = mutableListOf<DoctorIssue>()
        tracks.forEach { track ->
            val analysis = analyses[track.trackKey]
            if (!track.accessible) issues += issue(track, "FILE_UNAVAILABLE", "HIGH", 1.0, "Arquivo inacessível", "Verifique a origem ou permissão")
            if (track.durationMs <= 0) issues += issue(track, "ZERO_DURATION", "HIGH", 1.0, "Duração zero", "Tente reindexar ou substituir o arquivo")
            if (track.sizeBytes in 1 until 16_384) issues += issue(track, "SUSPICIOUS_SIZE", "MEDIUM", 0.85, "Arquivo muito pequeno", "Teste a reprodução completa")
            if (isUnknown(track.title)) issues += issue(track, "MISSING_TITLE", "MEDIUM", 1.0, "Título ausente", "Edite os metadados")
            if (isUnknown(track.artist)) issues += issue(track, "MISSING_ARTIST", "LOW", 1.0, "Artista desconhecido", "Edite os metadados")
            if (isUnknown(track.album)) issues += issue(track, "MISSING_ALBUM", "LOW", 1.0, "Álbum desconhecido", "Edite os metadados")
            if (normalize(track.title) == normalize(track.displayName.substringBeforeLast('.'))) {
                issues += issue(track, "FILENAME_AS_TITLE", "LOW", 0.80, "Título parece ser o nome do arquivo", "Confirme os metadados")
            }
            if (analysis?.status == "ERROR" || analysis?.status == "UNSUPPORTED") {
                issues += issue(track, "DECODE_ERROR", "HIGH", 1.0, "Falha de análise: ${analysis.lastError}", "Mantenha o original e tente converter uma cópia")
            }
            if (analysis?.truePeakDbtp != null && analysis.truePeakDbtp > 0.1) {
                issues += issue(track, "CLIPPING", "MEDIUM", 0.95, "Pico acima de 0 dBTP", "Reduza ganho; não altere o arquivo automaticamente")
            }
            if (analysis?.integratedLufs != null && analysis.integratedLufs !in -35.0..-7.0) {
                issues += issue(track, "EXTREME_LOUDNESS", "MEDIUM", 0.90, "Loudness extremo: %.1f LUFS".format(analysis.integratedLufs), "Revise com SmartGain")
            }
            if (analysis != null && analysis.bitrate in 1 until 64_000 && !isLossless(track.format)) {
                issues += issue(
                    track,
                    "LOW_BITRATE",
                    "LOW",
                    0.90,
                    "Bitrate abaixo de 64 kbps",
                    "Compare com outra cópia antes de decidir",
                )
            }
            if (analysis != null && analysis.sampleRate > 0 && analysis.channels !in 1..8) {
                issues += issue(
                    track,
                    "INVALID_CHANNELS",
                    "HIGH",
                    1.0,
                    "Quantidade de canais inválida: ${analysis.channels}",
                    "Tente decodificar ou converter uma cópia",
                )
            }
            if (analysis?.introSilenceMs != null && analysis.introSilenceMs > 20_000L) {
                issues += issue(track, "EXCESS_SILENCE", "LOW", 0.85, "Mais de 20 s de silêncio inicial", "Confirme se o silêncio é artístico")
            }
            if (analysis != null && analysis.sampleRate in 1 until 22_050) {
                issues += issue(track, "LOW_SAMPLE_RATE", "LOW", 1.0, "Sample rate ${analysis.sampleRate} Hz", "Preserve se esta for a fonte original")
            }
            if (track.year != 0 && track.year !in 1900..(currentYear + 1)) {
                issues += issue(track, "INCONSISTENT_YEAR", "LOW", 1.0, "Ano inconsistente: ${track.year}", "Revise os metadados")
            }
            if (track.hasArtwork == false) {
                issues += issue(track, "MISSING_ARTWORK", "LOW", 1.0, "Capa embutida ausente", "Adicione uma capa somente se desejar")
            }
        }

        tracks.filter { it.sourceFingerprint.isNotBlank() }
            .groupBy(DoctorTrack::sourceFingerprint)
            .values.filter { it.size > 1 }
            .forEach { duplicates ->
                duplicates.drop(1).forEach { duplicate ->
                    issues += duplicateIssue(duplicates.first(), duplicate, 1.0, "Hash/identidade de origem idêntica")
                }
            }

        analyses.values.asSequence()
            .filter { it.status == "READY" && it.perceptualFingerprint.isNotBlank() }
            .groupBy(AudioAnalysisEntity::perceptualFingerprint)
            .values
            .filter { it.size > 1 }
            .forEach { matches ->
                val first = tracks.firstOrNull { it.trackKey == matches.first().trackKey }
                if (first != null) matches.drop(1).forEach { match ->
                    val duplicate = tracks.firstOrNull { it.trackKey == match.trackKey }
                    if (duplicate != null) {
                        issues += duplicateIssue(first, duplicate, 0.98, "Fingerprint perceptual idêntico")
                    }
                }
            }

        tracks.groupBy { "${normalize(it.title)}|${normalize(it.artist)}" }
            .values.filter { group -> group.size > 1 && group.first().title.isNotBlank() }
            .forEach { group ->
                group.indices.forEach { firstIndex ->
                    for (secondIndex in firstIndex + 1 until group.size) {
                        val first = group[firstIndex]
                        val second = group[secondIndex]
                        if (first.sourceFingerprint == second.sourceFingerprint) continue
                        val durationDifference = abs(first.durationMs - second.durationMs)
                        if (durationDifference <= 2_000L) {
                            val sonic = SonicSimilarity.score(analyses[first.trackKey], analyses[second.trackKey])
                            val confidence = if (sonic > 0.0) maxOf(0.90, sonic.coerceAtMost(0.97)) else 0.90
                            val reason = if (sonic > 0.0) {
                                "Metadados/duração e ${(sonic * 100).toInt()}% de semelhança sonora"
                            } else {
                                "Metadados e duração muito próximos"
                            }
                            issues += duplicateIssue(first, second, confidence, reason)
                        }
                    }
                }
            }
        return issues.distinctBy(DoctorIssue::issueId)
    }

    private fun issue(
        track: DoctorTrack,
        type: String,
        severity: String,
        confidence: Double,
        message: String,
        recommendation: String,
    ) = DoctorIssue(id(type, track.trackKey, null), track.trackKey, null, type, severity, confidence, message, recommendation)

    private fun duplicateIssue(first: DoctorTrack, second: DoctorTrack, confidence: Double, reason: String): DoctorIssue {
        val better = chooseBetter(first, second)
        return DoctorIssue(
            issueId = id("POSSIBLE_DUPLICATE", first.trackKey, second.trackKey),
            trackKey = first.trackKey,
            relatedTrackKey = second.trackKey,
            type = "POSSIBLE_DUPLICATE",
            severity = "MEDIUM",
            confidence = confidence,
            message = "Possível duplicata: ${second.title} — ${(confidence * 100).toInt()}% ($reason)",
            recommendation = "Sugestão: manter ${better.displayName}. Nenhum arquivo será removido automaticamente.",
        )
    }

    private fun chooseBetter(first: DoctorTrack, second: DoctorTrack): DoctorTrack {
        fun score(track: DoctorTrack): Double {
            return (if (isLossless(track.format)) 10.0 else 0.0) +
                (if (track.hasArtwork == true) 1.0 else 0.0) +
                track.sizeBytes.toDouble() / track.durationMs.coerceAtLeast(1L)
        }
        return if (score(first) >= score(second)) first else second
    }

    private fun isLossless(format: String): Boolean =
        format.uppercase(Locale.ROOT) in setOf("FLAC", "WAV", "WAVE", "ALAC", "AIFF")

    private fun isUnknown(value: String): Boolean {
        val normalized = normalize(value)
        return normalized.isBlank() || normalized.contains("desconhecid") || normalized == "unknown"
    }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun id(type: String, first: String, second: String?): String = MessageDigest.getInstance("SHA-256")
        .digest("$type|$first|${second.orEmpty()}".toByteArray())
        .take(12).joinToString("") { "%02x".format(it) }
}
