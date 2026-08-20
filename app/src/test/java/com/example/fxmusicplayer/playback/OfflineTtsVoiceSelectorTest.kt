package com.example.fxmusicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineTtsVoiceSelectorTest {
    @Test
    fun `selects verified Brazilian female voice over every other candidate`() {
        val selected = OfflineTtsVoiceSelector.selectBrazilianFemale(
            listOf(
                voice("pt-pt-x-pmj-local", country = "PT", quality = 500),
                voice("pt-br-x-ptd-local", quality = 500),
                voice("pt-br-x-afs-local"),
                voice("pt-br-x-pte-local"),
            ),
        )

        assertEquals("pt-br-x-pte-local", selected?.name)
    }

    @Test
    fun `never falls back to European Portuguese`() {
        val selected = OfflineTtsVoiceSelector.selectBrazilianFemale(
            listOf(voice("pt-pt-x-pmj-local", country = "PT")),
        )

        assertNull(selected)
    }

    @Test
    fun `rejects network and uninstalled voices`() {
        val selected = OfflineTtsVoiceSelector.selectBrazilianFemale(
            listOf(
                voice("pt-br-x-pte-local", networkRequired = true),
                voice("pt-br-female-offline", installed = false),
                voice("pt-br-x-afs-local"),
            ),
        )

        assertEquals("pt-br-x-afs-local", selected?.name)
    }

    @Test
    fun `rejects the known Brazilian male variant`() {
        val selected = OfflineTtsVoiceSelector.selectBrazilianFemale(
            listOf(voice("pt-br-x-ptd-local")),
        )

        assertNull(selected)
    }

    @Test
    fun `supports engines that identify female voices descriptively`() {
        val selected = OfflineTtsVoiceSelector.selectBrazilianFemale(
            listOf(
                voice("vendor-pt-br-standard"),
                voice("vendor-pt-br-female-premium"),
            ),
        )

        assertEquals("vendor-pt-br-female-premium", selected?.name)
    }

    private fun voice(
        name: String,
        country: String = "BR",
        quality: Int = 400,
        networkRequired: Boolean = false,
        installed: Boolean = true,
    ) = OfflineTtsVoiceCandidate(
        name = name,
        language = "pt",
        country = country,
        networkRequired = networkRequired,
        installed = installed,
        quality = quality,
        latency = 200,
    )
}
