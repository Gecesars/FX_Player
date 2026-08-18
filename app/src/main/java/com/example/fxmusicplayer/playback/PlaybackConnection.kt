package com.example.fxmusicplayer.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.fxmusicplayer.model.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackUiState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
)

class PlaybackConnection(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()
    private val audioEffectStore = AudioEffectSettingsStore(appContext)
    private val _audioEffects = MutableStateFlow(
        AudioEffectsUiState(settings = audioEffectStore.load()),
    )
    val audioEffects: StateFlow<AudioEffectsUiState> = _audioEffects.asStateFlow()
    private var audioEffectUpdateJob: Job? = null

    private val controllerFuture = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext, MusicService::class.java)),
    ).buildAsync()
    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            updateState(player)
        }

        @UnstableApi
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            sendAudioEffectSettings()
        }
    }

    init {
        controllerFuture.addListener(
            {
                runCatching { controllerFuture.get() }
                    .onSuccess { mediaController ->
                        controller = mediaController
                        mediaController.addListener(listener)
                        updateState(mediaController)
                        sendAudioEffectSettings()
                    }
                    .onFailure { error ->
                        _state.value = _state.value.copy(
                            isConnected = false,
                            error = error.localizedMessage ?: "Não foi possível iniciar o player",
                        )
                    }
            },
            ContextCompat.getMainExecutor(appContext),
        )
        scope.launch {
            while (isActive) {
                controller?.let(::updateState)
                delay(POSITION_REFRESH_MS)
            }
        }
    }

    fun playQueue(tracks: List<AudioTrack>, selected: AudioTrack) {
        val mediaController = controller ?: return
        val index = tracks.indexOfFirst { it.id == selected.id }.takeIf { it >= 0 } ?: 0
        mediaController.setMediaItems(tracks.map(AudioTrack::asMediaItem), index, 0L)
        mediaController.prepare()
        mediaController.play()
    }

    fun playPause() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun skipNext() {
        controller?.seekToNextMediaItem()
    }

    fun skipPrevious() {
        controller?.let {
            if (it.currentPosition > RESTART_THRESHOLD_MS) it.seekTo(0L)
            else it.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
    }

    fun cycleRepeatMode() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun setRepeatMode(repeatMode: Int) {
        if (repeatMode in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL) {
            controller?.repeatMode = repeatMode
        }
    }

    fun setAudioEffects(settings: AudioEffectSettings) {
        val normalized = settings.normalized()
        audioEffectStore.save(normalized)
        _audioEffects.value = _audioEffects.value.copy(settings = normalized)
        audioEffectUpdateJob?.cancel()
        audioEffectUpdateJob = scope.launch {
            delay(AUDIO_EFFECT_DEBOUNCE_MS)
            sendAudioEffectSettings()
        }
    }

    fun release() {
        controller?.removeListener(listener)
        controller = null
        MediaController.releaseFuture(controllerFuture)
        scope.cancel()
    }

    private fun updateState(player: Player) {
        val metadata = player.currentMediaItem?.mediaMetadata
        val duration = player.duration.takeUnless { it == C.TIME_UNSET || it < 0 } ?: 0L
        _state.value = PlaybackUiState(
            isConnected = true,
            isPlaying = player.isPlaying,
            mediaId = player.currentMediaItem?.mediaId,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            album = metadata?.albumTitle?.toString().orEmpty(),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            queueIndex = player.currentMediaItemIndex,
            queueSize = player.mediaItemCount,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            error = player.playerError?.localizedMessage,
        )
    }

    private fun sendAudioEffectSettings() {
        val mediaController = controller ?: return
        if (!mediaController.isSessionCommandAvailable(AudioEffectCommands.APPLY)) {
            _audioEffects.value = _audioEffects.value.copy(
                support = AudioEffectSupport(error = "Comando de áudio indisponível"),
            )
            return
        }
        val future = mediaController.sendCustomCommand(
            AudioEffectCommands.APPLY,
            _audioEffects.value.settings.toBundle(),
        )
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { result ->
                        _audioEffects.value = _audioEffects.value.copy(
                            support = if (result.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS) {
                                AudioEffectSupport.fromBundle(result.extras)
                            } else {
                                AudioEffectSupport(error = "O serviço recusou o ajuste de áudio")
                            },
                        )
                    }
                    .onFailure { error ->
                        _audioEffects.value = _audioEffects.value.copy(
                            support = AudioEffectSupport(
                                error = error.localizedMessage ?: "Falha ao aplicar o equalizador",
                            ),
                        )
                    }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    private companion object {
        const val POSITION_REFRESH_MS = 500L
        const val RESTART_THRESHOLD_MS = 5_000L
        const val AUDIO_EFFECT_DEBOUNCE_MS = 60L
    }
}
