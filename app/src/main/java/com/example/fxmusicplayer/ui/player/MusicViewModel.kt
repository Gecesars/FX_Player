package com.example.fxmusicplayer.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.fxmusicplayer.data.FavoritesStore
import com.example.fxmusicplayer.data.MusicRepository
import com.example.fxmusicplayer.data.PlaylistStore
import com.example.fxmusicplayer.data.UserPlaylist
import com.example.fxmusicplayer.data.editorial.EditorialRuntime
import com.example.fxmusicplayer.model.AudioTrack
import com.example.fxmusicplayer.model.EditorialContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val tracks: List<AudioTrack> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = MusicRepository(application)
    private val favoritesStore = FavoritesStore(application)
    private val playlistStore = PlaylistStore(application)
    private val editorialRepository = EditorialRuntime.repository(application)
    private val _libraryState = MutableStateFlow(LibraryUiState())
    val libraryState: StateFlow<LibraryUiState> = _libraryState.asStateFlow()
    private val _currentEditorial = MutableStateFlow<EditorialContext?>(null)
    val currentEditorial: StateFlow<EditorialContext?> = _currentEditorial.asStateFlow()
    private var editorialObservation: Job? = null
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

    fun loadLibrary() {
        if (_libraryState.value.isLoading) return
        viewModelScope.launch {
            _libraryState.value = _libraryState.value.copy(isLoading = true, error = null)
            _libraryState.value = runCatching { repository.loadTracks() }
                .fold(
                    onSuccess = { LibraryUiState(tracks = it) },
                    onFailure = {
                        LibraryUiState(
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
        _currentEditorial.value = track?.editorial
        if (track == null) return
        editorialObservation = viewModelScope.launch {
            editorialRepository.observe(track.editorialKey).collect { stored ->
                _currentEditorial.value = stored ?: track.editorial
            }
        }
    }

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch { favoritesStore.toggle(trackId) }
    }

    fun addTrackToPlaylist(playlistName: String, trackId: Long) {
        viewModelScope.launch { playlistStore.addTrack(playlistName, trackId) }
    }
}
