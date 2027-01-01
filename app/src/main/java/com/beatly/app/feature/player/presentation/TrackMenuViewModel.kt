package com.beatly.app.feature.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Actions of the options sheet shared by every song list. */
class TrackMenuViewModel(
    private val playerConnection: PlayerConnection,
    private val likeRepository: LikeRepository,
    private val playlistRepository: PlaylistRepository,
    private val downloadManager: DownloadManager,
) : ViewModel() {

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedTracks: StateFlow<List<Track>> = likeRepository.observeLiked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun memberships(trackId: String) = playlistRepository.observeMemberships(trackId)

    fun startRadio(track: Track) = playerConnection.startRadio(track)

    fun playNext(track: Track) = playerConnection.playNext(track)

    fun addToQueue(track: Track) = playerConnection.addToQueue(track)

    fun toggleLike(track: Track) {
        viewModelScope.launch { likeRepository.toggleLike(track) }
    }

    suspend fun saveMemberships(track: Track, playlists: Map<Long, Boolean>, liked: Boolean?) =
        playlistRepository.updateMemberships(track, playlists, liked)

    suspend fun createPlaylistAndAdd(name: String, track: Track?) =
        playlistRepository.importPlaylist(name, listOfNotNull(track))

    fun cancelDownload(trackId: String) = downloadManager.cancel(trackId)

    fun removeDownload(trackId: String) = downloadManager.remove(trackId)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
