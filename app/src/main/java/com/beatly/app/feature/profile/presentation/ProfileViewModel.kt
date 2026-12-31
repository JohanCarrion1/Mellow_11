package com.beatly.app.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.sync.LibrarySync
import com.beatly.app.core.data.sync.SyncStatus
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val sessionManager: SessionManager,
    private val playlistRepository: PlaylistRepository,
    private val auth: SupabaseAuth,
    private val sync: LibrarySync,
    userPreferences: UserPreferences,
) : ViewModel() {

    val options = userPreferences.personalOptions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())


    /** Línea de estado de la copia en la nube que se ve bajo tu nombre en el menú. */
    val syncText: StateFlow<String> = combine(auth.hasSession, auth.activeUser, sync.status) { has, userId, status ->
        when {
            !has && userId != null -> "Biblioteca disponible · vuelve a iniciar sesión para sincronizar"
            !has -> "Biblioteca guardada en este dispositivo"
            status is SyncStatus.Working -> "Sincronizando tu música…"
            status is SyncStatus.Done -> "Música guardada en la nube"
            status is SyncStatus.Failed -> status.message
            else -> "Sincronización disponible"
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val history = userPreferences.listeningHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val canSync: StateFlow<Boolean> = auth.hasSession

    fun syncLibrary() = sync.requestSync()

    val email: StateFlow<String?> = sessionManager.email

    val displayName: StateFlow<String?> = sessionManager.displayName

    val photoUrl: StateFlow<String?> = sessionManager.photoUrl

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch { playlistRepository.createPlaylist(clean) }
    }

    fun logOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
