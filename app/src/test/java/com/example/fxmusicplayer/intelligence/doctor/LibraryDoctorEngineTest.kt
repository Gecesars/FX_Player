package com.example.fxmusicplayer.intelligence.doctor

import com.example.fxmusicplayer.intelligence.analysisFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDoctorEngineTest {
    @Test
    fun identicalSourceIsReportedWithoutDeletion() {
        val tracks = listOf(
            DoctorTrack("a", "Song", "Band", "Album", "song.mp3", "MP3", 180_000, 3_000_000, "same-md5", true),
            DoctorTrack("b", "Song", "Band", "Album", "song.flac", "FLAC", 180_000, 20_000_000, "same-md5", true),
        )
        val issues = LibraryDoctorEngine.inspect(tracks, emptyMap())
        val duplicate = issues.first { it.type == "POSSIBLE_DUPLICATE" }
        assertEquals(1.0, duplicate.confidence, 0.0)
        assertTrue(duplicate.recommendation.contains("song.flac"))
        assertTrue(duplicate.recommendation.contains("Nenhum arquivo será removido"))
    }

    @Test
    fun lossyFormatAloneIsNotAnIssue() {
        val track = DoctorTrack("a", "Real title", "Band", "Album", "different.mp3", "MP3", 180_000, 3_000_000, "unique", true)
        val issues = LibraryDoctorEngine.inspect(listOf(track), emptyMap())
        assertTrue(issues.none { it.type.contains("MP3") || it.message.contains("MP3") })
    }

    @Test
    fun diagnosesMeasuredQualityMetadataAndArtworkWithoutDeleting() {
        val track = DoctorTrack(
            "a",
            "Real title",
            "Band",
            "Album",
            "different.mp3",
            "MP3",
            180_000,
            3_000_000,
            "unique",
            true,
            year = 2500,
            hasArtwork = false,
        )
        val analysis = analysisFixture("a").copy(bitrate = 48_000, channels = 9)

        val types = LibraryDoctorEngine.inspect(listOf(track), mapOf("a" to analysis), currentYear = 2026)
            .map { it.type }

        assertTrue("LOW_BITRATE" in types)
        assertTrue("INVALID_CHANNELS" in types)
        assertTrue("INCONSISTENT_YEAR" in types)
        assertTrue("MISSING_ARTWORK" in types)
    }

    @Test
    fun identicalPerceptualFingerprintIsReportedWithHighConfidence() {
        val first = DoctorTrack("a", "One", "Band", "Album", "one.wav", "WAV", 10_000, 1_000_000, "source-a", true)
        val second = DoctorTrack("b", "Two", "Band", "Album", "two.wav", "WAV", 10_000, 1_000_000, "source-b", true)
        val analyses = mapOf(
            "a" to analysisFixture("a").copy(perceptualFingerprint = "same-fingerprint"),
            "b" to analysisFixture("b").copy(perceptualFingerprint = "same-fingerprint"),
        )

        val issue = LibraryDoctorEngine.inspect(listOf(first, second), analyses)
            .first { it.type == "POSSIBLE_DUPLICATE" }

        assertEquals(0.98, issue.confidence, 0.0)
    }
}
