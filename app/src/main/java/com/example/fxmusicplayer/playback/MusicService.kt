package com.example.fxmusicplayer.playback

import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var editorialCoordinator: EditorialPlaybackCoordinator? = null
    private var audioEffectController: DeviceAudioEffectController? = null
    private val editorialListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            editorialCoordinator?.onMediaItemChanged(mediaItem)
        }

        @UnstableApi
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioEffectController?.onAudioSessionIdChanged(audioSessionId)
        }
    }
    private val sessionCallback = object : MediaSession.Callback {
        @UnstableApi
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(AudioEffectCommands.APPLY)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        @UnstableApi
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != AudioEffectCommands.ACTION_APPLY) {
                return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_NOT_SUPPORTED),
                )
            }
            val settings = AudioEffectSettings.fromBundle(args)
            val support = audioEffectController?.updateSettings(settings)
                ?: AudioEffectSupport(error = "Serviço de áudio ainda não inicializado")
            return Futures.immediateFuture(
                SessionResult(SessionResult.RESULT_SUCCESS, support.toBundle()),
            )
        }
    }

    @UnstableApi
    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
            }
        audioEffectController = DeviceAudioEffectController(this)
        editorialCoordinator = EditorialPlaybackCoordinator(this)
        player.addListener(editorialListener)
        audioEffectController?.onAudioSessionIdChanged(player.audioSessionId)
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .build()
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaSession? = mediaSession

    override fun onDestroy() {
        editorialCoordinator?.release()
        editorialCoordinator = null
        audioEffectController?.release()
        audioEffectController = null
        mediaSession?.run {
            player.removeListener(editorialListener)
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
