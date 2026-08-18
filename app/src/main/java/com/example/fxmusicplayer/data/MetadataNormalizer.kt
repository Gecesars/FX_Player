package com.example.fxmusicplayer.data

import java.text.Normalizer
import java.util.Locale

/**
 * Concentra aliases conhecidos sem modificar as tags originais dos arquivos.
 * Assim, grafias equivalentes formam um único grupo no catálogo do player.
 */
internal object MetadataNormalizer {
    fun canonicalArtist(value: String): String = when (value.normalizedKey()) {
        "engenheiros do hawai", "engenheiros do hawaii" -> ENGENHEIROS_DO_HAWAII
        else -> value.trim()
    }

    private fun String.normalizedKey(): String = Normalizer
        .normalize(trim(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(WHITESPACE, " ")

    private const val ENGENHEIROS_DO_HAWAII = "Engenheiros do Hawaii"
    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")
}
