package com.example.fxmusicplayer.data.intelligence.db

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "audio_analysis",
    indices = [
        Index("status"),
        Index("artist"),
        Index("sourceFingerprint"),
        Index("similarityIndexedVersion"),
    ],
    primaryKeys = ["trackKey"],
)
data class AudioAnalysisEntity(
    val trackKey: String,
    val analysisVersion: Int,
    val analyzedAt: Long,
    val sourceFingerprint: String,
    val sourceUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitrate: Int,
    val integratedLufs: Double?,
    val loudnessRangeLu: Double?,
    val truePeakDbtp: Double?,
    val rmsDbfs: Double?,
    val crestFactorDb: Double?,
    val bpm: Double?,
    val bpmConfidence: Double?,
    val musicalKey: String?,
    val keyConfidence: Double?,
    val lowEnergy: Double?,
    val lowMidEnergy: Double?,
    val midEnergy: Double?,
    val highMidEnergy: Double?,
    val highEnergy: Double?,
    val spectralCentroid: Double?,
    val spectralRolloff: Double?,
    val spectralFlatness: Double?,
    val zeroCrossingRate: Double?,
    val introSilenceMs: Long?,
    val outroSilenceMs: Long?,
    val energyScore: Double?,
    val brightnessScore: Double?,
    val dynamicScore: Double?,
    val perceptualFingerprint: String,
    val measurementMethod: String,
    val status: String,
    val progress: Float,
    val lastError: String,
    val lastAttemptAt: Long,
    val similarityIndexedVersion: Int,
    val orphaned: Boolean,
)

@Entity(
    tableName = "listening_events",
    indices = [Index("trackKey"), Index("startedAt")],
    primaryKeys = ["id"],
)
data class ListeningEventEntity(
    val id: String,
    val trackKey: String,
    val startedAt: Long,
    val endedAt: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val completedRatio: Double,
    val source: String,
    val context: String,
    val manuallySkipped: Boolean,
    val favoriteStateAtPlay: Boolean,
    val outputDeviceKey: String,
    val qualified: Boolean,
)

@Entity(tableName = "track_preferences", primaryKeys = ["trackKey"])
data class TrackPreferenceEntity(
    val trackKey: String,
    val playCount: Int,
    val skipCount: Int,
    val completionRate: Double,
    val lastPlayedAt: Long,
    val firstPlayedAt: Long,
    val favoriteScore: Double,
    val learnedAffinity: Double,
    val updatedAt: Long,
)

@Entity(
    tableName = "track_similarity",
    primaryKeys = ["sourceTrackKey", "targetTrackKey"],
    indices = [Index("sourceTrackKey"), Index("score")],
)
data class TrackSimilarityEntity(
    val sourceTrackKey: String,
    val targetTrackKey: String,
    val score: Double,
    val method: String,
    val version: Int,
)

@Entity(
    tableName = "auto_eq_profiles",
    primaryKeys = ["trackKey", "outputDeviceKey"],
)
data class AutoEqProfileEntity(
    val trackKey: String,
    val outputDeviceKey: String,
    val correctionBands: String,
    val strength: Int,
    val confidence: Double,
    val analyzerVersion: Int,
    val enabled: Boolean,
    val updatedAt: Long,
)

@Entity(
    tableName = "smart_gain",
    primaryKeys = ["trackKey", "mode"],
)
data class SmartGainEntity(
    val trackKey: String,
    val targetLufs: Double,
    val calculatedGainDb: Double,
    val truePeakHeadroomDb: Double,
    val eqHeadroomDb: Double,
    val finalSafeGainDb: Double,
    val mode: String,
    val calculationVersion: Int,
    val updatedAt: Long,
)

@Entity(
    tableName = "library_issues",
    primaryKeys = ["issueId"],
    indices = [Index("trackKey"), Index("type"), Index("severity")],
)
data class LibraryIssueEntity(
    val issueId: String,
    val trackKey: String,
    val relatedTrackKey: String?,
    val type: String,
    val severity: String,
    val confidence: Double,
    val message: String,
    val recommendation: String,
    val detectedAt: Long,
    val resolvedAt: Long?,
)

data class AnalysisProgressRow(
    val total: Int,
    val ready: Int,
    val queued: Int,
    val errors: Int,
    val active: Int,
)
