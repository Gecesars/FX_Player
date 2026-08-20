package com.example.fxmusicplayer.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import java.util.Locale

internal data class InventoryTrack(
    val sourceId: String,
    val sourceMd5: String,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val genre: String,
    val composer: String,
    val year: Int,
    val track: Int,
    val disc: Int,
    val codec: String,
    val container: String,
    val compatibility: String,
    val ready: Boolean,
    val durationMs: Long,
    val recoveredSecondsLost: Double,
    val sizeBytes: Long,
)

/**
 * Catálogo técnico gerado no computador após a validação real dos arquivos.
 * O MediaStore continua sendo a fonte da biblioteca; este catálogo apenas
 * completa tags ausentes e mantém a rastreabilidade das conversões.
 */
internal class InventoryCatalog(context: Context) {
    private val assets = context.applicationContext.assets

    private val tracks: List<Pair<String, InventoryTrack>> by lazy(
        LazyThreadSafetyMode.SYNCHRONIZED,
    ) { loadTracks() }

    private val tracksByNameAndSize by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        tracks.filter { it.second.sizeBytes > 0L }
            .groupBy { (name, track) -> "$name|${track.sizeBytes}" }
            .mapNotNull { (key, matches) ->
                matches.singleOrNull()?.second?.let { key to it }
            }
            .toMap()
    }

    private val localTracksByPathAndSize by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        tracks.mapNotNull { (_, track) ->
            track.sourceId
                .takeIf { it.startsWith(LOCAL_PREFIX) }
                ?.removePrefix(LOCAL_PREFIX)
                ?.let { path -> "${normalizeLocalPath(path)}|${track.sizeBytes}" to track }
        }.toMap()
    }

    private val uniqueTracksByName by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        tracks.groupBy(Pair<String, InventoryTrack>::first)
            .mapNotNull { (name, matches) ->
                matches.singleOrNull()?.second?.let { name to it }
            }
            .toMap()
    }

    fun find(displayName: String, sizeBytes: Long, relativePath: String): InventoryTrack? {
        val name = displayName.lowercase(Locale.ROOT)
        val completePath = normalizeLocalPath("$relativePath/$displayName")
        return localTracksByPathAndSize["$completePath|$sizeBytes"]
            ?: tracksByNameAndSize["$name|$sizeBytes"]
            ?: uniqueTracksByName[name]
    }

    private fun normalizeLocalPath(value: String): String {
        val normalized = value.replace('\\', '/').trim('/').lowercase(Locale.ROOT)
        return normalized.substringAfter("/novos/", normalized)
    }

    private fun loadTracks(): List<Pair<String, InventoryTrack>> = runCatching {
        assets.open(FILE_NAME).bufferedReader(Charsets.UTF_8).use { input ->
            JsonReader(input).use { reader ->
                val result = ArrayList<Pair<String, InventoryTrack>>(EXPECTED_TRACK_COUNT)
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() == "tracks") {
                        reader.beginArray()
                        while (reader.hasNext()) readTrack(reader)?.let(result::add)
                        reader.endArray()
                    } else {
                        reader.skipValue()
                    }
                }
                reader.endObject()
                result
            }
        }
    }.getOrDefault(emptyList())

    private fun readTrack(reader: JsonReader): Pair<String, InventoryTrack>? {
        var name = ""
        var sourceId = ""
        var sourceMd5 = ""
        var title = ""
        var artist = ""
        var albumArtist = ""
        var album = ""
        var genre = ""
        var composer = ""
        var year = 0
        var track = 0
        var disc = 0
        var codec = ""
        var container = ""
        var compatibility = ""
        var ready = false
        var durationMs = 0L
        var recoveredSecondsLost = 0.0
        var sizeBytes = 0L
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "name" -> name = reader.nextCleanString()
                "sourceId" -> sourceId = reader.nextCleanString()
                "sourceMd5" -> sourceMd5 = reader.nextCleanString()
                "title" -> title = reader.nextCleanString()
                "artist" -> artist = reader.nextCleanString()
                "albumArtist" -> albumArtist = reader.nextCleanString()
                "album" -> album = reader.nextCleanString()
                "genre" -> genre = reader.nextCleanString()
                "composer" -> composer = reader.nextCleanString()
                "year" -> year = reader.nextIntValue()
                "track" -> track = reader.nextIntValue()
                "disc" -> disc = reader.nextIntValue()
                "codec" -> codec = reader.nextCleanString()
                "container" -> container = reader.nextCleanString()
                "compatibility" -> compatibility = reader.nextCleanString()
                "ready" -> ready = reader.nextBooleanValue()
                "durationMs" -> durationMs = reader.nextLongValue().coerceAtLeast(0L)
                "recoveredSecondsLost" -> recoveredSecondsLost = reader.nextDoubleValue()
                "sizeBytes" -> sizeBytes = reader.nextLongValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (name.isBlank()) return null
        return name.lowercase(Locale.ROOT) to InventoryTrack(
            sourceId = sourceId,
            sourceMd5 = sourceMd5,
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            album = album,
            genre = genre,
            composer = composer,
            year = year,
            track = track,
            disc = disc,
            codec = codec,
            container = container,
            compatibility = compatibility,
            ready = ready,
            durationMs = durationMs,
            recoveredSecondsLost = recoveredSecondsLost,
            sizeBytes = sizeBytes,
        )
    }

    private fun JsonReader.nextCleanString(): String = when (peek()) {
        JsonToken.NULL -> { nextNull(); "" }
        else -> nextString().takeUnless { it == "null" }?.trim().orEmpty()
    }

    private fun JsonReader.nextLongValue(): Long = nextCleanString().toLongOrNull() ?: 0L
    private fun JsonReader.nextIntValue(): Int = nextCleanString().toIntOrNull() ?: 0
    private fun JsonReader.nextDoubleValue(): Double = nextCleanString().toDoubleOrNull() ?: 0.0
    private fun JsonReader.nextBooleanValue(): Boolean = when (peek()) {
        JsonToken.BOOLEAN -> nextBoolean()
        JsonToken.NULL -> { nextNull(); false }
        else -> nextString().toBooleanStrictOrNull() ?: false
    }

    private companion object {
        const val FILE_NAME = "library_inventory.json"
        const val LOCAL_PREFIX = "local:NOVOS/"
        const val EXPECTED_TRACK_COUNT = 9_000
    }
}
