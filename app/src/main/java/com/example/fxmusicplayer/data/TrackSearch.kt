package com.example.fxmusicplayer.data

import java.text.Normalizer
import java.util.Locale

/** Busca local tolerante a acentos, pontuação e ordem parcial de termos. */
internal object TrackSearch {
    fun score(
        query: String,
        title: String,
        artist: String,
        album: String,
        genre: String,
        folder: String,
        format: String,
    ): Int? {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return 0

        val fields = listOf(title, artist, album, genre, folder, format).map(::normalize)
        val searchableText = fields.joinToString(" ")
        val terms = normalizedQuery.split(' ').filter(String::isNotEmpty)
        if (!terms.all(searchableText::contains)) return null

        val titleText = fields[0]
        val artistText = fields[1]
        val albumText = fields[2]
        val genreText = fields[3]
        return when {
            titleText == normalizedQuery -> 0
            titleText.startsWith(normalizedQuery) -> 10
            titleText.contains(normalizedQuery) -> 20
            artistText == normalizedQuery -> 30
            artistText.startsWith(normalizedQuery) -> 40
            artistText.contains(normalizedQuery) -> 50
            albumText == normalizedQuery -> 60
            albumText.contains(normalizedQuery) -> 70
            genreText == normalizedQuery -> 80
            genreText.contains(normalizedQuery) -> 90
            else -> 100
        }
    }

    fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(NON_ALPHANUMERIC, " ")
            .replace(WHITESPACE, " ")
            .trim()
    }

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
    private val WHITESPACE = Regex("\\s+")
}
