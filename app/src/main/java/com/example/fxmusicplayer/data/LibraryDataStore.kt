package com.example.fxmusicplayer.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

internal val Context.libraryDataStore by preferencesDataStore(name = "music_library")
