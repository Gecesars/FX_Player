package com.example.fxmusicplayer.intelligence

import android.content.Context
import android.app.KeyguardManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean

enum class PerformanceState {
    IDLE,
    PLAYING,
    PLAYING_SCREEN_OFF,
    CHARGING_IDLE,
    THERMAL_LIMITED,
    LOW_BATTERY,
    POWER_SAVE,
    SCREEN_OFF_ECONOMY,
}

object PlaybackPerformanceState {
    private val playing = AtomicBoolean(false)
    private val playbackEnergySaving = AtomicBoolean(false)
    private val systemPowerSaveMode = AtomicBoolean(false)

    fun setPlaying(value: Boolean) {
        playing.set(value)
    }

    fun isPlaying(): Boolean = playing.get()

    fun setDevicePowerState(energySaving: Boolean, powerSaveMode: Boolean) {
        playbackEnergySaving.set(energySaving)
        systemPowerSaveMode.set(powerSaveMode)
    }

    fun isPlaybackEnergySaving(): Boolean = playbackEnergySaving.get()

    fun isSystemPowerSaveMode(): Boolean = systemPowerSaveMode.get()
}

class PerformancePolicy(context: Context) {
    private val powerManager = context.applicationContext.getSystemService(PowerManager::class.java)
    private val batteryManager = context.applicationContext.getSystemService(BatteryManager::class.java)
    private val keyguardManager = context.applicationContext.getSystemService(KeyguardManager::class.java)

    fun currentState(): PerformanceState {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        ) {
            return PerformanceState.THERMAL_LIMITED
        }
        if (PlaybackPerformanceState.isPlaying()) {
            return if (
                powerManager.isInteractive &&
                !keyguardManager.isKeyguardLocked &&
                !PlaybackPerformanceState.isPlaybackEnergySaving()
            ) {
                PerformanceState.PLAYING
            } else {
                PerformanceState.PLAYING_SCREEN_OFF
            }
        }
        if (powerManager.isPowerSaveMode || PlaybackPerformanceState.isSystemPowerSaveMode()) {
            return PerformanceState.POWER_SAVE
        }
        val batteryPercent = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (!batteryManager.isCharging && batteryPercent in 0..LOW_BATTERY_PERCENT) {
            return PerformanceState.LOW_BATTERY
        }
        if (
            !powerManager.isInteractive ||
            keyguardManager.isKeyguardLocked ||
            PlaybackPerformanceState.isPlaybackEnergySaving()
        ) {
            return PerformanceState.SCREEN_OFF_ECONOMY
        }
        return if (batteryManager.isCharging) {
            PerformanceState.CHARGING_IDLE
        } else {
            PerformanceState.IDLE
        }
    }

    fun mayAnalyze(): Boolean = currentState() !in setOf(
        PerformanceState.PLAYING,
        PerformanceState.PLAYING_SCREEN_OFF,
        PerformanceState.THERMAL_LIMITED,
        PerformanceState.LOW_BATTERY,
        PerformanceState.POWER_SAVE,
        PerformanceState.SCREEN_OFF_ECONOMY,
    )

    private companion object {
        const val LOW_BATTERY_PERCENT = 15
    }
}
