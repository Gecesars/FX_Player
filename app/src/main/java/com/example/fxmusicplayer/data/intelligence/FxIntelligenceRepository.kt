package com.example.fxmusicplayer.data.intelligence

import android.content.Context
import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.AutoEqProfileEntity
import com.example.fxmusicplayer.data.intelligence.db.FxIntelligenceDatabase
import com.example.fxmusicplayer.data.intelligence.db.IntelligenceDao
import com.example.fxmusicplayer.data.intelligence.db.LibraryIssueEntity
import com.example.fxmusicplayer.data.intelligence.db.ListeningEventEntity
import com.example.fxmusicplayer.data.intelligence.db.SmartGainEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackSimilarityEntity
import com.example.fxmusicplayer.intelligence.model.AUDIO_ANALYSIS_VERSION
import com.example.fxmusicplayer.intelligence.model.AnalysisProgress
import com.example.fxmusicplayer.intelligence.model.AnalysisStatus
import com.example.fxmusicplayer.model.AudioTrack
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ListeningSession(
    val trackKey: String,
    val startedAt: Long,
    val endedAt: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val source: String = "library",
    val context: String = "manual",
    val manuallySkipped: Boolean = false,
    val favoriteStateAtPlay: Boolean = false,
    val outputDeviceKey: String = "unknown",
)

enum class PreferenceSignal {
    FAVORITE_ADDED,
    FAVORITE_REMOVED,
    PLAYLIST_ADDED,
    MANUAL_SEARCH_PLAY,
    REPLAY,
}

class FxIntelligenceRepository(
    context: Context,
    private val dao: IntelligenceDao = FxIntelligenceDatabase.get(context).intelligenceDao(),
) {
    private val preferenceMutex = Mutex()

    val analyses: Flow<List<AudioAnalysisEntity>> = dao.observeAllAnalyses()
    val preferences: Flow<List<TrackPreferenceEntity>> = dao.observePreferences()
    val issues: Flow<List<LibraryIssueEntity>> = dao.observeLibraryIssues()
    val recentEvents: Flow<List<ListeningEventEntity>> = dao.observeRecentEvents(200)
    val progress: Flow<AnalysisProgress> = dao.observeProgress().map { row ->
        AnalysisProgress(
            total = row.total,
            ready = row.ready,
            queued = row.queued,
            errors = row.errors,
            active = row.active,
        )
    }

    fun observeAnalysis(trackKey: String): Flow<AudioAnalysisEntity?> = dao.observeAnalysis(trackKey)

    fun observeTopPreferences(limit: Int): Flow<List<TrackPreferenceEntity>> =
        dao.observeTopPreferences(limit)

    fun observeRecentTrackKeys(limit: Int): Flow<List<String>> =
        dao.observeRecentTrackKeys(limit)

    suspend fun analysis(trackKey: String): AudioAnalysisEntity? = dao.getAnalysis(trackKey)

    suspend fun readyAnalyses(): List<AudioAnalysisEntity> = dao.getReadyAnalyses()

    suspend fun prioritizeAnalysis(trackKey: String) = dao.prioritizeAnalysis(trackKey)

    suspend fun syncLibrary(tracks: List<AudioTrack>) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existingByKey = dao.getAllAnalyses().associateBy(AudioAnalysisEntity::trackKey)
        val rows = tracks.mapNotNull { track ->
            val fingerprint = track.sourceMd5.takeIf(String::isNotBlank)
                ?: "${track.contentUri}|${track.sizeBytes}|${track.durationMs}"
            val existing = existingByKey[track.editorialKey]
            val updated = when {
                existing == null -> emptyAnalysis(track, fingerprint, now)
                existing.sourceFingerprint != fingerprint -> existing.copy(
                    analysisVersion = AUDIO_ANALYSIS_VERSION,
                    sourceFingerprint = fingerprint,
                    sourceUri = track.contentUri.toString(),
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    genre = track.genre,
                    year = track.year,
                    durationMs = track.durationMs,
                    sizeBytes = track.sizeBytes,
                    status = AnalysisStatus.STALE.name,
                    progress = 0f,
                    lastError = "Arquivo de origem alterado",
                    similarityIndexedVersion = 0,
                    orphaned = false,
                )
                existing.analysisVersion < AUDIO_ANALYSIS_VERSION -> existing.copy(
                    analysisVersion = AUDIO_ANALYSIS_VERSION,
                    sourceUri = track.contentUri.toString(),
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    genre = track.genre,
                    year = track.year,
                    durationMs = track.durationMs,
                    sizeBytes = track.sizeBytes,
                    status = AnalysisStatus.STALE.name,
                    progress = 0f,
                    lastError = "Analisador atualizado",
                    similarityIndexedVersion = 0,
                    orphaned = false,
                )
                else -> existing.copy(
                    sourceUri = track.contentUri.toString(),
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    genre = track.genre,
                    year = track.year,
                    durationMs = track.durationMs,
                    sizeBytes = track.sizeBytes,
                    orphaned = false,
                )
            }
            updated.takeUnless { it == existing }
        }
        if (rows.isNotEmpty()) dao.upsertAnalyses(rows)

        if (tracks.isEmpty()) {
            dao.markAllOrphaned()
        } else {
            val activeKeys = tracks.asSequence().map(AudioTrack::editorialKey).toHashSet()
            existingByKey.values.asSequence()
                .filter { !it.orphaned && it.trackKey !in activeKeys }
                .map(AudioAnalysisEntity::trackKey)
                .chunked(ORPHAN_UPDATE_BATCH_SIZE)
                .forEach { dao.markKeysOrphaned(it) }
        }
    }

    suspend fun recordListeningSession(session: ListeningSession, learningPaused: Boolean) {
        val duration = session.durationMs.coerceAtLeast(1L)
        val listened = session.listenedMs.coerceIn(0L, duration)
        val ratio = (listened.toDouble() / duration.toDouble()).coerceIn(0.0, 1.0)
        val threshold = minOf(30_000L, (duration / 4L).coerceAtLeast(1_000L))
        val qualified = listened >= threshold
        dao.insertListeningEvent(
            ListeningEventEntity(
                id = UUID.randomUUID().toString(),
                trackKey = session.trackKey,
                startedAt = session.startedAt,
                endedAt = session.endedAt,
                listenedMs = listened,
                durationMs = duration,
                completedRatio = ratio,
                source = session.source,
                context = session.context,
                manuallySkipped = session.manuallySkipped,
                favoriteStateAtPlay = session.favoriteStateAtPlay,
                outputDeviceKey = session.outputDeviceKey,
                qualified = qualified,
            ),
        )
        if (!qualified || learningPaused) return
        preferenceMutex.withLock {
            val now = System.currentTimeMillis()
            val current = dao.getPreference(session.trackKey) ?: TrackPreferenceEntity(
                trackKey = session.trackKey,
                playCount = 0,
                skipCount = 0,
                completionRate = 0.0,
                lastPlayedAt = 0L,
                firstPlayedAt = session.startedAt,
                favoriteScore = if (session.favoriteStateAtPlay) 1.0 else 0.0,
                learnedAffinity = 0.5,
                updatedAt = now,
            )
            val newPlayCount = current.playCount + 1
            val completion = (
                current.completionRate * current.playCount.toDouble() + ratio
                ) / newPlayCount.toDouble()
            val skipCount = current.skipCount + if (session.manuallySkipped && ratio < 0.5) 1 else 0
            val affinity = calculateAffinity(
                completionRate = completion,
                playCount = newPlayCount,
                skipCount = skipCount,
                favoriteScore = current.favoriteScore,
            )
            dao.upsertPreference(
                current.copy(
                    playCount = newPlayCount,
                    skipCount = skipCount,
                    completionRate = completion,
                    lastPlayedAt = session.endedAt,
                    firstPlayedAt = current.firstPlayedAt.takeIf { it > 0 } ?: session.startedAt,
                    learnedAffinity = affinity,
                    updatedAt = now,
                ),
            )
        }
    }

    suspend fun recordPreferenceSignal(trackKey: String, signal: PreferenceSignal) =
        preferenceMutex.withLock {
            val now = System.currentTimeMillis()
            val current = dao.getPreference(trackKey) ?: TrackPreferenceEntity(
                trackKey = trackKey,
                playCount = 0,
                skipCount = 0,
                completionRate = 0.0,
                lastPlayedAt = 0L,
                firstPlayedAt = 0L,
                favoriteScore = 0.0,
                learnedAffinity = 0.5,
                updatedAt = now,
            )
            val favorite = when (signal) {
                PreferenceSignal.FAVORITE_ADDED -> 1.0
                PreferenceSignal.FAVORITE_REMOVED -> 0.0
                PreferenceSignal.PLAYLIST_ADDED -> (current.favoriteScore + 0.15).coerceAtMost(1.0)
                else -> current.favoriteScore
            }
            val playBonus = when (signal) {
                PreferenceSignal.MANUAL_SEARCH_PLAY -> 0.05
                PreferenceSignal.REPLAY -> 0.08
                else -> 0.0
            }
            dao.upsertPreference(
                current.copy(
                    favoriteScore = favorite,
                    learnedAffinity = (calculateAffinity(
                        current.completionRate,
                        current.playCount,
                        current.skipCount,
                        favorite,
                    ) + playBonus).coerceIn(0.0, 1.0),
                    updatedAt = now,
                ),
            )
        }

    suspend fun neighbors(trackKey: String, limit: Int = 20): List<TrackSimilarityEntity> =
        dao.neighbors(trackKey, limit)

    suspend fun autoEq(trackKey: String, outputDeviceKey: String): AutoEqProfileEntity? =
        dao.getAutoEqProfile(trackKey, outputDeviceKey)

    suspend fun saveAutoEq(profile: AutoEqProfileEntity) = dao.upsertAutoEqProfile(profile)

    suspend fun smartGain(trackKey: String, mode: String): SmartGainEntity? =
        dao.getSmartGain(trackKey, mode)

    suspend fun saveSmartGain(entity: SmartGainEntity) = dao.upsertSmartGain(entity)

    suspend fun clearHistory() = dao.clearListeningEvents()

    suspend fun clearDerivedIntelligence() {
        dao.clearSimilarities()
        dao.clearAutoEqProfiles()
        dao.clearSmartGain()
        dao.clearLibraryIssues()
        dao.clearAnalyses()
    }

    private fun emptyAnalysis(track: AudioTrack, fingerprint: String, now: Long) =
        AudioAnalysisEntity(
            trackKey = track.editorialKey,
            analysisVersion = AUDIO_ANALYSIS_VERSION,
            analyzedAt = 0L,
            sourceFingerprint = fingerprint,
            sourceUri = track.contentUri.toString(),
            title = track.title,
            artist = track.artist,
            album = track.album,
            genre = track.genre,
            year = track.year,
            durationMs = track.durationMs,
            sizeBytes = track.sizeBytes,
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
            status = AnalysisStatus.QUEUED.name,
            progress = 0f,
            lastError = "",
            lastAttemptAt = now,
            similarityIndexedVersion = 0,
            orphaned = false,
        )

    private fun calculateAffinity(
        completionRate: Double,
        playCount: Int,
        skipCount: Int,
        favoriteScore: Double,
    ): Double {
        val reliability = (playCount.toDouble() / 8.0).coerceIn(0.0, 1.0)
        val skipRatio = if (playCount == 0) 0.0 else skipCount.toDouble() / playCount.toDouble()
        return (
            completionRate * 0.45 +
                favoriteScore * 0.35 +
                reliability * 0.20 -
                skipRatio.coerceIn(0.0, 1.0) * 0.35
            ).coerceIn(0.0, 1.0)
    }

    private companion object {
        const val ORPHAN_UPDATE_BATCH_SIZE = 500
    }
}

object FxIntelligenceRuntime {
    @Volatile
    private var repository: FxIntelligenceRepository? = null

    fun repository(context: Context): FxIntelligenceRepository = repository ?: synchronized(this) {
        repository ?: FxIntelligenceRepository(context.applicationContext).also { repository = it }
    }
}
