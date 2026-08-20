package com.example.fxmusicplayer.intelligence.model

const val AUDIO_ANALYSIS_VERSION = 1
const val SIMILARITY_VERSION = 1
const val SMART_GAIN_VERSION = 1
const val AUTO_EQ_VERSION = 1

enum class AnalysisStatus {
    NOT_ANALYZED,
    QUEUED,
    DECODING,
    ANALYZING,
    INDEXING,
    READY,
    STALE,
    UNSUPPORTED,
    ERROR,
}

enum class SmartGainMode(val label: String, val targetLufs: Double?) {
    OFF("Desligado", null),
    NORMAL("Normal", -16.0),
    STRONG("Forte", -14.0),
    MAX_SAFE("Máximo seguro", -12.0),
    ALBUM("Álbum", -16.0),
}

enum class AutoEqMode(val label: String) {
    OFF("Desligado"),
    SUGGEST("Sugerir"),
    AUTOMATIC("Automático"),
}

enum class FxFlowMode(val label: String) {
    RELAX("Relaxar"),
    DRIVE("Dirigir"),
    ENERGY("Energia"),
    CONTINUOUS_ROCK("Rock contínuo"),
    NOSTALGIA("Nostalgia"),
    REDISCOVER("Redescobrir"),
    SURPRISE("Surpreenda-me"),
}

enum class SmartTransitionMode(val label: String) {
    OFF("Desligada"),
    GAPLESS("Gapless"),
    INTELLIGENT("Inteligente"),
    CROSSFADE("Crossfade experimental"),
}

enum class FxRadioMode(val label: String) {
    OFF("Desligada"),
    MUSIC_ONLY("Só música"),
    CURIOSITIES("Curiosidades"),
    DISCOGRAPHY("Discografia"),
    HISTORY("História"),
    COMPLETE("Rádio completa"),
}

enum class IntelligenceBatteryProfile(val label: String) {
    ECONOMY("Econômico"),
    BALANCED("Balanceado"),
    AGGRESSIVE("Agressivo"),
}

data class IntelligenceSettings(
    val sonicDnaEnabled: Boolean = false,
    val analyzeOnlyCharging: Boolean = true,
    val smartGainMode: SmartGainMode = SmartGainMode.OFF,
    val autoEqMode: AutoEqMode = AutoEqMode.SUGGEST,
    val autoEqStrength: Int = 35,
    val flowVariety: Int = 55,
    val flowDiscovery: Int = 35,
    val allowArtistRepeat: Boolean = false,
    val transitionMode: SmartTransitionMode = SmartTransitionMode.GAPLESS,
    val radioMode: FxRadioMode = FxRadioMode.OFF,
    val radioFrequency: Int = 3,
    val localHistoryEnabled: Boolean = true,
    val learningPaused: Boolean = false,
    val batteryProfile: IntelligenceBatteryProfile = IntelligenceBatteryProfile.BALANCED,
) {
    fun normalized(): IntelligenceSettings = copy(
        autoEqStrength = autoEqStrength.coerceIn(0, 100),
        flowVariety = flowVariety.coerceIn(0, 100),
        flowDiscovery = flowDiscovery.coerceIn(0, 100),
        radioFrequency = radioFrequency.coerceIn(1, 10),
    )
}

object FeatureFlags {
    const val SONIC_DNA = true
    const val SMART_GAIN = true
    const val AUTO_EQ = true
    const val FX_FLOW = true
    const val SMART_TRANSITION = true
    const val SMART_TRANSITION_SIMULTANEOUS_CROSSFADE = false
    const val SEMANTIC_SEARCH = true
    const val FX_RADIO = true
    const val TIME_MACHINE = true
    const val LIBRARY_DOCTOR = true
}

data class AnalysisProgress(
    val total: Int = 0,
    val ready: Int = 0,
    val queued: Int = 0,
    val errors: Int = 0,
    val active: Int = 0,
) {
    val fraction: Float
        get() = if (total == 0) 0f else ready.toFloat() / total.toFloat()
}

data class GainDecision(
    val desiredGainDb: Double,
    val peakLimitedGainDb: Double,
    val eqReserveDb: Double,
    val finalSafeGainDb: Double,
    val remainingHeadroomDb: Double,
    val reason: String,
)

data class AutoEqDecision(
    val bandCorrectionsDb: List<Float>,
    val confidence: Double,
    val explanation: String,
)

data class FlowScore(
    val trackKey: String,
    val score: Double,
    val explanation: String,
)
