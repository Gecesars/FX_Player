package com.example.fxmusicplayer.playback

internal data class OfflineTtsVoiceCandidate(
    val name: String,
    val language: String,
    val country: String,
    val networkRequired: Boolean,
    val installed: Boolean,
    val quality: Int,
    val latency: Int,
)

internal object OfflineTtsVoiceSelector {
    fun selectBrazilianFemale(
        candidates: Collection<OfflineTtsVoiceCandidate>,
    ): OfflineTtsVoiceCandidate? = candidates
        .asSequence()
        .filter { candidate ->
            candidate.installed &&
                !candidate.networkRequired &&
                candidate.language.equals("pt", ignoreCase = true) &&
                candidate.country.equals("BR", ignoreCase = true) &&
                !isKnownMale(candidate.name)
        }
        .sortedWith(
            compareByDescending<OfflineTtsVoiceCandidate> { femalePriority(it.name) }
                .thenByDescending { it.quality }
                .thenBy { it.latency }
                .thenBy { it.name },
        )
        .firstOrNull()

    private fun femalePriority(name: String): Int {
        val normalized = name.lowercase()
        return when {
            normalized == "pt-br-x-pte-local" -> 1_000
            normalized == "pt-br-x-afs-local" -> 950
            FEMALE_MARKERS.any(normalized::contains) -> 900
            normalized == "pt-br-language" -> 500
            else -> 100
        }
    }

    private fun isKnownMale(name: String): Boolean {
        val normalized = name.lowercase()
        return normalized == "pt-br-x-ptd-local" || MALE_MARKERS.any(normalized::contains)
    }

    private val FEMALE_MARKERS = listOf("female", "feminina", "woman", "mulher")
    private val MALE_MARKERS = listOf("#male", "_male", "-male", "masculina")
}
