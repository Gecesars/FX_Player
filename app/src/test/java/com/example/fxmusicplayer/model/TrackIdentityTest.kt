package com.example.fxmusicplayer.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackIdentityTest {
    @Test
    fun driveIdRemainsStableWhenMetadataChanges() {
        val original = key(sourceId = "drive-file-123", title = "Toda Forma de Poder")
        val retagged = key(sourceId = "drive-file-123", title = "Toda Forma de Poder (Ao vivo)")

        assertEquals(original, retagged)
        assertEquals(64, original.length)
        assertTrue(original.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun md5IsUsedWhenDriveIdIsMissing() {
        val first = key(sourceMd5 = "AABBCC", title = "Faixa 1")
        val second = key(sourceMd5 = "aabbcc", title = "Outro título")

        assertEquals(first, second)
    }

    @Test
    fun normalizedFallbackIsStableButContentChangesAreDistinct() {
        val accented = key(title = "Canção Única", artist = "Legião Urbana")
        val plain = key(title = "cancao unica", artist = "legiao urbana")
        val otherSize = key(title = "cancao unica", artist = "legiao urbana", sizeBytes = 11L)

        assertEquals(accented, plain)
        assertNotEquals(plain, otherSize)
    }

    private fun key(
        sourceId: String = "",
        sourceMd5: String = "",
        title: String,
        artist: String = "Artista",
        sizeBytes: Long = 10L,
    ) = TrackIdentity.key(
        sourceId = sourceId,
        sourceMd5 = sourceMd5,
        title = title,
        artist = artist,
        album = "Álbum",
        durationMs = 180_000L,
        sizeBytes = sizeBytes,
    )
}
