package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun MellowDialog(
    title: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    accent: Color = MaterialTheme.colorScheme.primary,
    dismissible: Boolean = true,
    scrollContent: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible,
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 22.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().heightIn(max = maxHeight * .76f),
                shape = shape,
                color = colors.surface,
            ) {
                Column(
                    Modifier.background(Brush.verticalGradient(listOf(accent.copy(alpha = .09f), Color.Transparent)))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(32.dp).background(accent.copy(alpha = .13f), CircleShape)
                            .padding(7.dp), tint = accent)
                        Text(title, Modifier.weight(1f).padding(horizontal = 10.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = onDismiss, enabled = dismissible) {
                            Icon(Icons.Filled.Close, "Cerrar", Modifier.size(19.dp))
                        }
                    }
                    HorizontalDivider(color = colors.onSurface.copy(alpha = .10f))
                    val body = Modifier.fillMaxWidth().weight(1f, fill = false).padding(top = 10.dp)
                    Column(
                        modifier = if (scrollContent) body.verticalScroll(rememberScrollState()) else body,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ConfirmActionDialog(
    title: String,
    icon: ImageVector,
    description: String,
    action: String,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (destructive) colors.error else colors.primary
    MellowDialog(title, icon, onDismiss, accent) {
        Text(description, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { onDismiss(); onConfirm() },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(action, fontWeight = FontWeight.Bold) }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancelar") }
        }
    }
}
