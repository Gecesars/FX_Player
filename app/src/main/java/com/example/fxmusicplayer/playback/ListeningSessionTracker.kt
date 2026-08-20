package com.example.fxmusicplayer.playback

import android.os.SystemClock
import com.example.fxmusicplayer.data.intelligence.ListeningSession
import com.example.fxmusicplayer.model.IntelligenceTrackDescriptor

internal class ListeningSessionTracker(
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    private var descriptor: IntelligenceTrackDescriptor? = null
    private var startedAt = 0L
    private var accumulatedMs = 0L
    private var playingSince = 0L
    private var isPlaying = false
    private var outputDeviceKey = "unknown"

    fun start(value: IntelligenceTrackDescriptor?, playing: Boolean, outputKey: String) {
        descriptor = value
        startedAt = wallClock()
        accumulatedMs = 0L
        isPlaying = playing && value != null
        playingSince = if (isPlaying) elapsedRealtime() else 0L
        outputDeviceKey = outputKey
    }

    fun onPlayingChanged(playing: Boolean) {
        if (descriptor == null || playing == isPlaying) return
        val now = elapsedRealtime()
        if (isPlaying) accumulatedMs += (now - playingSince).coerceAtLeast(0L)
        isPlaying = playing
        playingSince = if (playing) now else 0L
    }

    fun finish(manuallySkipped: Boolean): ListeningSession? {
        val current = descriptor ?: return null
        onPlayingChanged(false)
        descriptor = null
        return ListeningSession(
            trackKey = current.trackKey,
            startedAt = startedAt,
            endedAt = wallClock(),
            listenedMs = if (current.durationMs > 0L) {
                accumulatedMs.coerceAtMost(current.durationMs)
            } else {
                accumulatedMs
            },
            durationMs = current.durationMs,
            source = "media_session",
            context = "queue",
            manuallySkipped = manuallySkipped,
            outputDeviceKey = outputDeviceKey,
        )
    }
}
