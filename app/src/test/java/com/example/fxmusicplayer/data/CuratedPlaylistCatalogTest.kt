package com.example.fxmusicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CuratedPlaylistCatalogTest {
    @Test
    fun identityIgnoresDisplayNameCaseButIncludesFileSize() {
        assertEquals(
            CuratedPlaylistCatalog.key("Artista/Álbum/FAIXA.MP3", 123L),
            CuratedPlaylistCatalog.key("artista/álbum/faixa.mp3", 123L),
        )
        assertNotEquals(
            CuratedPlaylistCatalog.key("artista/álbum/faixa.mp3", 123L),
            CuratedPlaylistCatalog.key("artista/álbum/faixa.mp3", 124L),
        )
    }

    @Test
    fun deviceMusicPrefixDoesNotChangeIdentity() {
        assertEquals(
            CuratedPlaylistCatalog.key("Banda/Disco/faixa.flac", 456L),
            CuratedPlaylistCatalog.key(
                "Music/FXMusicPlayer/NOVOS/Banda/Disco/faixa.flac",
                456L,
            ),
        )
    }
}
