package com.beatly.app.feature.profile.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.component.MellowDialog

@Composable
internal fun ListeningStatsDialog(stats: ListeningStats, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    MellowDialog("Tu actividad", Icons.Filled.BarChart, onDismiss) {
        if (stats.songs == 0) {
            Text("Escucha tu primera canción para ver aquí tus estadísticas.", color = colors.onSurfaceVariant)
            return@MellowDialog
        }
        Column(
            Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(colors.secondary, colors.primary)), RoundedCornerShape(20.dp),
            ).padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text(stats.plays.toString(), style = type.displayMedium, color = colors.onPrimary,
                fontWeight = FontWeight.Black)
            Text(if (stats.plays == 1L) "reproducción" else "reproducciones",
                color = colors.onPrimary, style = type.titleMedium)
            Spacer(Modifier.height(10.dp))
            Text(if (stats.songs == 1) "1 canción" else "${stats.songs} canciones distintas",
                color = colors.onPrimary, style = type.bodyMedium)
        }
        if (stats.artists.isNotEmpty()) {
            Text("Artistas más escuchados", style = type.titleMedium, fontWeight = FontWeight.Bold)
            stats.artists.forEachIndexed { index, artist ->
                val accent = if (index == 0) colors.primary else colors.secondary
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("0${index + 1}", color = accent, style = type.labelLarge)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(artist.name, Modifier.weight(1f).padding(end = 8.dp), fontWeight = FontWeight.SemiBold)
                            Text(artist.count.toString(), color = accent, style = type.labelLarge)
                        }
                        Box(Modifier.fillMaxWidth().height(5.dp)
                            .background(accent.copy(alpha = .12f), RoundedCornerShape(8.dp))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(artist.count.toFloat() / stats.artists.first().count)
                                .background(accent, RoundedCornerShape(8.dp)))
                        }
                    }
                }
            }
        }
        Text("Según el historial guardado en este dispositivo.", color = colors.onSurfaceVariant,
            style = type.bodySmall)
    }
}
