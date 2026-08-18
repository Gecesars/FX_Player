package com.example.fxmusicplayer.data

import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

class FavoritesStore(private val context: Context) {
    val favoriteIds: Flow<Set<Long>> = context.libraryDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            preferences[FAVORITES].orEmpty().mapNotNull(String::toLongOrNull).toSet()
        }

    suspend fun toggle(trackId: Long) {
        context.libraryDataStore.edit { preferences ->
            val current = preferences[FAVORITES].orEmpty().toMutableSet()
            val value = trackId.toString()
            if (!current.add(value)) current.remove(value)
            preferences[FAVORITES] = current
        }
    }

    private companion object {
        val FAVORITES = stringSetPreferencesKey("favorite_track_ids")
    }
}
