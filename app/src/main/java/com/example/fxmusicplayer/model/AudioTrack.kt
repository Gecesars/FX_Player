package com.example.fxmusicplayer.model

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import java.util.Locale

data class EditorialContext(
    val text: String,
    val sourceLabel: String,
    val sourceUrl: String,
    val imageAsset: String,
    val imageDescription: String,
    val imageAttribution: String,
    val imageSourceUrl: String,
    val hasEmbeddedArtwork: Boolean,
    val imageLocalPath: String = "",
    val imageLicense: String = "",
    val imageLicenseUrl: String = "",
    val provider: String = "bundled",
    val factType: String = "curiosity",
    val confidence: Double = 1.0,
    val status: String = "READY",
)

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val mimeType: String,
    val displayName: String,
    val folder: String,
    val sizeBytes: Long,
    val dateAddedSeconds: Long,
    val contentUri: Uri,
    val sourceCodec: String = "",
    val sourceContainer: String = "",
    val compatibility: String = "device_media_store",
    val recoveredSecondsLost: Double = 0.0,
    val editorial: EditorialContext? = null,
    val sourceId: String = "",
    val sourceMd5: String = "",
    val relativePath: String = "",
) {
    val editorialKey: String by lazy(LazyThreadSafetyMode.NONE) {
        TrackIdentity.key(
            sourceId = sourceId,
            sourceMd5 = sourceMd5,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
        )
    }

    val format: String
        get() = displayName.substringAfterLast('.', "").ifBlank {
            mimeType.substringAfterLast('/', "audio")
        }.uppercase(Locale.ROOT)

    fun asMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putString(EditorialTrackDescriptor.EXTRA_TRACK_KEY, editorialKey)
            putString(EditorialTrackDescriptor.EXTRA_TITLE, title)
            putString(EditorialTrackDescriptor.EXTRA_ARTIST, artist)
            putString(EditorialTrackDescriptor.EXTRA_ALBUM, album)
            putString(EditorialTrackDescriptor.EXTRA_DISPLAY_NAME, displayName)
            putString(EditorialTrackDescriptor.EXTRA_CONTENT_URI, contentUri.toString())
            putLong(EditorialTrackDescriptor.EXTRA_DURATION_MS, durationMs)
            putLong(EditorialTrackDescriptor.EXTRA_SIZE_BYTES, sizeBytes)
            IntelligenceTrackDescriptor(
                trackKey = editorialKey,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                year = year,
                contentUri = contentUri.toString(),
                durationMs = durationMs,
                sizeBytes = sizeBytes,
                sourceFingerprint = sourceMd5,
            ).writeTo(this)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setIsPlayable(true)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }
}
