package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.beatly.app.core.common.formatDurationMs
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.component.MellowDialog
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import com.beatly.app.core.player.SleepTimerState

@Composable
internal fun SleepTimerDialog(
    timer: SleepTimerState,
    hasTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    MellowDialog("Temporizador", Icons.Outlined.Bedtime, onDismiss, accent = Secondary) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val status = when (timer) {
                SleepTimerState.Off -> "Pausa la reproducción automáticamente."
                SleepTimerState.EndOfTrack -> "Se pausará al terminar la canción."
                is SleepTimerState.Countdown -> "Tiempo restante ${formatDurationMs(timer.secondsRemaining * 1_000L)}"
            }
            Text(status, style = MaterialTheme.typography.titleSmall)
            if (hasTrack) {
                listOf(5, 15, 30, 45, 60).chunked(3).forEach { minutes ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        minutes.forEach { value ->
                            FilledTonalButton(
                                onClick = { onSelectMinutes(value) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(4.dp),
                            ) { Text("$value min", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
                OutlinedButton(onClick = onEndOfTrack, modifier = Modifier.fillMaxWidth()) {
                    Text("Al terminar la canción")
                }
            }
            if (timer != SleepTimerState.Off) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Desactivar temporizador")
                }
            }
        }
    }
}
