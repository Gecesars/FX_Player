package com.example.fxmusicplayer.intelligence.radio

import com.example.fxmusicplayer.intelligence.model.FxRadioMode

data class RadioTrackContext(
    val title: String,
    val artist: String,
    val album: String,
    val year: Int,
    val editorialFact: String?,
)

object RadioScriptBuilder {
    fun build(
        mode: FxRadioMode,
        current: RadioTrackContext,
        next: RadioTrackContext?,
    ): String? {
        if (mode in setOf(FxRadioMode.OFF, FxRadioMode.MUSIC_ONLY)) return null
        val factual = when (mode) {
            FxRadioMode.CURIOSITIES, FxRadioMode.COMPLETE -> current.editorialFact
            FxRadioMode.DISCOGRAPHY -> current.album.takeIf(String::isNotBlank)?.let { album ->
                buildString {
                    append("A faixa faz parte do álbum $album")
                    if (current.year > 0) append(", associado ao ano de ${current.year}")
                    append('.')
                }
            }
            FxRadioMode.HISTORY -> current.editorialFact
                ?: current.year.takeIf { it > 0 }?.let { "A biblioteca associa esta gravação ao ano de $it." }
            else -> null
        }
        return buildString {
            append("Você ouviu ${current.title}, de ${current.artist}.")
            factual?.takeIf(String::isNotBlank)?.let { append(' ').append(it) }
            next?.let { append(" A seguir, ${it.title}, de ${it.artist}.") }
        }
    }
}
