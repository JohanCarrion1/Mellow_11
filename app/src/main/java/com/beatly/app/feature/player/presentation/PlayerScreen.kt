package com.beatly.app.feature.player.presentation

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.beatly.app.core.designsystem.component.MellowDialog
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.beatly.app.core.common.*
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.*
import com.beatly.app.core.designsystem.component.*
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.RepeatMode
import com.beatly.app.core.player.SleepTimerState
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun PlayerScreen(
    state: PlayerUiState,
    colors: PlayerColors,
    ambientArtwork: Boolean,
    onBack: () -> Unit,
    sleepTimer: SleepTimerState,
    onStartSleepTimer: (Int) -> Unit,
    onSleepAtEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onPlayPause: () -> Unit = {},
    onUploadCloudAudio: suspend (String, Uri) -> Unit,
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onShuffleToggle: () -> Unit = {},
    onRepeatToggle: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onQueueClick: () -> Unit = {},
    isLiked: Boolean = false,
    downloadState: TrackDownloadUi = TrackDownloadUi.None,
    onToggleLike: () -> Unit = {},
    onDownload: (DownloadType) -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onStartRadio: () -> Unit = {},
    onAddToPlaylist: (Track) -> Unit,
    onPlaybackSpeed: (Float) -> Unit,
    loadRelated: suspend (Track) -> List<Track>,
    onPlayRelated: (Track, List<Track>) -> Unit,
    info: PlayerInfo = PlayerInfo(),
    onOpenArtist: (String) -> Unit = {},
    onOpenAlbum: (String) -> Unit = {},
    onPlayMore: (Track, List<Track>, String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var fileTrackId by rememberSaveable { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    val uploadScope = rememberCoroutineScope()
    val selectAudioFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val trackId = fileTrackId
        fileTrackId = null
        if (uri != null && trackId != null && !uploading) {
            uploading = true
            uploadScope.launch {
                try {
                    onUploadCloudAudio(trackId, uri)
                    Toast.makeText(context, "Audio guardado en tu biblioteca en la nube.", Toast.LENGTH_SHORT).show()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val message = if (error.message?.startsWith("Inicia sesión") == true) error.message
                    else "No se pudo guardar el archivo en la nube. Revisa el tamaño y la conexión."
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                } finally {
                    uploading = false
                }
            }
        }
    }
    val chooseCloudAudio: () -> Unit = {
        fileTrackId = state.currentTrack?.id
        try {
            selectAudioFile.launch(arrayOf("audio/*"))
        } catch (_: ActivityNotFoundException) {
            fileTrackId = null
            Toast.makeText(context, "El selector de archivos no está disponible.", Toast.LENGTH_SHORT).show()
        }
    }
    val currentInfo = info.takeIf { it.trackId == state.mediaId } ?: PlayerInfo()
    val displayArtist = currentInfo.creditedArtistNames.joinToString(", ")
        .ifBlank { state.currentTrack?.displayArtist ?: state.artist.orEmpty() }
    var showDownloadDialog by remember(state.mediaId) { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    var showLyrics by remember(state.mediaId) { mutableStateOf(false) }
    var showRelated by remember(state.mediaId) { mutableStateOf(false) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var lyrics by remember(state.mediaId) { mutableStateOf<SongLyrics?>(null) }
    var lyricsLoading by remember(state.mediaId) { mutableStateOf(false) }
    val duration = (state.durationMs / 1000).toInt().takeIf { it > 0 } ?: state.currentTrack?.durationSeconds
    LaunchedEffect(state.mediaId, duration) {
        if (!state.hasCurrent) return@LaunchedEffect
        lyricsLoading = true
        try {
            lyrics = LyricsClient.load(state.currentTrack?.artist ?: state.artist.orEmpty(), state.title.orEmpty(), state.currentTrack?.album,
                duration, File(context.filesDir, "lyrics"))
        } finally { lyricsLoading = false }
    }
    val active = lyrics?.activeIndex(state.positionMs) ?: -1
    val accent = colors.accent
    val openMenu = LocalTrackMenu.current
    // While dragging, the bar follows the finger and seeks once on release.
    var dragged by remember(state.mediaId) { mutableStateOf<Float?>(null) }
    val played = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (state.durationMs > 0) {
        (state.bufferedPositionMs.toFloat() / state.durationMs).coerceIn(played, 1f)
    } else 0f
    val buffering = state.isBuffering && state.playWhenReady
    val pausable = state.isPlaying || buffering
    val playbackError = state.errorMessage

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .background(Brush.verticalGradient(0f to colors.top, 0.78f to Background)),
    ) {
    val artwork = state.artworkUrl
    if (ambientArtwork && !artwork.isNullOrBlank()) {
        val backdrop = remember(artwork, context) {
            ImageRequest.Builder(context).data(artwork.normalizedArtworkUrl())
                .size(if (android.os.Build.VERSION.SDK_INT >= 31) 96 else 12)
                .crossfade(450).build()
        }
        AsyncImage(model = backdrop, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().scale(1.18f).blur(38.dp))
    }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
        0f to Color(0x990E0904), .34f to Color(0x760E0906), .58f to Color(0xD3180F0B), .89f to Background)))
    val pageHeight = maxHeight
    val contentWidth = minOf(maxWidth * .85f, 460.dp, maxOf(240.dp, pageHeight * .49f))
    val gap = (pageHeight * .011f).coerceIn(6.dp, 19.dp)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      item(key = "controls") {
          Column(
              Modifier.fillMaxWidth().heightIn(min = pageHeight).windowInsetsPadding(WindowInsets.safeDrawing),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Cerrar", Modifier.size(32.dp), tint = Color.White)
                }
                Spacer(Modifier.width(48.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (playbackError != null) "NO SE PUDO REPRODUCIR"
                        else state.source?.let { "REPRODUCIENDO DESDE ${it.kind.uppercase()}" } ?: "REPRODUCIENDO",
                        style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(state.source?.name ?: state.currentTrack?.album ?: "Tu música", style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                }
                IconButton(
                    onClick = { showSleepTimer = true },
                    enabled = state.hasCurrent || sleepTimer != SleepTimerState.Off,
                ) {
                    Icon(
                        Icons.Outlined.Bedtime,
                        "Temporizador de apagado",
                        tint = if (sleepTimer == SleepTimerState.Off) Color.White else accent,
                    )
                }
                IconButton(onClick = { state.currentTrack?.let(openMenu) }, enabled = state.currentTrack != null) {
                    Icon(Icons.Filled.MoreVert, "Más opciones", tint = Color.White)
                }
            }

            ArtworkImage(
                state.artworkUrl, state.title,
                Modifier.width(contentWidth).padding(vertical = gap).aspectRatio(1f), cornerRadius = 15.dp,
            )
            Column(Modifier.width(contentWidth)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.title ?: "Sin reproducción",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnBackground,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                        Text(
                            displayArtist,
                            style = MaterialTheme.typography.titleMedium,
                            color = OnSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onToggleLike, enabled = state.hasCurrent) {
                        Icon(
                            if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            if (isLiked) "Quitar de Me gusta" else "Me gusta",
                            tint = if (isLiked) accent else OnBackground,
                        )
                    }
                    state.currentTrack?.let { track ->
                        IconButton(onClick = { onAddToPlaylist(track) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "Añadir a playlist",
                                tint = accent,
                            )
                        }
                    }
                }
            }

            Column(Modifier.width(contentWidth)) {
                Slider(
                    value = dragged ?: played,
                    onValueChange = { dragged = it },
                    onValueChangeFinished = {
                        dragged?.let(onSeek)
                        dragged = null
                    },
                    enabled = state.hasCurrent && state.durationMs > 0L,
                    modifier = Modifier.fillMaxWidth(),
                    // Reserve the thumb's travel in Slider, then draw it on the track's axis.
                    thumb = { Spacer(Modifier.size(SeekThumbDiameter)) },
                    track = { slider ->
                        PlayerSeekTrack(
                            fraction = { slider.value },
                            buffered = buffered,
                            accent = accent,
                            animate = state.isPlaying && !buffering && dragged == null && played > 0f,
                        )
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val shown = dragged?.let { (it * state.durationMs).toLong() } ?: state.positionMs
                    Text(formatDurationMs(shown), color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium)
                    Text(formatDurationMs(state.durationMs), color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium)
                }
                if (playbackError != null) {
                    Text(playbackError, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    if (state.currentTrack != null) {
                        TextButton(onClick = chooseCloudAudio, enabled = !uploading) {
                            Text(if (uploading) "Guardando audio…" else "Guardar archivo en mi nube", color = accent)
                        }
                    }
                } else if (state.isRecovering) {
                    Text("Buscando otra fuente de audio…", color = OnSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }

            Row(Modifier.width(contentWidth), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onShuffleToggle, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (state.shuffleEnabled) accent else Color.White) }
                IconButton(onClick = onPrevious, enabled = state.hasPrevious, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                FilledIconButton(
                    onClick = onPlayPause,
                    enabled = state.hasCurrent,
                    modifier = Modifier.size(60.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = Background),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (buffering) {
                            CircularProgressIndicator(Modifier.size(48.dp), color = Background, strokeWidth = 2.dp)
                        }
                        val (icon, label) = when {
                            playbackError != null -> Icons.Filled.Refresh to "Reintentar"
                            pausable -> Icons.Filled.Pause to "Pausar"
                            else -> Icons.Filled.PlayArrow to "Reproducir"
                        }
                        Icon(
                            icon, label, Modifier.size(if (buffering) 24.dp else 36.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, enabled = state.hasNext, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(32.dp)) }
                IconButton(onClick = onRepeatToggle, modifier = Modifier.weight(1f)) { Icon(if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repetir", tint = if (state.repeatMode == RepeatMode.OFF) Color.White else accent) }
            }
            val retryDownload = downloadState is TrackDownloadUi.Failed
            val isDownloaded = downloadState == TrackDownloadUi.Downloaded
            val downloading = downloadState as? TrackDownloadUi.Downloading
            Row(Modifier.width(contentWidth).padding(top = gap), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlayerAction(
                    if (isDownloaded) "Guardada" else if (retryDownload) "Reintentar" else "Descargar",
                    if (isDownloaded) Icons.Filled.DownloadDone else if (retryDownload) Icons.Filled.Refresh else Icons.Filled.Download,
                    Modifier.weight(1f),
                    enabled = state.hasCurrent && downloading == null,
                    accent = accent,
                ) {
                    if (isDownloaded) state.currentTrack?.let(openMenu) else showDownloadDialog = true
                }
                PlayerAction("Radio", Icons.Filled.Radio, Modifier.weight(1f), state.hasCurrent, accent, onStartRadio)
                PlayerAction("${state.playbackSpeed.speedLabel()} ×", Icons.Filled.Speed, Modifier.weight(1f), state.hasCurrent, accent) {
                    showSpeed = true
                }
                PlayerAction("Compartir", Icons.Filled.Share, Modifier.weight(1f), state.hasCurrent, accent) {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "${state.title.orEmpty()} — $displayArtist")
                    }
                    context.startActivity(android.content.Intent.createChooser(share, "Compartir canción"))
                }
            }

            if (downloading != null) {
                DownloadProgressRow(downloading, onCancelDownload)
            }
            (downloadState as? TrackDownloadUi.Failed)?.message?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Column(Modifier.width(contentWidth)) {
                HorizontalDivider(Modifier.padding(top = gap), color = accent.copy(alpha = .30f))
                Row(Modifier.fillMaxWidth()) {
                    PlayerTab("Cola", onQueueClick, state.queue.isNotEmpty(), Modifier.weight(1f), accent)
                    PlayerTab("Letra", { showLyrics = true }, state.hasCurrent, Modifier.weight(1f), accent)
                    PlayerTab("Similares", { showRelated = true }, state.currentTrack != null, Modifier.weight(1f), accent)
                }

            }
          }
      }
      item(key = "details") {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            val preview = remember(lyrics, active) { lyrics?.lines?.let { all ->
                val from = if (active >= 0) active else 0
                all.asSequence().drop(from).take(3).map { it.text }.filter { it.isNotBlank() }.toList()
            }.orEmpty() }
            PlayerInfoSection(
                state = state,
                info = currentInfo,
                onSaveCloudAudio = chooseCloudAudio.takeIf { playbackError == null && !uploading },
                lyricPreview = preview,
                onOpenLyrics = { showLyrics = true },
                onOpenQueue = onQueueClick,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onShowSimilar = { showRelated = true },
                onPlayMore = onPlayMore,
            )
        }
      }
    }
    }

    if (showRelated) {
        state.currentTrack?.let { track ->
            RelatedSongsSheet(track, loadRelated, onDismiss = { showRelated = false }) { song, songs ->
                showRelated = false
                onPlayRelated(song, songs)
            }
        }
    }
    if (showSpeed) {
        PlaybackSpeedDialog(
            speed = state.playbackSpeed,
            onSelect = { speed ->
                onPlaybackSpeed(speed)
                showSpeed = false
            },
            onDismiss = { showSpeed = false },
        )
    }

    if (showLyrics) {
        val listState = rememberLazyListState()
        LaunchedEffect(active) { if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0)) }
        MellowDialog("Letra", Icons.Filled.Article, { showLyrics = false }, accent = accent, scrollContent = false) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val song = lyrics
                when {
                    lyricsLoading -> item { CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp)) }
                    song?.instrumental == true -> item { Text("Esta canción es instrumental.", color = Color.White) }
                    song != null && song.lines.isNotEmpty() -> {
                        itemsIndexed(song.lines) { index, line ->
                            Text(line.text.ifBlank { "♪" }, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (index == active) accent else Color.White.copy(alpha = .68f),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (state.durationMs > 0) onSeek((line.timeMs.toFloat() / state.durationMs).coerceIn(0f, 1f))
                                })
                        }
                        item { Text("Sincronizada · ${song.source}", color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    }
                    !song?.plain.isNullOrBlank() -> {
                        item { Text(song?.plain.orEmpty(), style = MaterialTheme.typography.titleMedium, color = Color.White) }
                        item { Text("Letra sin sincronización", color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    }
                    else -> item { Text("No encontramos la letra de esta canción.", color = Color.White) }
                }
            }
        }
    }
    if (showSleepTimer) {
        SleepTimerDialog(
            timer = sleepTimer,
            hasTrack = state.hasCurrent,
            onSelectMinutes = { minutes ->
                onStartSleepTimer(minutes)
                showSleepTimer = false
            },
            onEndOfTrack = {
                onSleepAtEndOfTrack()
                showSleepTimer = false
            },
            onCancel = {
                onCancelSleepTimer()
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false },
        )
    }

    if (showDownloadDialog) DownloadTypeDialog(state.title.orEmpty(), { showDownloadDialog = false }) { type ->
        showDownloadDialog = false
        onDownload(type)
    }
}

private val SeekThumbDiameter = 12.dp

@Composable
private fun PlayerSeekTrack(fraction: () -> Float, buffered: Float, accent: Color, animate: Boolean) {
    val phase = if (animate && ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Playback ribbon").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 2600, easing = LinearEasing)),
            label = "Ribbon phase",
        )
    } else null
    val wave = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(SeekThumbDiameter)) {
        val start = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width else 0f, center.y)
        val finish = size.width - start.x
        val stroke = 3.dp.toPx()
        fun end(progress: Float) = Offset(start.x + (finish - start.x) * progress, start.y)
        drawLine(accent.copy(alpha = 0.23f), start, end(1f), stroke, StrokeCap.Round)
        if (buffered > 0f) {
            drawLine(accent.copy(alpha = 0.32f), start, end(buffered), stroke, StrokeCap.Round)
        }
        val progress = fraction()
        val thumbCenter = end(progress)
        if (progress > 0f) {
            val turn = phase?.value
            if (turn != null) {
                val height = 5.dp.toPx() * (progress * 8f).coerceAtMost(1f)
                drawSeekRibbon(wave, start, thumbCenter, turn, height, accent)
                drawSeekRibbon(wave, start, thumbCenter, turn + 0.34f, height * 0.68f, lerp(accent, Color.White, 0.25f))
            }
            drawLine(accent, start, thumbCenter, stroke, StrokeCap.Round)
        }
        drawCircle(accent, radius = size.height / 2f, center = thumbCenter)
    }
}

private fun DrawScope.drawSeekRibbon(
    path: Path, start: Offset, end: Offset, phase: Float, height: Float, color: Color,
) {
    path.rewind()
    path.moveTo(start.x, start.y)
    for (step in 1 until 40) {
        val t = step / 40f
        val envelope = sin(PI * t).toFloat()
        val pulse = (0.5 + 0.5 * cos(2 * PI * (1.5f * t - phase))).toFloat()
        path.lineTo(start.x + (end.x - start.x) * t, start.y - height * envelope * pulse * pulse)
    }
    path.lineTo(end.x, end.y)
    path.close()
    drawPath(path, color)
}



@Composable
private fun PlayerAction(
    label: String,
    icon: ImageVector,
    modifier: Modifier,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
    ) {
        Column(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (enabled) accent else OnSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DownloadProgressRow(state: TrackDownloadUi.Downloading, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(SurfaceVariant, RoundedCornerShape(14.dp)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(state.label, style = MaterialTheme.typography.labelMedium)
            val percent = state.percent
            if (percent == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Primary)
            } else {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Primary)
            }
        }
        IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancelar descarga") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RelatedSongsSheet(
    track: Track,
    loadRelated: suspend (Track) -> List<Track>,
    onDismiss: () -> Unit,
    onPlay: (Track, List<Track>) -> Unit,
) {
    var songs by remember(track.id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(track.id) {
        songs = loadRelated(track)
    }
    MellowDialog("Canciones similares", Icons.Filled.GraphicEq, onDismiss, scrollContent = false) {
        Column(Modifier.fillMaxWidth()) {
            Text(track.title, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val results = songs
            when {
                results == null -> CircularProgressIndicator(
                    Modifier.align(Alignment.CenterHorizontally).padding(16.dp).size(28.dp),
                )
                results.isEmpty() -> Text("No encontramos sugerencias para esta canción.",
                    Modifier.padding(20.dp), color = OnSurfaceVariant)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(results, key = { it.id }) { song ->
                        TrackListItem(track = song, horizontalPadding = 0.dp, onClick = { onPlay(song, results) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTab(label: String, onClick: () -> Unit, enabled: Boolean, modifier: Modifier, accent: Color) {
    val icon = when (label) {
        "Cola" -> Icons.Filled.QueueMusic
        "Letra" -> Icons.Filled.Article
        else -> Icons.Filled.GraphicEq
    }
    Row(modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(19.dp), if (enabled) accent else OnSurfaceVariant)
        Text(label, Modifier.padding(start = 5.dp), fontSize = 12.sp, maxLines = 1,
            color = if (enabled) OnBackground else OnSurfaceVariant.copy(alpha = .45f))
    }
}
