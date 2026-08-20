package com.example.fxmusicplayer.data.intelligence

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.fxmusicplayer.intelligence.model.AutoEqMode
import com.example.fxmusicplayer.intelligence.model.FxRadioMode
import com.example.fxmusicplayer.intelligence.model.IntelligenceBatteryProfile
import com.example.fxmusicplayer.intelligence.model.IntelligenceSettings
import com.example.fxmusicplayer.intelligence.model.SmartGainMode
import com.example.fxmusicplayer.intelligence.model.SmartTransitionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.intelligenceDataStore by preferencesDataStore(name = "fx_intelligence_settings")

class IntelligenceSettingsStore(context: Context) {
    private val appContext = context.applicationContext

    val settings: Flow<IntelligenceSettings> = appContext.intelligenceDataStore.data.map(::decode)

    suspend fun update(transform: (IntelligenceSettings) -> IntelligenceSettings) {
        appContext.intelligenceDataStore.edit { preferences ->
            encode(preferences, transform(decode(preferences)).normalized())
        }
    }

    private fun decode(preferences: Preferences): IntelligenceSettings = IntelligenceSettings(
        sonicDnaEnabled = preferences[Keys.SONIC_DNA] ?: false,
        analyzeOnlyCharging = preferences[Keys.ONLY_CHARGING] ?: true,
        smartGainMode = preferences[Keys.SMART_GAIN].enumOrDefault(SmartGainMode.OFF),
        autoEqMode = preferences[Keys.AUTO_EQ].enumOrDefault(AutoEqMode.SUGGEST),
        autoEqStrength = preferences[Keys.AUTO_EQ_STRENGTH] ?: 35,
        flowVariety = preferences[Keys.FLOW_VARIETY] ?: 55,
        flowDiscovery = preferences[Keys.FLOW_DISCOVERY] ?: 35,
        allowArtistRepeat = preferences[Keys.ARTIST_REPEAT] ?: false,
        transitionMode = preferences[Keys.TRANSITION].enumOrDefault(SmartTransitionMode.GAPLESS),
        radioMode = preferences[Keys.RADIO].enumOrDefault(FxRadioMode.OFF),
        radioFrequency = preferences[Keys.RADIO_FREQUENCY] ?: 3,
        localHistoryEnabled = preferences[Keys.HISTORY] ?: true,
        learningPaused = preferences[Keys.LEARNING_PAUSED] ?: false,
        batteryProfile = preferences[Keys.BATTERY].enumOrDefault(IntelligenceBatteryProfile.BALANCED),
    ).normalized()

    private fun encode(preferences: androidx.datastore.preferences.core.MutablePreferences, value: IntelligenceSettings) {
        preferences[Keys.SONIC_DNA] = value.sonicDnaEnabled
        preferences[Keys.ONLY_CHARGING] = value.analyzeOnlyCharging
        preferences[Keys.SMART_GAIN] = value.smartGainMode.name
        preferences[Keys.AUTO_EQ] = value.autoEqMode.name
        preferences[Keys.AUTO_EQ_STRENGTH] = value.autoEqStrength
        preferences[Keys.FLOW_VARIETY] = value.flowVariety
        preferences[Keys.FLOW_DISCOVERY] = value.flowDiscovery
        preferences[Keys.ARTIST_REPEAT] = value.allowArtistRepeat
        preferences[Keys.TRANSITION] = value.transitionMode.name
        preferences[Keys.RADIO] = value.radioMode.name
        preferences[Keys.RADIO_FREQUENCY] = value.radioFrequency
        preferences[Keys.HISTORY] = value.localHistoryEnabled
        preferences[Keys.LEARNING_PAUSED] = value.learningPaused
        preferences[Keys.BATTERY] = value.batteryProfile.name
    }

    private inline fun <reified T : Enum<T>> String?.enumOrDefault(default: T): T =
        this?.let { value -> enumValues<T>().firstOrNull { it.name == value } } ?: default

    private object Keys {
        val SONIC_DNA = booleanPreferencesKey("sonic_dna_enabled")
        val ONLY_CHARGING = booleanPreferencesKey("analyze_only_charging")
        val SMART_GAIN = stringPreferencesKey("smart_gain_mode")
        val AUTO_EQ = stringPreferencesKey("auto_eq_mode")
        val AUTO_EQ_STRENGTH = intPreferencesKey("auto_eq_strength")
        val FLOW_VARIETY = intPreferencesKey("flow_variety")
        val FLOW_DISCOVERY = intPreferencesKey("flow_discovery")
        val ARTIST_REPEAT = booleanPreferencesKey("allow_artist_repeat")
        val TRANSITION = stringPreferencesKey("transition_mode")
        val RADIO = stringPreferencesKey("radio_mode")
        val RADIO_FREQUENCY = intPreferencesKey("radio_frequency")
        val HISTORY = booleanPreferencesKey("local_history_enabled")
        val LEARNING_PAUSED = booleanPreferencesKey("learning_paused")
        val BATTERY = stringPreferencesKey("battery_profile")
    }
}
