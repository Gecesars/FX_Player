package com.example.fxmusicplayer.data.editorial

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "editorial_tracks")
data class EditorialTrackEntity(
    @PrimaryKey val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val displayName: String,
    val contentUri: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val status: String,
    val text: String,
    val factType: String,
    val sourceLabel: String,
    val sourceUrl: String,
    val provider: String,
    val confidence: Double,
    val imageId: String?,
    val hasEmbeddedArtwork: Boolean,
    val fetchedAt: Long,
    val retryAfter: Long,
    val attemptCount: Int,
    val lastError: String,
)

@Entity(tableName = "editorial_images")
data class EditorialImageEntity(
    @PrimaryKey val imageId: String,
    val localPath: String,
    val sourceUrl: String,
    val description: String,
    val author: String,
    val attribution: String,
    val licenseName: String,
    val licenseUrl: String,
    val sha256: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val fetchedAt: Long,
)

data class EditorialTrackWithImage(
    @Embedded val track: EditorialTrackEntity,
    @Relation(
        parentColumn = "imageId",
        entityColumn = "imageId",
    )
    val image: EditorialImageEntity?,
)

enum class EditorialStatus {
    QUEUED,
    LOADING,
    READY,
    NOT_FOUND,
    ERROR,
}
