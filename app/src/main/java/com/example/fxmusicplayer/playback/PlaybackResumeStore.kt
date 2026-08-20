package com.example.fxmusicplayer.playback

import android.content.Context
import androidx.core.content.edit

internal data class PlaybackResumePoint(
    val mediaId: Long,
    val positionMs: Long,
)

internal class PlaybackResumeStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun save(mediaId: String?, positionMs: Long) {
        val stableId = mediaId?.toLongOrNull() ?: return
        preferences.edit {
            putLong(KEY_MEDIA_ID, stableId)
            putLong(KEY_POSITION_MS, positionMs.coerceAtLeast(0L))
        }
    }

    fun load(): PlaybackResumePoint? {
        if (!preferences.contains(KEY_MEDIA_ID)) return null
        return PlaybackResumePoint(
            mediaId = preferences.getLong(KEY_MEDIA_ID, -1L),
            positionMs = preferences.getLong(KEY_POSITION_MS, 0L).coerceAtLeast(0L),
        ).takeIf { it.mediaId >= 0L }
    }

    private companion object {
        const val PREFERENCES_NAME = "playback_resume"
        const val KEY_MEDIA_ID = "media_id"
        const val KEY_POSITION_MS = "position_ms"
    }
}
