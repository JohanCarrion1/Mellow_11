package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.component.MellowDialog

internal fun Float.speedLabel(): String = toString().removeSuffix(".0").replace('.', ',')

@Composable
internal fun PlaybackSpeedDialog(speed: Float, onSelect: (Float) -> Unit, onDismiss: () -> Unit) {
    MellowDialog("Velocidad", Icons.Outlined.Speed, onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { option ->
                        val active = speed == option
                        Button(
                            onClick = { onSelect(option) },
                            colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics { selected = active },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(4.dp),
                        ) { Text("${option.speedLabel()}×", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
