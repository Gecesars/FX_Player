package com.example.fxmusicplayer.intelligence.radio

import com.example.fxmusicplayer.intelligence.model.FxRadioMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioScriptBuilderTest {
    private val current = RadioTrackContext("Infinita Highway", "Engenheiros do Hawaii", "A Revolta dos Dândis", 1987, null)

    @Test
    fun offModeProducesNoNarration() {
        assertNull(RadioScriptBuilder.build(FxRadioMode.OFF, current, null))
    }

    @Test
    fun discographyUsesOnlyProvidedMetadata() {
        val text = RadioScriptBuilder.build(FxRadioMode.DISCOGRAPHY, current, null)!!
        assertTrue(text.contains("A Revolta dos Dândis"))
        assertTrue(text.contains("1987"))
        assertFalse(text.contains("curiosidade"))
    }

    @Test
    fun factualEditorialTextIsPreserved() {
        val fact = "Contexto verificado no catálogo local."
        val text = RadioScriptBuilder.build(FxRadioMode.CURIOSITIES, current.copy(editorialFact = fact), null)!!
        assertTrue(text.contains(fact))
    }
}
