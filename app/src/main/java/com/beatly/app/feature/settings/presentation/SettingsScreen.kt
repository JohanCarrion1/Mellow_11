package com.beatly.app.feature.settings.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import com.beatly.app.core.data.preferences.PersonalOption
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.Wifi
import com.beatly.app.core.designsystem.component.ConfirmActionDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.R
import com.beatly.app.core.common.formatDurationMs
import com.beatly.app.core.designsystem.component.UserAvatar
import com.beatly.app.core.domain.model.AudioQuality
import com.beatly.app.core.domain.model.AutomaticDownload
import com.beatly.app.core.player.SleepTimerState
import com.beatly.app.feature.player.presentation.PlaybackSpeedDialog
import com.beatly.app.feature.player.presentation.PlayerViewModel
import com.beatly.app.feature.player.presentation.SleepTimerDialog
import com.beatly.app.feature.player.presentation.speedLabel
import org.koin.androidx.compose.koinViewModel

private enum class SettingsPage(val title: String) {
    HOME("Ajustes"),
    ACCOUNT("Cuenta"),
    PRIVACY("Privacidad e historial"),
    APPEARANCE("Biblioteca y listas"),
    PLAYBACK("Reproducción"),
    DOWNLOADS("Descargas"),
    DATA("Datos y audio"),
    SOURCES("Fuentes de música"),
}

@Composable
internal fun SettingsScreen(
    onBack: () -> Unit,
    playerViewModel: PlayerViewModel,
    displayName: String?,
    photoUrl: String?,
    syncStatus: String,
    onSync: (() -> Unit)?,
    onOpenDownloads: () -> Unit,
    onOpenYoutube: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.HOME) }
    val pages = rememberSaveableStateHolder()
    val email by viewModel.email.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadCount.collectAsStateWithLifecycle()
    val name = displayName?.takeIf(String::isNotBlank)
    val back = { if (page == SettingsPage.HOME) onBack() else page = SettingsPage.HOME }
    BackHandler(enabled = page != SettingsPage.HOME, onBack = back)

    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        SettingsHeader(page, onBack = back)
        pages.SaveableStateProvider(page.name) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page) {
                    SettingsPage.HOME -> {
                        SettingsFeatureCard(name ?: "Cuenta", email ?: "Perfil y sincronización",
                            onClick = { page = SettingsPage.ACCOUNT },
                        ) {
                            UserAvatar(
                                name = name ?: email.orEmpty(), size = 52.dp, photoUrl = photoUrl,
                                backgroundColor = MaterialTheme.colorScheme.primary,
                                textColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        val updateContext = LocalContext.current
                        SettingsPanel {
                            SettingsAction("Actualizaciones automáticas", Icons.Outlined.Download,
                                subtitle = "Mellow " + com.beatly.app.BuildConfig.VERSION_NAME + " · GitHub en redes sin límite",
                                onClick = {
                                    runCatching {
                                        updateContext.startActivity(android.content.Intent(
                                            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            android.net.Uri.parse("package:" + updateContext.packageName)))
                                    }.onFailure {
                                        android.widget.Toast.makeText(updateContext, "Revisa los permisos de instalación de Android", android.widget.Toast.LENGTH_LONG).show()
                                    }
                                })
                        }
                        SettingsPanel {
                            SettingsAction(
                                "Reproducción", Icons.Outlined.GraphicEq,
                                onClick = { page = SettingsPage.PLAYBACK },
                                subtitle = "Cola, temporizador y colores de portada",
                            )
                            SettingsDivider()
                            SettingsAction(
                                "Descargas", Icons.Outlined.Download,
                                onClick = { page = SettingsPage.DOWNLOADS },
                                subtitle = downloadLabel(downloaded),
                            )
                            SettingsDivider()
                            SettingsAction(
                                "Datos y audio", Icons.Outlined.Wifi,
                                onClick = { page = SettingsPage.DATA },
                                subtitle = "Precarga y calidad de descarga",
                            )
                        }
                        SettingsPanel {
                            SettingsAction(
                                "Biblioteca y listas", Icons.Outlined.GridView,
                                onClick = { page = SettingsPage.APPEARANCE },
                                subtitle = "Vista, orden, tamaño de portadas y duración",
                            )
                            SettingsDivider()
                            SettingsAction(
                                "Privacidad e historial", Icons.Outlined.PrivacyTip,
                                onClick = { page = SettingsPage.PRIVACY },
                                subtitle = "Pausa o borra tus escuchas y búsquedas",
                            )
                            SettingsDivider()
                            SettingsAction(
                                "Avanzado", Icons.Outlined.Tune,
                                onClick = { page = SettingsPage.SOURCES },
                                subtitle = "Catálogos de música y configuración técnica",
                            )
                        }
                        Text(
                            "Mellow ${viewModel.appVersion}",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    SettingsPage.PRIVACY -> PrivacyPanel(viewModel)
                    SettingsPage.APPEARANCE -> LibraryOptions(viewModel)
                    SettingsPage.ACCOUNT -> SettingsAccount(
                        name, email, photoUrl, syncStatus, onSync, onOpenYoutube, viewModel::logOut,
                    )

                    SettingsPage.PLAYBACK -> SettingsPlayback(viewModel, playerViewModel)
                    SettingsPage.DOWNLOADS -> SettingsDownloads(downloaded, viewModel, onOpenDownloads)
                    SettingsPage.DATA -> SettingsData(viewModel)
                    SettingsPage.SOURCES -> SettingsSources(viewModel)
                }
            }
        }
    }
}

@Composable
private fun SettingsHeader(page: SettingsPage, onBack: () -> Unit) {
    val root = page == SettingsPage.HOME
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 18.dp, top = 10.dp, bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = onBack, shape = RoundedCornerShape(15.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver")
        }
        Text(
            page.title, Modifier.weight(1f),
            style = if (root) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
        )
        if (root) {
            Image(painterResource(R.drawable.mellow_logo), contentDescription = null, modifier = Modifier.size(52.dp))
        }
    }
}

@Composable
private fun SettingsAccount(
    name: String?,
    email: String?,
    photoUrl: String?,
    syncStatus: String,
    onSync: (() -> Unit)?,
    onOpenYoutube: () -> Unit,
    onLogOut: () -> Unit,
) {
    var confirmLogOut by rememberSaveable { mutableStateOf(false) }
    SettingsPanel {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UserAvatar(
                name = name ?: email.orEmpty(), size = 52.dp, photoUrl = photoUrl,
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                textColor = MaterialTheme.colorScheme.primary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name ?: "Tu cuenta", style = MaterialTheme.typography.titleLarge)
                email?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        SettingsDivider()
        SettingsAction(
            "Sincronizar biblioteca",
            Icons.Outlined.CloudSync,
            onClick = { onSync?.invoke() },
            subtitle = syncStatus.takeIf(String::isNotBlank),
            enabled = onSync != null,
        )
        SettingsDivider()
        SettingsAction("YouTube Music", Icons.Outlined.PlayCircleOutline, onClick = onOpenYoutube, subtitle = "Acceso a tus playlists")
    }
    SettingsPanel {
        SettingsAction("Cerrar sesión", Icons.AutoMirrored.Outlined.Logout, onClick = { confirmLogOut = true })
    }
    if (confirmLogOut) {
        ConfirmActionDialog(
            title = "¿Cerrar sesión?",
            icon = Icons.AutoMirrored.Outlined.Logout,
            description = "Puedes volver a iniciar sesión para sincronizar tu biblioteca.",
            action = "Cerrar sesión",
            onDismiss = { confirmLogOut = false },
            destructive = false,
        ) { onLogOut() }
    }
}

@Composable
private fun SettingsPlayback(viewModel: SettingsViewModel, player: PlayerViewModel) {
    val autoplay by viewModel.autoplay.collectAsStateWithLifecycle()
    val skipSilence by viewModel.skipSilence.collectAsStateWithLifecycle()
    val dynamicColors by viewModel.artworkColorsEnabled.collectAsStateWithLifecycle()
    val state by player.state.collectAsStateWithLifecycle()
    val timer by player.sleepTimerState.collectAsStateWithLifecycle()
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showTimer by rememberSaveable { mutableStateOf(false) }

    SettingsPanel {
        SettingsToggle(
            "Continuar al terminar la cola",
            "Añade canciones similares cuando se acaba tu lista.",
            autoplay, viewModel::setAutoplay,
        ) { SettingsIcon(Icons.AutoMirrored.Outlined.QueueMusic) }
        SettingsDivider()
        SettingsAction(
            "Velocidad de reproducción", Icons.Outlined.Speed, onClick = { showSpeed = true },
            subtitle = "${state.playbackSpeed.speedLabel()} ×",
        )
        SettingsDivider()
        SettingsAction(
            "Temporizador", Icons.Outlined.Bedtime, onClick = { showTimer = true },
            subtitle = when (val timing = timer) {
                SleepTimerState.Off -> if (state.hasCurrent) "Pausa después de un tiempo" else "Disponible al seleccionar una canción"
                SleepTimerState.EndOfTrack -> "Al terminar la canción"
                is SleepTimerState.Countdown -> "Quedan ${formatDurationMs(timing.secondsRemaining * 1_000L)}"
            },
            enabled = state.hasCurrent || timer != SleepTimerState.Off,
        )
    }
    SettingsPanel {
        SettingsToggle(
            "Saltar silencios", "Solo al inicio y al final de cada canción. Conserva las pausas intermedias.",
            skipSilence, viewModel::setSkipSilence,
        ) { SettingsIcon(Icons.AutoMirrored.Outlined.VolumeOff) }
        SettingsDivider()
        SettingsToggle(
            "Colores de la portada", "Adapta la barra, los controles y el fondo a cada canción.",
            dynamicColors, viewModel::setArtworkColorsEnabled,
        ) { SettingsIcon(Icons.Outlined.Palette) }
    }

    if (showSpeed) {
        PlaybackSpeedDialog(
            speed = state.playbackSpeed,
            onSelect = {
                player.setPlaybackSpeed(it)
                showSpeed = false
            },
            onDismiss = { showSpeed = false },
        )
    }
    if (showTimer) {
        SleepTimerDialog(
            timer = timer,
            hasTrack = state.hasCurrent,
            onSelectMinutes = player::startSleepTimer,
            onEndOfTrack = player::sleepAtEndOfTrack,
            onCancel = player::cancelSleepTimer,
            onDismiss = { showTimer = false },
        )
    }
}

@Composable
private fun SettingsDownloads(downloaded: Int, viewModel: SettingsViewModel, onOpenDownloads: () -> Unit) {
    val mode by viewModel.automaticDownload.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showMode by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmCache by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(downloaded) { viewModel.refreshStorage() }
    val requestStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setAutomaticDownload(AutomaticDownload.LOCAL)
        else Toast.makeText(context, "Permite el acceso a Música para guardar MP3.", Toast.LENGTH_LONG).show()
    }

    SettingsFeatureCard("Música sin conexión", downloadLabel(downloaded), onClick = onOpenDownloads) {
        SettingsIcon(Icons.Outlined.Download, highlighted = true)
    }
    SettingsPanel {
        SettingsAction(
            "Guardado automático", Icons.Outlined.Album, onClick = { showMode = true },
            subtitle = automaticLabel(mode),
        )
        SettingsDivider()
        SettingsAction(
            "Vaciar caché de audio", Icons.Outlined.DeleteOutline, onClick = { confirmCache = true },
            subtitle = storage?.let { Formatter.formatFileSize(context, it.cacheBytes) },
            enabled = (storage?.cacheBytes ?: 0) > 0,
        )
        SettingsDivider()
        SettingsAction(
            "Borrar descargas de Mellow", Icons.Outlined.DeleteOutline, onClick = { confirmClear = true },
            subtitle = storage?.let { Formatter.formatFileSize(context, it.downloadsBytes) },
            enabled = (storage?.downloadsBytes ?: 0) > 0, tint = MaterialTheme.colorScheme.error,
        )
    }

    if (showMode) {
        SettingsPicker(
            title = "Guardado automático",
            icon = Icons.Outlined.Download,
            options = AutomaticDownload.entries,
            current = mode,
            label = ::automaticLabel,
            description = { option ->
                when (option) {
                    AutomaticDownload.OFF -> "Las descargas se inician manualmente."
                    AutomaticDownload.INTERNAL -> "Las canciones recientes quedan en la caché de Mellow. Usa Descargar para conservar una copia."
                    AutomaticDownload.LOCAL -> "Guarda como MP3 las canciones que ya están completas en la caché."
                }
            },
            onSelect = { option ->
                showMode = false
                if (option == AutomaticDownload.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                ) {
                    requestStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    viewModel.setAutomaticDownload(option)
                }
            },
            onDismiss = { showMode = false },
        )
    }
    if (confirmCache) {
        ConfirmActionDialog(
            title = "¿Vaciar la caché de audio?",
            icon = Icons.Outlined.DeleteOutline,
            description = "Las canciones recientes se cargarán de nuevo al reproducirlas.",
            action = "Vaciar caché",
            onDismiss = { confirmCache = false },
        ) { viewModel.clearAudioCache() }
    }
    if (confirmClear) {
        ConfirmActionDialog(
            title = "¿Borrar las descargas?",
            icon = Icons.Outlined.DeleteOutline,
            description = "Se eliminarán las copias guardadas dentro de Mellow. Los MP3 exportados seguirán en Música.",
            action = "Borrar descargas",
            onDismiss = { confirmClear = false },
        ) { viewModel.clearDownloads() }
    }
}

@Composable
private fun SettingsData(viewModel: SettingsViewModel) {
    val prefetch by viewModel.prefetchEnabled.collectAsStateWithLifecycle()
    val quality by viewModel.downloadQuality.collectAsStateWithLifecycle()
    var showQuality by rememberSaveable { mutableStateOf(false) }

    SettingsPanel {
        SettingsToggle(
            "Precarga en redes sin límite",
            "Adelanta el audio de la canción actual en conexiones como Wi‑Fi.",
            prefetch, viewModel::setPrefetchEnabled,
        ) { SettingsIcon(Icons.Outlined.Wifi) }
        SettingsDivider()
        SettingsAction(
            "Calidad de descarga de YouTube", Icons.Outlined.GraphicEq,
            onClick = { showQuality = true },
            subtitle = quality.label,
        )
    }

    if (showQuality) {
        SettingsPicker(
            title = "Calidad de descarga",
            icon = Icons.Outlined.GraphicEq,
            options = AudioQuality.entries,
            current = quality,
            label = AudioQuality::label,
            description = { option ->
                when (option) {
                    AudioQuality.AUTO -> "Prefiere archivos más pequeños en redes con límite de datos."
                    AudioQuality.HIGH -> "Prefiere el audio disponible de mayor calidad."
                    AudioQuality.LOW -> "Prefiere archivos de audio más pequeños."
                }
            },
            onSelect = { option ->
                viewModel.setDownloadQuality(option)
                showQuality = false
            },
            onDismiss = { showQuality = false },
        )
    }
}

private fun downloadLabel(count: Int): String = if (count == 1) "1 canción descargada" else "$count canciones descargadas"

private fun automaticLabel(mode: AutomaticDownload): String = when (mode) {
    AutomaticDownload.OFF -> "Desactivado"
    AutomaticDownload.INTERNAL -> "Solo en la app"
    AutomaticDownload.LOCAL -> "MP3 en Música"
}

@Composable
private fun LibraryOptions(viewModel: SettingsViewModel) {
    val options by viewModel.options.collectAsStateWithLifecycle()
    SettingsPanel {
        SettingsToggle("Vista de cuadrícula", "Muestra las colecciones como mosaicos.",
            PersonalOption.GRID in options, { viewModel.setOption(PersonalOption.GRID, it) }
        ) { SettingsIcon(Icons.Outlined.GridView) }
        SettingsDivider()
        SettingsToggle("Orden alfabético", "Ordena la biblioteca por nombre. Al desactivarlo verás primero lo reciente.",
            PersonalOption.ALPHABETICAL in options, { viewModel.setOption(PersonalOption.ALPHABETICAL, it) }
        ) { SettingsIcon(Icons.Outlined.SortByAlpha) }
    }
    SettingsPanel {
        SettingsToggle("Listas compactas", "Reduce las portadas para ver más canciones.",
            PersonalOption.COMPACT in options, { viewModel.setOption(PersonalOption.COMPACT, it) }
        ) { SettingsIcon(Icons.Outlined.ViewAgenda) }
        SettingsDivider()
        SettingsToggle("Ocultar duración", "Deja solo el artista debajo del título en las listas.",
            PersonalOption.HIDE_DURATION in options, { viewModel.setOption(PersonalOption.HIDE_DURATION, it) }
        ) { SettingsIcon(Icons.Outlined.Timer) }
    }
}

@Composable
private fun PrivacyPanel(viewModel: SettingsViewModel) {
    val options by viewModel.options.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<PersonalOption?>(null) }
    SettingsPanel {
        SettingsToggle("Pausar historial de escucha", "Detiene las estadísticas y la lista de recientes. La cola se sigue guardando.",
            PersonalOption.PAUSE_LISTENS in options, { viewModel.setOption(PersonalOption.PAUSE_LISTENS, it) }
        ) { SettingsIcon(Icons.Outlined.History) }
        SettingsDivider()
        SettingsAction("Borrar escuchas", Icons.Outlined.DeleteOutline,
            onClick = { confirm = PersonalOption.PAUSE_LISTENS })
    }
    SettingsPanel {
        SettingsToggle("Pausar historial de búsqueda", "Las consultas nuevas no aparecerán en búsquedas recientes.",
            PersonalOption.PAUSE_SEARCH in options, { viewModel.setOption(PersonalOption.PAUSE_SEARCH, it) }
        ) { SettingsIcon(Icons.Outlined.Search) }
        SettingsDivider()
        SettingsAction("Borrar búsquedas", Icons.Outlined.DeleteOutline,
            onClick = { confirm = PersonalOption.PAUSE_SEARCH })
    }
    confirm?.let {
        val search = it == PersonalOption.PAUSE_SEARCH
        ConfirmActionDialog(
            title = if (search) "¿Borrar búsquedas?" else "¿Borrar escuchas?",
            icon = Icons.Outlined.DeleteOutline,
            description = if (search) "Se eliminarán las búsquedas recientes de este dispositivo."
                else "Se borrarán las estadísticas y las escuchas recientes de este dispositivo. Conservarás tus favoritas y playlists.",
            action = "Borrar",
            onDismiss = { confirm = null },
        ) { viewModel.clearHistory(search) }
    }
}
