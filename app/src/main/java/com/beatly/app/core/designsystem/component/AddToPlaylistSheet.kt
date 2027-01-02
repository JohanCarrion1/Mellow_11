package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import com.beatly.app.core.designsystem.SurfaceVariant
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
    onDismiss: () -> Unit,
    onSave: suspend (Map<Long, Boolean>, Boolean?) -> Unit,
    onCreate: suspend (String, Track?) -> Long,
) {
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
    if (creating) {
        PlaylistCreationCard(
            track = track, saving = saving, error = error,
            onDismiss = {
                creating = false
                error = null
            },
            onConfirm = { name, firstTrack, style -> save {
                style.store(context, onCreate(name, firstTrack))
                creating = false
                search = ""
            } },
        )
        return
    }

    val list = playlists.orEmpty()
    val visible = remember(list, search, sortByName) {
        val query = TrackMatcher.normalize(search)
        val filtered = if (query.isEmpty()) list else list.filter { TrackMatcher.normalize(it.name).contains(query) }
        if (sortByName) filtered.sortedBy { TrackMatcher.normalize(it.name) } else filtered
    }
    val canSave = !saving && playlists != null
    val finish: () -> Unit = { save { onSave(changes, favorite); onDismiss() } }
    val create: () -> Unit = { creating = true; error = null }
    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 22.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = maxHeight * 0.76f),
                shape = RoundedCornerShape(24.dp),
                color = SurfaceVariant,
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Guardada en", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            fontSize = 17.sp)
                        IconButton(onClick = onDismiss, enabled = !saving) {
                            Icon(Icons.Filled.Close, "Cancelar", Modifier.size(19.dp))
                        }
                    }
                    LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                        item {
                            val savedFavorite = favorite ?: liked
                            MembershipRow("Tus me gusta", null, null, Icons.Filled.Favorite, savedFavorite, !saving) {
                                favorite = (!savedFavorite).takeUnless { it == liked }
                            }
                        }
                        item {
                            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    search, { search = it }, modifier = Modifier.weight(1f), singleLine = true,
                                    placeholder = { Text("Buscar playlist", fontSize = 13.sp) },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                )
                                FilterChip(selected = sortByName, onClick = { sortByName = !sortByName },
                                    label = { Text(if (sortByName) "A–Z" else "Ordenar", fontSize = 12.sp) })
                            }
                        }
                        if (visible.isEmpty()) item {
                            Text(
                                when {
                                    playlists == null -> "Cargando tus playlists…"
                                    list.isEmpty() -> "Todavía no tienes playlists."
                                    else -> "No hay coincidencias."
                                },
                                modifier = Modifier.padding(vertical = 10.dp), fontSize = 12.sp, color = OnSurfaceVariant,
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
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = create, enabled = !saving) { Text("+ Nueva playlist", fontSize = 13.sp) }
                        Button(onClick = finish, enabled = canSave,
                            colors = ButtonDefaults.buttonColors(containerColor = Primary, contentColor = Background),
                        ) { Text(if (saving) "Guardando…" else "Listo", fontSize = 13.sp) }
                    }
                }
            }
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
            Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (artwork != null) ArtworkImage(artwork, name, Modifier.size(34.dp), cornerRadius = 9.dp)
            else Box(Modifier.size(34.dp).background(Primary.copy(alpha = 0.14f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = Primary) }
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(name, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                subtitle?.let { Text(it, color = OnSurfaceVariant, fontSize = 11.sp, lineHeight = 14.sp) }
            }
            Icon(if (checked) Icons.Filled.CheckCircle else Icons.Outlined.AddCircleOutline,
                contentDescription = null, modifier = Modifier.size(20.dp), tint = if (checked) Primary else OnSurfaceVariant)
        }
    }
}
