package com.beatly.app.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import com.beatly.app.feature.library.presentation.DOWNLOADS_KEY
import com.beatly.app.feature.library.presentation.FAVORITES_KEY
import com.beatly.app.feature.library.presentation.HISTORY_KEY
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.beatly.app.R
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.component.UserAvatar

/** Returns the readable account name when a profile has no display name. */
fun displayNameFromEmail(email: String?): String {
    val local = email?.substringBefore('@')?.trim().orEmpty()
    if (local.isBlank()) return "Usuario"
    return local
        .split('.', '_', '-', '+')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        .ifBlank { "Usuario" }
}

@Composable
internal fun ProfileMenu(
    compact: Boolean,
    userName: String,
    photoUrl: String?,
    subtitle: String,
    likes: Int,
    plays: Long,
    onClose: () -> Unit,
    onNavigate: (String) -> Unit,
    onCreate: () -> Unit,
    onOpenNotifications: () -> Unit,
    onShare: () -> Unit,
    onSync: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            Primary.copy(alpha = .16f), Background, Background,
        ))).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(if (compact) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack, "Cerrar perfil")
                }
                Text("Tu perfil", Modifier.weight(1f), style = type.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(onClick = { onNavigate(BeatlyDestinations.SETTINGS) }) {
                    Icon(Icons.Outlined.Settings, "Abrir configuración", tint = Primary)
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable {
                onNavigate(if (compact) BeatlyDestinations.PROFILE else BeatlyDestinations.SETTINGS)
            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(name = userName, photoUrl = photoUrl, size = if (compact) 52.dp else 74.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(userName, style = type.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (compact) "Ver perfil completo" else subtitle, style = type.bodySmall, color = OnSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable
                fun Tile(icon: ImageVector, count: Number, label: String, route: String) {
                    Surface(onClick = { onNavigate(route) }, modifier = Modifier.weight(1f),
                        color = colors.secondaryContainer, shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(icon, null, tint = Primary)
                            Text(count.toString(), style = type.headlineMedium, fontWeight = FontWeight.Black)
                            Text(label, style = type.labelLarge)
                        }
                    }
                }
                Tile(Icons.Filled.BarChart, plays, "Reproducciones", BeatlyDestinations.ACTIVITY)
                Tile(Icons.Filled.Favorite, likes, "Me gusta", BeatlyDestinations.library(FAVORITES_KEY))
            }
            ProfileGroup("Tu música") {
                DrawerOption(Icons.Filled.BarChart, "Estadísticas de escucha") { onNavigate(BeatlyDestinations.ACTIVITY) }
                DrawerOption(Icons.Filled.History, "Escuchas recientes") { onNavigate(BeatlyDestinations.library(HISTORY_KEY)) }
                DrawerOption(Icons.Filled.Download, "Descargas") { onNavigate(BeatlyDestinations.library(DOWNLOADS_KEY)) }
                DrawerOption(Icons.AutoMirrored.Filled.QueueMusic, "Cola de reproducción") { onNavigate(BeatlyDestinations.QUEUE) }
                DrawerOption(Icons.Filled.Add, "Crear playlist", onCreate)
                DrawerOption(Icons.Filled.LibraryMusic, "Biblioteca") { onNavigate(BeatlyDestinations.LIBRARY) }
            }
            ProfileGroup("Cuenta y servicios") {
                if (onSync != null) DrawerOption(Icons.Filled.Sync, "Sincronizar biblioteca", onSync)
                DrawerOption(Icons.Filled.PlayCircle, "YouTube Music") { onNavigate(BeatlyDestinations.YOUTUBE_LIBRARY) }
                DrawerOption(Icons.Outlined.Notifications, "Notificaciones", onOpenNotifications)
                DrawerOption(Icons.Outlined.Settings, "Configuración", { onNavigate(BeatlyDestinations.SETTINGS) })
                DrawerOption(Icons.Filled.Share, stringResource(R.string.app_share, stringResource(R.string.app_name)), onShare)
            }
        }
    }
}

@Composable
private fun ProfileGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Column(Modifier.clip(RoundedCornerShape(22.dp)), verticalArrangement = Arrangement.spacedBy(1.dp), content = content)
    }
}

@Composable
private fun DrawerOption(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.size(22.dp), tint = Secondary)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = OnBackground)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = OnSurfaceVariant)
        }
    }
}
