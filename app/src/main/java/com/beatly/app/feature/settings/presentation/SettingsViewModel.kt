package com.beatly.app.feature.settings.presentation

import com.beatly.app.core.data.preferences.PersonalOption
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.BuildConfig
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.AudioQuality
import com.beatly.app.core.domain.model.AutomaticDownload
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.domain.session.SessionManager
import com.beatly.app.core.player.AudioCache
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val sessionManager: SessionManager,
    private val downloadRepository: DownloadRepository,
    private val downloadManager: DownloadManager,
    private val userPreferences: UserPreferences,
    private val auth: SupabaseAuth,
    private val audioCache: AudioCache,
    private val player: PlayerConnection,
) : ViewModel() {

    data class MusicStorage(val cacheBytes: Long, val downloadsBytes: Long)

    private val _storage = MutableStateFlow<MusicStorage?>(null)
    val storage = _storage.asStateFlow()

    val options = userPreferences.personalOptions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun setOption(option: PersonalOption, enabled: Boolean) {
        viewModelScope.launch { userPreferences.setOption(option, enabled) }
    }

    fun clearHistory(search: Boolean) {
        viewModelScope.launch {
            if (search) userPreferences.clearSearchHistory() else userPreferences.clearListeningHistory()
        }
    }


    val email: StateFlow<String?> = sessionManager.email

    val downloadCount: StateFlow<Int> = downloadRepository.observeDownloads()
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val enabledSources: StateFlow<Set<TrackSource>> = userPreferences.enabledSources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TrackSource.entries.toSet())

    val invidiousInstances: StateFlow<String> = userPreferences.invidiousInstances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val jamendoClientId: StateFlow<String> = userPreferences.jamendoClientId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), "")

    val autoplay: StateFlow<Boolean> = userPreferences.autoplayEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val skipSilence = userPreferences.skipSilenceEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val prefetchEnabled = userPreferences.prefetchEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val artworkColorsEnabled = userPreferences.artworkColorsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    fun setSkipSilence(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setSkipSilence(enabled) }
    }

    fun setPrefetchEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setPrefetchEnabled(enabled) }
    }

    fun setArtworkColorsEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setArtworkColorsEnabled(enabled) }
    }

    val automaticDownload: StateFlow<AutomaticDownload> = userPreferences.automaticDownload
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AutomaticDownload.INTERNAL)

    fun setAutomaticDownload(mode: AutomaticDownload) {
        viewModelScope.launch { userPreferences.setAutomaticDownload(mode) }
    }

    val downloadQuality: StateFlow<AudioQuality> = userPreferences.downloadQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AudioQuality.AUTO)

    fun setDownloadQuality(quality: AudioQuality) {
        viewModelScope.launch { userPreferences.setDownloadQuality(quality) }
    }

    fun setAutoplay(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setAutoplay(enabled) }
    }

    val appVersion: String = BuildConfig.VERSION_NAME

    fun setSourceEnabled(source: TrackSource, enabled: Boolean) {
        viewModelScope.launch { userPreferences.setSourceEnabled(source, enabled) }
    }

    fun setInvidiousInstances(value: String) {
        viewModelScope.launch { userPreferences.setInvidiousInstances(value) }
    }

    fun setJamendoClientId(value: String) {
        viewModelScope.launch { userPreferences.setJamendoClientId(value) }
    }

    fun logOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun refreshStorage() {
        viewModelScope.launch { measureStorage() }
    }

    fun clearAudioCache() {
        viewModelScope.launch {
            audioCache.clearUnused(player.state.value.mediaId)
            measureStorage()
        }
    }

    fun clearDownloads() {
        viewModelScope.launch {
            downloadManager.clearInternal()
            measureStorage()
        }
    }

    private suspend fun measureStorage() {
        _storage.value = MusicStorage(audioCache.storageBytes(), downloadManager.internalStorageBytes())
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
