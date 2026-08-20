package com.example.fxmusicplayer.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64

data class UserPlaylist(
    val name: String,
    val trackIds: List<Long>,
)

class PlaylistStore(private val context: Context) {
    val playlists: Flow<List<UserPlaylist>> = context.libraryDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> PlaylistCodec.decode(preferences[PLAYLISTS].orEmpty()) }

    suspend fun addTrack(playlistName: String, trackId: Long) {
        val cleanName = playlistName.trim().replace(WHITESPACE, " ").take(MAX_NAME_LENGTH)
        if (cleanName.isBlank()) return
        context.libraryDataStore.edit { preferences ->
            val current = PlaylistCodec.decode(preferences[PLAYLISTS].orEmpty()).toMutableList()
            val index = current.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
            if (index >= 0) {
                val playlist = current[index]
                if (trackId !in playlist.trackIds) {
                    current[index] = playlist.copy(trackIds = playlist.trackIds + trackId)
                }
            } else {
                current += UserPlaylist(cleanName, listOf(trackId))
            }
            preferences[PLAYLISTS] = PlaylistCodec.encode(current)
        }
    }

    suspend fun syncCuratedPlaylists(playlists: List<UserPlaylist>) {
        if (playlists.isEmpty()) return
        context.libraryDataStore.edit { preferences ->
            val current = PlaylistCodec.decode(preferences[PLAYLISTS].orEmpty()).toMutableList()
            playlists.forEach { curated ->
                val index = current.indexOfFirst { it.name.equals(curated.name, ignoreCase = true) }
                if (index >= 0) current[index] = curated else current += curated
            }
            preferences[PLAYLISTS] = PlaylistCodec.encode(current)
        }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 80
        val PLAYLISTS = stringPreferencesKey("user_playlists_v1")
        val WHITESPACE = Regex("\\s+")
    }
}

internal object PlaylistCodec {
    fun encode(playlists: List<UserPlaylist>): String = playlists.joinToString("\n") { playlist ->
        val encodedName = Base64.getUrlEncoder().withoutPadding().encodeToString(
            playlist.name.toByteArray(StandardCharsets.UTF_8),
        )
        "$encodedName:${playlist.trackIds.distinct().joinToString(",")}"
    }

    fun decode(value: String): List<UserPlaylist> = value
        .lineSequence()
        .mapNotNull { line ->
            val separator = line.indexOf(':')
            if (separator <= 0) return@mapNotNull null
            runCatching {
                val name = String(
                    Base64.getUrlDecoder().decode(line.substring(0, separator)),
                    StandardCharsets.UTF_8,
                )
                val ids = line.substring(separator + 1)
                    .split(',')
                    .mapNotNull(String::toLongOrNull)
                    .distinct()
                UserPlaylist(name = name, trackIds = ids)
            }.getOrNull()
        }
        .filter { it.name.isNotBlank() }
        .toList()
}
