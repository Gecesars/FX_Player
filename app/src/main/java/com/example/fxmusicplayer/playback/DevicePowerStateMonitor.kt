package com.example.fxmusicplayer.playback

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat

data class DevicePowerState(
    val interactive: Boolean,
    val keyguardLocked: Boolean,
    val systemPowerSaveMode: Boolean,
) {
    val playbackEnergySaving: Boolean
        get() = !interactive || keyguardLocked || systemPowerSaveMode
}

internal class DevicePowerStateMonitor(
    context: Context,
    private val onChanged: (DevicePowerState) -> Unit,
) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
    private var started = false
    private var lastState: DevicePowerState? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = refresh()
    }

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refresh()
    }

    fun release() {
        if (!started) return
        started = false
        runCatching { appContext.unregisterReceiver(receiver) }
        lastState = null
    }

    private fun refresh() {
        val state = DevicePowerState(
            interactive = powerManager.isInteractive,
            keyguardLocked = keyguardManager.isKeyguardLocked,
            systemPowerSaveMode = powerManager.isPowerSaveMode,
        )
        if (state == lastState) return
        lastState = state
        onChanged(state)
    }
}
