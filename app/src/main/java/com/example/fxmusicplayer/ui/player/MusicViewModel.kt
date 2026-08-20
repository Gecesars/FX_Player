package com.example.fxmusicplayer.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.fxmusicplayer.data.FavoritesStore
import com.example.fxmusicplayer.data.CuratedPlaylistCatalog
import com.example.fxmusicplayer.data.MusicRepository
import com.example.fxmusicplayer.data.PlaylistStore
import com.example.fxmusicplayer.data.TrackSearch
import com.example.fxmusicplayer.data.UserPlaylist
import com.example.fxmusicplayer.data.artwork.AlbumArtwork
import com.example.fxmusicplayer.data.artwork.AlbumArtworkRepository
import com.example.fxmusicplayer.data.editorial.EditorialRuntime
import com.example.fxmusicplayer.data.intelligence.FxIntelligenceRuntime
import com.example.fxmusicplayer.data.intelligence.IntelligenceSettingsStore
import com.example.fxmusicplayer.data.intelligence.PreferenceSignal
import com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity
import com.example.fxmusicplayer.data.intelligence.db.LibraryIssueEntity
import com.example.fxmusicplayer.data.intelligence.db.ListeningEventEntity
import com.example.fxmusicplayer.data.intelligence.db.TrackPreferenceEntity
import com.example.fxmusicplayer.data.lyrics.DeepSeekApiKeyStore
import com.example.fxmusicplayer.data.lyrics.LyricsDocument
import com.example.fxmusicplayer.data.lyrics.LyricsRepository
import com.example.fxmusicplayer.intelligence.model.AnalysisProgress
import com.example.fxmusicplayer.intelligence.model.FxFlowMode
import com.example.fxmusicplayer.intelligence.model.IntelligenceSettings
import com.example.fxmusicplayer.intelligence.recommendation.RecommendationCandidate
import com.example.fxmusicplayer.intelligence.recommendation.RecommendationEngine
import com.example.fxmusicplayer.intelligence.semantic.LocalSemanticSearch
import com.example.fxmusicplayer.model.AudioTrack
import com.example.fxmusicplayer.model.EditorialContext
import com.example.fxmusicplayer.worker.analysis.AudioAnalysisScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryUiState(
    val tracks: List<AudioTrack> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val error: String? = null,
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val applicationContext = application.applicationContext
    private val repository = MusicRepository(application)
    private val curatedPlaylistCatalog = CuratedPlaylistCatalog(application)
    private val favoritesStore = FavoritesStore(application)
    private val playlistStore = PlaylistStore(application)
    private val albumArtworkRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AlbumArtworkRepository(applicationContext)
    }
    private val editorialRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        EditorialRuntime.repository(applicationContext)
    }
    private val intelligenceRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FxIntelligenceRuntime.repository(applicationContext)
    }
    private val intelligenceSettingsStore = IntelligenceSettingsStore(application)
    private val analysisScheduler = AudioAnalysisScheduler(application)
    private val recommendationEngine = RecommendationEngine()
    private val lyricsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LyricsRepository(applicationContext)
    }
    private val deepSeekApiKeyStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DeepSeekApiKeyStore(applicationContext)
    }
    private val _libraryState = MutableStateFlow(LibraryUiState())
    val libraryState: StateFlow<LibraryUiState> = _libraryState.asStateFlow()
    private val _currentEditorial = MutableStateFlow<EditorialContext?>(null)
    val currentEditorial: StateFlow<EditorialContext?> = _currentEditorial.asStateFlow()
    private val _currentLyrics = MutableStateFlow<LyricsDocument?>(null)
    val currentLyrics: StateFlow<LyricsDocument?> = _currentLyrics.asStateFlow()
    private val _deepSeekConfigured = MutableStateFlow(false)
    val deepSeekConfigured: StateFlow<Boolean> = _deepSeekConfigured.asStateFlow()
    private val _albumArtwork = MutableStateFlow<Map<String, AlbumArtwork>>(emptyMap())
    val albumArtwork: StateFlow<Map<String, AlbumArtwork>> = _albumArtwork.asStateFlow()
    private var editorialObservation: Job? = null
    private var analysisObservation: Job? = null
    private var lyricsObservation: Job? = null
    private var lyricsFetch: Job? = null
    private var artworkCaching: Job? = null
    val favoriteIds: StateFlow<Set<Long>> = favoritesStore.favoriteIds.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptySet(),
    )
    val playlists: StateFlow<List<UserPlaylist>> = playlistStore.playlists.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )
    val intelligenceSettings: StateFlow<IntelligenceSettings> = intelligenceSettingsStore.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = IntelligenceSettings(),
    )
    val analyses: StateFlow<Map<String, AudioAnalysisEntity>> = flow {
        emitAll(intelligenceRepository.analyses)
    }
        .map { rows -> rows.associateBy(AudioAnalysisEntity::trackKey) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())
    val preferences: StateFlow<Map<String, TrackPreferenceEntity>> = flow {
        emitAll(intelligenceRepository.preferences)
    }
        .map { rows -> rows.associateBy(TrackPreferenceEntity::trackKey) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())
    val analysisProgress: StateFlow<AnalysisProgress> = flow {
        emitAll(intelligenceRepository.progress)
    }.flowOn(Dispatchers.IO).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        AnalysisProgress(),
    )
    val libraryIssues: StateFlow<List<LibraryIssueEntity>> = flow {
        emitAll(intelligenceRepository.issues)
    }.flowOn(Dispatchers.IO).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList(),
    )
    val recentEvents: StateFlow<List<ListeningEventEntity>> = flow {
        emitAll(intelligenceRepository.recentEvents)
    }.flowOn(Dispatchers.IO).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList(),
    )
    val homeTopPreferences: StateFlow<List<TrackPreferenceEntity>> = flow {
        emitAll(intelligenceRepository.observeTopPreferences(HOME_HISTORY_LIMIT))
    }.flowOn(Dispatchers.IO).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList(),
    )
    val homeRecentTrackKeys: StateFlow<List<String>> = flow {
        emitAll(intelligenceRepository.observeRecentTrackKeys(HOME_HISTORY_LIMIT))
    }.flowOn(Dispatchers.IO).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList(),
    )
    private val _currentAnalysis = MutableStateFlow<AudioAnalysisEntity?>(null)
    val currentAnalysis: StateFlow<AudioAnalysisEntity?> = _currentAnalysis.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _deepSeekConfigured.value = deepSeekApiKeyStore.load().isNotBlank()
        }
    }

    fun loadLibrary() {
        if (_libraryState.value.isLoading) return
        viewModelScope.launch {
            _libraryState.value = _libraryState.value.copy(isLoading = true, error = null)
            runCatching { repository.loadTracks() }.fold(
                onSuccess = { tracks ->
                    _libraryState.value = LibraryUiState(tracks = tracks, hasLoaded = true)
                    artworkCaching?.cancel()
                    artworkCaching = viewModelScope.launch {
                        delay(ALBUM_ART_START_DELAY_MS)
                        val artworkRepository = withContext(Dispatchers.IO) {
                            albumArtworkRepository
                        }
                        val observation = launch {
                            artworkRepository.artworks.collect(_albumArtwork::emit)
                        }
                        try {
                            artworkRepository.cacheMissing(tracks)
                        } finally {
                            observation.cancel()
                            _albumArtwork.value = artworkRepository.artworks.value
                        }
                    }
                    runCatching {
                        val settings = withContext(Dispatchers.IO) {
                            playlistStore.syncCuratedPlaylists(curatedPlaylistCatalog.resolve(tracks))
                            intelligenceRepository.syncLibrary(tracks)
                            intelligenceSettingsStore.settings.first()
                        }
                        if (settings.sonicDnaEnabled) {
                            analysisScheduler.enqueue(settings.analyzeOnlyCharging)
                        }
                    }
                },
                onFailure = {
                    _libraryState.value = LibraryUiState(
                        hasLoaded = true,
                        error = it.localizedMessage ?: "Não foi possível ler as músicas do aparelho",
                    )
                },
            )
        }
    }

    fun clearLibraryForMissingPermission() {
        _libraryState.value = LibraryUiState()
    }

    fun setCurrentEditorialTrack(track: AudioTrack?) {
        editorialObservation?.cancel()
        analysisObservation?.cancel()
        lyricsObservation?.cancel()
        lyricsFetch?.cancel()
        _currentEditorial.value = track?.editorial
        _currentAnalysis.value = null
        _currentLyrics.value = null
        if (track == null) return
        editorialObservation = viewModelScope.launch(Dispatchers.IO) {
            editorialRepository.observe(track.editorialKey).collect { stored ->
                _currentEditorial.value = stored ?: track.editorial
            }
        }
        analysisObservation = viewModelScope.launch(Dispatchers.IO) {
            intelligenceRepository.observeAnalysis(track.editorialKey).collect(_currentAnalysis::emit)
        }
        lyricsObservation = viewModelScope.launch(Dispatchers.IO) {
            lyricsRepository.observe(track.editorialKey).collect(_currentLyrics::emit)
        }
        lyricsFetch = viewModelScope.launch(Dispatchers.IO) {
            lyricsRepository.ensureLyrics(track, deepSeekApiKeyStore.load())
        }
    }

    fun refreshLyrics(track: AudioTrack?) {
        track ?: return
        lyricsFetch?.cancel()
        lyricsFetch = viewModelScope.launch(Dispatchers.IO) {
            lyricsRepository.ensureLyrics(
                track = track,
                deepSeekApiKey = deepSeekApiKeyStore.load(),
                force = true,
            )
        }
    }

    fun saveDeepSeekApiKey(value: String, currentTrack: AudioTrack?) {
        viewModelScope.launch(Dispatchers.IO) {
            deepSeekApiKeyStore.save(value)
            _deepSeekConfigured.value = deepSeekApiKeyStore.load().isNotBlank()
            currentTrack?.let {
                lyricsRepository.ensureLyrics(
                    track = it,
                    deepSeekApiKey = deepSeekApiKeyStore.load(),
                    force = true,
                )
            }
        }
    }

    fun clearDeepSeekApiKey() {
        viewModelScope.launch(Dispatchers.IO) {
            deepSeekApiKeyStore.clear()
            _deepSeekConfigured.value = false
        }
    }

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val adding = trackId !in favoriteIds.value
            favoritesStore.toggle(trackId)
            _libraryState.value.tracks.firstOrNull { it.id == trackId }?.let { track ->
                intelligenceRepository.recordPreferenceSignal(
                    track.editorialKey,
                    if (adding) PreferenceSignal.FAVORITE_ADDED else PreferenceSignal.FAVORITE_REMOVED,
                )
            }
        }
    }

    fun addTrackToPlaylist(playlistName: String, trackId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            playlistStore.addTrack(playlistName, trackId)
            _libraryState.value.tracks.firstOrNull { it.id == trackId }?.let { track ->
                intelligenceRepository.recordPreferenceSignal(
                    track.editorialKey,
                    PreferenceSignal.PLAYLIST_ADDED,
                )
            }
        }
    }

    fun updateIntelligenceSettings(transform: (IntelligenceSettings) -> IntelligenceSettings) {
        viewModelScope.launch { intelligenceSettingsStore.update(transform) }
    }

    fun analyzeNow(priorityTrack: AudioTrack? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            intelligenceSettingsStore.update { it.copy(sonicDnaEnabled = true) }
            intelligenceRepository.syncLibrary(_libraryState.value.tracks)
            priorityTrack?.let { intelligenceRepository.prioritizeAnalysis(it.editorialKey) }
            analysisScheduler.enqueue(onlyCharging = false, immediate = true)
        }
    }

    fun pauseAnalysis() {
        analysisScheduler.cancel()
        updateIntelligenceSettings { it.copy(sonicDnaEnabled = false) }
    }

    fun runLibraryDoctor() {
        analysisScheduler.enqueueDoctor()
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { intelligenceRepository.clearHistory() }
    }

    fun clearDerivedIntelligence() {
        viewModelScope.launch(Dispatchers.IO) {
            analysisScheduler.cancel()
            intelligenceRepository.clearDerivedIntelligence()
            intelligenceRepository.syncLibrary(_libraryState.value.tracks)
        }
    }

    fun semanticSearch(
        query: String,
        sourceTracks: List<AudioTrack>,
        favoriteTrackIds: Set<Long>,
        currentTrack: AudioTrack?,
    ): List<AudioTrack> {
        if (query.isBlank()) return sourceTracks
        val lexicalMatches = sourceTracks.mapNotNull { track ->
            TrackSearch.score(
                query = query,
                title = track.title,
                artist = track.artist,
                album = track.album,
                genre = track.genre,
                folder = track.folder,
                format = track.format,
            )?.let { score -> track to score }
        }.sortedWith(
            compareBy<Pair<AudioTrack, Int>> { it.second }
                .thenBy { it.first.title.lowercase() }
                .thenBy { it.first.artist.lowercase() },
        ).map(Pair<AudioTrack, Int>::first)
        if (lexicalMatches.isNotEmpty()) return lexicalMatches

        val candidates = sourceTracks.map(AudioTrack::asRecommendationCandidate)
        val favorites = sourceTracks.filter { it.id in favoriteTrackIds }.map(AudioTrack::editorialKey).toSet()
        val rankedKeys = LocalSemanticSearch.search(
            query = query,
            candidates = candidates,
            analyses = analyses.value,
            preferences = preferences.value,
            favoriteKeys = favorites,
            currentTrackKey = currentTrack?.editorialKey,
        ).map { it.trackKey }
        val byKey = sourceTracks.associateBy(AudioTrack::editorialKey)
        return rankedKeys.mapNotNull(byKey::get)
    }

    fun createFlow(
        mode: FxFlowMode,
        currentTrack: AudioTrack?,
        onReady: (List<AudioTrack>) -> Unit,
    ) {
        viewModelScope.launch {
            val queue = withContext(Dispatchers.Default) {
                val tracks = _libraryState.value.tracks
                val scores = recommendationEngine.buildFlow(
                    mode = mode,
                    candidates = tracks.map(AudioTrack::asRecommendationCandidate),
                    seedTrackKey = currentTrack?.editorialKey,
                    analyses = analyses.value,
                    preferences = preferences.value,
                    recentTrackKeys = recentEvents.value.map(ListeningEventEntity::trackKey),
                    variety = intelligenceSettings.value.flowVariety,
                    discovery = intelligenceSettings.value.flowDiscovery,
                    allowArtistRepeat = intelligenceSettings.value.allowArtistRepeat,
                )
                val byKey = tracks.associateBy(AudioTrack::editorialKey)
                buildList {
                    currentTrack?.let(::add)
                    scores.take(49).mapNotNullTo(this, { byKey[it.trackKey] })
                }.distinctBy(AudioTrack::editorialKey)
            }
            onReady(queue)
        }
    }

    fun rediscoveryTracks(limit: Int = 20): List<AudioTrack> {
        val tracks = _libraryState.value.tracks
        val scores = recommendationEngine.rediscover(
            tracks.map(AudioTrack::asRecommendationCandidate),
            preferences.value,
        )
        val byKey = tracks.associateBy(AudioTrack::editorialKey)
        return scores.take(limit).mapNotNull { byKey[it.trackKey] }
    }

    private companion object {
        const val ALBUM_ART_START_DELAY_MS = 2_500L
        const val HOME_HISTORY_LIMIT = 12
    }
}

private fun AudioTrack.asRecommendationCandidate() = RecommendationCandidate(
    trackKey = editorialKey,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    year = year,
)
