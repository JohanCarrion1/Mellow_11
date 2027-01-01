package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.domain.model.PlaylistMembership
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AddToPlaylistSheet(
    track: Track,
    playlists: List<PlaylistMembership>?,
    liked: Boolean,
    startCreating: Boolean,
    onDismiss: () -> Unit,
    onSave: suspend (Map<Long, Boolean>, Boolean?) -> Unit,
    onCreate: suspend (String, Track?) -> Long,
) {
    var directCreate by rememberSaveable(track.id) { mutableStateOf(startCreating) }
    var creating by rememberSaveable(track.id) { mutableStateOf(false) }
    var search by rememberSaveable(track.id) { mutableStateOf("") }
    var sortByName by rememberSaveable(track.id) { mutableStateOf(false) }
    var changes by remember(track.id) { mutableStateOf(emptyMap<Long, Boolean>()) }
    var favorite by remember(track.id) { mutableStateOf<Boolean?>(null) }
    var saving by remember(track.id) { mutableStateOf(false) }
    var error by remember(track.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        error = null
        scope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = "No se pudo guardar. Inténtalo de nuevo." }
            finally { saving = false }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    if (directCreate || creating) {
        PlaylistCreationCard(
            track = track, saving = saving, error = error,
            onDismiss = {
                if (directCreate) onDismiss() else creating = false
                error = null
            },
            onChooseExisting = if (directCreate) ({ directCreate = false; error = null }) else null,
            onConfirm = { name, firstTrack, style -> save {
                style.store(context, onCreate(name, firstTrack))
                if (directCreate) onDismiss() else creating = false
                search = ""
            } },
        )
        return
    }

    BeatlySheet("Guardada en", Icons.AutoMirrored.Filled.PlaylistAdd,
        onDismiss = { if (!saving) onDismiss() }, accent = Primary) {
        Column(Modifier.navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(track.artworkUrl, track.title, Modifier.size(46.dp), cornerRadius = 10.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { creating = true; error = null }, enabled = !saving) { Text("Nueva playlist") }
            }
            val savedFavorite = favorite ?: liked
            MembershipRow("Tus me gusta", null, null, Icons.Filled.Favorite, savedFavorite, !saving) {
                favorite = (!savedFavorite).takeUnless { it == liked }
            }
            val list = playlists.orEmpty()
            if (list.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        search, { search = it }, modifier = Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("Buscar playlist") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    )
                    FilterChip(selected = sortByName, onClick = { sortByName = !sortByName },
                        label = { Text("A–Z") })
                }
            }
            val query = TrackMatcher.normalize(search)
            val filtered = list.filter { TrackMatcher.normalize(it.name).contains(query) }
            val visible = if (sortByName) filtered.sortedBy { TrackMatcher.normalize(it.name) } else filtered
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (visible.isEmpty()) item {
                    Text(
                        when {
                            playlists == null -> "Cargando tus playlists…"
                            list.isEmpty() -> "Todavía no tienes playlists."
                            else -> "No hay coincidencias."
                        },
                        modifier = Modifier.padding(vertical = 10.dp), color = OnSurfaceVariant,
                    )
                }
                items(visible, key = { it.id }) { playlist ->
                    val saved = changes[playlist.id] ?: playlist.containsTrack
                    val detail = if (playlist.trackCount == 1) "1 canción" else "${playlist.trackCount} canciones"
                    MembershipRow(playlist.name, detail, playlist.artworkUrl, Icons.AutoMirrored.Filled.PlaylistPlay, saved, !saving) {
                        changes = if ((!saved) == playlist.containsTrack) changes - playlist.id
                        else changes + (playlist.id to !saved)
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = { save { onSave(changes, favorite); onDismiss() } }, enabled = !saving && playlists != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Primary, contentColor = Background),
            ) { Text(if (saving) "Guardando…" else "Listo") }
        }
    }
}

@Composable
private fun MembershipRow(
    name: String, subtitle: String?, artwork: String?, icon: ImageVector,
    checked: Boolean, enabled: Boolean, onToggle: () -> Unit,
) {
    Surface(
        color = if (checked) Primary.copy(alpha = 0.12f) else SurfaceVariant,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (artwork != null) ArtworkImage(artwork, name, Modifier.size(42.dp), cornerRadius = 9.dp)
            else Box(Modifier.size(42.dp).background(Primary.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = Primary) }
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, color = OnSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            }
            Icon(if (checked) Icons.Filled.CheckCircle else Icons.Outlined.AddCircleOutline,
                contentDescription = null, tint = if (checked) Primary else OnSurfaceVariant)
        }
    }
}
