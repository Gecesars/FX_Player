package com.example.fxmusicplayer.playback

import android.content.Context
import android.os.Bundle
import androidx.core.content.edit
import kotlin.math.ln

data class AudioEffectSettings(
    val enabled: Boolean = false,
    val bandLevelsDb: List<Float> = List(BAND_COUNT) { 0f },
    val bassStrength: Int = 0,
    val preampDb: Float = 0f,
    val preset: String = EqualizerPreset.FLAT.name,
) {
    fun normalized(): AudioEffectSettings = copy(
        bandLevelsDb = List(BAND_COUNT) { index ->
            bandLevelsDb.getOrElse(index) { 0f }.coerceIn(MIN_BAND_DB, MAX_BAND_DB)
        },
        bassStrength = bassStrength.coerceIn(0, MAX_BASS_STRENGTH),
        preampDb = preampDb.coerceIn(0f, MAX_PREAMP_DB),
        preset = preset.takeIf { value -> EqualizerPreset.entries.any { it.name == value } }
            ?: EqualizerPreset.CUSTOM.name,
    )

    fun toBundle(): Bundle = Bundle().apply {
        putBoolean(KEY_ENABLED, enabled)
        putFloatArray(KEY_BANDS, bandLevelsDb.toFloatArray())
        putInt(KEY_BASS, bassStrength)
        putFloat(KEY_PREAMP, preampDb)
        putString(KEY_PRESET, preset)
    }

    companion object {
        const val BAND_COUNT = 5
        const val MIN_BAND_DB = -12f
        const val MAX_BAND_DB = 12f
        const val MAX_BASS_STRENGTH = 1_000
        const val MAX_PREAMP_DB = 12f

        val TARGET_FREQUENCIES_HZ = intArrayOf(60, 230, 910, 3_600, 14_000)
        val BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3,6 kHz", "14 kHz")

        private const val KEY_ENABLED = "audio_effects.enabled"
        private const val KEY_BANDS = "audio_effects.bands"
        private const val KEY_BASS = "audio_effects.bass"
        private const val KEY_PREAMP = "audio_effects.preamp"
        private const val KEY_PRESET = "audio_effects.preset"

        fun fromBundle(bundle: Bundle): AudioEffectSettings = AudioEffectSettings(
            enabled = bundle.getBoolean(KEY_ENABLED, false),
            bandLevelsDb = bundle.getFloatArray(KEY_BANDS)?.toList().orEmpty(),
            bassStrength = bundle.getInt(KEY_BASS, 0),
            preampDb = bundle.getFloat(KEY_PREAMP, 0f),
            preset = bundle.getString(KEY_PRESET).orEmpty(),
        ).normalized()
    }
}

enum class EqualizerPreset(
    val label: String,
    val levelsDb: List<Float>,
    val bassStrength: Int,
    val preampDb: Float = 0f,
) {
    FLAT("Plano", listOf(0f, 0f, 0f, 0f, 0f), 0),
    BASS("Reforço de graves", listOf(6f, 4f, 1f, 0f, -1f), 600),
    TREBLE("Realce de agudos", listOf(-1f, 0f, 1f, 4f, 6f), 0),
    VOCAL("Voz", listOf(-2f, -1f, 3f, 4f, 2f), 0),
    ROCK("Rock", listOf(4f, 2f, -1f, 3f, 4f), 250),
    CUSTOM("Personalizado", listOf(0f, 0f, 0f, 0f, 0f), 0),
    ;

    fun applyTo(current: AudioEffectSettings): AudioEffectSettings = current.copy(
        enabled = true,
        bandLevelsDb = levelsDb,
        bassStrength = bassStrength,
        preampDb = preampDb,
        preset = name,
    ).normalized()
}

data class AudioEffectSupport(
    val sessionAttached: Boolean = false,
    val equalizerAvailable: Boolean = false,
    val bassBoostAvailable: Boolean = false,
    val loudnessEnhancerAvailable: Boolean = false,
    val hardwareBandCount: Int = 0,
    val error: String = "",
) {
    fun toBundle(): Bundle = Bundle().apply {
        putBoolean(KEY_ATTACHED, sessionAttached)
        putBoolean(KEY_EQUALIZER, equalizerAvailable)
        putBoolean(KEY_BASS, bassBoostAvailable)
        putBoolean(KEY_LOUDNESS, loudnessEnhancerAvailable)
        putInt(KEY_BAND_COUNT, hardwareBandCount)
        putString(KEY_ERROR, error)
    }

    companion object {
        private const val KEY_ATTACHED = "audio_effects.attached"
        private const val KEY_EQUALIZER = "audio_effects.equalizer_available"
        private const val KEY_BASS = "audio_effects.bass_available"
        private const val KEY_LOUDNESS = "audio_effects.loudness_available"
        private const val KEY_BAND_COUNT = "audio_effects.hardware_bands"
        private const val KEY_ERROR = "audio_effects.error"

        fun fromBundle(bundle: Bundle): AudioEffectSupport = AudioEffectSupport(
            sessionAttached = bundle.getBoolean(KEY_ATTACHED, false),
            equalizerAvailable = bundle.getBoolean(KEY_EQUALIZER, false),
            bassBoostAvailable = bundle.getBoolean(KEY_BASS, false),
            loudnessEnhancerAvailable = bundle.getBoolean(KEY_LOUDNESS, false),
            hardwareBandCount = bundle.getInt(KEY_BAND_COUNT, 0),
            error = bundle.getString(KEY_ERROR).orEmpty(),
        )
    }
}

data class AudioEffectsUiState(
    val settings: AudioEffectSettings = AudioEffectSettings(),
    val support: AudioEffectSupport = AudioEffectSupport(),
)

internal class AudioEffectSettingsStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        FILE_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): AudioEffectSettings {
        val bands = preferences.getString(KEY_BANDS, null)
            ?.split(',')
            ?.mapNotNull(String::toFloatOrNull)
            .orEmpty()
        return AudioEffectSettings(
            enabled = preferences.getBoolean(KEY_ENABLED, false),
            bandLevelsDb = bands,
            bassStrength = preferences.getInt(KEY_BASS, 0),
            preampDb = preferences.getFloat(KEY_PREAMP, 0f),
            preset = preferences.getString(KEY_PRESET, EqualizerPreset.FLAT.name).orEmpty(),
        ).normalized()
    }

    fun save(settings: AudioEffectSettings) {
        val value = settings.normalized()
        preferences.edit {
            putBoolean(KEY_ENABLED, value.enabled)
            putString(KEY_BANDS, value.bandLevelsDb.joinToString(","))
            putInt(KEY_BASS, value.bassStrength)
            putFloat(KEY_PREAMP, value.preampDb)
            putString(KEY_PRESET, value.preset)
        }
    }

    companion object {
        private const val FILE_NAME = "audio_effects"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BANDS = "bands_db"
        private const val KEY_BASS = "bass_strength"
        private const val KEY_PREAMP = "preamp_db"
        private const val KEY_PRESET = "preset"
    }
}

internal object AudioCurve {
    fun interpolateDb(frequencyHz: Int, levelsDb: List<Float>): Float {
        val normalized = AudioEffectSettings(bandLevelsDb = levelsDb).normalized().bandLevelsDb
        val frequencies = AudioEffectSettings.TARGET_FREQUENCIES_HZ
        if (frequencyHz <= frequencies.first()) return normalized.first()
        if (frequencyHz >= frequencies.last()) return normalized.last()
        val upperIndex = frequencies.indexOfFirst { frequencyHz <= it }.coerceAtLeast(1)
        val lowerIndex = upperIndex - 1
        val lowFrequency = ln(frequencies[lowerIndex].toDouble())
        val highFrequency = ln(frequencies[upperIndex].toDouble())
        val position = ln(frequencyHz.toDouble())
        val fraction = ((position - lowFrequency) / (highFrequency - lowFrequency)).toFloat()
        return normalized[lowerIndex] +
            (normalized[upperIndex] - normalized[lowerIndex]) * fraction
    }
}
