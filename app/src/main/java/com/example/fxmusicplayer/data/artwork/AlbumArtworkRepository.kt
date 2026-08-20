package com.example.fxmusicplayer.data.artwork

import android.content.Context
import android.media.MediaMetadataRetriever
import com.example.fxmusicplayer.data.TrackSearch
import com.example.fxmusicplayer.data.editorial.EditorialImageStore
import com.example.fxmusicplayer.data.editorial.MusicBrainzProvider
import com.example.fxmusicplayer.data.editorial.RemoteImageCandidate
import com.example.fxmusicplayer.data.editorial.TransientEditorialException
import com.example.fxmusicplayer.data.editorial.WikimediaProvider
import com.example.fxmusicplayer.data.editorial.isCredibleArtistImage
import com.example.fxmusicplayer.model.AudioTrack
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AlbumArtwork(
    val key: String,
    val artist: String,
    val album: String,
    val localPath: String,
    val sourceUrl: String,
    val description: String,
    val provider: String,
)

object AlbumArtworkKey {
    fun of(artist: String, album: String): String =
        "${TrackSearch.normalize(artist)}|${TrackSearch.normalize(album)}"

    fun of(track: AudioTrack): String = of(track.artist, track.album)
}

/**
 * Mantém uma única miniatura por artista/álbum. A capa incorporada ao áudio tem
 * prioridade; quando ela não existe, a busca usa MusicBrainz e Cover Art Archive.
 * O índice e os arquivos ficam em armazenamento interno e continuam disponíveis
 * quando o aparelho está sem rede.
 */
class AlbumArtworkRepository(context: Context) {
    private val applicationContext = context.applicationContext
    private val imageStore = EditorialImageStore(applicationContext)
    private val indexFile = File(applicationContext.filesDir, "album-art/index.json")
    private val mutex = Mutex()
    private val states = loadIndex().toMutableMap()
    private val _artworks = MutableStateFlow(readyArtwork(states))
    val artworks: StateFlow<Map<String, AlbumArtwork>> = _artworks.asStateFlow()

    suspend fun cacheMissing(tracks: List<AudioTrack>) = withContext(Dispatchers.IO) {
        val representatives = tracks
            .asSequence()
            .filter { useful(it.artist) && useful(it.album) }
            .distinctBy(AlbumArtworkKey::of)
            .toList()
        mutex.withLock {
            var pendingChanges = 0
            fun recordChange() {
                pendingChanges++
                if (pendingChanges >= PUBLISH_BATCH_SIZE) {
                    publishAndSave()
                    pendingChanges = 0
                }
            }
            try {
                for (track in representatives) {
                val key = AlbumArtworkKey.of(track)
                val cached = states[key]
                if (cached?.isReady == true && File(cached.localPath).isFile) continue
                if (cached != null && cached.retryAfter > System.currentTimeMillis()) continue

                val embedded = embeddedArtwork(track, key)
                if (embedded != null) {
                    states[key] = StoredAlbumArtwork(
                        key = key,
                        artist = track.artist,
                        album = track.album,
                        localPath = embedded.localPath,
                        sourceUrl = "",
                        description = "Capa incorporada ao álbum ${track.album}",
                        provider = "embedded",
                        status = STATUS_READY,
                    )
                    recordChange()
                    delay(ARTWORK_SCAN_PAUSE_MS)
                    continue
                }

                try {
                    fun download(candidate: RemoteImageCandidate?) = candidate?.let {
                        try {
                            candidate to imageStore.download(candidate)
                        } catch (error: TransientEditorialException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    }
                    val selected = download(
                        MusicBrainzAlbumArtworkProvider.find(track.artist, track.album),
                    ) ?: download(WikimediaProvider().findImage(track.artist))
                    if (selected == null) {
                        states[key] = notFound(track, key)
                    } else {
                        val (candidate, stored) = selected
                        states[key] = StoredAlbumArtwork(
                            key = key,
                            artist = track.artist,
                            album = track.album,
                            localPath = stored.localPath,
                            sourceUrl = stored.sourceUrl,
                            description = stored.description,
                            provider = if (candidate.downloadUrl.contains("coverartarchive.org")) {
                                "cover-art-archive"
                            } else {
                                "wikimedia-artist-fallback"
                            },
                            status = STATUS_READY,
                        )
                    }
                } catch (_: TransientEditorialException) {
                    // Falhas transitórias não viram cache negativo: a próxima abertura retoma.
                    states.remove(key)
                } catch (_: Exception) {
                    states[key] = notFound(track, key)
                }
                    recordChange()
                    delay(ARTWORK_SCAN_PAUSE_MS)
                }
            } finally {
                if (pendingChanges > 0) publishAndSave()
            }
        }
    }

    private fun embeddedArtwork(track: AudioTrack, key: String) = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(applicationContext, track.contentUri)
            retriever.embeddedPicture?.let { bytes ->
                imageStore.saveEmbedded("album-$key", bytes)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun notFound(track: AudioTrack, key: String) = StoredAlbumArtwork(
        key = key,
        artist = track.artist,
        album = track.album,
        status = STATUS_NOT_FOUND,
        retryAfter = System.currentTimeMillis() + NEGATIVE_CACHE_MS,
    )

    private fun publishAndSave() {
        _artworks.value = readyArtwork(states)
        saveIndex(states.values)
    }

    private fun loadIndex(): Map<String, StoredAlbumArtwork> = runCatching {
        if (!indexFile.isFile) return@runCatching emptyMap()
        val array = JSONObject(indexFile.readText(Charsets.UTF_8)).optJSONArray("entries") ?: JSONArray()
        buildMap(array.length()) {
            repeat(array.length()) { index ->
                StoredAlbumArtwork.from(array.optJSONObject(index))?.let { put(it.key, it) }
            }
        }
    }.getOrDefault(emptyMap())

    private fun saveIndex(values: Collection<StoredAlbumArtwork>) {
        indexFile.parentFile?.mkdirs()
        val root = JSONObject().put("schema", 1).put(
            "entries",
            JSONArray().apply {
                values.sortedBy(StoredAlbumArtwork::key).forEach { put(it.toJson()) }
            },
        )
        val temporary = File(indexFile.parentFile, "${indexFile.name}.tmp")
        temporary.writeText(root.toString(), Charsets.UTF_8)
        if (!temporary.renameTo(indexFile)) {
            temporary.copyTo(indexFile, overwrite = true)
            temporary.delete()
        }
    }

    private fun useful(value: String): Boolean {
        val normalized = TrackSearch.normalize(value)
        return normalized.isNotBlank() && normalized !in UNKNOWN_METADATA
    }

    private data class StoredAlbumArtwork(
        val key: String,
        val artist: String,
        val album: String,
        val localPath: String = "",
        val sourceUrl: String = "",
        val description: String = "",
        val provider: String = "",
        val status: String,
        val retryAfter: Long = 0L,
    ) {
        val isReady: Boolean get() = status == STATUS_READY &&
            localPath.isNotBlank() &&
            (provider != "wikimedia-artist-fallback" ||
                isCredibleArtistImage(artist, "$sourceUrl $description"))

        fun toArtwork() = AlbumArtwork(
            key = key,
            artist = artist,
            album = album,
            localPath = localPath,
            sourceUrl = sourceUrl,
            description = description,
            provider = provider,
        )

        fun toJson() = JSONObject()
            .put("key", key)
            .put("artist", artist)
            .put("album", album)
            .put("localPath", localPath)
            .put("sourceUrl", sourceUrl)
            .put("description", description)
            .put("provider", provider)
            .put("status", status)
            .put("retryAfter", retryAfter)

        companion object {
            fun from(json: JSONObject?): StoredAlbumArtwork? {
                json ?: return null
                val key = json.optString("key").trim()
                if (key.isBlank()) return null
                return StoredAlbumArtwork(
                    key = key,
                    artist = json.optString("artist").trim(),
                    album = json.optString("album").trim(),
                    localPath = json.optString("localPath").trim(),
                    sourceUrl = json.optString("sourceUrl").trim(),
                    description = json.optString("description").trim(),
                    provider = json.optString("provider").trim(),
                    status = json.optString("status").trim(),
                    retryAfter = json.optLong("retryAfter"),
                )
            }
        }
    }

    private companion object {
        const val STATUS_READY = "READY"
        const val STATUS_NOT_FOUND = "NOT_FOUND"
        const val PUBLISH_BATCH_SIZE = 16
        const val ARTWORK_SCAN_PAUSE_MS = 10L
        val NEGATIVE_CACHE_MS = TimeUnit.DAYS.toMillis(7)
        val UNKNOWN_METADATA = setOf(
            "artista desconhecido", "unknown artist", "album desconhecido", "unknown album",
        )

        fun readyArtwork(states: Map<String, StoredAlbumArtwork>): Map<String, AlbumArtwork> =
            states.values.filter { it.isReady && File(it.localPath).isFile }
                .associate { it.key to it.toArtwork() }
    }
}

internal object MusicBrainzAlbumArtworkProvider {
    private val requestMutex = Mutex()
    private var lastRequestAt = 0L

    suspend fun find(artist: String, album: String): RemoteImageCandidate? {
        val query = "releasegroup:${lucene(album)} AND artist:${lucene(artist)}"
        val url = "https://musicbrainz.org/ws/2/release-group/?query=" +
            URLEncoder.encode(query, Charsets.UTF_8.name()) + "&fmt=json&limit=5"
        val groups = JSONObject(get(url)).optJSONArray("release-groups") ?: return null
        var best: AlbumMatch? = null
        repeat(groups.length()) { index ->
            val item = groups.optJSONObject(index) ?: return@repeat
            val title = item.optString("title").trim()
            val creditedArtist = buildList {
                val credits = item.optJSONArray("artist-credit") ?: JSONArray()
                repeat(credits.length()) { creditIndex ->
                    credits.optJSONObject(creditIndex)?.optString("name")?.trim()
                        ?.takeIf(String::isNotBlank)?.let(::add)
                }
            }.joinToString(" & ")
            val albumScore = MusicBrainzProvider.similarity(album, title)
            val artistScore = MusicBrainzProvider.similarity(artist, creditedArtist)
            val match = AlbumMatch(
                id = item.optString("id").trim(),
                title = title,
                artist = creditedArtist,
                confidence = albumScore * 0.72 + artistScore * 0.28,
            )
            if (best == null || match.confidence > best!!.confidence) best = match
        }
        val match = best?.takeIf { it.id.isNotBlank() && it.confidence >= MIN_CONFIDENCE } ?: return null
        return RemoteImageCandidate(
            downloadUrl = "https://coverartarchive.org/release-group/${match.id}/front-250",
            sourceUrl = "https://musicbrainz.org/release-group/${match.id}",
            description = "Capa frontal de ${match.title}, de ${match.artist}",
            author = "Cover Art Archive",
            attribution = "Cover Art Archive • MusicBrainz",
            licenseName = "Metadado visual do lançamento",
            licenseUrl = "https://coverartarchive.org/",
        )
    }

    private suspend fun get(url: String): String = requestMutex.withLock {
        val wait = 1_100L - (System.currentTimeMillis() - lastRequestAt)
        if (wait > 0L) delay(wait)
        try {
            val connection = URI(url).toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 12_000
                connection.readTimeout = 18_000
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty(
                    "User-Agent",
                    "FXMusicPlayer/1.0 (https://github.com/Gecesars/FX_Player)",
                )
                val code = connection.responseCode
                if (code == 429 || code in 500..599) throw TransientEditorialException("HTTP $code")
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }

    private fun lucene(value: String): String = "\"" +
        value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private data class AlbumMatch(
        val id: String,
        val title: String,
        val artist: String,
        val confidence: Double,
    )

    private const val MIN_CONFIDENCE = 0.72
}
