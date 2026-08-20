package com.example.fxmusicplayer.playback

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.Player

internal data class PlaybackModeSettings(
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
)

/** Mantém os modos escolhidos mesmo após fechar o aplicativo ou reiniciar o aparelho. */
internal class PlaybackModeStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        FILE_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): PlaybackModeSettings = PlaybackModeSettings(
        shuffleEnabled = preferences.getBoolean(KEY_SHUFFLE, false),
        repeatMode = preferences.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
            .takeIf { it in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL }
            ?: Player.REPEAT_MODE_OFF,
    )

    fun saveShuffle(enabled: Boolean) {
        preferences.edit { putBoolean(KEY_SHUFFLE, enabled) }
    }

    fun saveRepeatMode(mode: Int) {
        val normalized = mode.takeIf { it in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL }
            ?: Player.REPEAT_MODE_OFF
        preferences.edit { putInt(KEY_REPEAT, normalized) }
    }

    private companion object {
        const val FILE_NAME = "playback_modes"
        const val KEY_SHUFFLE = "shuffle_enabled"
        const val KEY_REPEAT = "repeat_mode"
    }
}
