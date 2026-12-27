package com.beatly.app.feature.profile.presentation

import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.data.preferences.MAX_HISTORY
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track

@Composable
internal fun ListeningActivityScreen(
    history: List<RecentTrack>,
    paused: Boolean,
    likedIds: Set<String>,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onPlay: (Track, List<Track>) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.ALL) }
    var ranking by rememberSaveable { mutableStateOf(Ranking.TRACKS) }
    var title by rememberSaveable { mutableStateOf<String?>(null) }
    var artist by rememberSaveable { mutableStateOf<String?>(null) }
    val tracks = remember(history, filter, likedIds) { activityTracks(history, filter, likedIds) }
    val groups = remember(tracks, ranking) { listeningGroups(tracks, ranking) }
    val group = groups.find { it.title == title && it.artist == artist }
    val visible = remember(tracks, group, ranking) {
        group?.tracks ?: if (ranking == Ranking.RECENT) tracks.sortedByDescending { it.lastPlayedAt } else tracks
    }
    val summary = remember(visible) { listeningSummary(visible) }
    val queue = remember(visible) { visible.map { it.toTrack() } }
    val grouped = group == null && (ranking == Ranking.ARTISTS || ranking == Ranking.ALBUMS)
    fun clearGroup() { title = null; artist = null }
    BackHandler(group != null) { clearGroup() }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (group != null) clearGroup() else onBack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
            }
            Text(group?.title ?: "Tu actividad", Modifier.weight(1f), style = type.titleLarge,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onHistory) { Icon(Icons.Filled.History, "Abrir historial") }
            IconButton(enabled = visible.isNotEmpty(), onClick = {
                val text = buildString {
                    appendLine("Mi actividad en Mellow · ${group?.title ?: filter.label}")
                    appendLine("${summary.plays} reproducciones · ${summary.songs} canciones")
                    if (grouped) groups.take(5).forEach { appendLine("${it.title} · ${it.plays}") }
                    else visible.take(5).forEach { appendLine("${it.title} — ${it.artist}") }
                }
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    this.type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }, "Compartir resumen"))
            }) { Icon(Icons.Filled.Share, "Compartir resumen") }
        }
        key(filter, ranking, group?.title, group?.artist) {
            LazyColumn(Modifier.widthIn(max = 660.dp).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    if (group == null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActivityFilter.entries.forEach { mode ->
                            FilterChip(selected = filter == mode, onClick = { filter = mode; clearGroup() },
                                shape = RoundedCornerShape(24.dp), label = { Text(mode.label) })
                        }
                    }
                    Column(Modifier.padding(16.dp).fillMaxWidth().background(
                        Brush.linearGradient(listOf(colors.secondaryContainer, colors.surface)), RoundedCornerShape(26.dp)
                    ).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("REPRODUCCIONES", color = colors.secondary, style = type.labelMedium)
                        Text(summary.plays.toString(), style = type.displayMedium, color = colors.primary, fontWeight = FontWeight.Black)
                        Text("${summary.songs} canciones   ·   ${summary.artists.size} artistas", style = type.titleMedium)
                        summary.artists.firstOrNull()?.let {
                            Text("Más escuchado · ${it.name}", color = colors.onSurfaceVariant)
                        }
                        if (queue.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button({ onPlay(queue.first(), queue) }, Modifier.weight(1f)) {
                                Icon(Icons.Filled.PlayArrow, null)
                                Text("Reproducir")
                            }
                            FilledTonalIconButton(onClick = {
                                val shuffled = queue.shuffled()
                                onPlay(shuffled.first(), shuffled)
                            }) { Icon(Icons.Filled.Shuffle, "Mezclar canciones") }
                        }
                    }
                    if (paused) Text("Historial en pausa · Puedes reactivarlo en Ajustes",
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = colors.primary)
                    Text("Historial de este dispositivo · Hasta $MAX_HISTORY canciones distintas",
                        Modifier.padding(horizontal = 20.dp), color = colors.onSurfaceVariant, style = type.bodySmall)
                    if (group == null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp)) {
                        Ranking.entries.forEach { mode ->
                            val selected = ranking == mode
                            TextButton(onClick = { ranking = mode; clearGroup() }) {
                                Text(mode.label, color = if (selected) colors.primary else colors.onSurfaceVariant,
                                    style = type.titleMedium, fontWeight = if (selected) FontWeight.Black else FontWeight.Normal)
                            }
                        }
                    } else Text(group.artist ?: "Canciones", Modifier.padding(18.dp), style = type.titleMedium)
                }
                if (visible.isEmpty() || grouped && groups.isEmpty()) {
                    item { Text(when {
                        history.isEmpty() -> "Escucha música para empezar a ver tus estadísticas."
                        visible.isEmpty() -> "No hay escuchas con este filtro."
                        else -> "Faltan datos de ${ranking.label.lowercase()} en estas canciones."
                    }, Modifier.padding(20.dp)) }
                } else if (grouped) {
                    itemsIndexed(groups) { index, entry ->
                        Row(Modifier.fillMaxWidth().clickable { title = entry.title; artist = entry.artist }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString().padStart(2, '0'), color = colors.primary, style = type.labelLarge)
                            if (entry.artist != null) ArtworkImage(entry.tracks.first().artworkUrl, null, Modifier.size(48.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(entry.title, fontWeight = FontWeight.Bold)
                                entry.artist?.let { Text(it, style = type.bodySmall, color = colors.onSurfaceVariant) }
                                LinearProgressIndicator(
                                    progress = { entry.plays.toFloat() / groups.first().plays.coerceAtLeast(1) },
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                                )
                            }
                            Text(entry.plays.toString(), color = colors.secondary, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    itemsIndexed(visible, key = { _, track -> track.id }) { index, entry ->
                        TrackListItem(queue[index], onClick = { onPlay(queue[index], queue) }, trailing = {
                            Column(Modifier.padding(end = 16.dp), horizontalAlignment = Alignment.End) {
                                Text("${entry.playCount} ×", color = colors.primary, fontWeight = FontWeight.Bold)
                                if (ranking == Ranking.RECENT && entry.lastPlayedAt > 0) {
                                    Text(DateUtils.getRelativeTimeSpanString(entry.lastPlayedAt).toString(), style = type.labelSmall)
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}
