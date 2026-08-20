package com.example.fxmusicplayer.data.editorial

import android.text.Html
import com.example.fxmusicplayer.model.EditorialTrackDescriptor
import com.example.fxmusicplayer.model.TrackIdentity
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

data class RemoteEditorialResult(
    val text: String,
    val factType: String,
    val sourceLabel: String,
    val sourceUrl: String,
    val provider: String,
    val confidence: Double,
    val artistForImage: String,
)

data class RemoteImageCandidate(
    val downloadUrl: String,
    val sourceUrl: String,
    val description: String,
    val author: String,
    val attribution: String,
    val licenseName: String,
    val licenseUrl: String,
)

class TransientEditorialException(message: String) : Exception(message)

class MusicBrainzProvider {
    suspend fun find(descriptor: EditorialTrackDescriptor): RemoteEditorialResult? {
        val terms = buildList {
            add("recording:${lucene(descriptor.title)}")
            if (descriptor.artist.isUsefulMetadata()) add("artist:${lucene(descriptor.artist)}")
            if (descriptor.album.isUsefulMetadata()) add("release:${lucene(descriptor.album)}")
        }.joinToString(" AND ")
        val url = "https://musicbrainz.org/ws/2/recording/?query=" +
            URLEncoder.encode(terms, Charsets.UTF_8.name()) + "&fmt=json&limit=5"
        val root = JSONObject(MusicBrainzRateLimiter.get(url))
        val recordings = root.optJSONArray("recordings") ?: return null
        var best: Match? = null
        repeat(recordings.length()) { index ->
            val recording = recordings.optJSONObject(index) ?: return@repeat
            val candidate = Match.from(recording, descriptor)
            if (best == null || candidate.confidence > best!!.confidence) best = candidate
        }
        val match = best?.takeIf { it.confidence >= MIN_CONFIDENCE } ?: return null
        val year = match.date.take(4).takeIf { it.all(Char::isDigit) }
        val releasePart = when {
            match.release.isNotBlank() && year != null -> " no álbum “${match.release}”, de $year"
            match.release.isNotBlank() -> " no álbum “${match.release}”"
            year != null -> " em $year"
            else -> ""
        }
        val artist = match.artist.ifBlank { descriptor.artist }
        return RemoteEditorialResult(
            text = "“${match.title}” aparece creditada a $artist$releasePart no catálogo do MusicBrainz.",
            factType = "release_metadata",
            sourceLabel = "MusicBrainz — registro da gravação",
            sourceUrl = "https://musicbrainz.org/recording/${match.id}",
            provider = EditorialRepository.PROVIDER_MUSICBRAINZ,
            confidence = match.confidence,
            artistForImage = artist,
        )
    }

    private data class Match(
        val id: String,
        val title: String,
        val artist: String,
        val release: String,
        val date: String,
        val confidence: Double,
    ) {
        companion object {
            fun from(recording: JSONObject, descriptor: EditorialTrackDescriptor): Match {
                val title = recording.cleanString("title")
                val credits = recording.optJSONArray("artist-credit") ?: JSONArray()
                val artist = buildList {
                    repeat(credits.length()) { index ->
                        credits.optJSONObject(index)?.cleanString("name")
                            ?.takeIf(String::isNotBlank)
                            ?.let(::add)
                    }
                }.joinToString(" & ")
                val releases = recording.optJSONArray("releases") ?: JSONArray()
                var release = ""
                val firstReleaseDate = recording.cleanString("first-release-date")
                var releaseDate = ""
                var bestReleaseScore = -1.0
                repeat(releases.length()) { index ->
                    val item = releases.optJSONObject(index) ?: return@repeat
                    val candidate = item.cleanString("title")
                    val score = similarity(descriptor.album, candidate)
                    if (score > bestReleaseScore) {
                        bestReleaseScore = score
                        release = candidate
                        releaseDate = item.cleanString("date")
                    }
                }
                val titleScore = similarity(descriptor.title, title)
                val artistScore = if (descriptor.artist.isUsefulMetadata()) {
                    similarity(descriptor.artist, artist)
                } else {
                    0.5
                }
                val albumScore = if (descriptor.album.isUsefulMetadata()) {
                    similarity(descriptor.album, release)
                } else {
                    0.5
                }
                val remoteDuration = recording.optLong("length", 0L)
                val durationScore = when {
                    remoteDuration <= 0L || descriptor.durationMs <= 0L -> 0.5
                    kotlin.math.abs(remoteDuration - descriptor.durationMs) <= 3_000L -> 1.0
                    kotlin.math.abs(remoteDuration - descriptor.durationMs) <= 10_000L -> 0.6
                    else -> 0.0
                }
                return Match(
                    id = recording.cleanString("id"),
                    title = title,
                    artist = artist,
                    release = release,
                    date = firstReleaseDate.ifBlank { releaseDate },
                    confidence = titleScore * 0.55 + artistScore * 0.30 +
                        albumScore * 0.10 + durationScore * 0.05,
                )
            }
        }
    }

    private fun lucene(value: String): String = "\"" +
        value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    companion object {
        const val MIN_CONFIDENCE = 0.68

        internal fun similarity(first: String, second: String): Double {
            val a = TrackIdentity.normalize(first)
            val b = TrackIdentity.normalize(second)
            if (a.isEmpty() || b.isEmpty()) return 0.0
            if (a == b) return 1.0
            if (a.contains(b) || b.contains(a)) return 0.88
            val left = a.split(' ').filter(String::isNotBlank).toSet()
            val right = b.split(' ').filter(String::isNotBlank).toSet()
            return left.intersect(right).size.toDouble() / left.union(right).size.coerceAtLeast(1)
        }
    }
}

class WikimediaProvider {
    suspend fun findImage(artist: String): RemoteImageCandidate? {
        if (!artist.isUsefulMetadata()) return null
        val query = URLEncoder.encode("$artist band", Charsets.UTF_8.name())
        val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search" +
            "&gsrsearch=$query&gsrnamespace=6&gsrlimit=5&prop=imageinfo" +
            "&iiprop=url%7Cextmetadata&iiurlwidth=1200&format=json&formatversion=2"
        val root = JSONObject(httpGet(url))
        val pages = root.optJSONObject("query")?.optJSONArray("pages") ?: return null
        repeat(pages.length()) { index ->
            val info = pages.optJSONObject(index)
                ?.optJSONArray("imageinfo")
                ?.optJSONObject(0) ?: return@repeat
            val metadata = info.optJSONObject("extmetadata") ?: JSONObject()
            val evidence = buildString {
                append(info.cleanString("title"))
                append(' ')
                append(stripHtml(metadata.value("ImageDescription")))
            }
            if (!isCredibleArtistImage(artist, evidence)) return@repeat
            val license = metadata.value("LicenseShortName").ifBlank { metadata.value("UsageTerms") }
            if (!LicensePolicy.isAllowed(license)) return@repeat
            val download = info.cleanString("thumburl").ifBlank { info.cleanString("url") }
            if (download.isBlank()) return@repeat
            val author = stripHtml(metadata.value("Artist"))
            val credit = stripHtml(metadata.value("Credit"))
            return RemoteImageCandidate(
                downloadUrl = download,
                sourceUrl = info.cleanString("descriptionurl"),
                description = stripHtml(metadata.value("ImageDescription")),
                author = author,
                attribution = listOf(author, credit, license).filter(String::isNotBlank)
                    .distinct().joinToString(" — "),
                licenseName = license,
                licenseUrl = metadata.value("LicenseUrl"),
            )
        }
        return null
    }

    private fun stripHtml(value: String): String = Html.fromHtml(
        value,
        Html.FROM_HTML_MODE_LEGACY,
    ).toString().trim()
}

internal fun isCredibleArtistImage(artist: String, evidence: String): Boolean {
    val expected = TrackIdentity.normalize(artist)
        .split(' ')
        .filter { token -> token.length >= 3 && token.any(Char::isLetter) }
        .toSet()
    if (expected.isEmpty()) return false
    val observed = TrackIdentity.normalize(evidence).split(' ').toSet()
    return expected.all(observed::contains)
}

object LicensePolicy {
    fun isAllowed(value: String): Boolean {
        val license = value.uppercase(Locale.ROOT).replace("_", " ").trim()
        if (license.contains("-NC") || license.contains(" NC") ||
            license.contains("-ND") || license.contains(" ND")
        ) return false
        return license == "CC0" ||
            license.startsWith("CC0 ") ||
            license.contains("PUBLIC DOMAIN") ||
            license.startsWith("PD-") ||
            license == "PD" ||
            license.startsWith("CC BY ") ||
            license.startsWith("CC BY-") ||
            license == "CC BY" ||
            license.startsWith("CC-BY")
    }
}

private object MusicBrainzRateLimiter {
    private val mutex = Mutex()
    private var lastRequestAt = 0L

    suspend fun get(url: String): String = mutex.withLock {
        val waitMs = 1_100L - (System.currentTimeMillis() - lastRequestAt)
        if (waitMs > 0L) delay(waitMs)
        try {
            httpGet(url)
        } finally {
            lastRequestAt = System.currentTimeMillis()
        }
    }
}

private fun httpGet(url: String): String {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    return try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 12_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "FXMusic/1.0 (personal Android music player)")
        val code = connection.responseCode
        if (code == 429 || code in 500..599) {
            throw TransientEditorialException("HTTP $code")
        }
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

private fun JSONObject.cleanString(name: String): String =
    optString(name, "").takeUnless { it == "null" }?.trim().orEmpty()

private fun JSONObject.value(name: String): String =
    optJSONObject(name)?.cleanString("value").orEmpty()

private fun String.isUsefulMetadata(): Boolean {
    val value = TrackIdentity.normalize(this)
    return value.isNotBlank() && value !in setOf(
        "artista desconhecido",
        "unknown artist",
        "album desconhecido",
        "unknown album",
        "googledrive",
        "google drive",
        "armazenamento",
    )
}
