package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.repository.LikeRepository
import org.koin.compose.koinInject
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.domain.model.Track

internal data class PlaylistStyle(val description: String, val cover: String?, val privateOnly: Boolean) {
    fun store(context: android.content.Context, id: Long) {
        context.getSharedPreferences("playlist-style", 0).edit()
            .putString("text$id", description).putString("cover$id", cover).putBoolean("private$id", privateOnly).apply()
    }
}

@Composable
internal fun playlistStyle(id: Long?): PlaylistStyle {
    val context = LocalContext.current
    return remember(id) {
        val prefs = context.getSharedPreferences("playlist-style", 0)
        PlaylistStyle(prefs.getString("text$id", "").orEmpty(), prefs.getString("cover$id", null), prefs.getBoolean("private$id", true))
    }
}

@Composable
fun CreatePlaylistDialog(onConfirm: (Long) -> Unit, onDismiss: () -> Unit, initial: List<Track> = emptyList(), suggestion: Track? = null) {
    val repo: PlaylistRepository = koinInject()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    PlaylistCreationCard(onConfirm = { name, first, style ->
        saving = true
        scope.launch {
            try {
                val tracks = (listOfNotNull(first) + initial.drop(1)).distinctBy { it.id }
                val id = if (tracks.isEmpty()) repo.createPlaylist(name) else repo.importPlaylist(name, tracks)
                style.store(context, id)
                onConfirm(id)
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Exception) { error = "No se pudo guardar la playlist." }
            finally { saving = false }
        }
    }, onDismiss = onDismiss, track = initial.firstOrNull() ?: suggestion, saving = saving, error = error, extra = initial.drop(1).size)
}

@Composable
internal fun PlaylistCreationCard(
    onConfirm: (String, Track?, PlaylistStyle) -> Unit,
    extra: Int = 0,
    onChooseExisting: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    track: Track? = null,
    saving: Boolean = false,
    error: String? = null,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var includeTrack by rememberSaveable(track?.id) { mutableStateOf(true) }
    val context = LocalContext.current
    var description by rememberSaveable { mutableStateOf("") }
    var privateOnly by rememberSaveable { mutableStateOf(true) }
    var cover by rememberSaveable { mutableStateOf<String?>(null) }
    val likes: LikeRepository = koinInject()
    val songs by remember(likes) { likes.observeLiked() }.collectAsState(initial = emptyList())
    var choice by rememberSaveable { mutableStateOf<String?>(null) }
    val first = songs.firstOrNull { it.id == choice } ?: track
    var choosing by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            cover = uri.toString()
        }.onFailure { android.widget.Toast.makeText(context, "No se pudo abrir la imagen", android.widget.Toast.LENGTH_SHORT).show() }
    }
    val clean = name.trim()
    val submit = { if (!saving && clean.isNotEmpty()) onConfirm(clean, first?.takeIf { includeTrack }, PlaylistStyle(description.trim(), cover, privateOnly)) }
    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 25.dp).widthIn(max = 440.dp).fillMaxWidth(),
            color = SurfaceVariant,
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 5.dp,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nueva playlist", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, enabled = !saving) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.clickable(enabled = !saving) { pick.launch(arrayOf("image/*")) }) {
                        ArtworkImage(cover ?: first?.takeIf { includeTrack }?.artworkUrl, "Cambiar portada", Modifier.size(64.dp), 10.dp)
                        Icon(Icons.Outlined.PhotoCamera, null,
                            Modifier.align(Alignment.BottomEnd).size(24.dp)
                                .background(Primary, RoundedCornerShape(50)).padding(4.dp), Background)
                    }
                    TextField(name, { name = it.take(200) }, Modifier.weight(1f),
                        label = { Text("Nombre de la playlist", style = MaterialTheme.typography.labelSmall) },
                        singleLine = true, enabled = !saving,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = SurfaceVariant, unfocusedContainerColor = SurfaceVariant,
                            focusedIndicatorColor = Primary, unfocusedIndicatorColor = Primary,
                        ))
                }
                OutlinedTextField(description, { description = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Descripción (opcional)") },
                    maxLines = 3, enabled = !saving, shape = RoundedCornerShape(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, tint = Primary)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("Playlist privada")
                        Text(if (privateOnly) "Solo tú puedes verla" else "Permitir compartir la lista como texto", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(privateOnly, { privateOnly = it }, enabled = !saving)
                }
                HorizontalDivider()
                Text("Primera canción" + if (extra > 0) " · $extra más" else "", color = OnSurfaceVariant)
                Row(Modifier.fillMaxWidth().clickable(enabled = !saving) { choosing = !choosing }, verticalAlignment = Alignment.CenterVertically) {
                    if (first != null) {
                        ArtworkImage(first.artworkUrl, null, Modifier.size(42.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(first.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(first.artist, maxLines = 1, color = OnSurfaceVariant)
                        }
                        Checkbox(includeTrack, { includeTrack = it }, enabled = !saving)
                    } else Text("Elegir de favoritos", color = Primary)
                }
                if (choosing) {
                    var query by remember { mutableStateOf("") }
                    OutlinedTextField(query, { query = it }, label = { Text("Buscar en favoritos") }, singleLine = true)
                    songs.filter { it.title.contains(query, true) || it.artist.contains(query, true) }.take(8).forEach { song ->
                        TextButton({ choice = song.id; includeTrack = true; choosing = false }) { Text(song.title + " · " + song.artist) }
                    }
                    if (songs.isEmpty()) Text("Aún no tienes favoritos")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = submit, enabled = !saving && clean.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary, contentColor = Background),
                ) { Text(if (saving) "Guardando…" else "Crear playlist") }
                if (onChooseExisting != null) {
                    TextButton(onClick = onChooseExisting, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text("Elegir playlist existente", color = Primary)
                    }
                }
            }
        }
    }
}
