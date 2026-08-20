package com.example.fxmusicplayer.data.lyrics

import android.content.Context
import com.example.fxmusicplayer.data.TrackSearch
import com.example.fxmusicplayer.model.AudioTrack
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class LyricsRepository(context: Context) {
    private val dao = LyricsDatabase.get(context.applicationContext).lyricsDao()
    private val fetchMutex = Mutex()

    fun observe(trackKey: String): Flow<LyricsDocument?> =
        dao.observe(trackKey).map { it?.toDocument() }

    suspend fun ensureLyrics(
        track: AudioTrack,
        deepSeekApiKey: String,
        force: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        fetchMutex.withLock {
            val now = System.currentTimeMillis()
            val existing = dao.get(track.editorialKey)
            if (!force && existing != null) {
                if (existing.status == LyricsStatus.READY ||
                    existing.status == LyricsStatus.INSTRUMENTAL
                ) return@withLock
                if (existing.retryAfter > now) return@withLock
            }

            dao.upsert(track.loadingEntity(existing))
            try {
                var usedDeepSeek = false
                var deepSeekError = ""
                var candidate = LrclibProvider.find(track.title, track.artist, track.album, track.durationMs)
                if (candidate == null && deepSeekApiKey.isNotBlank()) {
                    val aliases = runCatching {
                        DeepSeekMetadataResolver.resolve(track, deepSeekApiKey)
                    }.onFailure { deepSeekError = it.message.orEmpty() }.getOrNull()
                    if (aliases != null) {
                        candidate = LrclibProvider.find(
                            aliases.title,
                            aliases.artist,
                            aliases.album,
                            track.durationMs,
                        )
                        usedDeepSeek = candidate != null
                    }
                }

                if (candidate == null) {
                    dao.upsert(
                        track.resultEntity(
                            status = LyricsStatus.NOT_FOUND,
                            retryAfter = now + NOT_FOUND_RETRY_MS,
                            lastError = deepSeekError,
                        ),
                    )
                    return@withLock
                }

                val status = if (candidate.instrumental) {
                    LyricsStatus.INSTRUMENTAL
                } else {
                    LyricsStatus.READY
                }
                dao.upsert(
                    track.resultEntity(
                        plainLyrics = candidate.plainLyrics,
                        syncedLyrics = candidate.syncedLyrics,
                        provider = if (usedDeepSeek) "LRCLIB + DeepSeek" else "LRCLIB",
                        sourceUrl = "https://lrclib.net/api/get/${candidate.id}",
                        status = status,
                        instrumental = candidate.instrumental,
                        fetchedAt = now,
                    ),
                )
            } catch (error: Exception) {
                dao.upsert(
                    track.resultEntity(
                        plainLyrics = existing?.plainLyrics.orEmpty(),
                        syncedLyrics = existing?.syncedLyrics.orEmpty(),
                        provider = existing?.provider.orEmpty(),
                        sourceUrl = existing?.sourceUrl.orEmpty(),
                        status = LyricsStatus.ERROR,
                        instrumental = existing?.instrumental ?: false,
                        fetchedAt = existing?.fetchedAt ?: 0L,
                        retryAfter = now + ERROR_RETRY_MS,
                        lastError = error.message.orEmpty().ifBlank { error.javaClass.simpleName },
                    ),
                )
            }
        }
    }

    private fun AudioTrack.loadingEntity(previous: LyricsEntity?) = resultEntity(
        plainLyrics = previous?.plainLyrics.orEmpty(),
        syncedLyrics = previous?.syncedLyrics.orEmpty(),
        provider = previous?.provider.orEmpty(),
        sourceUrl = previous?.sourceUrl.orEmpty(),
        status = LyricsStatus.LOADING,
        instrumental = previous?.instrumental ?: false,
        fetchedAt = previous?.fetchedAt ?: 0L,
    )

    private fun AudioTrack.resultEntity(
        plainLyrics: String = "",
        syncedLyrics: String = "",
        provider: String = "",
        sourceUrl: String = "",
        status: String,
        instrumental: Boolean = false,
        fetchedAt: Long = 0L,
        retryAfter: Long = 0L,
        lastError: String = "",
    ) = LyricsEntity(
        trackKey = editorialKey,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        plainLyrics = plainLyrics,
        syncedLyrics = syncedLyrics,
        provider = provider,
        sourceUrl = sourceUrl,
        status = status,
        instrumental = instrumental,
        fetchedAt = fetchedAt,
        retryAfter = retryAfter,
        lastError = lastError,
    )

    private companion object {
        val NOT_FOUND_RETRY_MS = TimeUnit.DAYS.toMillis(7)
        val ERROR_RETRY_MS = TimeUnit.MINUTES.toMillis(15)
    }
}

internal data class LyricsCandidate(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Long,
    val plainLyrics: String,
    val syncedLyrics: String,
    val instrumental: Boolean,
)

internal object LrclibProvider {
    suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): LyricsCandidate? {
        val exactUrl = buildString {
            append("https://lrclib.net/api/get?track_name=")
            append(encoded(title))
            append("&artist_name=")
            append(encoded(artist))
            if (album.isNotBlank()) {
                append("&album_name=")
                append(encoded(album))
            }
            if (durationMs > 0L) {
                append("&duration=")
                append((durationMs / 1_000L).coerceAtLeast(1L))
            }
        }
        val exact = httpGet(exactUrl, notFoundIsNull = true)?.let { body ->
            parseCandidate(JSONObject(body))
        }
        if (exact != null && candidateScore(title, artist, durationMs, exact) >= MIN_SCORE) {
            return exact
        }

        val searchUrl = "https://lrclib.net/api/search?track_name=${encoded(title)}" +
            "&artist_name=${encoded(artist)}"
        val body = httpGet(searchUrl, notFoundIsNull = true) ?: return null
        val array = JSONArray(body)
        return buildList(array.length()) {
            repeat(array.length()) { index ->
                parseCandidate(array.optJSONObject(index))?.let(::add)
            }
        }.map { it to candidateScore(title, artist, durationMs, it) }
            .filter { (_, score) -> score >= MIN_SCORE }
            .sortedWith(
                compareByDescending<Pair<LyricsCandidate, Double>> { it.second }
                    .thenByDescending { it.first.syncedLyrics.isNotBlank() },
            )
            .firstOrNull()
            ?.first
    }

    internal fun candidateScore(
        requestedTitle: String,
        requestedArtist: String,
        requestedDurationMs: Long,
        candidate: LyricsCandidate,
    ): Double {
        val title = metadataSimilarity(requestedTitle, candidate.title)
        val artist = metadataSimilarity(requestedArtist, candidate.artist)
        if (title < 0.50 || artist < 0.45) return 0.0
        val durationScore = if (requestedDurationMs <= 0L || candidate.durationSeconds <= 0L) {
            0.65
        } else {
            val difference = kotlin.math.abs(requestedDurationMs / 1_000L - candidate.durationSeconds)
            when {
                difference <= 3L -> 1.0
                difference <= 10L -> 0.72
                difference <= 25L -> 0.35
                else -> 0.0
            }
        }
        return title * 0.55 + artist * 0.30 + durationScore * 0.15
    }

    private fun parseCandidate(json: JSONObject?): LyricsCandidate? {
        json ?: return null
        val id = json.optLong("id", -1L)
        val title = json.cleanString("trackName")
        val artist = json.cleanString("artistName")
        if (id < 0L || title.isBlank() || artist.isBlank()) return null
        return LyricsCandidate(
            id = id,
            title = title,
            artist = artist,
            album = json.cleanString("albumName"),
            durationSeconds = json.optLong("duration", 0L),
            plainLyrics = json.cleanString("plainLyrics"),
            syncedLyrics = json.cleanString("syncedLyrics"),
            instrumental = json.optBoolean("instrumental", false),
        )
    }

    private fun encoded(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private const val MIN_SCORE = 0.68
}

internal data class LyricsSearchAliases(
    val title: String,
    val artist: String,
    val album: String,
)

internal object DeepSeekMetadataResolver {
    suspend fun resolve(track: AudioTrack, apiKey: String): LyricsSearchAliases {
        val prompt = JSONObject()
            .put("title", track.title)
            .put("artist", track.artist)
            .put("album", track.album)
            .put("fileName", track.displayName)
            .toString()
        val request = JSONObject()
            .put("model", "deepseek-v4-flash")
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put(
                                "content",
                                "Normalize music metadata only for a lyrics database search. " +
                                    "Never output or reconstruct lyrics. Return one JSON object " +
                                    "with string fields title, artist and album. Remove track numbers, " +
                                    "file artifacts and redundant edition labels, but preserve remix/live " +
                                    "information when musically relevant.",
                            ),
                    )
                    .put(JSONObject().put("role", "user").put("content", "Return JSON for: $prompt")),
            )
            .put("response_format", JSONObject().put("type", "json_object"))
            .put("thinking", JSONObject().put("type", "disabled"))
            .put("max_tokens", 220)
        val response = httpPostJson(
            url = "https://api.deepseek.com/chat/completions",
            body = request.toString(),
            authorization = "Bearer ${apiKey.trim()}",
        )
        val content = JSONObject(response)
            .optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.cleanString("content")
            .orEmpty()
        if (content.isBlank()) throw IOException("DeepSeek retornou uma resposta vazia")
        val json = JSONObject(content)
        val aliases = LyricsSearchAliases(
            title = json.cleanString("title").ifBlank { track.title },
            artist = json.cleanString("artist").ifBlank { track.artist },
            album = json.cleanString("album").ifBlank { track.album },
        )
        if (metadataSimilarity(track.title, aliases.title) < 0.28 ||
            metadataSimilarity(track.artist, aliases.artist) < 0.28
        ) {
            throw IOException("DeepSeek sugeriu metadados incompatíveis com a faixa")
        }
        return aliases
    }
}

internal fun metadataSimilarity(left: String, right: String): Double {
    val a = TrackSearch.normalize(left)
    val b = TrackSearch.normalize(right)
    if (a.isBlank() || b.isBlank()) return 0.0
    if (a == b) return 1.0
    if (a.contains(b) || b.contains(a)) return 0.88
    val leftTokens = a.split(' ').filter { it.length >= 2 }.toSet()
    val rightTokens = b.split(' ').filter { it.length >= 2 }.toSet()
    return leftTokens.intersect(rightTokens).size.toDouble() /
        leftTokens.union(rightTokens).size.coerceAtLeast(1)
}

private suspend fun httpGet(url: String, notFoundIsNull: Boolean): String? =
    withContext(Dispatchers.IO) {
        val response = request(url, "GET")
        if (response.code == 404 && notFoundIsNull) return@withContext null
        if (response.code == 429 || response.code in 500..599) {
            throw IOException("Serviço de letras temporariamente indisponível (HTTP ${response.code})")
        }
        if (response.code !in 200..299) throw IOException("HTTP ${response.code}")
        response.body
    }

private suspend fun httpPostJson(url: String, body: String, authorization: String): String =
    withContext(Dispatchers.IO) {
        val response = request(url, "POST", body, authorization)
        if (response.code !in 200..299) {
            val message = runCatching {
                JSONObject(response.body).optJSONObject("error")?.cleanString("message")
            }.getOrNull().orEmpty()
            throw IOException(message.ifBlank { "DeepSeek HTTP ${response.code}" })
        }
        response.body
    }

private fun request(
    url: String,
    method: String,
    body: String? = null,
    authorization: String = "",
): HttpResponse {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    return try {
        connection.requestMethod = method
        connection.connectTimeout = 12_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty(
            "User-Agent",
            "FXMusicPlayer/1.0 (https://github.com/Gecesars/FX_Player)",
        )
        if (authorization.isNotBlank()) connection.setRequestProperty("Authorization", authorization)
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        HttpResponse(code, stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
    } finally {
        connection.disconnect()
    }
}

private data class HttpResponse(val code: Int, val body: String)

private fun JSONObject.cleanString(name: String): String =
    optString(name, "").takeUnless { it == "null" }?.trim().orEmpty()
