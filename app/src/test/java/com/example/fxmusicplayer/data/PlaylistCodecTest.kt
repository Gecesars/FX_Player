package com.example.fxmusicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistCodecTest {
    @Test
    fun `preserva nomes unicode ordem e remove ids duplicados`() {
        val source = listOf(
            UserPlaylist("Rock nacional ♫", listOf(9L, 4L, 9L)),
            UserPlaylist("Para viajar", listOf(12L)),
        )

        assertEquals(
            listOf(
                UserPlaylist("Rock nacional ♫", listOf(9L, 4L)),
                UserPlaylist("Para viajar", listOf(12L)),
            ),
            PlaylistCodec.decode(PlaylistCodec.encode(source)),
        )
    }

    @Test
    fun `ignora registros corrompidos`() {
        assertEquals(emptyList<UserPlaylist>(), PlaylistCodec.decode("registro-inválido"))
    }
}
