package com.example.fxmusicplayer.playback

import com.example.fxmusicplayer.model.IntelligenceTrackDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningSessionTrackerTest {
    @Test
    fun pausedTimeIsNotCountedAndSessionIsConsolidated() {
        var elapsed = 0L
        var wall = 1_000L
        val tracker = ListeningSessionTracker({ elapsed }, { wall })
        tracker.start(descriptor(), playing = true, outputKey = "speaker")
        elapsed += 10_000L
        wall += 10_000L
        tracker.onPlayingChanged(false)
        elapsed += 20_000L
        wall += 20_000L
        tracker.onPlayingChanged(true)
        elapsed += 5_000L
        wall += 5_000L

        val session = tracker.finish(manuallySkipped = true)!!

        assertEquals(15_000L, session.listenedMs)
        assertTrue(session.manuallySkipped)
        assertEquals("speaker", session.outputDeviceKey)
    }

    private fun descriptor() = IntelligenceTrackDescriptor(
        trackKey = "track",
        title = "Title",
        artist = "Artist",
        album = "Album",
        genre = "Rock",
        year = 2000,
        contentUri = "content://track",
        durationMs = 180_000L,
        sizeBytes = 1L,
        sourceFingerprint = "hash",
    )
}
