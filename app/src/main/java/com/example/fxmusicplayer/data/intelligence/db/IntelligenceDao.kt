package com.example.fxmusicplayer.data.intelligence.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface IntelligenceDao {
    @Query("SELECT * FROM audio_analysis ORDER BY title COLLATE NOCASE")
    fun observeAllAnalyses(): Flow<List<AudioAnalysisEntity>>

    @Query("SELECT * FROM audio_analysis WHERE trackKey = :trackKey")
    fun observeAnalysis(trackKey: String): Flow<AudioAnalysisEntity?>

    @Query("SELECT * FROM audio_analysis WHERE trackKey = :trackKey")
    suspend fun getAnalysis(trackKey: String): AudioAnalysisEntity?

    @Query("SELECT * FROM audio_analysis")
    suspend fun getAllAnalyses(): List<AudioAnalysisEntity>

    @Query("SELECT * FROM audio_analysis WHERE status = 'READY'")
    suspend fun getReadyAnalyses(): List<AudioAnalysisEntity>

    @Query(
        """
        SELECT * FROM audio_analysis
        WHERE status IN ('QUEUED', 'STALE', 'ERROR') AND orphaned = 0
        ORDER BY CASE status WHEN 'QUEUED' THEN 0 WHEN 'STALE' THEN 1 ELSE 2 END,
                 lastAttemptAt ASC
        LIMIT :limit
        """,
    )
    suspend fun nextAnalysisBatch(limit: Int): List<AudioAnalysisEntity>

    @Query(
        """
        SELECT * FROM audio_analysis
        WHERE status = 'READY' AND similarityIndexedVersion < :version AND orphaned = 0
        ORDER BY analyzedAt ASC
        LIMIT :limit
        """,
    )
    suspend fun nextSimilarityBatch(version: Int, limit: Int): List<AudioAnalysisEntity>

    @Query("SELECT COUNT(*) FROM audio_analysis WHERE status IN ('QUEUED', 'STALE') AND orphaned = 0")
    suspend fun pendingAnalysisCount(): Int

    @Query(
        """
        SELECT COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN status = 'READY' THEN 1 ELSE 0 END), 0) AS ready,
               COALESCE(SUM(CASE WHEN status IN ('QUEUED', 'STALE') THEN 1 ELSE 0 END), 0) AS queued,
               COALESCE(SUM(CASE WHEN status IN ('ERROR', 'UNSUPPORTED') THEN 1 ELSE 0 END), 0) AS errors,
               COALESCE(SUM(CASE WHEN status IN ('DECODING', 'ANALYZING', 'INDEXING') THEN 1 ELSE 0 END), 0) AS active
        FROM audio_analysis WHERE orphaned = 0
        """,
    )
    fun observeProgress(): Flow<AnalysisProgressRow>

    @Upsert
    suspend fun upsertAnalysis(entity: AudioAnalysisEntity)

    @Upsert
    suspend fun upsertAnalyses(entities: List<AudioAnalysisEntity>)

    @Query(
        """
        UPDATE audio_analysis
        SET status = :status, progress = :progress, lastError = :lastError,
            lastAttemptAt = :attemptedAt
        WHERE trackKey = :trackKey
        """,
    )
    suspend fun updateAnalysisState(
        trackKey: String,
        status: String,
        progress: Float,
        lastError: String,
        attemptedAt: Long,
    )

    @Query(
        """
        UPDATE audio_analysis
        SET status = 'QUEUED', progress = 0, lastError = '', lastAttemptAt = 0
        WHERE trackKey = :trackKey
        """,
    )
    suspend fun prioritizeAnalysis(trackKey: String)

    @Query("UPDATE audio_analysis SET similarityIndexedVersion = :version WHERE trackKey = :trackKey")
    suspend fun markSimilarityIndexed(trackKey: String, version: Int)

    @Query("UPDATE audio_analysis SET orphaned = 1 WHERE trackKey NOT IN (:activeKeys)")
    suspend fun markMissingAsOrphaned(activeKeys: List<String>)

    @Query("UPDATE audio_analysis SET orphaned = 1")
    suspend fun markAllOrphaned()

    @Query("UPDATE audio_analysis SET orphaned = 0 WHERE trackKey IN (:activeKeys)")
    suspend fun restoreActive(activeKeys: List<String>)

    @Query("UPDATE audio_analysis SET orphaned = 1 WHERE trackKey IN (:trackKeys)")
    suspend fun markKeysOrphaned(trackKeys: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertListeningEvent(event: ListeningEventEntity)

    @Query("SELECT * FROM listening_events ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecentEvents(limit: Int): Flow<List<ListeningEventEntity>>

    @Query("DELETE FROM listening_events")
    suspend fun clearListeningEvents()

    @Query("SELECT * FROM track_preferences WHERE trackKey = :trackKey")
    suspend fun getPreference(trackKey: String): TrackPreferenceEntity?

    @Query("SELECT * FROM track_preferences")
    fun observePreferences(): Flow<List<TrackPreferenceEntity>>

    @Query(
        """
        SELECT * FROM track_preferences
        WHERE playCount > 0
        ORDER BY playCount DESC, lastPlayedAt DESC
        LIMIT :limit
        """,
    )
    fun observeTopPreferences(limit: Int): Flow<List<TrackPreferenceEntity>>

    @Query(
        """
        SELECT trackKey FROM listening_events
        GROUP BY trackKey
        ORDER BY MAX(endedAt) DESC
        LIMIT :limit
        """,
    )
    fun observeRecentTrackKeys(limit: Int): Flow<List<String>>

    @Upsert
    suspend fun upsertPreference(preference: TrackPreferenceEntity)

    @Query("SELECT * FROM track_similarity WHERE sourceTrackKey = :trackKey ORDER BY score DESC LIMIT :limit")
    suspend fun neighbors(trackKey: String, limit: Int): List<TrackSimilarityEntity>

    @Query("DELETE FROM track_similarity WHERE sourceTrackKey = :trackKey")
    suspend fun deleteSimilarities(trackKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSimilarities(rows: List<TrackSimilarityEntity>)

    @Transaction
    suspend fun replaceSimilarities(trackKey: String, rows: List<TrackSimilarityEntity>) {
        deleteSimilarities(trackKey)
        insertSimilarities(rows)
    }

    @Query(
        "SELECT * FROM auto_eq_profiles WHERE trackKey = :trackKey AND outputDeviceKey = :outputDeviceKey",
    )
    suspend fun getAutoEqProfile(trackKey: String, outputDeviceKey: String): AutoEqProfileEntity?

    @Upsert
    suspend fun upsertAutoEqProfile(profile: AutoEqProfileEntity)

    @Query("SELECT * FROM smart_gain WHERE trackKey = :trackKey AND mode = :mode")
    suspend fun getSmartGain(trackKey: String, mode: String): SmartGainEntity?

    @Upsert
    suspend fun upsertSmartGain(entity: SmartGainEntity)

    @Query("SELECT * FROM library_issues WHERE resolvedAt IS NULL ORDER BY severity DESC, detectedAt DESC")
    fun observeLibraryIssues(): Flow<List<LibraryIssueEntity>>

    @Query("DELETE FROM library_issues")
    suspend fun clearLibraryIssues()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLibraryIssues(issues: List<LibraryIssueEntity>)

    @Transaction
    suspend fun replaceLibraryIssues(issues: List<LibraryIssueEntity>) {
        clearLibraryIssues()
        insertLibraryIssues(issues)
    }

    @Query("DELETE FROM track_similarity")
    suspend fun clearSimilarities()

    @Query("DELETE FROM auto_eq_profiles")
    suspend fun clearAutoEqProfiles()

    @Query("DELETE FROM smart_gain")
    suspend fun clearSmartGain()

    @Query("DELETE FROM audio_analysis")
    suspend fun clearAnalyses()
}
