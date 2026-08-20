package com.example.fxmusicplayer.data.editorial

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialProviderTest {
    @Test
    fun allowsOnlyRedistributableImageLicenses() {
        assertTrue(LicensePolicy.isAllowed("Public domain"))
        assertTrue(LicensePolicy.isAllowed("CC0 1.0"))
        assertTrue(LicensePolicy.isAllowed("CC BY 4.0"))
        assertTrue(LicensePolicy.isAllowed("CC BY-SA 4.0"))
        assertFalse(LicensePolicy.isAllowed("All rights reserved"))
        assertFalse(LicensePolicy.isAllowed("CC BY-NC 4.0"))
        assertFalse(LicensePolicy.isAllowed("CC BY-ND 4.0"))
    }

    @Test
    fun matchingIgnoresAccentsAndRejectsUnrelatedTitles() {
        assertTrue(MusicBrainzProvider.similarity("Será", "Sera") > 0.99)
        assertTrue(MusicBrainzProvider.similarity("Toda Forma de Poder", "Toda Forma de Poder") > 0.99)
        assertTrue(MusicBrainzProvider.similarity("Tempo Perdido", "Faroeste Caboclo") < 0.2)
    }

    @Test
    fun wikimediaArtistEvidenceMustContainEveryMeaningfulArtistToken() {
        assertTrue(
            isCredibleArtistImage(
                "Green Day",
                "File:Green Day signature card.jpg Card included with American Idiot",
            ),
        )
        assertFalse(isCredibleArtistImage("01", "Europe in 1923"))
        assertFalse(isCredibleArtistImage("Jota Quest", "Il Cittadino Italiano"))
        assertFalse(isCredibleArtistImage("Eddy Grant", "Ramblin Eddy and his band"))
    }
}
