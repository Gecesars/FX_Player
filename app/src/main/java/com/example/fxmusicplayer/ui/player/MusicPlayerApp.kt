package com.example.fxmusicplayer.ui.player

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.fxmusicplayer.data.TrackSearch
import com.example.fxmusicplayer.data.UserPlaylist
import com.example.fxmusicplayer.data.artwork.AlbumArtwork
import com.example.fxmusicplayer.data.artwork.AlbumArtworkKey
import com.example.fxmusicplayer.data.lyrics.LrcParser
import com.example.fxmusicplayer.data.lyrics.LyricsDocument
import com.example.fxmusicplayer.data.lyrics.LyricsStatus
import com.example.fxmusicplayer.model.AudioTrack
import com.example.fxmusicplayer.model.EditorialContext
import com.example.fxmusicplayer.playback.PlaybackConnection
import com.example.fxmusicplayer.playback.PlaybackUiState
import com.example.fxmusicplayer.playback.AudioEffectSettings
import com.example.fxmusicplayer.playback.AudioEffectsUiState
import com.example.fxmusicplayer.playback.EqualizerPreset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToLong

private enum class LibrarySection(
    val label: String,
    val icon: ImageVector,
) {
    HOME("Início", Icons.Rounded.Home),
    TRACKS("Faixas", Icons.Rounded.LibraryMusic),
    ARTISTS("Artistas e bandas", Icons.Rounded.Person),
    ALBUMS("Álbuns", Icons.Rounded.Album),
    GENRES("Estilos", Icons.Rounded.Style),
    FORMATS("Formatos", Icons.Rounded.MusicNote),
    FOLDERS("Pastas", Icons.Rounded.Folder),
    PLAYLISTS("Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    FAVORITES("Favoritas", Icons.Rounded.Favorite),
    INTELLIGENCE("Inteligência", Icons.Rounded.AutoAwesome),
}

private data class LibraryGroup(
    val key: String,
    val name: String,
    val trackCount: Int,
    val durationMs: Long,
    val subtitle: String = "",
    val representativeTrack: AudioTrack? = null,
)

private data class HomePlayedTrack(
    val track: AudioTrack,
    val playCount: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerApp(
    viewModel: MusicViewModel,
    playbackConnection: PlaybackConnection,
    searchRequestToken: Int = 0,
    shortcutPinningSupported: Boolean = false,
    shortcutPinned: Boolean = false,
    shortcutRequestPending: Boolean = false,
    spectrumPermissionGranted: Boolean = false,
    onRequestSpectrumPermission: () -> Unit = {},
    onPinShortcut: () -> Unit = {},
) {
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadLibrary() }
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val albumArtwork by viewModel.albumArtwork.collectAsStateWithLifecycle()
    val playback by playbackConnection.state.collectAsStateWithLifecycle()
    val audioEffects by playbackConnection.audioEffects.collectAsStateWithLifecycle()
    val currentEditorial by viewModel.currentEditorial.collectAsStateWithLifecycle()
    val currentLyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val deepSeekConfigured by viewModel.deepSeekConfigured.collectAsStateWithLifecycle()
    val intelligenceSettings by viewModel.intelligenceSettings.collectAsStateWithLifecycle()
    val currentAnalysis by viewModel.currentAnalysis.collectAsStateWithLifecycle()
    val tracksById = remember(libraryState.tracks) {
        libraryState.tracks.associateBy(AudioTrack::id)
    }
    val currentTrack = remember(tracksById, playback.mediaId) {
        val currentId = playback.mediaId?.toLongOrNull()
        currentId?.let(tracksById::get)
    }
    var section by rememberSaveable { mutableStateOf(LibrarySection.HOME) }
    var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var settledQuery by remember { mutableStateOf("") }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var showSpectrum by rememberSaveable { mutableStateOf(false) }
    var playlistTrack by remember { mutableStateOf<AudioTrack?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var interfaceStarted by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            interfaceStarted = event.targetState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(showSpectrum, spectrumPermissionGranted, interfaceStarted) {
        playbackConnection.setSpectrumEnabled(
            showSpectrum && spectrumPermissionGranted && interfaceStarted,
        )
    }

    LaunchedEffect(query) {
        delay(SEARCH_DEBOUNCE_MS)
        settledQuery = query
    }
    LaunchedEffect(currentTrack?.editorialKey) {
        viewModel.setCurrentEditorialTrack(currentTrack)
    }
    LaunchedEffect(searchRequestToken) {
        if (searchRequestToken > 0) {
            section = LibrarySection.TRACKS
            selectedGroup = null
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val visibleTracks = remember(
        libraryState.tracks,
        tracksById,
        favoriteIds,
        section,
        selectedGroup,
        settledQuery,
        playlists,
        currentTrack,
    ) {
        if (section == LibrarySection.HOME && settledQuery.isBlank()) {
            return@remember emptyList()
        }
        val sourceTracks = if (section == LibrarySection.PLAYLISTS && selectedGroup != null) {
            val ids = playlists
                .firstOrNull { it.name == selectedGroup }
                ?.trackIds
                .orEmpty()
            ids.mapNotNull(tracksById::get)
        } else {
            libraryState.tracks
        }
        val candidates = sourceTracks
            .asSequence()
            .filter {
                section == LibrarySection.PLAYLISTS ||
                    selectedGroup == null ||
                    groupKey(it, section) == selectedGroup
            }
            .filter { section != LibrarySection.FAVORITES || it.id in favoriteIds }
        val candidateList = candidates.toList()
        if (settledQuery.isBlank()) {
            candidateList
        } else {
            viewModel.semanticSearch(settledQuery, candidateList, favoriteIds, currentTrack).ifEmpty {
                candidateList
                    .mapNotNull { track ->
                        track.searchScore(settledQuery)?.let { score -> track to score }
                    }
                    .sortedWith(
                        compareBy<Pair<AudioTrack, Int>> { it.second }
                            .thenBy { it.first.title.lowercase(Locale.ROOT) },
                    )
                    .map(Pair<AudioTrack, Int>::first)
            }
        }
    }
    val groups = remember(
        libraryState.tracks,
        tracksById,
        favoriteIds,
        playlists,
        section,
        settledQuery,
    ) {
        if (!section.hasGroups) {
            emptyList()
        } else if (section == LibrarySection.PLAYLISTS) {
            val normalizedQuery = TrackSearch.normalize(settledQuery)
            playlists.mapNotNull { playlist ->
                val playlistTracks = playlist.trackIds.mapNotNull(tracksById::get)
                val matchingTracks = playlistTracks.filter { it.searchScore(settledQuery) != null }
                val nameMatches = normalizedQuery.isEmpty() ||
                    TrackSearch.normalize(playlist.name).contains(normalizedQuery)
                if (!nameMatches && matchingTracks.isEmpty()) return@mapNotNull null
                val displayedTracks = if (nameMatches) playlistTracks else matchingTracks
                LibraryGroup(
                    key = playlist.name,
                    name = playlist.name,
                    trackCount = displayedTracks.size,
                    durationMs = displayedTracks.sumOf(AudioTrack::durationMs),
                    representativeTrack = displayedTracks.firstOrNull(),
                )
            }.sortedWith(
                compareBy<LibraryGroup> { playlistOrdinal(it.name) }
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
        } else {
            libraryState.tracks
                .asSequence()
                .filter { it.searchScore(settledQuery) != null }
                .groupBy { groupKey(it, section) }
                .map { (key, tracks) ->
                    val representative = tracks.first()
                    LibraryGroup(
                        key = key,
                        name = groupName(representative, section),
                        trackCount = tracks.size,
                        durationMs = tracks.sumOf(AudioTrack::durationMs),
                        subtitle = groupSubtitle(representative, section),
                        representativeTrack = representative,
                    )
                }
                .sortedBy { it.name.lowercase(Locale.getDefault()) }
        }
    }
    val groupedSummaryTracks = remember(libraryState.tracks, playlists, section, settledQuery) {
        if (!section.hasGroups) {
            emptyList()
        } else if (section == LibrarySection.PLAYLISTS) {
            val playlistIds = playlists.flatMap(UserPlaylist::trackIds).toSet()
            libraryState.tracks.filter {
                it.id in playlistIds && it.searchScore(settledQuery) != null
            }
        } else {
            libraryState.tracks.filter { it.searchScore(settledQuery) != null }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("FX Música", fontWeight = FontWeight.Bold)
                        Text(
                            "Sua música. Sempre disponível.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    if (selectedGroup != null) {
                        IconButton(onClick = { selectedGroup = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showSpectrum = true
                            if (!spectrumPermissionGranted) onRequestSpectrumPermission()
                        },
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = "Abrir analisador de espectro")
                    }
                    IconButton(onClick = { showEqualizer = true }) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = "Abrir equalizador")
                    }
                    IconButton(onClick = viewModel::loadLibrary) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Atualizar biblioteca")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (playback.mediaId != null) {
                MiniPlayer(
                    playback = playback,
                    positionFlow = playbackConnection.positionMs,
                    onOpen = { showNowPlaying = true },
                    onPrevious = playbackConnection::skipPrevious,
                    onPlayPause = playbackConnection::playPause,
                    onNext = playbackConnection::skipNext,
                    onShuffleChanged = playbackConnection::setShuffleEnabled,
                    onCycleRepeat = playbackConnection::cycleRepeatMode,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("O que você quer ouvir?") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpar busca")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
            )

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LibrarySection.entries.forEach { destination ->
                    FilterChip(
                        selected = destination == section,
                        onClick = {
                            section = destination
                            selectedGroup = null
                        },
                        label = { Text(destination.label) },
                        leadingIcon = {
                            Icon(
                                destination.icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }

            when {
                libraryState.error != null -> ErrorLibrary(
                    message = libraryState.error.orEmpty(),
                    onRetry = viewModel::loadLibrary,
                )
                section == LibrarySection.HOME && query.isBlank() -> HomeDashboardRoute(
                    viewModel = viewModel,
                    tracks = libraryState.tracks,
                    isLoading = !libraryState.hasLoaded || libraryState.isLoading,
                    playlists = playlists,
                    albumArtwork = albumArtwork,
                    playback = playback,
                    favoriteCount = favoriteIds.size,
                    shortcutPinningSupported = shortcutPinningSupported,
                    shortcutPinned = shortcutPinned,
                    shortcutRequestPending = shortcutRequestPending,
                    onPinShortcut = onPinShortcut,
                    onOpenSection = {
                        section = it
                        selectedGroup = null
                    },
                    onOpenArtist = {
                        section = LibrarySection.ARTISTS
                        selectedGroup = it
                    },
                    onOpenPlaylist = {
                        section = LibrarySection.PLAYLISTS
                        selectedGroup = it
                    },
                    onSearchSuggestion = {
                        query = it
                        section = LibrarySection.TRACKS
                        selectedGroup = null
                    },
                    onPlayTrack = { track ->
                        playbackConnection.playQueue(libraryState.tracks, track)
                    },
                    onPlayPlaylist = { playlist ->
                        val queue = playlist.trackIds.mapNotNull(tracksById::get)
                        queue.firstOrNull()?.let { playbackConnection.playQueue(queue, it) }
                    },
                    onPlayAll = { shuffled ->
                        libraryState.tracks.firstOrNull()?.let { first ->
                            playbackConnection.setShuffleEnabled(shuffled)
                            playbackConnection.playQueue(libraryState.tracks, first)
                        }
                    },
                    onOpenNowPlaying = { showNowPlaying = true },
                    onOpenEqualizer = { showEqualizer = true },
                    onPlayPause = playbackConnection::playPause,
                    onPrevious = playbackConnection::skipPrevious,
                    onNext = playbackConnection::skipNext,
                    onShuffleChanged = playbackConnection::setShuffleEnabled,
                    onCycleRepeat = playbackConnection::cycleRepeatMode,
                )
                !libraryState.hasLoaded ||
                    (libraryState.isLoading && libraryState.tracks.isEmpty()) -> LoadingLibrary()
                section == LibrarySection.HOME -> {
                    LibrarySummary(
                        title = "Resultados para “$query”",
                        tracks = visibleTracks,
                        groupCount = null,
                    )
                    TrackList(
                        tracks = visibleTracks,
                        albumArtwork = albumArtwork,
                        favoriteIds = favoriteIds,
                        currentMediaId = playback.mediaId,
                        onTrackClick = { track ->
                            playbackConnection.playQueue(visibleTracks, track)
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { playlistTrack = it },
                    )
                }
                section == LibrarySection.INTELLIGENCE -> IntelligenceCenterRoute(
                    viewModel = viewModel,
                    currentTrack = currentTrack,
                    currentAnalysis = currentAnalysis,
                    libraryTracks = libraryState.tracks,
                    settings = intelligenceSettings,
                    playbackConnection = playbackConnection,
                    onPlayTrack = { track ->
                        playbackConnection.playQueue(libraryState.tracks, track)
                    },
                )
                section.hasGroups && selectedGroup == null -> GroupList(
                    groups = groups,
                    icon = section.icon,
                    albumArtwork = albumArtwork,
                    header = {
                        LibrarySummary(
                            title = section.label,
                            tracks = groupedSummaryTracks,
                            groupCount = groups.size,
                        )
                    },
                    onSelect = { selectedGroup = it },
                )
                else -> {
                    LibrarySummary(
                        title = groups.firstOrNull { it.key == selectedGroup }?.name
                            ?: selectedGroup
                            ?: section.label,
                        tracks = visibleTracks,
                        groupCount = null,
                    )
                    TrackList(
                        tracks = visibleTracks,
                        albumArtwork = albumArtwork,
                        favoriteIds = favoriteIds,
                        currentMediaId = playback.mediaId,
                        onTrackClick = { track ->
                            playbackConnection.playQueue(visibleTracks, track)
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { playlistTrack = it },
                    )
                }
            }
        }
    }

    if (showNowPlaying) {
        ModalBottomSheet(onDismissRequest = { showNowPlaying = false }) {
            NowPlayingSheet(
                playback = playback,
                positionFlow = playbackConnection.positionMs,
                track = currentTrack,
                editorial = currentEditorial,
                albumArtwork = albumArtwork,
                analysis = currentAnalysis,
                intelligenceSettings = intelligenceSettings,
                onPlayPause = playbackConnection::playPause,
                onPrevious = playbackConnection::skipPrevious,
                onNext = playbackConnection::skipNext,
                onSeek = playbackConnection::seekTo,
                onShuffleChanged = playbackConnection::setShuffleEnabled,
                onRepeatModeChanged = playbackConnection::setRepeatMode,
                onOpenSpectrum = {
                    showSpectrum = true
                    if (!spectrumPermissionGranted) onRequestSpectrumPermission()
                },
                onOpenLyrics = {
                    showNowPlaying = false
                    showLyrics = true
                },
            )
        }
    }

    if (showLyrics) {
        ModalBottomSheet(onDismissRequest = { showLyrics = false }) {
            LyricsSheet(
                playback = playback,
                positionFlow = playbackConnection.positionMs,
                track = currentTrack,
                lyrics = currentLyrics,
                deepSeekConfigured = deepSeekConfigured,
                onSeek = playbackConnection::seekTo,
                onRefresh = { viewModel.refreshLyrics(currentTrack) },
                onSaveDeepSeekKey = { viewModel.saveDeepSeekApiKey(it, currentTrack) },
                onClearDeepSeekKey = viewModel::clearDeepSeekApiKey,
            )
        }
    }

    if (showSpectrum) {
        PsychedelicSpectrumDialog(
            frameFlow = playbackConnection.spectrum,
            title = playback.title,
            artist = playback.artist,
            permissionGranted = spectrumPermissionGranted,
            onRequestPermission = onRequestSpectrumPermission,
            onDismiss = { showSpectrum = false },
        )
    }

    if (showEqualizer) {
        ModalBottomSheet(onDismissRequest = { showEqualizer = false }) {
            EqualizerSheet(
                state = audioEffects,
                onSettingsChange = playbackConnection::setAudioEffects,
            )
        }
    }

    playlistTrack?.let { track ->
        ModalBottomSheet(onDismissRequest = { playlistTrack = null }) {
            PlaylistPickerSheet(
                track = track,
                playlists = playlists,
                onSave = { playlistName ->
                    viewModel.addTrackToPlaylist(playlistName, track.id)
                    playlistTrack = null
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            "${track.title} adicionada a $playlistName",
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun IntelligenceCenterRoute(
    viewModel: MusicViewModel,
    currentTrack: AudioTrack?,
    currentAnalysis: com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity?,
    libraryTracks: List<AudioTrack>,
    settings: com.example.fxmusicplayer.intelligence.model.IntelligenceSettings,
    playbackConnection: PlaybackConnection,
    onPlayTrack: (AudioTrack) -> Unit,
) {
    // As consultas grandes do Room só são observadas quando o usuário abre a central.
    val analyses by viewModel.analyses.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()
    val libraryIssues by viewModel.libraryIssues.collectAsStateWithLifecycle()
    val recentEvents by viewModel.recentEvents.collectAsStateWithLifecycle()
    IntelligenceCenter(
        currentTrack = currentTrack,
        currentAnalysis = currentAnalysis,
        libraryTracks = libraryTracks,
        settings = settings,
        progress = analysisProgress,
        analysisErrors = analyses.values.filter {
            it.status == "ERROR" || it.status == "UNSUPPORTED"
        },
        issues = libraryIssues,
        recentEvents = recentEvents,
        rediscovery = remember(preferences) { viewModel.rediscoveryTracks() },
        onSettingsChange = { next -> viewModel.updateIntelligenceSettings { next } },
        onAnalyzeNow = { viewModel.analyzeNow(currentTrack) },
        onPauseAnalysis = viewModel::pauseAnalysis,
        onRunDoctor = viewModel::runLibraryDoctor,
        onClearHistory = viewModel::clearHistory,
        onClearIntelligence = viewModel::clearDerivedIntelligence,
        onStartFlow = { mode ->
            viewModel.createFlow(mode, currentTrack) { queue ->
                queue.firstOrNull()?.let { first ->
                    playbackConnection.playQueue(queue, currentTrack ?: first)
                }
            }
        },
        onPlayTrack = onPlayTrack,
    )
}

@Composable
private fun LibrarySummary(
    title: String,
    tracks: List<AudioTrack>,
    groupCount: Int?,
) {
    val totals = remember(tracks) {
        tracks.sumOf(AudioTrack::durationMs) to tracks.sumOf(AudioTrack::sizeBytes)
    }
    val duration = totals.first
    val bytes = totals.second
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            buildString {
                if (groupCount != null) append("$groupCount grupos • ")
                append("${tracks.size} faixas • ${formatTotalDuration(duration)}")
                if (bytes > 0) append(" • ${formatBytes(bytes)}")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeDashboardRoute(
    viewModel: MusicViewModel,
    tracks: List<AudioTrack>,
    isLoading: Boolean,
    playlists: List<UserPlaylist>,
    albumArtwork: Map<String, AlbumArtwork>,
    playback: PlaybackUiState,
    favoriteCount: Int,
    shortcutPinningSupported: Boolean,
    shortcutPinned: Boolean,
    shortcutRequestPending: Boolean,
    onPinShortcut: () -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onSearchSuggestion: (String) -> Unit,
    onPlayTrack: (AudioTrack) -> Unit,
    onPlayPlaylist: (UserPlaylist) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val topPreferences by viewModel.homeTopPreferences.collectAsStateWithLifecycle()
    val recentKeys by viewModel.homeRecentTrackKeys.collectAsStateWithLifecycle()
    val tracksByKey = remember(tracks) { tracks.associateBy(AudioTrack::editorialKey) }
    val topPlayed = remember(topPreferences, tracksByKey) {
        topPreferences.mapNotNull { preference ->
            tracksByKey[preference.trackKey]?.let { HomePlayedTrack(it, preference.playCount) }
        }
    }
    val recentTracks = remember(recentKeys, tracksByKey) {
        recentKeys.mapNotNull(tracksByKey::get)
    }
    HomeDashboard(
        tracks = tracks,
        isLoading = isLoading,
        playlists = playlists,
        topPlayed = topPlayed,
        recentTracks = recentTracks,
        albumArtwork = albumArtwork,
        playback = playback,
        favoriteCount = favoriteCount,
        shortcutPinningSupported = shortcutPinningSupported,
        shortcutPinned = shortcutPinned,
        shortcutRequestPending = shortcutRequestPending,
        onPinShortcut = onPinShortcut,
        onOpenSection = onOpenSection,
        onOpenArtist = onOpenArtist,
        onOpenPlaylist = onOpenPlaylist,
        onSearchSuggestion = onSearchSuggestion,
        onPlayTrack = onPlayTrack,
        onPlayPlaylist = onPlayPlaylist,
        onPlayAll = onPlayAll,
        onOpenNowPlaying = onOpenNowPlaying,
        onOpenEqualizer = onOpenEqualizer,
        onPlayPause = onPlayPause,
        onPrevious = onPrevious,
        onNext = onNext,
        onShuffleChanged = onShuffleChanged,
        onCycleRepeat = onCycleRepeat,
    )
}

@Composable
private fun HomeDashboard(
    tracks: List<AudioTrack>,
    isLoading: Boolean,
    playlists: List<UserPlaylist>,
    topPlayed: List<HomePlayedTrack>,
    recentTracks: List<AudioTrack>,
    albumArtwork: Map<String, AlbumArtwork>,
    playback: PlaybackUiState,
    favoriteCount: Int,
    shortcutPinningSupported: Boolean,
    shortcutPinned: Boolean,
    shortcutRequestPending: Boolean,
    onPinShortcut: () -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onSearchSuggestion: (String) -> Unit,
    onPlayTrack: (AudioTrack) -> Unit,
    onPlayPlaylist: (UserPlaylist) -> Unit,
    onPlayAll: (Boolean) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onCycleRepeat: () -> Unit,
) {
    var contentStage by remember(tracks) { mutableStateOf(0) }
    LaunchedEffect(tracks) {
        withFrameNanos { }
        delay(HOME_CONTENT_STAGE_DELAY_MS)
        contentStage = 1
        delay(HOME_CONTENT_STAGE_DELAY_MS)
        contentStage = 2
        delay(HOME_CONTENT_STAGE_DELAY_MS)
        contentStage = 3
    }
    val totals = remember(tracks) {
        tracks.sumOf(AudioTrack::durationMs) to tracks.sumOf(AudioTrack::sizeBytes)
    }
    val totalDuration = totals.first
    val totalBytes = totals.second
    val topArtists = remember(tracks, contentStage) {
        if (contentStage < 3) emptyList() else tracks
            .filterNot { it.artist.equals("Artista desconhecido", ignoreCase = true) }
            .groupBy(AudioTrack::artist)
            .map { (artist, artistTracks) ->
                LibraryGroup(
                    key = artist,
                    name = artist,
                    trackCount = artistTracks.size,
                    durationMs = artistTracks.sumOf(AudioTrack::durationMs),
                    representativeTrack = artistTracks.firstOrNull(),
                )
            }
            .sortedWith(
                compareByDescending<LibraryGroup>(LibraryGroup::trackCount)
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
            .take(6)
    }
    val searchSuggestions = remember(tracks, topArtists, contentStage) {
        if (contentStage < 3) return@remember emptyList()
        val popularGenres = tracks
            .map(AudioTrack::genre)
            .filterNot { it.equals("Sem gênero", ignoreCase = true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending(Map.Entry<String, Int>::value)
            .map(Map.Entry<String, Int>::key)
            .take(2)
        (topArtists.take(3).map(LibraryGroup::name) + popularGenres).distinct()
    }
    val quickAccess = listOf(
        Triple(LibrarySection.ARTISTS, "Artistas", Icons.Rounded.Person),
        Triple(LibrarySection.ALBUMS, "Álbuns", Icons.Rounded.Album),
        Triple(LibrarySection.GENRES, "Estilos", Icons.Rounded.Style),
        Triple(LibrarySection.PLAYLISTS, "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
        Triple(LibrarySection.FAVORITES, "Favoritas", Icons.Rounded.Favorite),
    )

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                            ),
                        ),
                    )
                    .padding(18.dp),
            ) {
                Column {
                    Icon(
                        Icons.Rounded.OfflineBolt,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Sua coleção, sempre com você",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (isLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "Organizando sua biblioteca…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                            )
                        }
                    } else {
                        Text(
                            "${tracks.size} faixas • ${formatTotalDuration(totalDuration)} • " +
                                "${formatBytes(totalBytes)} offline",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                    }
                    if (favoriteCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$favoriteCount favoritas prontas para tocar",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlayAll(false) }, enabled = tracks.isNotEmpty()) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tocar tudo")
                        }
                        Button(onClick = { onPlayAll(true) }, enabled = tracks.isNotEmpty()) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Aleatório")
                        }
                    }
                }
            }
        }

        if (playback.mediaId != null) {
            item {
                HomePlaybackControlCard(
                    playback = playback,
                    onOpen = onOpenNowPlaying,
                    onPlayPause = onPlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onShuffleChanged = onShuffleChanged,
                    onCycleRepeat = onCycleRepeat,
                    onOpenEqualizer = onOpenEqualizer,
                )
            }
        }

        if (contentStage >= 1 && topPlayed.isNotEmpty()) {
            item { HomeSectionTitle("Mais tocadas", "Histórico privado, salvo somente neste aparelho") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(topPlayed, key = { it.track.id }) { played ->
                        HomeTrackShortcut(
                            track = played.track,
                            albumArtwork = albumArtwork,
                            supportingText = if (played.playCount == 1) {
                                "1 reprodução"
                            } else {
                                "${played.playCount} reproduções"
                            },
                            onClick = { onPlayTrack(played.track) },
                        )
                    }
                }
            }
        }

        if (contentStage >= 1 && recentTracks.isNotEmpty()) {
            item { HomeSectionTitle("Tocadas recentemente", "Continue ouvindo com um toque") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(recentTracks, key = AudioTrack::id) { track ->
                        HomeTrackShortcut(
                            track = track,
                            albumArtwork = albumArtwork,
                            supportingText = track.artist,
                            onClick = { onPlayTrack(track) },
                        )
                    }
                }
            }
        }

        if (contentStage >= 2 && playlists.isNotEmpty()) {
            item { HomeSectionTitle("Playlists", "Abra ou toque uma lista diretamente") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(playlists.take(12), key = UserPlaylist::name) { playlist ->
                        HomePlaylistShortcut(
                            playlist = playlist,
                            onOpen = { onOpenPlaylist(playlist.name) },
                            onPlay = { onPlayPlaylist(playlist) },
                        )
                    }
                }
            }
        }

        if (contentStage >= 2) item { HomeSectionTitle("Acessos rápidos", "Navegue do seu jeito") }
        if (contentStage >= 2) item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(quickAccess, key = { it.first.name }) { (destination, label, icon) ->
                    Surface(
                        modifier = Modifier
                            .width(112.dp)
                            .height(78.dp)
                            .clickable { onOpenSection(destination) },
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(icon, contentDescription = null)
                            Text(label, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (contentStage >= 3 && searchSuggestions.isNotEmpty()) {
            item { HomeSectionTitle("Experimente buscar", "Acentos e ordem das palavras não importam") }
            item {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    searchSuggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = { onSearchSuggestion(suggestion) },
                            label = { Text(suggestion) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
            }
        }

        if (contentStage >= 3 && topArtists.isNotEmpty()) {
            item { HomeSectionTitle("Artistas em destaque", "Os mais presentes na biblioteca") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(topArtists, key = LibraryGroup::name) { artist ->
                        Surface(
                            modifier = Modifier
                                .width(180.dp)
                                .clickable { onOpenArtist(artist.name) },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LibraryArtworkTile(
                                    track = artist.representativeTrack,
                                    albumArtwork = albumArtwork,
                                    fallbackIcon = Icons.Rounded.Person,
                                    seed = artist.name,
                                    size = 44,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        artist.name,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${artist.trackCount} faixas",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (contentStage >= 3 && (shortcutPinned || shortcutPinningSupported)) {
            item {
                Surface(
                    modifier = Modifier.padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (shortcutPinned) Icons.Rounded.Headphones else Icons.Rounded.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (shortcutPinned) "Atalho instalado" else "FX Música na tela inicial",
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                if (shortcutPinned) {
                                    "Abra sua biblioteca com um toque."
                                } else {
                                    "Adicione um acesso direto ao lado dos seus apps favoritos."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!shortcutPinned) {
                            Button(
                                onClick = onPinShortcut,
                                enabled = !shortcutRequestPending,
                            ) {
                                Text(if (shortcutRequestPending) "Confirme" else "Adicionar")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HomeSectionTitle(title: String, subtitle: String) {
    Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomePlaybackControlCard(
    playback: PlaybackUiState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenEqualizer: () -> Unit,
) {
    Surface(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpen)
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        playback.title.ifBlank { "Faixa atual" },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        playback.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Faixa anterior")
                }
                IconButton(onClick = onPlayPause) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pausar" else "Reproduzir",
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Próxima faixa")
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = playback.shuffleEnabled,
                    onClick = { onShuffleChanged(!playback.shuffleEnabled) },
                    label = { Text("Aleatório") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                FilterChip(
                    selected = playback.repeatMode != Player.REPEAT_MODE_OFF,
                    onClick = onCycleRepeat,
                    label = { Text(playback.repeatMode.homeRepeatLabel()) },
                    leadingIcon = {
                        Icon(
                            if (playback.repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                AssistChip(
                    onClick = onOpenEqualizer,
                    label = { Text("Equalizador") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                AssistChip(onClick = onOpen, label = { Text("Tela completa") })
            }
        }
    }
}

@Composable
private fun HomeTrackShortcut(
    track: AudioTrack,
    albumArtwork: Map<String, AlbumArtwork>,
    supportingText: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(210.dp)
            .height(72.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryArtworkTile(
                track = track,
                albumArtwork = albumArtwork,
                fallbackIcon = Icons.Rounded.MusicNote,
                seed = track.album,
                size = 48,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun HomePlaylistShortcut(
    playlist: UserPlaylist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(190.dp)
            .height(76.dp)
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    playlist.name,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${playlist.trackIds.size} faixas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Tocar ${playlist.name}")
            }
        }
    }
}

private fun Int.homeRepeatLabel(): String = when (this) {
    Player.REPEAT_MODE_ALL -> "Repetir lista"
    Player.REPEAT_MODE_ONE -> "Repetir faixa"
    else -> "Sem repetição"
}

@Composable
private fun GroupList(
    groups: List<LibraryGroup>,
    icon: ImageVector,
    albumArtwork: Map<String, AlbumArtwork>,
    header: @Composable () -> Unit = {},
    onSelect: (String) -> Unit,
) {
    if (groups.isEmpty()) {
        EmptyLibrary("Nenhum grupo encontrado")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item { header() }
        items(groups, key = LibraryGroup::key) { group ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(group.key) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LibraryArtworkTile(
                    track = group.representativeTrack,
                    albumArtwork = albumArtwork,
                    fallbackIcon = icon,
                    seed = group.name,
                    size = 54,
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        group.name,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            if (group.subtitle.isNotBlank()) append("${group.subtitle} • ")
                            append("${group.trackCount} faixas • ${formatTotalDuration(group.durationMs)}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun TrackList(
    tracks: List<AudioTrack>,
    albumArtwork: Map<String, AlbumArtwork>,
    favoriteIds: Set<Long>,
    currentMediaId: String?,
    onTrackClick: (AudioTrack) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
) {
    val uniqueTracks = remember(tracks) {
        tracks.distinctBy { it.contentUri.toString() }
    }
    if (uniqueTracks.isEmpty()) {
        EmptyLibrary("Nenhuma faixa encontrada")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(uniqueTracks, key = { it.contentUri.toString() }) { track ->
            val isCurrent = currentMediaId == track.id.toString()
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTrackClick(track) },
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                } else {
                    Color.Transparent
                },
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LibraryArtworkTile(
                        track = track,
                        albumArtwork = albumArtwork,
                        fallbackIcon = if (isCurrent) Icons.Rounded.PlayArrow else Icons.Rounded.MusicNote,
                        seed = track.album,
                        size = 52,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            track.title,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${track.artist} • ${track.album}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${track.format} • ${formatDuration(track.durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onAddToPlaylist(track) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = "Adicionar ${track.title} a uma playlist",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track.id) }) {
                        Icon(
                            if (track.id in favoriteIds) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (track.id in favoriteIds) {
                                "Remover dos favoritos"
                            } else {
                                "Adicionar aos favoritos"
                            },
                            tint = if (track.id in favoriteIds) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PlaylistPickerSheet(
    track: AudioTrack,
    playlists: List<UserPlaylist>,
    onSave: (String) -> Unit,
) {
    var playlistName by rememberSaveable(track.id) { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.PlaylistAdd,
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Adicionar à playlist",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            track.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (playlists.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("Escolha uma playlist", fontWeight = FontWeight.SemiBold)
            LazyRow(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(playlists, key = UserPlaylist::name) { playlist ->
                    AssistChip(
                        onClick = { onSave(playlist.name) },
                        label = { Text(playlist.name) },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Ou crie uma nova", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = playlistName,
            onValueChange = { playlistName = it.take(80) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            label = { Text("Nome da playlist") },
            placeholder = { Text("Ex.: Rock para viajar") },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        Button(
            onClick = { onSave(playlistName.trim()) },
            enabled = playlistName.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
        ) {
            Text("Salvar na playlist")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun LibraryArtworkTile(
    track: AudioTrack?,
    albumArtwork: Map<String, AlbumArtwork>,
    fallbackIcon: ImageVector,
    seed: String,
    size: Int,
) {
    val stored = track?.let { albumArtwork[AlbumArtworkKey.of(it)] }
    val targetSizePx = with(LocalDensity.current) { size.dp.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = stored?.localPath,
        key2 = targetSizePx,
    ) {
        value = withContext(Dispatchers.IO) {
            stored?.localPath
                ?.takeIf(String::isNotBlank)
                ?.let { decodeSampledBitmap(it, targetSizePx) }
                ?.asImageBitmap()
        }
    }
    if (bitmap == null) {
        ArtworkTile(icon = fallbackIcon, seed = seed, size = size)
    } else {
        Image(
            bitmap = bitmap!!,
            contentDescription = stored?.description.orEmpty().ifBlank {
                "Capa de ${track?.album.orEmpty()}"
            },
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape((size / 4).dp)),
            contentScale = ContentScale.Crop,
        )
    }
}

private fun decodeSampledBitmap(path: String, targetSizePx: Int): android.graphics.Bitmap? {
    if (targetSizePx <= 0) return BitmapFactory.decodeFile(path)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (
        bounds.outWidth / (sampleSize * 2) >= targetSizePx &&
        bounds.outHeight / (sampleSize * 2) >= targetSizePx
    ) {
        sampleSize *= 2
    }
    return BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        },
    )
}

@Composable
private fun ArtworkTile(icon: ImageVector, seed: String, size: Int) {
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.surfaceVariant,
    )
    val color = palette[(seed.hashCode() and Int.MAX_VALUE) % palette.size]
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 4).dp))
            .background(
                Brush.linearGradient(
                    listOf(color, color.copy(alpha = 0.55f)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size((size / 2).dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MiniPlayer(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    Surface(
        tonalElevation = 5.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.navigationBarsPadding(),
    ) {
        Column {
            val progress = if (playback.durationMs > 0) {
                positionMs.toFloat() / playback.durationMs.toFloat()
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkTile(Icons.Rounded.MusicNote, playback.album, 48)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        playback.title.ifBlank { "Faixa atual" },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        playback.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onPrevious) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior")
                }
                IconButton(onClick = onPlayPause) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pausar" else "Reproduzir",
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Próxima")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onShuffleChanged(!playback.shuffleEnabled) }) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = if (playback.shuffleEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Aleatório")
                }
                TextButton(onClick = onCycleRepeat) {
                    Icon(
                        if (playback.repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = if (playback.repeatMode != Player.REPEAT_MODE_OFF) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(playback.repeatMode.homeRepeatLabel())
                }
            }
        }
    }
}

@Composable
private fun EqualizerSheet(
    state: AudioEffectsUiState,
    onSettingsChange: (AudioEffectSettings) -> Unit,
) {
    val settings = state.settings
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Equalizador multibanda",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Processamento aplicado à sessão real do player",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.enabled,
                onCheckedChange = { onSettingsChange(settings.copy(enabled = it)) },
            )
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = when {
                state.support.error.isNotBlank() -> MaterialTheme.colorScheme.errorContainer
                settings.enabled && state.support.sessionAttached ->
                    MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            },
        ) {
            Text(
                text = when {
                    state.support.error.isNotBlank() -> state.support.error
                    !settings.enabled -> "Desativado — o áudio permanece original."
                    state.support.sessionAttached && state.support.equalizerAvailable ->
                        "Ativo no dispositivo • ${state.support.hardwareBandCount} bandas de hardware"
                    else -> "Pronto — será aplicado assim que uma faixa iniciar."
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        Spacer(Modifier.height(18.dp))
        Text("Perfis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EqualizerPreset.entries
                .filter { it != EqualizerPreset.CUSTOM }
                .forEach { preset ->
                    FilterChip(
                        selected = settings.preset == preset.name,
                        onClick = { onSettingsChange(preset.applyTo(settings)) },
                        label = { Text(preset.label) },
                    )
                }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider()
        Spacer(Modifier.height(14.dp))
        Text(
            "Bandas",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        AudioEffectSettings.BAND_LABELS.forEachIndexed { index, label ->
            val level = settings.bandLevelsDb.getOrElse(index) { 0f }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Text(
                    String.format(Locale.ROOT, "%+.0f dB", level),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = level,
                onValueChange = { newLevel ->
                    val updated = settings.bandLevelsDb.toMutableList().apply {
                        this[index] = newLevel
                    }
                    onSettingsChange(
                        settings.copy(
                            enabled = true,
                            bandLevelsDb = updated,
                            preset = EqualizerPreset.CUSTOM.name,
                        ),
                    )
                },
                valueRange = AudioEffectSettings.MIN_BAND_DB..AudioEffectSettings.MAX_BAND_DB,
                steps = 23,
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Reforço de graves",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Efeito dedicado para frequências baixas: ${settings.bassStrength / 10}%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = settings.bassStrength.toFloat(),
            onValueChange = {
                onSettingsChange(
                    settings.copy(
                        enabled = true,
                        bassStrength = it.roundToLong().toInt(),
                        preset = EqualizerPreset.CUSTOM.name,
                    ),
                )
            },
            valueRange = 0f..AudioEffectSettings.MAX_BASS_STRENGTH.toFloat(),
            steps = 9,
        )

        Spacer(Modifier.height(8.dp))
        Text(
            "Pré-amplificação — supervolume",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            String.format(Locale.ROOT, "Ganho adicional: +%.0f dB", settings.preampDb),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = settings.preampDb,
            onValueChange = {
                onSettingsChange(
                    settings.copy(
                        enabled = true,
                        preampDb = it,
                        preset = EqualizerPreset.CUSTOM.name,
                    ),
                )
            },
            valueRange = 0f..AudioEffectSettings.MAX_PREAMP_DB,
            steps = 11,
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null)
                Text(
                    "Ganhos altos podem causar distorção e prejudicar a audição ou o alto-falante. " +
                        "Aumente gradualmente, principalmente com fones.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { onSettingsChange(EqualizerPreset.FLAT.applyTo(settings)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Restaurar som plano")
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NowPlayingSheet(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    track: AudioTrack?,
    editorial: EditorialContext?,
    albumArtwork: Map<String, AlbumArtwork>,
    analysis: com.example.fxmusicplayer.data.intelligence.db.AudioAnalysisEntity?,
    intelligenceSettings: com.example.fxmusicplayer.intelligence.model.IntelligenceSettings,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onRepeatModeChanged: (Int) -> Unit,
    onOpenSpectrum: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlaybackArtwork(
            track = track,
            editorial = editorial,
            albumArtwork = albumArtwork,
            seed = playback.album,
        )
        Spacer(Modifier.height(24.dp))
        Text(
            playback.title.ifBlank { "Faixa atual" },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            playback.artist,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (playback.album.isNotBlank()) {
            Text(
                playback.album,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = onOpenLyrics,
            enabled = track != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        ) {
            Icon(Icons.Rounded.Lyrics, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Ver letra")
        }
        Button(
            onClick = onOpenSpectrum,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Abrir espectro psicodélico")
        }
        editorial?.let { editorial ->
            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        when (editorial.status) {
                            "QUEUED", "LOADING" -> "Buscando curiosidades…"
                            "NOT_FOUND" -> "Conteúdo editorial"
                            "ERROR" -> "Busca temporariamente indisponível"
                            else -> "Curiosidade da faixa"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        editorial.text.ifBlank {
                            when (editorial.status) {
                                "NOT_FOUND" -> "Ainda não encontramos uma referência confiável para esta faixa."
                                "ERROR" -> "A busca será repetida automaticamente quando houver conexão."
                                else -> "Consultando fontes públicas; a reprodução continua normalmente."
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (editorial.sourceLabel.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Fonte: ${editorial.sourceLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (editorial.imageAttribution.isNotBlank()) {
                        Text(
                            if (editorial.hasEmbeddedArtwork) {
                                "Imagem: capa incorporada ao arquivo; alternativa: ${editorial.imageAttribution}"
                            } else {
                                "Imagem: ${editorial.imageAttribution}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        SonicDnaCompactCard(analysis, intelligenceSettings)
        Spacer(Modifier.height(18.dp))
        Slider(
            value = positionMs.coerceAtMost(playback.durationMs).toFloat(),
            onValueChange = { onSeek(it.roundToLong()) },
            valueRange = 0f..playback.durationMs.coerceAtLeast(1L).toFloat(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(positionMs), style = MaterialTheme.typography.labelMedium)
            Text(formatDuration(playback.durationMs), style = MaterialTheme.typography.labelMedium)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = "Anterior",
                    modifier = Modifier.size(36.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(74.dp)
                    .clickable(onClick = onPlayPause),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pausar" else "Reproduzir",
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
            IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = "Próxima",
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Text(
            "Modo de reprodução",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            FilterChip(
                selected = playback.shuffleEnabled,
                onClick = { onShuffleChanged(!playback.shuffleEnabled) },
                label = { Text("Aleatório") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            FilterChip(
                selected = playback.repeatMode == Player.REPEAT_MODE_ALL,
                onClick = {
                    onRepeatModeChanged(
                        if (playback.repeatMode == Player.REPEAT_MODE_ALL) {
                            Player.REPEAT_MODE_OFF
                        } else {
                            Player.REPEAT_MODE_ALL
                        },
                    )
                },
                label = { Text("Repetir lista") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            FilterChip(
                selected = playback.repeatMode == Player.REPEAT_MODE_ONE,
                onClick = {
                    onRepeatModeChanged(
                        if (playback.repeatMode == Player.REPEAT_MODE_ONE) {
                            Player.REPEAT_MODE_OFF
                        } else {
                            Player.REPEAT_MODE_ONE
                        },
                    )
                },
                label = { Text("Repetir faixa") },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.RepeatOne,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
        AssistChip(
            onClick = {},
            label = {
                val position = (playback.queueIndex + 1).coerceAtLeast(0)
                Text("Faixa $position de ${playback.queueSize}")
            },
            leadingIcon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun LyricsSheet(
    playback: PlaybackUiState,
    positionFlow: StateFlow<Long>,
    track: AudioTrack?,
    lyrics: LyricsDocument?,
    deepSeekConfigured: Boolean,
    onSeek: (Long) -> Unit,
    onRefresh: () -> Unit,
    onSaveDeepSeekKey: (String) -> Unit,
    onClearDeepSeekKey: () -> Unit,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    var showKeyDialog by rememberSaveable { mutableStateOf(false) }
    var keyInput by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val activeLine = remember(lyrics?.lines, positionMs) {
        LrcParser.activeLineIndex(lyrics?.lines.orEmpty(), positionMs)
    }

    LaunchedEffect(lyrics?.trackKey, activeLine) {
        if (lyrics?.isSynchronized == true && activeLine >= 0) {
            listState.animateScrollToItem((activeLine - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        Text("Letra", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            track?.let { "${it.title} • ${it.artist}" } ?: "Nenhuma faixa em reprodução",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))

        when {
            track == null -> LyricsMessage("Inicie uma música para consultar a letra.")
            lyrics == null || (lyrics.status == LyricsStatus.LOADING && !lyrics.hasLyrics) -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 260.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Buscando letra e verificando o cache local…")
                    }
                }
            }
            lyrics.instrumental || lyrics.status == LyricsStatus.INSTRUMENTAL -> {
                LyricsMessage("Esta faixa está identificada como instrumental.")
            }
            lyrics.hasLyrics -> {
                if (lyrics.status == LyricsStatus.LOADING) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    if (lyrics.isSynchronized) {
                        "Acompanhamento sincronizado • toque em um verso para avançar"
                    } else {
                        "Letra sem marcação de tempo • a música continua tocando"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 320.dp, max = 610.dp),
                    contentPadding = PaddingValues(vertical = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(
                        items = lyrics.lines,
                        key = { index, line -> "$index-${line.timestampMs}-${line.text.hashCode()}" },
                    ) { index, line ->
                        val isActive = index == activeLine
                        Text(
                            text = line.text.ifBlank { "♪" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    line.timestampMs?.let { timestamp ->
                                        Modifier.clickable { onSeek(timestamp) }
                                    } ?: Modifier,
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isActive -> MaterialTheme.colorScheme.primary
                                lyrics.isSynchronized && index < activeLine ->
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = if (isActive) 22.sp else 19.sp,
                        )
                    }
                }
            }
            lyrics.status == LyricsStatus.NOT_FOUND -> LyricsMessage(
                if (deepSeekConfigured) {
                    "Não encontramos uma correspondência confiável. Você pode tentar novamente; " +
                        "nenhuma letra foi inventada pelo DeepSeek."
                } else {
                    "Não encontramos a letra com os metadados atuais. Configure o DeepSeek para " +
                        "normalizar nomes difíceis e repetir a busca."
                },
            )
            else -> LyricsMessage(
                "A busca está temporariamente indisponível. A letra salva continuará funcionando offline." +
                    lyrics.lastError.takeIf(String::isNotBlank)?.let { "\n\nDetalhe: $it" }.orEmpty(),
            )
        }

        if (!lyrics?.provider.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Fonte: ${lyrics?.provider} • salva para uso offline" +
                    if (lyrics?.isSynchronized == true) " • LRC sincronizado" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onRefresh, enabled = track != null) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Atualizar")
            }
            TextButton(onClick = { showKeyDialog = true }) {
                Text(if (deepSeekConfigured) "DeepSeek configurado" else "Configurar DeepSeek")
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = {
                showKeyDialog = false
                keyInput = ""
            },
            title = { Text("API DeepSeek") },
            text = {
                Column {
                    Text(
                        "A chave fica cifrada pelo Android Keystore. O DeepSeek apenas normaliza " +
                            "artista, álbum e título quando a busca direta falha; a letra vem do LRCLIB.",
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it.trim().take(300) },
                        label = { Text("Chave da API") },
                        placeholder = { Text("sk-…") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (deepSeekConfigured) {
                        TextButton(
                            onClick = {
                                onClearDeepSeekKey()
                                showKeyDialog = false
                                keyInput = ""
                            },
                        ) {
                            Text("Remover chave salva")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveDeepSeekKey(keyInput)
                        showKeyDialog = false
                        keyInput = ""
                    },
                    enabled = keyInput.isNotBlank(),
                ) {
                    Text("Salvar e buscar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showKeyDialog = false
                        keyInput = ""
                    },
                ) {
                    Text("Cancelar")
                }
            },
        )
    }
}

@Composable
private fun LyricsMessage(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
            Text(message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun PlaybackArtwork(
    track: AudioTrack?,
    editorial: EditorialContext?,
    albumArtwork: Map<String, AlbumArtwork>,
    seed: String,
) {
    val context = LocalContext.current
    val storedAlbumArtwork = track?.let { albumArtwork[AlbumArtworkKey.of(it)] }
    val artwork by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = track?.id,
        key2 = storedAlbumArtwork?.localPath ?: editorial?.imageLocalPath ?: editorial?.imageAsset,
    ) {
        value = withContext(Dispatchers.IO) {
            loadTrackArtwork(context, track, editorial, storedAlbumArtwork)
        }
    }

    Box(
        modifier = Modifier
            .size(260.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork!!,
                contentDescription = editorial?.imageDescription
                    ?.takeUnless(String::isBlank)
                    ?: "Imagem de ${track?.artist.orEmpty()}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            ArtworkTile(Icons.Rounded.Album, seed, 260)
        }
    }
}

private fun loadTrackArtwork(
    context: android.content.Context,
    track: AudioTrack?,
    editorial: EditorialContext?,
    albumArtwork: AlbumArtwork?,
): ImageBitmap? {
    if (editorial?.hasEmbeddedArtwork == true) {
        val audioTrack = track ?: return null
        val embeddedBytes = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, audioTrack.contentUri)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }.getOrNull()
        if (embeddedBytes != null) {
            BitmapFactory.decodeByteArray(embeddedBytes, 0, embeddedBytes.size)
                ?.let { return it.asImageBitmap() }
        }
    }

    albumArtwork?.localPath
        ?.takeIf(String::isNotBlank)
        ?.let { path ->
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }
                .getOrNull()
                ?.let { return it }
        }

    val localPath = editorial?.imageLocalPath.orEmpty()
    if (localPath.isNotBlank() && !localPath.startsWith("asset://")) {
        runCatching { BitmapFactory.decodeFile(localPath)?.asImageBitmap() }
            .getOrNull()
            ?.let { return it }
    }

    val asset = localPath.removePrefix("asset://").ifBlank { editorial?.imageAsset.orEmpty() }
    if (asset.isBlank()) return null
    return runCatching {
        context.assets.open(asset).use(BitmapFactory::decodeStream)?.asImageBitmap()
    }.getOrNull()
}

@Composable
private fun LoadingLibrary() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text("Organizando sua biblioteca…")
        }
    }
}

@Composable
private fun ErrorLibrary(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(12.dp))
            Text(message, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            AssistChip(onClick = onRetry, label = { Text("Tentar novamente") })
        }
    }
}

@Composable
private fun EmptyLibrary(message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.LibraryMusic,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val LibrarySection.hasGroups: Boolean
    get() = this !in setOf(
        LibrarySection.HOME,
        LibrarySection.TRACKS,
        LibrarySection.FAVORITES,
        LibrarySection.INTELLIGENCE,
    )

private fun groupName(track: AudioTrack, section: LibrarySection): String = when (section) {
    LibrarySection.ARTISTS -> track.artist
    LibrarySection.ALBUMS -> track.album
    LibrarySection.GENRES -> track.genre
    LibrarySection.FORMATS -> track.format
    LibrarySection.FOLDERS -> track.folder
    LibrarySection.INTELLIGENCE -> "Inteligência"
    else -> "Todas"
}

private fun groupKey(track: AudioTrack, section: LibrarySection): String = when (section) {
    LibrarySection.ALBUMS -> track.albumId.takeIf { it > 0L }?.let { "album:$it" }
        ?: "${track.album}\u001F${track.artist}"
    else -> groupName(track, section)
}

private fun groupSubtitle(track: AudioTrack, section: LibrarySection): String = when (section) {
    LibrarySection.ALBUMS -> track.artist
    LibrarySection.GENRES -> track.artist
    LibrarySection.FOLDERS -> track.artist
    else -> ""
}

private fun playlistOrdinal(name: String): Int =
    name.substringBefore(" - ").trim().toIntOrNull() ?: Int.MAX_VALUE

private fun AudioTrack.searchScore(query: String): Int? = TrackSearch.score(
    query = query,
    title = title,
    artist = artist,
    album = album,
    genre = genre,
    folder = folder,
    format = format,
)

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.getDefault(), hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.getDefault(), minutes, seconds)
    }
}

private fun formatTotalDuration(durationMs: Long): String {
    val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}min"
        hours > 0 -> "${hours}h"
        else -> "${minutes}min"
    }
}

private fun formatBytes(bytes: Long): String {
    val gigabytes = bytes.toDouble() / 1_073_741_824.0
    return if (gigabytes >= 1.0) {
        String.format(Locale.getDefault(), "%.1f GB", gigabytes)
    } else {
        String.format(Locale.getDefault(), "%.0f MB", bytes.toDouble() / 1_048_576.0)
    }
}

private const val SEARCH_DEBOUNCE_MS = 300L
private const val HOME_CONTENT_STAGE_DELAY_MS = 48L
