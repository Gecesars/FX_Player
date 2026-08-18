package com.example.fxmusicplayer.playback

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.media3.session.SessionCommand
import kotlin.math.roundToInt

internal object AudioEffectCommands {
    const val ACTION_APPLY = "com.example.fxmusicplayer.audioeffects.APPLY"
    val APPLY = SessionCommand(ACTION_APPLY, Bundle.EMPTY)
}

internal class DeviceAudioEffectController(context: Context) {
    private val store = AudioEffectSettingsStore(context)
    private var settings = store.load()
    private var audioSessionId = AUDIO_SESSION_UNSET
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    fun onAudioSessionIdChanged(sessionId: Int): AudioEffectSupport {
        if (sessionId == AUDIO_SESSION_UNSET) {
            audioSessionId = sessionId
            releaseEffects()
            return AudioEffectSupport()
        }
        if (audioSessionId != sessionId || equalizer == null) {
            audioSessionId = sessionId
            createEffects()
        }
        return applyToEffects()
    }

    fun updateSettings(value: AudioEffectSettings): AudioEffectSupport {
        settings = value.normalized()
        store.save(settings)
        return if (audioSessionId == AUDIO_SESSION_UNSET) {
            AudioEffectSupport()
        } else {
            if (equalizer == null) createEffects()
            applyToEffects()
        }
    }

    fun release() {
        releaseEffects()
        audioSessionId = AUDIO_SESSION_UNSET
    }

    private fun createEffects() {
        releaseEffects()
        if (audioSessionId == AUDIO_SESSION_UNSET) return
        equalizer = runCatching { Equalizer(PRIORITY, audioSessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(PRIORITY, audioSessionId) }.getOrNull()
        loudnessEnhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
    }

    private fun applyToEffects(): AudioEffectSupport {
        val errors = mutableListOf<String>()
        equalizer?.let { effect ->
            runCatching {
                val range = effect.bandLevelRange
                repeat(effect.numberOfBands.toInt()) { index ->
                    val band = index.toShort()
                    val frequencyHz = effect.getCenterFreq(band) / 1_000
                    val requestedMillibels = (
                        AudioCurve.interpolateDb(frequencyHz, settings.bandLevelsDb) * 100f
                        ).roundToInt()
                    effect.setBandLevel(
                        band,
                        requestedMillibels.coerceIn(range[0].toInt(), range[1].toInt()).toShort(),
                    )
                }
                effect.enabled = settings.enabled
            }.onFailure { errors += "Equalizador: ${it.localizedMessage.orEmpty()}" }
        }
        bassBoost?.let { effect ->
            runCatching {
                effect.setStrength(settings.bassStrength.toShort())
                effect.enabled = settings.enabled && settings.bassStrength > 0
            }.onFailure { errors += "Graves: ${it.localizedMessage.orEmpty()}" }
        }
        loudnessEnhancer?.let { effect ->
            runCatching {
                effect.setTargetGain((settings.preampDb * 100f).roundToInt())
                effect.enabled = settings.enabled && settings.preampDb > 0f
            }.onFailure { errors += "Pré-amplificação: ${it.localizedMessage.orEmpty()}" }
        }
        if (equalizer == null) errors += "Equalizador não oferecido pelo dispositivo"
        return AudioEffectSupport(
            sessionAttached = true,
            equalizerAvailable = equalizer != null,
            bassBoostAvailable = bassBoost != null,
            loudnessEnhancerAvailable = loudnessEnhancer != null,
            hardwareBandCount = equalizer?.numberOfBands?.toInt() ?: 0,
            error = errors.joinToString("; "),
        )
    }

    private fun releaseEffects() {
        runCatching { equalizer?.enabled = false }
        runCatching { bassBoost?.enabled = false }
        runCatching { loudnessEnhancer?.enabled = false }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
    }

    companion object {
        private const val PRIORITY = 0
        private const val AUDIO_SESSION_UNSET = 0
    }
}
