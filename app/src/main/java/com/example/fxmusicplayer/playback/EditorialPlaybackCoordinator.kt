package com.example.fxmusicplayer.playback

import android.content.Context
import androidx.media3.common.MediaItem
import com.example.fxmusicplayer.data.editorial.EditorialFetchScheduler
import com.example.fxmusicplayer.data.editorial.EditorialRuntime
import com.example.fxmusicplayer.model.EditorialTrackDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class EditorialPlaybackCoordinator(context: Context) {
    private val repository = EditorialRuntime.repository(context)
    private val scheduler = EditorialFetchScheduler(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null

    fun onMediaItemChanged(mediaItem: MediaItem?) {
        pending?.cancel()
        val descriptor = EditorialTrackDescriptor.from(mediaItem) ?: return
        pending = scope.launch {
            delay(SKIP_DEBOUNCE_MS)
            if (repository.ensureLocal(descriptor)) scheduler.enqueue(descriptor)
        }
    }

    fun release() {
        scope.cancel()
    }

    companion object {
        private const val SKIP_DEBOUNCE_MS = 2_500L
    }
}
