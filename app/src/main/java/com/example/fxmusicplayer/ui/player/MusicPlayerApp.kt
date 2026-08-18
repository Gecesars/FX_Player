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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.fxmusicplayer.data.TrackSearch
import com.example.fxmusicplayer.data.UserPlaylist
import com.example.fxmusicplayer.model.AudioTrack
import com.example.fxmusicplayer.model.EditorialContext
import com.example.fxmusicplayer.playback.PlaybackConnection
import com.example.fxmusicplayer.playback.PlaybackUiState
import com.example.fxmusicplayer.playback.AudioEffectSettings
import com.example.fxmusicplayer.playback.AudioEffectsUiState
import com.example.fxmusicplayer.playback.EqualizerPreset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
}

private data class LibraryGroup(
    val name: String,
    val trackCount: Int,
    val durationMs: Long,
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
    onPinShortcut: () -> Unit = {},
) {
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playback by playbackConnection.state.collectAsStateWithLifecycle()
    val audioEffects by playbackConnection.audioEffects.collectAsStateWithLifecycle()
    val currentEditorial by viewModel.currentEditorial.collectAsStateWithLifecycle()
    val currentTrack = remember(libraryState.tracks, playback.mediaId) {
        val currentId = playback.mediaId?.toLongOrNull()
        libraryState.tracks.firstOrNull { it.id == currentId }
    }
    var section by rememberSaveable { mutableStateOf(LibrarySection.HOME) }
    var selectedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var showEqualizer by rememberSaveable { mutableStateOf(false) }
    var playlistTrack by remember { mutableStateOf<AudioTrack?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.loadLibrary() }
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
        favoriteIds,
        section,
        selectedGroup,
        query,
        playlists,
    ) {
        val sourceTracks = if (section == LibrarySection.PLAYLISTS && selectedGroup != null) {
            val ids = playlists
                .firstOrNull { it.name == selectedGroup }
                ?.trackIds
                .orEmpty()
            val tracksById = libraryState.tracks.associateBy(AudioTrack::id)
            ids.mapNotNull(tracksById::get)
        } else {
            libraryState.tracks
        }
        val candidates = sourceTracks
            .asSequence()
            .filter {
                section == LibrarySection.PLAYLISTS ||
                    selectedGroup == null ||
                    groupName(it, section) == selectedGroup
            }
            .filter { section != LibrarySection.FAVORITES || it.id in favoriteIds }
        if (query.isBlank()) {
            candidates.toList()
        } else {
            candidates
                .mapNotNull { track -> track.searchScore(query)?.let { score -> track to score } }
                .sortedWith(
                    compareBy<Pair<AudioTrack, Int>> { it.second }
                        .thenBy { it.first.title.lowercase(Locale.ROOT) },
                )
                .map(Pair<AudioTrack, Int>::first)
                .toList()
        }
    }
    val groups = remember(libraryState.tracks, favoriteIds, playlists, section, query) {
        if (!section.hasGroups) {
            emptyList()
        } else if (section == LibrarySection.PLAYLISTS) {
            val tracksById = libraryState.tracks.associateBy(AudioTrack::id)
            val normalizedQuery = TrackSearch.normalize(query)
            playlists.mapNotNull { playlist ->
                val playlistTracks = playlist.trackIds.mapNotNull(tracksById::get)
                val matchingTracks = playlistTracks.filter { it.searchScore(query) != null }
                val nameMatches = normalizedQuery.isEmpty() ||
                    TrackSearch.normalize(playlist.name).contains(normalizedQuery)
                if (!nameMatches && matchingTracks.isEmpty()) return@mapNotNull null
                val displayedTracks = if (nameMatches) playlistTracks else matchingTracks
                LibraryGroup(
                    name = playlist.name,
                    trackCount = displayedTracks.size,
                    durationMs = displayedTracks.sumOf(AudioTrack::durationMs),
                )
            }.sortedBy { it.name.lowercase(Locale.ROOT) }
        } else {
            libraryState.tracks
                .asSequence()
                .filter { it.searchScore(query) != null }
                .groupBy { groupName(it, section) }
                .map { (name, tracks) ->
                    LibraryGroup(
                        name = name,
                        trackCount = tracks.size,
                        durationMs = tracks.sumOf(AudioTrack::durationMs),
                    )
                }
                .sortedBy { it.name.lowercase(Locale.getDefault()) }
        }
    }
    val groupedSummaryTracks = remember(libraryState.tracks, playlists, section, query) {
        if (section == LibrarySection.PLAYLISTS) {
            val playlistIds = playlists.flatMap(UserPlaylist::trackIds).toSet()
            libraryState.tracks.filter { it.id in playlistIds && it.searchScore(query) != null }
        } else {
            libraryState.tracks.filter { it.searchScore(query) != null }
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
                    onOpen = { showNowPlaying = true },
                    onPlayPause = playbackConnection::playPause,
                    onNext = playbackConnection::skipNext,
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
                libraryState.isLoading && libraryState.tracks.isEmpty() -> LoadingLibrary()
                libraryState.error != null -> ErrorLibrary(
                    message = libraryState.error.orEmpty(),
                    onRetry = viewModel::loadLibrary,
                )
                section == LibrarySection.HOME && query.isBlank() -> HomeDashboard(
                    tracks = libraryState.tracks,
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
                    onSearchSuggestion = {
                        query = it
                        section = LibrarySection.TRACKS
                        selectedGroup = null
                    },
                )
                section == LibrarySection.HOME -> {
                    LibrarySummary(
                        title = "Resultados para “$query”",
                        tracks = visibleTracks,
                        groupCount = null,
                    )
                    TrackList(
                        tracks = visibleTracks,
                        favoriteIds = favoriteIds,
                        currentMediaId = playback.mediaId,
                        onTrackClick = { track ->
                            playbackConnection.playQueue(visibleTracks, track)
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { playlistTrack = it },
                    )
                }
                section.hasGroups && selectedGroup == null -> GroupList(
                    groups = groups,
                    icon = section.icon,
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
                        title = selectedGroup ?: section.label,
                        tracks = visibleTracks,
                        groupCount = null,
                    )
                    TrackList(
                        tracks = visibleTracks,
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
                track = currentTrack,
                editorial = currentEditorial,
                onPlayPause = playbackConnection::playPause,
                onPrevious = playbackConnection::skipPrevious,
                onNext = playbackConnection::skipNext,
                onSeek = playbackConnection::seekTo,
                onShuffleChanged = playbackConnection::setShuffleEnabled,
                onRepeatModeChanged = playbackConnection::setRepeatMode,
            )
        }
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
private fun LibrarySummary(
    title: String,
    tracks: List<AudioTrack>,
    groupCount: Int?,
) {
    val duration = tracks.sumOf(AudioTrack::durationMs)
    val bytes = tracks.sumOf(AudioTrack::sizeBytes)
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
private fun HomeDashboard(
    tracks: List<AudioTrack>,
    favoriteCount: Int,
    shortcutPinningSupported: Boolean,
    shortcutPinned: Boolean,
    shortcutRequestPending: Boolean,
    onPinShortcut: () -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenArtist: (String) -> Unit,
    onSearchSuggestion: (String) -> Unit,
) {
    val totalDuration = tracks.sumOf(AudioTrack::durationMs)
    val totalBytes = tracks.sumOf(AudioTrack::sizeBytes)
    val topArtists = remember(tracks) {
        tracks
            .filterNot { it.artist.equals("Artista desconhecido", ignoreCase = true) }
            .groupBy(AudioTrack::artist)
            .map { (artist, artistTracks) ->
                LibraryGroup(
                    name = artist,
                    trackCount = artistTracks.size,
                    durationMs = artistTracks.sumOf(AudioTrack::durationMs),
                )
            }
            .sortedWith(
                compareByDescending<LibraryGroup>(LibraryGroup::trackCount)
                    .thenBy { it.name.lowercase(Locale.ROOT) },
            )
            .take(6)
    }
    val searchSuggestions = remember(tracks, topArtists) {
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
                    .padding(22.dp),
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
                    Text(
                        "${tracks.size} faixas • ${formatTotalDuration(totalDuration)} • " +
                            "${formatBytes(totalBytes)} offline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                    )
                    if (favoriteCount > 0) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "$favoriteCount favoritas prontas para tocar",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        item { HomeSectionTitle("Acessos rápidos", "Navegue do seu jeito") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(quickAccess, key = { it.first.name }) { (destination, label, icon) ->
                    Surface(
                        modifier = Modifier
                            .width(132.dp)
                            .height(92.dp)
                            .clickable { onOpenSection(destination) },
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(icon, contentDescription = null)
                            Text(label, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (searchSuggestions.isNotEmpty()) {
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

        if (topArtists.isNotEmpty()) {
            item { HomeSectionTitle("Artistas em destaque", "Os mais presentes na biblioteca") }
            items(topArtists, key = LibraryGroup::name) { artist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenArtist(artist.name) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkTile(Icons.Rounded.Person, artist.name, 48)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(artist.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${artist.trackCount} faixas • ${formatTotalDuration(artist.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                }
            }
        }

        if (shortcutPinned || shortcutPinningSupported) {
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
private fun GroupList(
    groups: List<LibraryGroup>,
    icon: ImageVector,
    header: @Composable () -> Unit = {},
    onSelect: (String) -> Unit,
) {
    if (groups.isEmpty()) {
        EmptyLibrary("Nenhum grupo encontrado")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item { header() }
        items(groups, key = LibraryGroup::name) { group ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(group.name) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkTile(icon = icon, seed = group.name, size = 54)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        group.name,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${group.trackCount} faixas • ${formatTotalDuration(group.durationMs)}",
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
    favoriteIds: Set<Long>,
    currentMediaId: String?,
    onTrackClick: (AudioTrack) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
) {
    if (tracks.isEmpty()) {
        EmptyLibrary("Nenhuma faixa encontrada")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(tracks, key = AudioTrack::id) { track ->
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
                    ArtworkTile(
                        icon = if (isCurrent) Icons.Rounded.PlayArrow else Icons.Rounded.MusicNote,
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
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(
        tonalElevation = 5.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.navigationBarsPadding(),
    ) {
        Column {
            val progress = if (playback.durationMs > 0) {
                playback.positionMs.toFloat() / playback.durationMs.toFloat()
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
                    .height(72.dp)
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
    track: AudioTrack?,
    editorial: EditorialContext?,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleChanged: (Boolean) -> Unit,
    onRepeatModeChanged: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlaybackArtwork(track = track, editorial = editorial, seed = playback.album)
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
        Spacer(Modifier.height(18.dp))
        Slider(
            value = playback.positionMs.coerceAtMost(playback.durationMs).toFloat(),
            onValueChange = { onSeek(it.roundToLong()) },
            valueRange = 0f..playback.durationMs.coerceAtLeast(1L).toFloat(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(playback.positionMs), style = MaterialTheme.typography.labelMedium)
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
private fun PlaybackArtwork(track: AudioTrack?, editorial: EditorialContext?, seed: String) {
    val context = LocalContext.current
    val artwork by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = track?.id,
        key2 = editorial?.imageLocalPath ?: editorial?.imageAsset,
    ) {
        value = withContext(Dispatchers.IO) {
            loadTrackArtwork(context, track, editorial)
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
): ImageBitmap? {
    editorial ?: return null

    if (editorial.hasEmbeddedArtwork) {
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

    val localPath = editorial.imageLocalPath
    if (localPath.isNotBlank() && !localPath.startsWith("asset://")) {
        runCatching { BitmapFactory.decodeFile(localPath)?.asImageBitmap() }
            .getOrNull()
            ?.let { return it }
    }

    val asset = localPath.removePrefix("asset://").ifBlank { editorial.imageAsset }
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
    get() = this !in setOf(LibrarySection.HOME, LibrarySection.TRACKS, LibrarySection.FAVORITES)

private fun groupName(track: AudioTrack, section: LibrarySection): String = when (section) {
    LibrarySection.ARTISTS -> track.artist
    LibrarySection.ALBUMS -> track.album
    LibrarySection.GENRES -> track.genre
    LibrarySection.FORMATS -> track.format
    LibrarySection.FOLDERS -> track.folder
    else -> "Todas"
}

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
