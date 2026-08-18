package com.example.fxmusicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSearchTest {
    @Test
    fun `ignora acentos caixa e pontuacao`() {
        assertEquals("a revolta dos dandis", TrackSearch.normalize("A Revolta dos Dândis"))
        assertEquals("engenheiros do hawai", TrackSearch.normalize("ENGENHEIROS do Hawaí"))
        assertEquals("nem 1 dia", TrackSearch.normalize("Nem + 1 Dia"))
    }

    @Test
    fun `aceita termos em campos diferentes e fora da ordem`() {
        val score = score(query = "hawaii infinita")
        assertNotNull(score)
    }

    @Test
    fun `rejeita resultado sem todos os termos`() {
        assertNull(score(query = "engenheiros metallica"))
    }

    @Test
    fun `prioriza titulo antes de artista`() {
        val titleScore = score(query = "infinita highway")
        val artistScore = score(query = "engenheiros do hawaii")
        assertTrue(titleScore!! < artistScore!!)
    }

    private fun score(query: String): Int? = TrackSearch.score(
        query = query,
        title = "Infinita Highway",
        artist = "Engenheiros do Hawaii",
        album = "A Revolta dos Dândis",
        genre = "Rock Nacional",
        folder = "Música",
        format = "M4A",
    )
}
