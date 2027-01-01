package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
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

@Composable
fun CreatePlaylistDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    PlaylistCreationCard(onConfirm = { name, _ -> onConfirm(name) }, onDismiss = onDismiss)
}

@Composable
internal fun PlaylistCreationCard(
    onConfirm: (String, Track?) -> Unit,
    onDismiss: () -> Unit,
    track: Track? = null,
    saving: Boolean = false,
    error: String? = null,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var includeTrack by rememberSaveable(track?.id) { mutableStateOf(true) }
    val clean = name.trim()
    val submit = { if (!saving && clean.isNotEmpty()) onConfirm(clean, track?.takeIf { includeTrack }) }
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
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Nueva playlist", style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, enabled = !saving) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (track != null && includeTrack) {
                        ArtworkImage(track.artworkUrl, track.title, Modifier.size(62.dp), cornerRadius = 13.dp)
                    } else {
                        Box(Modifier.size(62.dp).background(Primary.copy(alpha = 0.16f), RoundedCornerShape(13.dp)),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = Primary)
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(200) },
                        label = { Text("Nombre") },
                        singleLine = true,
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = Primary, modifier = Modifier.size(18.dp))
                    Text("Playlist privada", style = MaterialTheme.typography.labelLarge, color = OnSurfaceVariant)
                }
                if (track != null) {
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Incluir como primera canción", style = MaterialTheme.typography.labelLarge)
                            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = OnSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Checkbox(checked = includeTrack, onCheckedChange = { includeTrack = it }, enabled = !saving)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = submit, enabled = !saving && clean.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary, contentColor = Background),
                ) { Text(if (saving) "Guardando…" else "Crear playlist") }
            }
        }
    }
}
