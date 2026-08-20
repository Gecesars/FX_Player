package com.example.fxmusicplayer.model

import android.os.Bundle
import androidx.media3.common.MediaItem

data class IntelligenceTrackDescriptor(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val contentUri: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val sourceFingerprint: String,
) {
    fun writeTo(bundle: Bundle) {
        bundle.putString(EXTRA_TRACK_KEY, trackKey)
        bundle.putString(EXTRA_GENRE, genre)
        bundle.putInt(EXTRA_YEAR, year)
        bundle.putString(EXTRA_SOURCE_FINGERPRINT, sourceFingerprint)
    }

    companion object {
        const val EXTRA_TRACK_KEY = "intelligence.track_key"
        const val EXTRA_GENRE = "intelligence.genre"
        const val EXTRA_YEAR = "intelligence.year"
        const val EXTRA_SOURCE_FINGERPRINT = "intelligence.source_fingerprint"
        const val EXTRA_RADIO_NARRATION = "intelligence.radio_narration"

        fun from(mediaItem: MediaItem?): IntelligenceTrackDescriptor? {
            val extras = mediaItem?.mediaMetadata?.extras ?: return null
            if (extras.getBoolean(EXTRA_RADIO_NARRATION, false)) return null
            val editorial = EditorialTrackDescriptor.from(mediaItem) ?: return null
            val key = extras.getString(EXTRA_TRACK_KEY).orEmpty().ifBlank { editorial.trackKey }
            return IntelligenceTrackDescriptor(
                trackKey = key,
                title = editorial.title,
                artist = editorial.artist,
                album = editorial.album,
                genre = extras.getString(EXTRA_GENRE).orEmpty(),
                year = extras.getInt(EXTRA_YEAR, 0),
                contentUri = editorial.contentUri,
                durationMs = editorial.durationMs,
                sizeBytes = editorial.sizeBytes,
                sourceFingerprint = extras.getString(EXTRA_SOURCE_FINGERPRINT).orEmpty(),
            )
        }
    }
}
