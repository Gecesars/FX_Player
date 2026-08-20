package com.example.fxmusicplayer.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.example.fxmusicplayer.model.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MusicRepository(context: Context) {
    private val applicationContext = context.applicationContext
    private val resolver = applicationContext.contentResolver
    private val inventory = InventoryCatalog(applicationContext)
    private val editorial = EditorialCatalog(applicationContext)

    suspend fun loadTracks(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.GENRE)
            }
        }.toTypedArray()

        val tracks = mutableListOf<AudioTrack>()
        resolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val trackColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val displayNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateAddedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            }
            val genreColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val displayName = cursor.getString(displayNameColumn).orEmpty()
                val sizeBytes = cursor.getLong(sizeColumn).coerceAtLeast(0L)
                val rawPath = cursor.getString(pathColumn).orEmpty()
                val inventoryTrack = inventory.find(displayName, sizeBytes, rawPath)
                val mediaStoreDurationMs = cursor.getLong(durationColumn).coerceAtLeast(0L)
                if (mediaStoreDurationMs <= 0L && inventoryTrack?.ready != true) continue
                val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rawPath.trimEnd('/').substringAfterLast('/').ifBlank { "Armazenamento" }
                } else {
                    File(rawPath).parentFile?.name.orEmpty().ifBlank { "Armazenamento" }
                }
                tracks += AudioTrack(
                    id = id,
                    title = cleanMetadata(
                        cursor.getString(titleColumn),
                        inventoryTrack?.title.orIfBlank(displayName.substringBeforeLast('.')),
                    ),
                    artist = MetadataNormalizer.canonicalArtist(
                        cleanMetadata(
                            cursor.getString(artistColumn),
                            inventoryTrack?.artist.orIfBlank("Artista desconhecido"),
                        ),
                    ),
                    album = cleanMetadata(
                        cursor.getString(albumColumn),
                        inventoryTrack?.album.orIfBlank("Álbum desconhecido"),
                    ),
                    albumId = cursor.getLong(albumIdColumn),
                    genre = if (genreColumn >= 0) {
                        cleanMetadata(
                            cursor.getString(genreColumn),
                            inventoryTrack?.genre.orIfBlank("Sem gênero"),
                        )
                    } else {
                        inventoryTrack?.genre.orIfBlank("Sem gênero")
                    },
                    durationMs = mediaStoreDurationMs.takeIf { it > 0L }
                        ?: inventoryTrack?.durationMs.orZeroLong(),
                    trackNumber = cursor.getInt(trackColumn)
                        .let { if (it > 1000) it % 1000 else it }
                        .takeIf { it > 0 } ?: inventoryTrack?.track.orZero(),
                    year = cursor.getInt(yearColumn).takeIf { it > 0 }
                        ?: inventoryTrack?.year.orZero(),
                    mimeType = cursor.getString(mimeColumn).orEmpty(),
                    displayName = displayName,
                    folder = folder,
                    sizeBytes = sizeBytes,
                    dateAddedSeconds = cursor.getLong(dateAddedColumn),
                    contentUri = ContentUris.withAppendedId(collection, id),
                    sourceCodec = inventoryTrack?.codec.orEmpty(),
                    sourceContainer = inventoryTrack?.container.orEmpty(),
                    compatibility = inventoryTrack?.compatibility ?: "device_media_store",
                    recoveredSecondsLost = inventoryTrack?.recoveredSecondsLost ?: 0.0,
                    editorial = editorial.find(displayName),
                    sourceId = inventoryTrack?.sourceId.orEmpty(),
                    sourceMd5 = inventoryTrack?.sourceMd5.orEmpty(),
                    relativePath = rawPath.replace('\\', '/').trim('/'),
                )
            }
        }
        tracks
    }

    private fun cleanMetadata(value: String?, fallback: String): String =
        value?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING } ?: fallback

    private fun String?.orIfBlank(fallback: String): String =
        this?.takeUnless(String::isBlank) ?: fallback

    private fun Int?.orZero(): Int = this ?: 0

    private fun Long?.orZeroLong(): Long = this ?: 0L
}
