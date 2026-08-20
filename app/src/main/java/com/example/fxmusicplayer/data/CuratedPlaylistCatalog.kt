package com.example.fxmusicplayer.data

import com.example.fxmusicplayer.model.AudioTrack
import android.content.Context
import java.util.Locale
import org.json.JSONObject

data class CuratedPlaylist(
    val name: String,
    val expectedTrackCount: Int,
    val tracks: List<CuratedTrackReference>,
)

data class CuratedTrackReference(
    val pathKey: String,
    val nameAndSizeKey: String,
)

data class CuratedPlaylistResolution(
    val name: String,
    val expectedTrackCount: Int,
    val resolvedTrackIds: List<Long>,
    val missingKeys: List<String>,
    val ambiguousKeys: List<String>,
)

class CuratedPlaylistCatalog(context: Context) {
    private val assets = context.applicationContext.assets

    fun resolve(tracks: List<AudioTrack>): List<UserPlaylist> {
        return diagnose(tracks).mapNotNull { resolution ->
            if (resolution.resolvedTrackIds.size != resolution.expectedTrackCount) {
                null
            } else {
                UserPlaylist(resolution.name, resolution.resolvedTrackIds)
            }
        }
    }

    fun diagnose(tracks: List<AudioTrack>): List<CuratedPlaylistResolution> {
        val catalog = load()
        if (catalog.isEmpty()) return emptyList()
        val idsByKey = tracks.groupBy {
            key("${it.relativePath}/${it.displayName}", it.sizeBytes)
        }
        val idsByNameAndSize = tracks.groupBy {
            nameAndSizeKey(it.displayName, it.sizeBytes)
        }
        return catalog.map { playlist ->
            val missing = mutableListOf<String>()
            val ambiguous = mutableListOf<String>()
            val ids = playlist.tracks.mapNotNull { reference ->
                val pathMatches = idsByKey[reference.pathKey].orEmpty()
                val matches = if (pathMatches.isNotEmpty()) {
                    pathMatches
                } else {
                    idsByNameAndSize[reference.nameAndSizeKey].orEmpty()
                }
                when (matches.size) {
                    0 -> missing += reference.pathKey
                    1 -> return@mapNotNull matches.single().id
                    else -> ambiguous += reference.pathKey
                }
                null
            }.distinct()
            CuratedPlaylistResolution(
                name = playlist.name,
                expectedTrackCount = playlist.expectedTrackCount,
                resolvedTrackIds = ids,
                missingKeys = missing,
                ambiguousKeys = ambiguous,
            )
        }
    }

    private fun load(): List<CuratedPlaylist> = runCatching {
        val json = assets.open(FILE_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONObject(json).getJSONArray("playlists")
        buildList(array.length()) {
            repeat(array.length()) { index ->
                val item = array.getJSONObject(index)
                val tracks = item.getJSONArray("tracks")
                val references = buildList(tracks.length()) {
                    repeat(tracks.length()) { trackIndex ->
                        val track = tracks.getJSONObject(trackIndex)
                        val size = track.getLong("sizeBytes")
                        add(
                            CuratedTrackReference(
                                pathKey = key(track.getString("relativePath"), size),
                                nameAndSizeKey = nameAndSizeKey(
                                    track.getString("displayName"),
                                    size,
                                ),
                            ),
                        )
                    }
                }
                add(
                    CuratedPlaylist(
                        name = item.getString("name").trim(),
                        expectedTrackCount = item.optInt("trackCount", references.size),
                        tracks = references,
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    companion object {
        internal fun key(relativePath: String, sizeBytes: Long): String {
            val normalized = relativePath.replace('\\', '/').trim('/').lowercase(Locale.ROOT)
            val novosRelative = normalized.substringAfter("/novos/", normalized)
            return "$novosRelative|$sizeBytes"
        }

        internal fun nameAndSizeKey(displayName: String, sizeBytes: Long): String =
            "${displayName.trim().lowercase(Locale.ROOT)}|$sizeBytes"

        private const val FILE_NAME = "curated_playlists.json"
    }
}
