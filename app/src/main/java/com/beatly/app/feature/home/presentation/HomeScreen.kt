package com.beatly.app.feature.home.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.TrackListItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.R
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.component.ChipRow
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.SkeletonRows
import com.beatly.app.core.designsystem.component.UserAvatar
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.feature.search.presentation.AlbumSection
import com.beatly.app.feature.search.presentation.ArtistSection
import com.beatly.app.feature.search.presentation.PlaylistSection
import org.koin.androidx.compose.koinViewModel

private const val MAX_CARDS = 20
private const val MAX_QUICK_PICKS = 20
private const val BECAUSE_PREFIX = "Porque escuchas "

private val HOME_GENRES = listOf(
    "Pop", "Rock", "Electrónica", "Hip Hop", "Reggaetón", "Jazz", "Clásica", "Metal", "Country",
    "R&B", "K-Pop", "Latina", "Indie", "Punk", "Folk",
)

@Composable
fun HomeScreen(
    userName: String,
    onOpenProfile: () -> Unit,
    onSettings: () -> Unit,
    onAlerts: () -> Unit,
    onGenreClick: (String) -> Unit,
    onOpenLikes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onCatalogPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val replayMix by viewModel.replayMix.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    val ambientAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0f
            else (1f - listState.firstVisibleItemScrollOffset / 400f).coerceIn(0f, 1f)
        }
    }

    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .graphicsLayer { alpha = ambientAlpha }
                .background(Brush.verticalGradient(listOf(Primary.copy(alpha = 0.035f), Color.Transparent))),
        )
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            HomeHeader(userName, photoUrl, onSettings, onAlerts, onOpenProfile)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "moods") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Todo", "Entrenar", "Relax", "Fiesta").forEachIndexed { i, title ->
                            val mood = listOf(null, "Para entrenar", "Relajación", "Fiesta")[i]
                            val active = mood == uiState.mood
                            Box(Modifier.weight(1f).background(if (active) Primary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
                                .clickable { viewModel.selectMood(mood.orEmpty()) }.padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                Text(title, fontWeight = FontWeight.Bold, color = if (active) Color.Black else Secondary,
                                    fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (uiState.mood != null) {
                    if (uiState.isLoadingMood && uiState.moodTracks.isEmpty()) {
                        item(key = "mood-loading") { SkeletonRows() }
                    }
                    if (uiState.moodTracks.isNotEmpty()) {
                        item(key = "mood-tracks") {
                            QuickPicksSection(
                                title = uiState.mood.orEmpty(),
                                tracks = uiState.moodTracks,
                                onTrackClick = { viewModel.play(it, uiState.moodTracks) },
                                onPlayAll = { viewModel.playAll(uiState.moodTracks) },
                            )
                        }
                    }
                    if (uiState.moodPlaylists.isNotEmpty()) {
                        item(key = "mood-playlists") {
                            PlaylistSection("Playlists", uiState.moodPlaylists, { onCatalogPlaylistClick(it.id) })
                        }
                    }
                    if (!uiState.isLoadingMood && uiState.moodTracks.isEmpty() && uiState.moodPlaylists.isEmpty()) {
                        item(key = "mood-empty") {
                            EmptyState(
                                icon = Icons.Outlined.SearchOff,
                                title = "No se pudo cargar",
                                subtitle = "Revisa tu conexión y vuelve a elegirlo.",
                                modifier = Modifier.height(240.dp),
                            )
                        }
                    }
                } else {
                    homeFeed(
                        uiState = uiState,
                        recentTracks = recentTracks,
                        replayMix = replayMix,
                        likedTracks = likedTracks,
                        playlists = playlists,
                        viewModel = viewModel,
                        onGenreClick = onGenreClick,
                        onOpenLikes = onOpenLikes,
                        onOpenDownloads = onOpenDownloads,
                        onPlaylistClick = onPlaylistClick,
                        onArtistClick = onArtistClick,
                        onAlbumClick = onAlbumClick,
                        onCatalogPlaylistClick = onCatalogPlaylistClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    userName: String,
    photoUrl: String?,
    onSettings: () -> Unit,
    onAlerts: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Dimens.SpaceMd, end = Dimens.SpaceMd, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserAvatar(name = userName, photoUrl = photoUrl, onClick = onOpenProfile)
        Text("Inicio", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        IconButton(onClick = onAlerts) { Icon(Icons.Outlined.Notifications, "Notificaciones") }
        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Configuración") }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.homeFeed(
    uiState: HomeUiState,
    recentTracks: List<Track>,
    replayMix: List<Track>,
    likedTracks: List<Track>,
    playlists: List<Playlist>,
    viewModel: HomeViewModel,
    onGenreClick: (String) -> Unit,
    onOpenLikes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onCatalogPlaylistClick: (String) -> Unit,
) {
    val because = uiState.sections.firstOrNull { it.title.startsWith(BECAUSE_PREFIX) }
    // A few songs you just heard, then what goes with them.
    val quickPicks = (
        recentTracks.take(6) + because?.tracks.orEmpty() + likedTracks.take(6) + uiState.quickAccessTracks
        )
        .distinctBy { TrackMatcher.dedupeKey(it.title, it.artist) }
        .distinctBy { it.id }
        .take(MAX_QUICK_PICKS)

    if (recentTracks.isNotEmpty()) item("recent") {
        ListeningShelf("Volver a escuchar", recentTracks.take(6), limit = 6, compact = true) { viewModel.play(it, recentTracks) }
    }
    if (replayMix.isNotEmpty()) item("replay-mix") {
        ListeningShelf("Tu mix de repetición", replayMix, 3) { viewModel.play(it, replayMix) }
    }
    if (quickPicks.isNotEmpty()) item("quick-picks") {
        ListeningShelf("Selección rápida", quickPicks, 4, { viewModel.playAll(quickPicks) }) { viewModel.play(it, quickPicks) }
    }
    if (uiState.isLoading && !uiState.hasContent) {
        item(key = "loading") { SkeletonRows(rows = if (quickPicks.isEmpty()) 8 else 3) }
    }
    if (uiState.showsError) {
        item(key = "retry") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PillButton("Reintentar recomendaciones", viewModel::load, outlined = true)
            }
        }
    }
    if (because != null) {
        item(key = "because") {
            QuickPicksSection(
                title = because.title.removePrefix(BECAUSE_PREFIX),
                overline = "Similar a",
                tracks = because.tracks,
                onTrackClick = { viewModel.play(it, because.tracks) },
                onPlayAll = { viewModel.playAll(because.tracks) },
            )
        }
    }
    if (likedTracks.isNotEmpty()) {
        item(key = "liked-tracks") {
            HomeTracksSection(
                title = "Favoritos olvidados",
                tracks = likedTracks.take(MAX_CARDS),
                onTrackClick = { viewModel.play(it, likedTracks) },
            )
        }
    }
    item(key = "library") {
        val entries = listOf(
            LibraryEntry(
                "Tus me gusta", "${likedTracks.size} canciones", Icons.Filled.Favorite,
                listOf(Color(0xFF805522), Color(0xFF3F2917)), onOpenLikes,
            ),
            LibraryEntry(
                "Descargas", "Sin conexión", Icons.Filled.Download,
                listOf(Color(0xFF735522), Color(0xFF322415)), onOpenDownloads,
            ),
        ) + playlists.take(10).map { playlist ->
            LibraryEntry(
                playlist.name, "Tu playlist", Icons.AutoMirrored.Filled.PlaylistPlay,
                listOf(Color(0xFF664830), Color(0xFF33231B)),
            ) { onPlaylistClick(playlist.id) }
        }
        LibraryShelf(entries)
    }
    if (uiState.mixes.isNotEmpty()) {
        item(key = "mixes") {
            PlaylistSection("Playlists para ti", uiState.mixes, { onCatalogPlaylistClick(it.id) })
        }
    }
    if (uiState.artists.isNotEmpty()) {
        item(key = "artists") { ArtistSection("Tus artistas", uiState.artists, { onArtistClick(it.id) }) }
    }
    if (uiState.albums.isNotEmpty()) {
        item(key = "albums") { AlbumSection("Álbumes para explorar", uiState.albums, { onAlbumClick(it.id) }) }
    }
    items(uiState.sections.filter { it !== because }, key = { it.title }) { section ->
        HomeTracksSection(
            title = section.title,
            tracks = section.tracks,
            onTrackClick = { viewModel.play(it, section.tracks) },
        )
    }
    item(key = "genres") { GenreShelf(HOME_GENRES, onGenreClick) }
}

@Composable
private fun ListeningShelf(title: String, tracks: List<Track>, limit: Int, play: (() -> Unit)? = null, compact: Boolean = false, choose: (Track) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (play != null) IconButton(onClick = play) {
                Icon(Icons.Filled.PlayArrow, "Reproducir todo", Modifier.size(28.dp).background(Primary, RoundedCornerShape(50)).padding(4.dp), Color.Black)
            } else if (tracks.size > limit) IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.East, if (expanded) "Ver menos" else "Ver todo")
            }
        }
        if (play != null) {
            tracks.take(if (expanded) tracks.size else limit).forEach { track ->
                TrackListItem(track, { choose(track) })
            }
            if (tracks.size > limit) androidx.compose.material3.TextButton({ expanded = !expanded }, Modifier.align(Alignment.End)) {
                Text(if (expanded) "Ver menos" else "Ver más")
            }
        } else {
            val columns = if (compact) 2 else 3
            (if (expanded) tracks else tracks.take(limit)).chunked(columns).forEach { row ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { track ->
                        val cell = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).clickable { choose(track) }
                        if (compact) Row(cell.background(Color.White.copy(alpha = .06f)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            ArtworkImage(track.artworkUrl, null, Modifier.size(40.dp), 6.dp)
                            Text(track.title, Modifier.padding(start = 8.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else Column(cell) {
                            ArtworkImage(track.artworkUrl, null, Modifier.fillMaxWidth().aspectRatio(1.25f), 10.dp)
                            Text(track.title, Modifier.padding(top = 5.dp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
