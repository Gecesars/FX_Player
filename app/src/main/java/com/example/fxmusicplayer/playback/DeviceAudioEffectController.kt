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

internal data class AudioEffectAdjustment(
    val autoEqBandsDb: List<Float> = List(AudioEffectSettings.BAND_COUNT) { 0f },
    val smartGainDb: Double = 0.0,
)

internal class DeviceAudioEffectController(context: Context) {
    private val store = AudioEffectSettingsStore(context)
    private var settings = store.load()
    private var audioSessionId = AUDIO_SESSION_UNSET
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var intelligenceAdjustment = AudioEffectAdjustment()
    private var lastSupport = AudioEffectSupport()

    fun onAudioSessionIdChanged(sessionId: Int): AudioEffectSupport {
        if (sessionId == AUDIO_SESSION_UNSET) {
            audioSessionId = sessionId
            releaseEffects()
            return AudioEffectSupport()
        }
        if (audioSessionId == sessionId && equalizer != null) return lastSupport
        if (audioSessionId != sessionId || equalizer == null) {
            audioSessionId = sessionId
            createEffects()
        }
        return applyToEffects()
    }

    fun updateSettings(value: AudioEffectSettings): AudioEffectSupport {
        val normalized = value.normalized()
        if (normalized == settings) return lastSupport
        settings = normalized
        store.save(settings)
        return if (audioSessionId == AUDIO_SESSION_UNSET) {
            AudioEffectSupport()
        } else {
            if (equalizer == null) createEffects()
            applyToEffects()
        }
    }

    fun updateIntelligenceAdjustment(value: AudioEffectAdjustment): AudioEffectSupport {
        val normalized = value.copy(
            autoEqBandsDb = List(AudioEffectSettings.BAND_COUNT) { index ->
                value.autoEqBandsDb.getOrElse(index) { 0f }.coerceIn(-4f, 4f)
            },
            smartGainDb = value.smartGainDb.coerceIn(-12.0, 12.0),
        )
        if (normalized == intelligenceAdjustment) return lastSupport
        intelligenceAdjustment = normalized
        return if (audioSessionId == AUDIO_SESSION_UNSET) AudioEffectSupport() else applyToEffects()
    }

    fun userSettings(): AudioEffectSettings = settings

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
                val composedBands = List(AudioEffectSettings.BAND_COUNT) { index ->
                    (if (settings.enabled) settings.bandLevelsDb.getOrElse(index) { 0f } else 0f) +
                        intelligenceAdjustment.autoEqBandsDb.getOrElse(index) { 0f }
                }
                repeat(effect.numberOfBands.toInt()) { index ->
                    val band = index.toShort()
                    val frequencyHz = effect.getCenterFreq(band) / 1_000
                    val requestedMillibels = (
                        AudioCurve.interpolateDb(frequencyHz, composedBands) * 100f
                        ).roundToInt()
                    effect.setBandLevel(
                        band,
                        requestedMillibels.coerceIn(range[0].toInt(), range[1].toInt()).toShort(),
                    )
                }
                effect.enabled = settings.enabled || intelligenceAdjustment.autoEqBandsDb.any { it != 0f }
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
                val positiveGainDb = settings.preampDb +
                    intelligenceAdjustment.smartGainDb.coerceAtLeast(0.0).toFloat()
                effect.setTargetGain((positiveGainDb * 100f).roundToInt())
                effect.enabled = positiveGainDb > 0f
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
        ).also { lastSupport = it }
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
        lastSupport = AudioEffectSupport()
    }

    companion object {
        private const val PRIORITY = 0
        private const val AUDIO_SESSION_UNSET = 0
    }
}
