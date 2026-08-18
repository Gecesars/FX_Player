package com.example.fxmusicplayer.data.editorial

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface EditorialDao {
    @Transaction
    @Query("SELECT * FROM editorial_tracks WHERE trackKey = :trackKey")
    fun observe(trackKey: String): Flow<EditorialTrackWithImage?>

    @Transaction
    @Query("SELECT * FROM editorial_tracks WHERE trackKey = :trackKey")
    suspend fun get(trackKey: String): EditorialTrackWithImage?

    @Upsert
    suspend fun upsertTrack(track: EditorialTrackEntity)

    @Upsert
    suspend fun upsertImage(image: EditorialImageEntity)

    @Transaction
    suspend fun upsertContent(
        track: EditorialTrackEntity,
        image: EditorialImageEntity?,
    ) {
        if (image != null) upsertImage(image)
        upsertTrack(track)
    }

    @Query(
        """
        UPDATE editorial_tracks
        SET status = :status,
            fetchedAt = :fetchedAt,
            retryAfter = :retryAfter,
            attemptCount = :attemptCount,
            lastError = :lastError
        WHERE trackKey = :trackKey
        """,
    )
    suspend fun updateFetchState(
        trackKey: String,
        status: String,
        fetchedAt: Long,
        retryAfter: Long,
        attemptCount: Int,
        lastError: String,
    )
}
