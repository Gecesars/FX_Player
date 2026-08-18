package com.example.fxmusicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MetadataNormalizerTest {
    @Test
    fun `unifica as grafias dos Engenheiros do Hawaii`() {
        assertEquals(
            "Engenheiros do Hawaii",
            MetadataNormalizer.canonicalArtist("Engenheiros do Hawaii"),
        )
        assertEquals(
            "Engenheiros do Hawaii",
            MetadataNormalizer.canonicalArtist("Engenheiros do Hawaí"),
        )
        assertEquals(
            "Engenheiros do Hawaii",
            MetadataNormalizer.canonicalArtist("  ENGENHEIROS   DO   HAWAII  "),
        )
    }

    @Test
    fun `preserva artistas sem alias conhecido`() {
        assertEquals(
            "Legião Urbana",
            MetadataNormalizer.canonicalArtist(" Legião Urbana "),
        )
    }
}
