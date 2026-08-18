package com.example.fxmusicplayer.model

import androidx.media3.common.MediaItem
import androidx.work.Data
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

object TrackIdentity {
    fun key(
        sourceId: String,
        sourceMd5: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        sizeBytes: Long,
    ): String {
        val identity = when {
            sourceId.isNotBlank() -> "drive:${sourceId.trim()}"
            sourceMd5.isNotBlank() -> "md5:${sourceMd5.trim().lowercase(Locale.ROOT)}"
            else -> listOf(
                normalize(title),
                normalize(artist),
                normalize(album),
                (durationMs.coerceAtLeast(0L) / 2_000L).toString(),
                sizeBytes.coerceAtLeast(0L).toString(),
            ).joinToString("|")
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    internal fun normalize(value: String): String = Normalizer
        .normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
}

data class EditorialTrackDescriptor(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String,
    val displayName: String,
    val contentUri: String,
    val durationMs: Long,
    val sizeBytes: Long,
) {
    fun toWorkData(): Data = Data.Builder()
        .putString(EXTRA_TRACK_KEY, trackKey)
        .putString(EXTRA_TITLE, title)
        .putString(EXTRA_ARTIST, artist)
        .putString(EXTRA_ALBUM, album)
        .putString(EXTRA_DISPLAY_NAME, displayName)
        .putString(EXTRA_CONTENT_URI, contentUri)
        .putLong(EXTRA_DURATION_MS, durationMs)
        .putLong(EXTRA_SIZE_BYTES, sizeBytes)
        .build()

    companion object {
        const val EXTRA_TRACK_KEY = "editorial.track_key"
        const val EXTRA_TITLE = "editorial.title"
        const val EXTRA_ARTIST = "editorial.artist"
        const val EXTRA_ALBUM = "editorial.album"
        const val EXTRA_DISPLAY_NAME = "editorial.display_name"
        const val EXTRA_CONTENT_URI = "editorial.content_uri"
        const val EXTRA_DURATION_MS = "editorial.duration_ms"
        const val EXTRA_SIZE_BYTES = "editorial.size_bytes"

        fun from(mediaItem: MediaItem?): EditorialTrackDescriptor? {
            val extras = mediaItem?.mediaMetadata?.extras ?: return null
            val key = extras.getString(EXTRA_TRACK_KEY).orEmpty()
            if (key.isBlank()) return null
            return EditorialTrackDescriptor(
                trackKey = key,
                title = extras.getString(EXTRA_TITLE).orEmpty(),
                artist = extras.getString(EXTRA_ARTIST).orEmpty(),
                album = extras.getString(EXTRA_ALBUM).orEmpty(),
                displayName = extras.getString(EXTRA_DISPLAY_NAME).orEmpty(),
                contentUri = extras.getString(EXTRA_CONTENT_URI).orEmpty(),
                durationMs = extras.getLong(EXTRA_DURATION_MS),
                sizeBytes = extras.getLong(EXTRA_SIZE_BYTES),
            )
        }

        fun from(data: Data): EditorialTrackDescriptor? {
            val key = data.getString(EXTRA_TRACK_KEY).orEmpty()
            if (key.isBlank()) return null
            return EditorialTrackDescriptor(
                trackKey = key,
                title = data.getString(EXTRA_TITLE).orEmpty(),
                artist = data.getString(EXTRA_ARTIST).orEmpty(),
                album = data.getString(EXTRA_ALBUM).orEmpty(),
                displayName = data.getString(EXTRA_DISPLAY_NAME).orEmpty(),
                contentUri = data.getString(EXTRA_CONTENT_URI).orEmpty(),
                durationMs = data.getLong(EXTRA_DURATION_MS, 0L),
                sizeBytes = data.getLong(EXTRA_SIZE_BYTES, 0L),
            )
        }
    }
}
