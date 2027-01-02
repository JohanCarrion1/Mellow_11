package com.beatly.app.core.navigation

import android.Manifest
import androidx.compose.foundation.background
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import com.beatly.app.feature.profile.presentation.ListeningActivityScreen
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.beatly.app.R
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.LocalNowPlayingId
import com.beatly.app.core.designsystem.component.LocalTrackMenu
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.repository.LikedRecordings
import com.beatly.app.core.player.PlaybackRequest
import com.beatly.app.feature.player.presentation.TrackMenuSheet
import com.beatly.app.feature.catalog.presentation.AlbumScreen
import com.beatly.app.feature.catalog.presentation.ArtistScreen
import com.beatly.app.feature.catalog.presentation.CatalogPlaylistScreen
import com.beatly.app.feature.home.presentation.HomeScreen
import com.beatly.app.feature.library.presentation.DOWNLOADS_KEY
import com.beatly.app.feature.library.presentation.FAVORITES_KEY
import com.beatly.app.feature.library.presentation.HISTORY_KEY
import com.beatly.app.feature.library.presentation.LibraryScreen
import com.beatly.app.feature.library.presentation.PlaylistDetailScreen
import com.beatly.app.feature.player.presentation.MiniPlayer
import com.beatly.app.feature.player.presentation.PlayerScreen
import com.beatly.app.feature.player.presentation.PlayerViewModel
import com.beatly.app.feature.player.presentation.QueueScreen
import com.beatly.app.feature.player.presentation.rememberPlayerColors
import com.beatly.app.feature.profile.presentation.ProfileViewModel
import com.beatly.app.feature.search.presentation.SearchScreen
import com.beatly.app.feature.settings.presentation.SettingsScreen
import com.beatly.app.feature.youtubemusic.YoutubeLibraryScreen
import com.beatly.app.feature.youtubemusic.YoutubeLibraryViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val fullScreenRoutes = setOf(
        BeatlyDestinations.PROFILE,
        BeatlyDestinations.ACTIVITY,
        BeatlyDestinations.PLAYER,
        BeatlyDestinations.QUEUE,
        BeatlyDestinations.SETTINGS,
        BeatlyDestinations.YOUTUBE_LIBRARY,
    )
    val showPlayerBars = currentRoute !in fullScreenRoutes

    val playerViewModel: PlayerViewModel = koinViewModel()
    val youtubeLibraryViewModel: YoutubeLibraryViewModel = koinViewModel()
    val playback = playerViewModel.state.collectAsStateWithLifecycle()
    // Only the full player needs clock ticks. Keep the navigation tree stable while scrolling.
    val playerState by remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) {
            playback.value.copy(positionMs = 0L, bufferedPositionMs = 0L)
        }
    }
    com.beatly.app.ReleaseUpdates(playerState.isPlaying || playerState.isBuffering)
    val artworkColorsEnabled by playerViewModel.artworkColorsEnabled.collectAsStateWithLifecycle()
    val playerColors = rememberPlayerColors(playerState.artworkUrl, artworkColorsEnabled)
    val likedTracks by playerViewModel.likedTracks.collectAsStateWithLifecycle()
    val playerLikedIds = remember(likedTracks) { likedTracks.mapTo(mutableSetOf(), Track::id) }
    val likedRecordings = remember(likedTracks) { LikedRecordings(likedTracks) }
    val playerDownloads by playerViewModel.downloads.collectAsStateWithLifecycle()
    var searchSeed by rememberSaveable { mutableStateOf("") }

    val profileViewModel: ProfileViewModel = koinViewModel()
    val profileEmail by profileViewModel.email.collectAsStateWithLifecycle()
    val profileDisplayName by profileViewModel.displayName.collectAsStateWithLifecycle()
    val profilePhotoUrl by profileViewModel.photoUrl.collectAsStateWithLifecycle()
    val profileSyncText by profileViewModel.syncText.collectAsStateWithLifecycle()
    val canSync by profileViewModel.canSync.collectAsStateWithLifecycle()
    val history by profileViewModel.history.collectAsStateWithLifecycle()
    val userName = remember(profileDisplayName, profileEmail) {
        profileDisplayName?.takeIf { it.isNotBlank() } ?: displayNameFromEmail(profileEmail)
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showCreatePlaylist by remember { mutableStateOf(false) }


    val context = LocalContext.current
    var notificationAsked by rememberSaveable { mutableStateOf(false) }
    var pendingExport by rememberSaveable { mutableStateOf<String?>(null) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val requestStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val track = pendingExport?.let(PlaybackRequest::decode)
        pendingExport = null
        if (granted && track != null) playerViewModel.download(track, DownloadType.LOCAL)
        if (!granted) Toast.makeText(context, "Permite el acceso a Música para exportar el MP3.", Toast.LENGTH_LONG).show()
    }

    fun alerts() {
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }

    fun requestDownloadNotifications() {
        if (!notificationAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationAsked = true
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun startDownload(track: Track, type: DownloadType) {
        if (type == DownloadType.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingExport = PlaybackRequest.encode(track)
            requestStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        requestDownloadNotifications()
        playerViewModel.download(track, type)
    }

    LaunchedEffect(Unit) {
        playerViewModel.connect()
    }

    LaunchedEffect(playerState.errorMessage, currentRoute) {
        if (currentRoute != BeatlyDestinations.PLAYER) {
            playerState.errorMessage?.let { message ->
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var playlistTrack by remember { mutableStateOf<Track?>(null) }
    val openTrackMenu: (Track) -> Unit = remember { { track -> menuTrack = track } }

    @Composable
    fun ProfileContent(compact: Boolean) {
        fun navigate(route: String) {
            if (compact) scope.launch { drawerState.close() }
            navController.navigate(route) { launchSingleTop = true }
        }
        ProfileMenu(
            compact = compact,
            userName = userName,
            photoUrl = profilePhotoUrl,
            subtitle = profileSyncText,
            likes = playerLikedIds.size,
            plays = history.sumOf { it.playCount.toLong() },
            onSync = if (canSync) profileViewModel::syncLibrary else null,
            onClose = {
                if (compact) scope.launch { drawerState.close() } else navController.popBackStack()
            },
            onNavigate = ::navigate,
            onCreate = {
                if (compact) scope.launch { drawerState.close() }
                showCreatePlaylist = true
            },
            onOpenNotifications = {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            },
            onShare = {
                val appName = context.getString(R.string.app_name)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        context.getString(
                            R.string.app_share_message,
                            appName,
                            "https://github.com/JohanCarrion1/Mellow_11/releases",
                        ),
                    )
                }
                context.startActivity(Intent.createChooser(share, context.getString(R.string.app_share, appName)))
            },
        )
    }

    val personalOptions by profileViewModel.options.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        com.beatly.app.core.designsystem.component.LocalListOptions provides personalOptions,
        LocalTrackMenu provides openTrackMenu,
        LocalNowPlayingId provides playerState.mediaId,
    ) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = currentRoute !in fullScreenRoutes,
        drawerContent = {
            androidx.compose.material3.ModalDrawerSheet(drawerContainerColor = Background) {
                ProfileContent(compact = true)
            }
        },
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showPlayerBars) {
                    Column {
                        MiniPlayer(
                            state = playerState,
                            accent = playerColors.accent,
                            liked = playerState.currentTrack?.let { it in likedRecordings } == true,
                            onLike = playerViewModel::toggleLike,
                            onPrevious = playerViewModel::previous,
                            onPlayPause = playerViewModel::playPause,
                            onNext = playerViewModel::next,
                            onClick = {
                                navController.navigate(BeatlyDestinations.PLAYER) {
                                    launchSingleTop = true
                                }
                            },
                        )
                        BeatlyBottomBar(
                            navController = navController,
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = BeatlyDestinations.HOME,
                modifier = Modifier.padding(innerPadding).background(androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(androidx.compose.ui.graphics.Color(0xFF321C14), Background, Background, Background))),
            ) {
                composable(BeatlyDestinations.PROFILE) { ProfileContent(compact = false) }
                composable(BeatlyDestinations.ACTIVITY) {
                    ListeningActivityScreen(
                        history = history,
                        paused = com.beatly.app.core.data.preferences.PersonalOption.PAUSE_LISTENS in personalOptions,
                        likedIds = playerLikedIds,
                        onBack = { navController.popBackStack() },
                        onHistory = { navController.navigate(BeatlyDestinations.library(HISTORY_KEY)) },
                        onPlay = { track, queue ->
                            playerViewModel.playActivity(track, queue)
                            navController.navigate(BeatlyDestinations.PLAYER)
                        },
                    )
                }
                composable(BeatlyDestinations.HOME) {
                    HomeScreen(
                        userName = userName,
                        onOpenProfile = { navController.navigate(BeatlyDestinations.PROFILE) { launchSingleTop = true } },
                        onSettings = { navController.navigate(BeatlyDestinations.SETTINGS) },
                        onAlerts = ::alerts,
                        onGenreClick = { genre ->
                            searchSeed = genre
                            navController.navigate(BeatlyDestinations.SEARCH) {
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenLikes = { navController.navigate(BeatlyDestinations.library(FAVORITES_KEY)) },
                        onOpenDownloads = { navController.navigate(BeatlyDestinations.library(DOWNLOADS_KEY)) },
                        onPlaylistClick = { navController.navigate(BeatlyDestinations.playlist(it)) },
                        onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                        onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                        onCatalogPlaylistClick = { navController.navigate(BeatlyDestinations.catalogPlaylist(it)) },
                        photoUrl = profilePhotoUrl,
                    )
                }
            composable("favorites") {
                LibraryScreen(initialCollection = FAVORITES_KEY, standalone = true,
                    onPlaylistClick = { navController.navigate(BeatlyDestinations.playlist(it)) },
                    onYoutubeLibraryClick = { navController.navigate(BeatlyDestinations.YOUTUBE_LIBRARY) })
            }
            composable(BeatlyDestinations.CREATE) {
                CreateStudio(playerState.currentTrack, likedTracks, ::alerts,
                    { navController.navigate(BeatlyDestinations.PROFILE) },
                    { searchSeed = it; navController.navigate(BeatlyDestinations.SEARCH) },
                    { playerViewModel.startRadio() },
                    { navController.navigate(BeatlyDestinations.playlist(it)) })
            }
            composable(BeatlyDestinations.SEARCH) {
                SearchScreen(
                    initialQuery = searchSeed,
                    onInitialQueryConsumed = { searchSeed = "" },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                    onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                    onPlaylistClick = { navController.navigate(BeatlyDestinations.catalogPlaylist(it)) },
                )
            }
            composable(
                route = BeatlyDestinations.LIBRARY_ROUTE,
                arguments = listOf(navArgument(BeatlyDestinations.ARG_LIBRARY_COLLECTION) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }),
            ) { entry ->
                LibraryScreen(
                    initialCollection = entry.arguments?.getString(BeatlyDestinations.ARG_LIBRARY_COLLECTION),
                    onYoutubeLibraryClick = { navController.navigate(BeatlyDestinations.YOUTUBE_LIBRARY) },
                    onPlaylistClick = { playlistId ->
                        navController.navigate(BeatlyDestinations.playlist(playlistId))
                    },
                )
            }
            composable(BeatlyDestinations.YOUTUBE_LIBRARY) {
                YoutubeLibraryScreen(youtubeLibraryViewModel, onBack = { navController.popBackStack() })
            }
            composable(
                route = BeatlyDestinations.PLAYLIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_PLAYLIST_ID) { type = NavType.LongType },
                ),
            ) { entry ->
                val playlistId = entry.arguments?.getLong(BeatlyDestinations.ARG_PLAYLIST_ID) ?: 0L
                PlaylistDetailScreen(
                    onDownloadRequested = ::requestDownloadNotifications,
                    playlistId = playlistId,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = BeatlyDestinations.ARTIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_ARTIST_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                ArtistScreen(
                    artistId = entry.arguments?.getString(BeatlyDestinations.ARG_ARTIST_ID).orEmpty(),
                    onBack = { navController.popBackStack() },
                    onAlbumClick = { navController.navigate(BeatlyDestinations.album(it)) },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                )
            }
            composable(
                route = BeatlyDestinations.ALBUM,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_ALBUM_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                AlbumScreen(
                    albumId = entry.arguments?.getString(BeatlyDestinations.ARG_ALBUM_ID).orEmpty(),
                    onBack = { navController.popBackStack() },
                    onArtistClick = { navController.navigate(BeatlyDestinations.artist(it)) },
                )
            }
            composable(
                route = BeatlyDestinations.CATALOG_PLAYLIST,
                arguments = listOf(
                    navArgument(BeatlyDestinations.ARG_CATALOG_PLAYLIST_ID) {
                        type = NavType.StringType
                    },
                ),
            ) { entry ->
                CatalogPlaylistScreen(
                    playlistId = entry.arguments
                        ?.getString(BeatlyDestinations.ARG_CATALOG_PLAYLIST_ID)
                        .orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
            composable(BeatlyDestinations.PLAYER) {
                val sleepTimer by playerViewModel.sleepTimerState.collectAsStateWithLifecycle()
                val playerInfoViewModel: com.beatly.app.feature.player.presentation.PlayerInfoViewModel = koinViewModel()
                val playerInfo by playerInfoViewModel.info.collectAsStateWithLifecycle()
                LaunchedEffect(playerState.currentTrack?.id) { playerInfoViewModel.load(playerState.currentTrack) }
                PlayerScreen(
                    colors = playerColors,
                    ambientArtwork = artworkColorsEnabled,
                    sleepTimer = sleepTimer,
                    onStartSleepTimer = playerViewModel::startSleepTimer,
                    onSleepAtEndOfTrack = playerViewModel::sleepAtEndOfTrack,
                    onCancelSleepTimer = playerViewModel::cancelSleepTimer,
                    state = playback.value,
                    onBack = { navController.popBackStack() },
                    onPlayPause = playerViewModel::playPause,
                    onUploadCloudAudio = playerViewModel::uploadCloudAudio,
                    onNext = playerViewModel::next,
                    onPrevious = playerViewModel::previous,
                    onShuffleToggle = playerViewModel::toggleShuffle,
                    onRepeatToggle = playerViewModel::toggleRepeat,
                    onSeek = playerViewModel::seekToFraction,
                    onQueueClick = { navController.navigate(BeatlyDestinations.QUEUE) },
                    isLiked = playerState.currentTrack?.let { it in likedRecordings } == true,
                    downloadState = playerState.currentTrack?.id
                        ?.let { playerDownloads[it] }
                        ?: com.beatly.app.core.data.download.TrackDownloadUi.None,
                    onToggleLike = playerViewModel::toggleLike,
                    onDownload = { type -> playerState.currentTrack?.let { startDownload(it, type) } },
                    onCancelDownload = playerViewModel::cancelDownload,
                    onAddToPlaylist = { playlistTrack = it },
                    onStartRadio = playerViewModel::startRadio,
                    onPlaybackSpeed = playerViewModel::setPlaybackSpeed,
                    loadRelated = playerViewModel::relatedSongs,
                    onPlayRelated = playerViewModel::playRelated,
                    info = playerInfo,
                    onOpenArtist = { id -> navController.navigate(BeatlyDestinations.artist(id)) },
                    onOpenAlbum = { id -> navController.navigate(BeatlyDestinations.album(id)) },
                    onPlayMore = playerInfoViewModel::playMore,
                )
            }
            composable(BeatlyDestinations.QUEUE) {
                QueueScreen(
                    state = playerState,
                    onBack = { navController.popBackStack() },
                    onItemClick = playerViewModel::playAt,
                    onRemove = playerViewModel::removeFromQueue,
                    onMove = playerViewModel::moveInQueue,
                    onAutoplayChange = playerViewModel::setAutoplay,
                    onStartRadio = playerViewModel::startRadio,
                )
            }
            composable(BeatlyDestinations.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    playerViewModel = playerViewModel,
                    displayName = profileDisplayName,
                    photoUrl = profilePhotoUrl,
                    syncStatus = profileSyncText,
                    onSync = if (canSync) profileViewModel::syncLibrary else null,
                    onOpenDownloads = { navController.navigate(BeatlyDestinations.library(DOWNLOADS_KEY)) },
                    onOpenYoutube = { navController.navigate(BeatlyDestinations.YOUTUBE_LIBRARY) },
                )
            }
            }
        }

    }

    (playlistTrack ?: menuTrack)?.let { track ->
        val marks by playerViewModel.introMarks.collectAsStateWithLifecycle()
        // Freeze the timestamp when the sheet opens, even if playback keeps advancing.
        val marker = remember(track.id) { playerViewModel.introPosition(track.id) }
        TrackMenuSheet(
            marker = marker,
            savedStart = marks[track.id],
            onStartChanged = { playerViewModel.setIntroMark(track.id, it) },
            track = track,
            startInPlaylist = playlistTrack != null,
            onDismiss = {
                playlistTrack = null
                menuTrack = null
            },
            onOpenArtist = { navController.navigate(BeatlyDestinations.artist(it)) },
            onOpenAlbum = { navController.navigate(BeatlyDestinations.album(it)) },
            onDownload = ::startDownload,
        )
    }
    }

    if (showCreatePlaylist) {
        CreatePlaylistDialog(
            onConfirm = { id ->
                navController.navigate(BeatlyDestinations.playlist(id))
                showCreatePlaylist = false
            },
            onDismiss = { showCreatePlaylist = false },
        )
    }
}
