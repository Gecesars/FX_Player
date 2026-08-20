package com.example.fxmusicplayer.data.intelligence

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.FxIntelligenceDatabase
import com.example.fxmusicplayer.data.intelligence.db.ListeningEventEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FxIntelligenceDatabaseTest {
    private lateinit var database: FxIntelligenceDatabase

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FxIntelligenceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun derivedDatabaseCanInsertUpdateAndRebuildIndependently() = runBlocking {
        val dao = database.intelligenceDao()
        dao.upsertAnalysis(analysis("track-a", "QUEUED"))
        assertEquals("QUEUED", dao.getAnalysis("track-a")?.status)

        dao.updateAnalysisState("track-a", "READY", 1f, "", 2L)
        assertEquals("READY", dao.getAnalysis("track-a")?.status)
        assertEquals(1, dao.observeProgress().first().ready)

        dao.clearAnalyses()
        assertNull(dao.getAnalysis("track-a"))
    }

    @Test
    fun homeHistoryReturnsMostPlayedAndDistinctRecentTracks() = runBlocking {
        val dao = database.intelligenceDao()
        dao.upsertPreference(preference("track-a", playCount = 3, lastPlayedAt = 20L))
        dao.upsertPreference(preference("track-b", playCount = 8, lastPlayedAt = 10L))
        dao.upsertPreference(preference("never-played", playCount = 0, lastPlayedAt = 30L))

        assertEquals(
            listOf("track-b", "track-a"),
            dao.observeTopPreferences(12).first().map(TrackPreferenceEntity::trackKey),
        )

        dao.insertListeningEvent(event("old-a", "track-a", endedAt = 100L))
        dao.insertListeningEvent(event("b", "track-b", endedAt = 200L))
        dao.insertListeningEvent(event("new-a", "track-a", endedAt = 300L))
        assertEquals(
            listOf("track-a", "track-b"),
            dao.observeRecentTrackKeys(12).first(),
        )
    }

    private fun preference(key: String, playCount: Int, lastPlayedAt: Long) = TrackPreferenceEntity(
        trackKey = key,
        playCount = playCount,
        skipCount = 0,
        completionRate = 1.0,
        lastPlayedAt = lastPlayedAt,
        firstPlayedAt = 1L,
        favoriteScore = 0.0,
        learnedAffinity = 0.5,
        updatedAt = lastPlayedAt,
    )

    private fun event(id: String, key: String, endedAt: Long) = ListeningEventEntity(
        id = id,
        trackKey = key,
        startedAt = endedAt - 50L,
        endedAt = endedAt,
        listenedMs = 50L,
        durationMs = 100L,
        completedRatio = 0.5,
        source = "test",
        context = "test",
        manuallySkipped = false,
        favoriteStateAtPlay = false,
        outputDeviceKey = "speaker",
        qualified = true,
    )

    private fun analysis(key: String, status: String) = AudioAnalysisEntity(
        trackKey = key,
        analysisVersion = 1,
        analyzedAt = 0L,
        sourceFingerprint = key,
        sourceUri = "content://$key",
        title = key,
        artist = "Artist",
        album = "Album",
        genre = "Rock",
        year = 2000,
        durationMs = 1_000L,
        sizeBytes = 1_000L,
        sampleRate = 0,
        channels = 0,
        bitrate = 0,
        integratedLufs = null,
        loudnessRangeLu = null,
        truePeakDbtp = null,
        rmsDbfs = null,
        crestFactorDb = null,
        bpm = null,
        bpmConfidence = null,
        musicalKey = null,
        keyConfidence = null,
        lowEnergy = null,
        lowMidEnergy = null,
        midEnergy = null,
        highMidEnergy = null,
        highEnergy = null,
        spectralCentroid = null,
        spectralRolloff = null,
        spectralFlatness = null,
        zeroCrossingRate = null,
        introSilenceMs = null,
        outroSilenceMs = null,
        energyScore = null,
        brightnessScore = null,
        dynamicScore = null,
        perceptualFingerprint = "",
        measurementMethod = "",
        status = status,
        progress = 0f,
        lastError = "",
        lastAttemptAt = 1L,
        similarityIndexedVersion = 0,
        orphaned = false,
    )
}
