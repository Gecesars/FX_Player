package com.example.fxmusicplayer.data.artwork

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AlbumArtworkKeyTest {
    @Test
    fun keyIgnoresCaseAccentsAndPunctuation() {
        assertEquals(
            AlbumArtworkKey.of("Legião Urbana", "Dois"),
            AlbumArtworkKey.of("legiao-urbana", "DOIS"),
        )
    }

    @Test
    fun sameAlbumTitleFromDifferentArtistsDoesNotCollide() {
        assertNotEquals(
            AlbumArtworkKey.of("Artista A", "Ao Vivo"),
            AlbumArtworkKey.of("Artista B", "Ao Vivo"),
        )
    }
}
