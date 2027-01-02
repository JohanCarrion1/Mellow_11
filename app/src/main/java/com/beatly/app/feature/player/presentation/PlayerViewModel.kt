package com.beatly.app.feature.player.presentation

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.player.PlaySource
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.SleepTimer
import com.beatly.app.core.recommendation.RecommendationEngine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class PlayerViewModel(
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val likeRepository: LikeRepository,
    private val sleepTimer: SleepTimer,
    private val recommendations: RecommendationEngine,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    val state: StateFlow<PlayerUiState> = playerConnection.state
    val introMarks = userPreferences.introMarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    fun introPosition(id: String) = playerConnection.introPosition(id)

    fun setIntroMark(id: String, position: Long?) {
        viewModelScope.launch { userPreferences.setIntroMark(id, position) }
    }

    val sleepTimerState = sleepTimer.state
    val artworkColorsEnabled = userPreferences.artworkColorsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedTracks: StateFlow<List<Track>> = likeRepository.observeLiked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun connect() = playerConnection.connect()

    fun playPause() = playerConnection.playPause()

    suspend fun uploadCloudAudio(trackId: String, uri: Uri) = playerConnection.uploadCloudAudio(trackId, uri)

    fun next() = playerConnection.next()

    fun previous() = playerConnection.previous()

    fun playAt(index: Int) = playerConnection.playAt(index)

    fun removeFromQueue(index: Int) = playerConnection.removeFromQueue(index)

    fun moveInQueue(from: Int, to: Int) = playerConnection.moveQueueItem(from, to)

    fun startSleepTimer(minutes: Int) = sleepTimer.start(minutes)

    fun sleepAtEndOfTrack() = sleepTimer.stopAtEndOfTrack()

    fun cancelSleepTimer() = sleepTimer.cancel()

    fun toggleShuffle() = playerConnection.setShuffle(!playerConnection.state.value.shuffleEnabled)

    fun toggleRepeat() = playerConnection.toggleRepeat()

    fun setAutoplay(enabled: Boolean) = playerConnection.setAutoplay(enabled)

    fun startRadio() = playerConnection.startRadioFromCurrent()

    fun setPlaybackSpeed(speed: Float) = playerConnection.setPlaybackSpeed(speed)

    suspend fun relatedSongs(track: Track): List<Track> = withTimeoutOrNull(15_000L) {
        networkResult {
            recommendations.recommend(listOf(track), exclude = listOf(track), count = 20, fast = true)
                .distinctBy { it.id }
        }
    }.orEmpty()

    fun playActivity(track: Track, songs: List<Track>) =
        playerConnection.playTrack(track, songs, PlaySource("activity", "Tu actividad"))

    fun playRelated(track: Track, songs: List<Track>) =
        playerConnection.playTrack(track, songs, PlaySource("similares", state.value.title ?: track.title))

    fun seekToFraction(fraction: Float) {
        val duration = playerConnection.state.value.durationMs
        if (duration > 0L) {
            playerConnection.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
        }
    }

    fun toggleLike() {
        val track = playerConnection.state.value.currentTrack ?: return
        viewModelScope.launch { likeRepository.toggleLike(track) }
    }

    fun download(track: Track, type: DownloadType) = downloadManager.download(track, type)

    fun cancelDownload() {
        playerConnection.state.value.currentTrack?.let { downloadManager.cancel(it.id) }
    }

    fun removeDownload() {
        playerConnection.state.value.currentTrack?.let { downloadManager.remove(it.id) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
