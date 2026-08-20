package com.example.fxmusicplayer.playback

import android.os.Bundle
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.example.fxmusicplayer.data.editorial.EditorialRuntime
import com.example.fxmusicplayer.data.MusicRepository
import com.example.fxmusicplayer.data.intelligence.FxIntelligenceRuntime
import com.example.fxmusicplayer.data.intelligence.IntelligenceSettingsStore
import com.example.fxmusicplayer.data.intelligence.db.AutoEqProfileEntity
import com.example.fxmusicplayer.data.intelligence.db.SmartGainEntity
import com.example.fxmusicplayer.intelligence.PlaybackPerformanceState
import com.example.fxmusicplayer.intelligence.audio.AutoEqEngine
import com.example.fxmusicplayer.intelligence.audio.GainSafetyCalculator
import com.example.fxmusicplayer.intelligence.model.AUTO_EQ_VERSION
import com.example.fxmusicplayer.intelligence.model.AutoEqMode
import com.example.fxmusicplayer.intelligence.model.FeatureFlags
import com.example.fxmusicplayer.intelligence.model.FxRadioMode
import com.example.fxmusicplayer.intelligence.model.IntelligenceSettings
import com.example.fxmusicplayer.intelligence.model.SMART_GAIN_VERSION
import com.example.fxmusicplayer.intelligence.model.SmartGainMode
import com.example.fxmusicplayer.intelligence.model.SmartTransitionMode
import com.example.fxmusicplayer.intelligence.radio.RadioScriptBuilder
import com.example.fxmusicplayer.intelligence.radio.RadioTrackContext
import com.example.fxmusicplayer.model.IntelligenceTrackDescriptor
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MusicService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var editorialCoordinator: EditorialPlaybackCoordinator? = null
    private var audioEffectController: DeviceAudioEffectController? = null
    private var outputDeviceMonitor: OutputDeviceMonitor? = null
    private var devicePowerStateMonitor: DevicePowerStateMonitor? = null
    private var radioNarrator: FxRadioNarrator? = null
    private lateinit var settingsStore: IntelligenceSettingsStore
    private lateinit var playbackResumeStore: PlaybackResumeStore
    private lateinit var playbackModeStore: PlaybackModeStore
    private val intelligenceRepository by lazy { FxIntelligenceRuntime.repository(this) }
    private val editorialRepository by lazy { EditorialRuntime.repository(this) }
    private val listeningTracker = ListeningSessionTracker()
    private var intelligenceSettings = IntelligenceSettings()
    private var currentDescriptor: IntelligenceTrackDescriptor? = null
    private var currentAnalysis: com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity? = null
    private var transitionTriggered = false
    private var radioTrackCounter = 0
    private val radioPreparedKeys = mutableSetOf<String>()
    private var lastResumePersistedAt = 0L

    private val player: ExoPlayer?
        get() = mediaSession?.player as? ExoPlayer

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            finishListening(reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            currentDescriptor = IntelligenceTrackDescriptor.from(mediaItem)
            currentAnalysis = null
            transitionTriggered = false
            listeningTracker.start(
                currentDescriptor,
                player?.isPlaying == true,
                outputDeviceMonitor?.currentKey ?: "unknown",
            )
            editorialCoordinator?.onMediaItemChanged(mediaItem)
            applyIntelligence(mediaItem)
            prepareRadioNarration(mediaItem)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            PlaybackPerformanceState.setPlaying(isPlaying)
            listeningTracker.onPlayingChanged(isPlaying)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) finishListening(false)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            playbackModeStore.saveShuffle(shuffleModeEnabled)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            playbackModeStore.saveRepeatMode(repeatMode)
        }

        @UnstableApi
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioEffectController?.onAudioSessionIdChanged(audioSessionId)
            applyIntelligence(player?.currentMediaItem)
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
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            val settings = AudioEffectSettings.fromBundle(args)
            val support = audioEffectController?.updateSettings(settings)
                ?: AudioEffectSupport(error = "Serviço de áudio ainda não inicializado")
            applyIntelligence(player?.currentMediaItem)
            return Futures.immediateFuture(
                SessionResult(SessionResult.RESULT_SUCCESS, support.toBundle()),
            )
        }

        @UnstableApi
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch(Dispatchers.IO) {
                runCatching {
                    val resumePoint = requireNotNull(playbackResumeStore.load()) {
                        "Nenhuma reprodução anterior disponível"
                    }
                    val tracks = MusicRepository(this@MusicService).loadTracks()
                    val selectedIndex = tracks.indexOfFirst { it.id == resumePoint.mediaId }
                    require(selectedIndex >= 0) { "A última faixa não está mais disponível" }
                    if (!isForPlayback) {
                        MediaSession.MediaItemsWithStartPosition(
                            listOf(tracks[selectedIndex].asMediaItem()),
                            0,
                            resumePoint.positionMs,
                        )
                    } else {
                        val start = (selectedIndex - RESUME_PREVIOUS_ITEMS).coerceAtLeast(0)
                        val end = (selectedIndex + RESUME_NEXT_ITEMS + 1).coerceAtMost(tracks.size)
                        val window = tracks.subList(start, end)
                        MediaSession.MediaItemsWithStartPosition(
                            window.map { it.asMediaItem() },
                            selectedIndex - start,
                            resumePoint.positionMs,
                        )
                    }
                }.fold(
                    onSuccess = { future.set(it) },
                    onFailure = { future.setException(it) },
                )
            }
            return future
        }
    }

    @UnstableApi
    override fun onCreate() {
        super.onCreate()
        playbackModeStore = PlaybackModeStore(this)
        val playbackMode = playbackModeStore.load()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                repeatMode = playbackMode.repeatMode
                shuffleModeEnabled = playbackMode.shuffleEnabled
                setWakeMode(C.WAKE_MODE_LOCAL)
            }

        settingsStore = IntelligenceSettingsStore(this)
        playbackResumeStore = PlaybackResumeStore(this)
        audioEffectController = DeviceAudioEffectController(this)
        editorialCoordinator = EditorialPlaybackCoordinator(this)
        outputDeviceMonitor = OutputDeviceMonitor(this) {
            applyIntelligence(player?.currentMediaItem)
        }.also(OutputDeviceMonitor::start)
        exoPlayer.addListener(playerListener)
        audioEffectController?.onAudioSessionIdChanged(exoPlayer.audioSessionId)
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setCallback(sessionCallback)
            .build()
        devicePowerStateMonitor = DevicePowerStateMonitor(this) { state ->
            PlaybackPerformanceState.setDevicePowerState(
                energySaving = state.playbackEnergySaving,
                powerSaveMode = state.systemPowerSaveMode,
            )
            Log.i(
                POWER_TAG,
                "energySaving=${state.playbackEnergySaving} interactive=${state.interactive} " +
                    "locked=${state.keyguardLocked} systemSaver=${state.systemPowerSaveMode} " +
                    "playbackVolumeUnchanged=${exoPlayer.volume}",
            )
        }.also(DevicePowerStateMonitor::start)

        serviceScope.launch {
            settingsStore.settings.collectLatest { settings ->
                intelligenceSettings = settings
                applyIntelligence(player?.currentMediaItem)
            }
        }
        serviceScope.launch {
            while (isActive) {
                delay(TRANSITION_POLL_MS)
                maybeAdvancePastMeasuredSilence()
                maybePersistPlaybackResumePoint()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        persistPlaybackResumePoint()
        finishListening(false)
        PlaybackPerformanceState.setPlaying(false)
        PlaybackPerformanceState.setDevicePowerState(energySaving = false, powerSaveMode = false)
        devicePowerStateMonitor?.release()
        devicePowerStateMonitor = null
        outputDeviceMonitor?.release()
        outputDeviceMonitor = null
        radioNarrator?.release()
        radioNarrator = null
        editorialCoordinator?.release()
        editorialCoordinator = null
        audioEffectController?.release()
        audioEffectController = null
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun finishListening(manuallySkipped: Boolean) {
        val session = listeningTracker.finish(manuallySkipped) ?: return
        val learningPaused = intelligenceSettings.learningPaused || !intelligenceSettings.localHistoryEnabled
        serviceScope.launch(Dispatchers.IO) {
            intelligenceRepository.recordListeningSession(session, learningPaused)
        }
    }

    private fun maybePersistPlaybackResumePoint() {
        val now = System.currentTimeMillis()
        if (now - lastResumePersistedAt < RESUME_PERSIST_INTERVAL_MS) return
        lastResumePersistedAt = now
        persistPlaybackResumePoint()
    }

    private fun persistPlaybackResumePoint() {
        val activePlayer = player ?: return
        playbackResumeStore.save(activePlayer.currentMediaItem?.mediaId, activePlayer.currentPosition)
    }

    private fun applyIntelligence(mediaItem: MediaItem?) {
        val descriptor = IntelligenceTrackDescriptor.from(mediaItem)
        if (descriptor == null) {
            player?.volume = if (mediaItem?.mediaMetadata?.extras?.getBoolean(
                    IntelligenceTrackDescriptor.EXTRA_RADIO_NARRATION,
                    false,
                ) == true
            ) RADIO_VOLUME else 1f
            audioEffectController?.updateIntelligenceAdjustment(AudioEffectAdjustment())
            return
        }
        val outputKey = outputDeviceMonitor?.currentKey ?: "default"
        val settingsSnapshot = intelligenceSettings
        val userSettings = audioEffectController?.userSettings() ?: AudioEffectSettings()
        serviceScope.launch(Dispatchers.IO) {
            val analysis = intelligenceRepository.analysis(descriptor.trackKey)
            val autoEqDecision = analysis?.let { row ->
                AutoEqEngine.suggest(
                    listOf(row.lowEnergy, row.lowMidEnergy, row.midEnergy, row.highMidEnergy, row.highEnergy)
                        .map { it ?: 0.0 },
                )
            }
            if (analysis != null && autoEqDecision != null) {
                intelligenceRepository.saveAutoEq(
                    AutoEqProfileEntity(
                        trackKey = descriptor.trackKey,
                        outputDeviceKey = outputKey,
                        correctionBands = autoEqDecision.bandCorrectionsDb.joinToString(","),
                        strength = settingsSnapshot.autoEqStrength,
                        confidence = autoEqDecision.confidence,
                        analyzerVersion = AUTO_EQ_VERSION,
                        enabled = settingsSnapshot.autoEqMode == AutoEqMode.AUTOMATIC,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            val autoEqBands = if (
                FeatureFlags.AUTO_EQ && settingsSnapshot.autoEqMode == AutoEqMode.AUTOMATIC && autoEqDecision != null
            ) {
                AutoEqEngine.applyStrength(autoEqDecision.bandCorrectionsDb, settingsSnapshot.autoEqStrength)
            } else {
                List(AudioEffectSettings.BAND_COUNT) { 0f }
            }
            val manualBands = if (userSettings.enabled) userSettings.bandLevelsDb else List(5) { 0f }
            val maximumEqBoost = manualBands.indices.maxOfOrNull { index ->
                manualBands.getOrElse(index) { 0f } + autoEqBands.getOrElse(index) { 0f }
            }?.toDouble() ?: 0.0
            val albumReference = if (settingsSnapshot.smartGainMode == SmartGainMode.ALBUM && analysis != null) {
                intelligenceRepository.readyAnalyses()
                    .filter { it.album.equals(analysis.album, ignoreCase = true) }
                    .mapNotNull { it.integratedLufs }
                    .takeIf(List<Double>::isNotEmpty)?.average()
            } else {
                null
            }
            val gain = GainSafetyCalculator.calculate(
                mode = if (FeatureFlags.SMART_GAIN) settingsSnapshot.smartGainMode else SmartGainMode.OFF,
                integratedLufs = analysis?.integratedLufs,
                truePeakDbtp = analysis?.truePeakDbtp,
                maximumEqBoostDb = maximumEqBoost,
                userPreampDb = userSettings.preampDb.toDouble(),
                albumReferenceLufs = albumReference,
            )
            if (analysis != null && settingsSnapshot.smartGainMode != SmartGainMode.OFF) {
                intelligenceRepository.saveSmartGain(
                    SmartGainEntity(
                        trackKey = descriptor.trackKey,
                        targetLufs = settingsSnapshot.smartGainMode.targetLufs ?: analysis.integratedLufs ?: -16.0,
                        calculatedGainDb = gain.desiredGainDb,
                        truePeakHeadroomDb = gain.peakLimitedGainDb,
                        eqHeadroomDb = gain.eqReserveDb,
                        finalSafeGainDb = gain.finalSafeGainDb,
                        mode = settingsSnapshot.smartGainMode.name,
                        calculationVersion = SMART_GAIN_VERSION,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            withContext(Dispatchers.Main.immediate) {
                if (currentDescriptor?.trackKey != descriptor.trackKey) return@withContext
                currentAnalysis = analysis
                val negativeGain = gain.finalSafeGainDb.coerceAtMost(0.0)
                player?.volume = 10.0.pow(negativeGain / 20.0).toFloat().coerceIn(0.1f, 1f)
                audioEffectController?.updateIntelligenceAdjustment(
                    AudioEffectAdjustment(autoEqBands, gain.finalSafeGainDb),
                )
                val transitionMode = settingsSnapshot.transitionMode
                if (transitionMode in setOf(SmartTransitionMode.INTELLIGENT, SmartTransitionMode.CROSSFADE)) {
                    val intro = analysis?.introSilenceMs?.coerceIn(0L, MAX_SILENCE_SKIP_MS) ?: 0L
                    if (intro >= MIN_SILENCE_SKIP_MS && player?.currentPosition.orZero() < intro) {
                        player?.seekTo(intro)
                    }
                }
            }
        }
    }

    private fun maybeAdvancePastMeasuredSilence() {
        val currentPlayer = player ?: return
        if (!currentPlayer.isPlaying || transitionTriggered || !currentPlayer.hasNextMediaItem()) return
        if (intelligenceSettings.transitionMode !in setOf(
                SmartTransitionMode.INTELLIGENT,
                SmartTransitionMode.CROSSFADE,
            )
        ) return
        val outro = currentAnalysis?.outroSilenceMs?.coerceIn(0L, MAX_SILENCE_SKIP_MS) ?: return
        if (outro < MIN_SILENCE_SKIP_MS) return
        val duration = currentPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: return
        if (duration - currentPlayer.currentPosition <= outro) {
            transitionTriggered = true
            currentPlayer.seekToNextMediaItem()
        }
    }

    private fun prepareRadioNarration(mediaItem: MediaItem?) {
        val current = IntelligenceTrackDescriptor.from(mediaItem) ?: return
        val mode = intelligenceSettings.radioMode
        if (!FeatureFlags.FX_RADIO || mode in setOf(FxRadioMode.OFF, FxRadioMode.MUSIC_ONLY)) return
        radioTrackCounter++
        if (radioTrackCounter % intelligenceSettings.radioFrequency != 0) return
        val currentPlayer = player ?: return
        val nextIndex = currentPlayer.currentMediaItemIndex + 1
        if (nextIndex !in 0 until currentPlayer.mediaItemCount) return
        val next = IntelligenceTrackDescriptor.from(currentPlayer.getMediaItemAt(nextIndex)) ?: return
        val preparationKey = "${current.trackKey}:${next.trackKey}:$mode"
        if (!radioPreparedKeys.add(preparationKey)) return
        serviceScope.launch(Dispatchers.IO) {
            val editorialFact = editorialRepository.get(current.trackKey)?.track?.text
            val script = RadioScriptBuilder.build(
                mode,
                RadioTrackContext(current.title, current.artist, current.album, current.year, editorialFact),
                RadioTrackContext(next.title, next.artist, next.album, next.year, null),
            ) ?: return@launch
            withContext(Dispatchers.Main.immediate) {
                val narrator = radioNarrator ?: FxRadioNarrator(this@MusicService).also {
                    radioNarrator = it
                }
                narrator.synthesize(script, current.trackKey) { uri ->
                    if (uri == null) return@synthesize
                    serviceScope.launch {
                        val activePlayer = player ?: return@launch
                        if (currentDescriptor?.trackKey != current.trackKey) return@launch
                        val insertionIndex = activePlayer.currentMediaItemIndex + 1
                        if (insertionIndex !in 0..activePlayer.mediaItemCount) return@launch
                        val extras = Bundle().apply {
                            putBoolean(IntelligenceTrackDescriptor.EXTRA_RADIO_NARRATION, true)
                        }
                        val narration = MediaItem.Builder()
                            .setMediaId("fx-radio-${current.trackKey.take(12)}-${System.nanoTime()}")
                            .setUri(uri)
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle("FX Rádio")
                                    .setArtist("Contexto local da sua biblioteca")
                                    .setExtras(extras)
                                    .setIsPlayable(true)
                                    .build(),
                            ).build()
                        activePlayer.addMediaItem(insertionIndex, narration)
                    }
                }
            }
        }
    }

    private fun Long?.orZero(): Long = this ?: 0L

    private companion object {
        const val TRANSITION_POLL_MS = 250L
        const val MIN_SILENCE_SKIP_MS = 700L
        const val MAX_SILENCE_SKIP_MS = 8_000L
        const val RADIO_VOLUME = 0.88f
        const val POWER_TAG = "FxPlaybackPower"
        const val RESUME_PERSIST_INTERVAL_MS = 5_000L
        const val RESUME_PREVIOUS_ITEMS = 20
        const val RESUME_NEXT_ITEMS = 80
    }
}
