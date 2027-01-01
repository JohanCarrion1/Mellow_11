package com.beatly.app.core.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.recommendation.RecommendationEngine
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun CreateStudio(current: Track?, likes: List<Track>, alerts: () -> Unit, profile: () -> Unit,
    search: (String) -> Unit, radio: () -> Unit, open: (Long) -> Unit) {
    val engine: RecommendationEngine = koinInject()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf<List<Track>?>(null) }
    var template by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val tabs = listOf("Playlist", "Mix", "Radio", "Álbum", "Podcast")
    val actions = listOf("Nueva playlist", "Mezclar favoritos", "Iniciar radio", "Buscar álbum", "Buscar podcast")
    val seed = current ?: likes.firstOrNull()
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Crear", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            IconButton(alerts) { Icon(Icons.Outlined.Notifications, "Notificaciones") }
            IconButton({ search("") }) { Icon(Icons.Outlined.Search, "Buscar") }
            IconButton(profile) { Icon(Icons.Outlined.Person, "Perfil", tint = Primary) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            tabs.forEachIndexed { i, label ->
                FilterChip(tab == i, { tab = i; error = "" }, { Text(label) }, shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Primary,
                        selectedLabelColor = MaterialTheme.colorScheme.background))
            }
        }
        Text(listOf("Crea tu playlist", "Tu mix personal", "Radio de la canción", "Explora álbumes", "Descubre podcasts")[tab],
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(listOf("Elige una canción o deja que Mellow te sugiera música a partir de tus gustos.",
            "Crea una playlist con hasta 30 favoritos al azar.",
            current?.title ?: "Reproduce una canción para iniciar su radio.",
            "Busca un álbum y guarda sus canciones en tus playlists.", "Busca episodios en el catálogo de audio.")[tab],
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val labels = if (tab == 0) listOf(actions[0], "Sugerir con Mellow", "Usar plantilla") else listOf(actions[tab])
            labels.forEachIndexed { i, label ->
                Surface(onClick = {
                    error = ""
                    when {
                        tab == 1 -> draft = likes.shuffled().take(30)
                        tab == 2 -> radio()
                        tab == 3 -> search(current?.album ?: "álbum")
                        tab == 4 -> search("podcast")
                        i == 0 -> draft = emptyList()
                        i == 2 -> template = true
                        seed != null -> scope.launch {
                            busy = true
                            try {
                                val results = networkResult { engine.recommend(listOf(seed), listOf(seed), count = 15) }
                                if (results.isNullOrEmpty()) error = "No se encontraron sugerencias. Inténtalo de nuevo."
                                else draft = listOf(seed) + results
                            } finally { busy = false }
                        }
                    }
                }, enabled = !busy && !(tab == 2 && current == null || tab == 1 && likes.isEmpty() || i == 1 && seed == null),
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Primary.copy(alpha = .25f))) {
                    Column(Modifier.padding(vertical = 18.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(listOf(Icons.Outlined.Add, Icons.Outlined.AutoAwesome, Icons.Outlined.ContentCopy)[i], null, tint = Primary)
                        Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error)
        if (template) {
            Text("Plantillas de favoritos")
            listOf("Últimos 20" to likes.take(20), "Un tema por artista" to likes.distinctBy { it.artist }.take(30),
                "Del mismo artista" to likes.filter { it.artist == seed?.artist }).forEach { (name, tracks) ->
                OutlinedButton({ draft = tracks; template = false }, enabled = tracks.isNotEmpty()) { Text("$name · ${tracks.size}") }
            }
        }
    }
    draft?.let { tracks ->
        CreatePlaylistDialog(onConfirm = { draft = null; open(it) }, onDismiss = { draft = null },
            initial = tracks, suggestion = current)
    }
}
