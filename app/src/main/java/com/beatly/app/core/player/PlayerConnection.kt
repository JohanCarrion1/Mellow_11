package com.beatly.app.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.sync.CloudAudioUnavailable
import com.beatly.app.core.data.sync.CloudPlaybackLibrary
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.ArtistFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PlayerConnection internal constructor(
    private val context: Context,
    private val userPreferences: UserPreferences,
    private val registry: TrackRegistry,
    private val recovery: PlaybackRecovery,
    private val cloudPlayback: CloudPlaybackLibrary,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sessionRestoreJob: Job? = null
    private var connecting = false
    private val pendingActions = ArrayDeque<PendingAction>()
    private var savedQueue: PersistedQueue? = null
    private var autoplay = true
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private data class PendingAction(
        val replacesQueue: Boolean,
        val run: (MediaController) -> Unit,
    )

    init {
        scope.launch {
            userPreferences.autoplayEnabled.collect { enabled ->
                autoplay = enabled
                _state.update { it.copy(autoplayEnabled = enabled) }
                controller?.let(::syncState)
            }
        }
        scope.launch {
            recovery.state.collect { controller?.let(::syncPosition) }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState(player)
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                )
            ) {
                persistQueue(player)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _state.update { it.copy(errorMessage = null) }
            mediaItem?.mediaId?.let { registry[it] }?.let(::rememberRecent)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (generateSequence<Throwable>(error) { it.cause }.any { it is CloudAudioUnavailable }) {
                Log.w(TAG, "Error en la reproducción de la biblioteca en la nube")
            } else {
                Log.e(TAG, "Error de reproducción: ${error.errorCodeName} - ${error.message}", error)
            }
        }
    }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(mediaController: MediaController) {
                    if (controller !== mediaController) return
                    release()
                    _state.value = PlayerUiState(autoplayEnabled = autoplay)
                }
            })
            .buildAsync()

        future.addListener(
            {
                try {
                    val mediaController = future.get()
                    if (!mediaController.isConnected || controller != null) {
                        mediaController.release()
                        connecting = false
                        return@addListener
                    }
                    controller = mediaController
                    mediaController.addListener(listener)
                    syncState(mediaController)
                    startPositionUpdates()
                    sessionRestoreJob = scope.launch {
                        try {
                            restorePersistedSession(mediaController)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            Log.w(TAG, "No se pudo recuperar la sesión de reproducción", error)
                        } finally {
                            if (controller === mediaController) {
                                connecting = false
                                while (controller === mediaController && pendingActions.isNotEmpty()) {
                                    pendingActions.removeFirst().run(mediaController)
                                }
                            }
                        }
                    }
                } catch (error: Throwable) {
                    connecting = false
                    Log.e(TAG, "No se pudo conectar con el reproductor", error)
                    // The queued action stays pending so the next play/queue call retries connect().
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /**
     * Runs [action] after the controller has loaded its playback preferences. A tap that replaces
     * the queue takes precedence over restoring yesterday's session,
     * so playback started from a tap is never silently dropped.
     */
    private fun withController(replacesQueue: Boolean = false, action: (MediaController) -> Unit) {
        val mediaController = controller
        if (mediaController != null && !connecting) {
            action(mediaController)
            return
        }
        if (replacesQueue) pendingActions.clear()
        pendingActions.addLast(PendingAction(replacesQueue, action))
        connect()
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track), origin: PlaySource? = null) {
        val source = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        withController(replacesQueue = true) { mediaController ->
            setQueueInternal(mediaController, source, source.indexOfFirst { it.id == track.id }, origin)
        }
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0, origin: PlaySource? = null) {
        if (tracks.isEmpty()) return
        withController(replacesQueue = true) { mediaController ->
            setQueueInternal(mediaController, tracks, startIndex, origin)
        }
    }

    fun shuffleQueue(tracks: List<Track>) = startShuffledQueue(tracks)

    fun shuffleArtist(tracks: List<Track>, origin: PlaySource? = null) =
        startShuffledQueue(tracks, origin, artistQueue = true)

    private fun startShuffledQueue(tracks: List<Track>, origin: PlaySource? = null, artistQueue: Boolean = false) {
        if (tracks.isEmpty()) return
        val startIndex = tracks.indices.random()
        withController(replacesQueue = true) { mediaController ->
            mediaController.shuffleModeEnabled = true
            scope.launch { userPreferences.setShuffle(true) }
            setQueueInternal(mediaController, tracks, startIndex, origin, artistQueue)
        }
    }

    /**
     * Plays [songs] of one artist from [track] and then wraps around to the earlier ones, so the
     * whole list is heard before autoplay brings in similar artists.
     */
    fun playArtist(track: Track, songs: List<Track>, origin: PlaySource? = null) {
        val start = songs.indexOfFirst { it.id == track.id }
        val queue = if (start < 0) listOf(track) + songs else songs.drop(start) + songs.take(start)
        withController(replacesQueue = true) { mediaController ->
            setQueueInternal(mediaController, queue, 0, origin, artistQueue = true)
        }
    }

    /**
     * Spotify-style tap on a single song: play it and let autoplay continue with similar music.
     * With autoplay off, [fallbackQueue] is played as before.
     */
    fun playRadio(track: Track, fallbackQueue: List<Track> = listOf(track), origin: PlaySource? = null) {
        if (autoplay) {
            // Other songs of the same artist found alongside are queued at once, so "next" works
            // right away while autoplay brings in the similar music.
            val artist = ArtistFilter.key(track.artist)
            val same = fallbackQueue.filter { it.id != track.id && ArtistFilter.key(it.artist) == artist }
                .distinctBy { it.id }.take(SAME_ARTIST_AT_ONCE)
            setQueue(listOf(track) + same, 0, origin)
        } else {
            playTrack(track, fallbackQueue, origin)
        }
    }

    /** Plays [track] and follows it with similar music, turning autoplay on. */
    fun startRadio(track: Track) {
        autoplay = true
        scope.launch { userPreferences.setAutoplay(true) }
        withController(replacesQueue = true) { mediaController ->
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF) {
                mediaController.repeatMode = Player.REPEAT_MODE_OFF
                scope.launch { userPreferences.setRepeat(Player.REPEAT_MODE_OFF) }
            }
            setQueueInternal(mediaController, listOf(track), 0)
        }
    }

    /** Queues [track] right after the current song. */
    fun playNext(track: Track) {
        withController { mediaController ->
            if (mediaController.mediaItemCount == 0) {
                setQueueInternal(mediaController, listOf(track), 0)
            } else {
                registerTracks(listOf(track))
                mediaController.addMediaItem(mediaController.currentMediaItemIndex + 1, track.toMediaItem())
            }
        }
    }

    /** Replaces what comes next with songs similar to the current one. */
    fun startRadioFromCurrent() {
        val mediaController = controller ?: return
        scope.launch {
            userPreferences.setAutoplay(true)
            val current = mediaController.currentMediaItemIndex
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF) {
                mediaController.repeatMode = Player.REPEAT_MODE_OFF
                userPreferences.setRepeat(Player.REPEAT_MODE_OFF)
            }
            if (current + 1 < mediaController.mediaItemCount) {
                mediaController.removeMediaItems(current + 1, mediaController.mediaItemCount)
            }
            // In shuffle mode earlier rows can still come next, so the radio replaces them too.
            if (mediaController.shuffleModeEnabled && current > 0) mediaController.removeMediaItems(0, current)
            val item = mediaController.currentMediaItem
            if (item?.isFromArtistQueue == true) {
                val extras = Bundle().apply {
                    item.mediaMetadata.extras?.let(::putAll)
                    remove(ARTIST_QUEUE_EXTRA)
                }
                val metadata = item.mediaMetadata.buildUpon().setExtras(extras).build()
                mediaController.replaceMediaItem(
                    mediaController.currentMediaItemIndex,
                    item.buildUpon().setMediaMetadata(metadata).build(),
                )
            }
            mediaController.play()
        }
    }

    fun setAutoplay(enabled: Boolean) {
        scope.launch { userPreferences.setAutoplay(enabled) }
    }

    fun addToQueue(track: Track) {
        withController { mediaController ->
            registerTracks(listOf(track))
            mediaController.addMediaItem(track.toMediaItem())
        }
    }

    /** Queue stable descriptors immediately; Media3 resolves each song when it actually loads. */
    private fun setQueueInternal(
        mediaController: MediaController,
        tracks: List<Track>,
        startIndex: Int,
        origin: PlaySource? = null,
        artistQueue: Boolean = false,
    ) {
        _state.update { it.copy(errorMessage = null, source = origin) }
        val selected = tracks[startIndex.coerceIn(tracks.indices)]
        val queue = tracks.distinctForQueue(selected)
        val index = queue.indexOfFirst { it.id == selected.id }
        registerTracks(queue)
        mediaController.setMediaItems(queue.map { it.toMediaItem(artistQueue) }, index, 0L)
        mediaController.prepare()
        mediaController.play()
    }

    private fun registerTracks(tracks: List<Track>) = registry.register(tracks)

    private fun rememberRecent(track: Track) {
        scope.launch { userPreferences.addRecentTrack(RecentTrack.from(track)) }
    }

    fun introPosition(id: String): Long? {
        val player = controller ?: return null
        if (player.currentMediaItem?.mediaId != id || !player.isCurrentMediaItemSeekable) return null
        return player.currentPosition.takeIf { shouldStartAtMark(it, player.duration, 0L) }
    }

    fun playPause() {
        val mediaController = controller ?: return
        when {
            state.value.isRecovering -> mediaController.playWhenReady = !mediaController.playWhenReady
            mediaController.playbackState == Player.STATE_IDLE -> {
                recovery.state.value = null
                mediaController.prepare()
                mediaController.play()
            }
            mediaController.playbackState == Player.STATE_ENDED -> {
                mediaController.seekToDefaultPosition()
                mediaController.play()
            }
            mediaController.playWhenReady -> mediaController.pause()
            else -> mediaController.play()
        }
    }

    suspend fun uploadCloudAudio(trackId: String, uri: Uri) {
        val owner = cloudPlayback.signedInUser() ?: throw java.io.IOException("Inicia sesión para usar tu biblioteca en la nube")
        cloudPlayback.upload(owner, trackId, context.contentResolver, uri)
        val mediaController = controller ?: return
        val current = mediaController.currentMediaItem ?: return
        val track = registry[trackId] ?: return
        if (current.mediaId != trackId || cloudPlayback.signedInUser() != owner) return
        val cloudTrack = track.copy(localUri = null)
        val index = mediaController.currentMediaItemIndex
        registerTracks(listOf(cloudTrack))
        recovery.state.value = null
        mediaController.stop()
        mediaController.replaceMediaItem(index, cloudTrack.toMediaItem(artistQueue = current.isFromArtistQueue))
        mediaController.seekTo(index, 0L)
        mediaController.prepare()
        mediaController.play()
    }

    suspend fun clearListeningHistory() {
        userPreferences.clearListeningHistory()
        try {
            cloudPlayback.clearHistory()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            android.widget.Toast.makeText(context, "No se pudo borrar el historial de la nube. Inténtalo de nuevo.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun playAt(index: Int) {
        val mediaController = controller ?: return
        if (index in 0 until mediaController.mediaItemCount) {
            mediaController.seekTo(index, 0L)
            if (mediaController.playbackState == Player.STATE_IDLE) mediaController.prepare()
            mediaController.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val mediaController = controller ?: return
        if (index in 0 until mediaController.mediaItemCount) {
            mediaController.removeMediaItem(index)
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val mediaController = controller ?: return
        val indices = 0 until mediaController.mediaItemCount
        if (from in indices && to in indices && from != to) mediaController.moveMediaItem(from, to)
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite() || speed !in 0.5f..2f) return
        controller?.setPlaybackSpeed(speed)
        scope.launch { userPreferences.setPlaybackSpeed(speed) }
    }

    fun setShuffle(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
        scope.launch { userPreferences.setShuffle(enabled) }
    }

    fun toggleRepeat() {
        val mediaController = controller ?: return
        val next = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mediaController.repeatMode = next
        scope.launch { userPreferences.setRepeat(next) }
    }

    fun release() {
        positionJob?.cancel()
        positionJob = null
        val mediaController = controller
        controller = null
        sessionRestoreJob?.cancel()
        sessionRestoreJob = null
        if (mediaController != null) connecting = false
        mediaController?.removeListener(listener)
        mediaController?.release()
    }

    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                controller?.let { player ->
                    syncPosition(player)
                    val saved = savedQueue
                    if (player.isPlaying && saved != null &&
                        player.currentPosition - saved.positionMs >= SAVE_POSITION_INTERVAL_MS
                    ) {
                        persistQueue(player)
                    }
                }
                delay(POSITION_INTERVAL_MS)
            }
        }
    }

    private suspend fun restorePersistedSession(mediaController: MediaController) {
        val shuffle = userPreferences.shuffleEnabled.first()
        val repeat = userPreferences.repeatMode.first()
        val speed = userPreferences.playbackSpeed.first().coerceIn(0.5f, 2f)
        mediaController.shuffleModeEnabled = shuffle
        mediaController.repeatMode = repeat
        mediaController.setPlaybackSpeed(speed)
        restorePersistedQueue(mediaController)
    }

    private fun syncState(player: Player) {
        val mediaItem = player.currentMediaItem
        val metadata = mediaItem?.mediaMetadata
        val status = recovery.state.value?.takeIf { it.trackId == mediaItem?.mediaId }
        val recovering = status != null && status.failure == null
        _state.update {
            it.copy(
                mediaId = mediaItem?.mediaId,
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                artworkUrl = metadata?.artworkUri?.toString(),
                currentTrack = mediaItem?.mediaId?.let { id -> registry[id] },
                errorMessage = status?.failure,
                isPlaying = player.isPlaying,
                isBuffering = recovering || player.playbackState == Player.STATE_BUFFERING,
                isRecovering = recovering,
                playWhenReady = player.playWhenReady,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.toUsableDuration(),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                playbackSpeed = player.playbackParameters.speed,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode.toRepeatMode(),
                hasNext = player.hasNextMediaItem() || player.canContinueWithRadio(autoplay),
                hasPrevious = player.hasPreviousMediaItem(),
                queue = buildQueue(player),
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                nextQueueIndex = player.nextMediaItemIndex.takeIf { it in 0 until player.mediaItemCount },
            )
        }
    }

    private fun buildQueue(player: Player): List<QueueItem> = buildList {
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            add(
                QueueItem(
                    mediaId = item.mediaId,
                    title = metadata.title?.toString(),
                    artist = metadata.artist?.toString(),
                    artworkUrl = metadata.artworkUri?.toString(),
                ),
            )
        }
    }

    private fun persistQueue(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) {
            if (savedQueue != null) {
                savedQueue = null
                scope.launch { userPreferences.setLastQueue(null) }
            }
            return
        }

        val items = ArrayList<PersistedTrack>(count)
        val persistedIndices = IntArray(count) { C.INDEX_UNSET }
        var selectedIndex = 0
        for (index in 0 until count) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            val known = registry[item.mediaId]
            // Songs appended by the service may reach this controller without their URI.
            val uri = item.localConfiguration?.uri?.toString()
                ?: known?.let { it.localUri?.takeIf(String::isNotBlank) ?: PlaybackRequest.encode(it) }
                ?: continue
            if (index == player.currentMediaItemIndex) selectedIndex = items.size
            persistedIndices[index] = items.size
            items += PersistedTrack(
                id = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                uri = uri,
                artwork = metadata.artworkUri?.toString(),
                track = known ?: PlaybackRequest.decode(uri),
                artistQueue = item.isFromArtistQueue,
            )
        }
        if (items.isEmpty()) return

        val snapshot = PersistedQueue(
            items = items,
            index = selectedIndex,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            shuffleOrder = if (player.shuffleModeEnabled) {
                player.currentTimeline.shuffledMediaIndices()
                    .mapNotNull { persistedIndices.getOrNull(it)?.takeIf { index -> index != C.INDEX_UNSET } }
                    .takeIf { it.size == items.size }
            } else null,
        )
        if (snapshot == savedQueue) return
        savedQueue = snapshot
        scope.launch { userPreferences.setLastQueue(json.encodeToString(snapshot)) }
    }

    private suspend fun restorePersistedQueue(mediaController: MediaController) {
        if (mediaController.mediaItemCount > 0 || pendingActions.firstOrNull()?.replacesQueue == true) return
        val raw = userPreferences.lastQueue.first()
        if (raw.isNullOrBlank() || pendingActions.firstOrNull()?.replacesQueue == true) return
        val persisted = runCatching { json.decodeFromString(PersistedQueue.serializer(), raw) }.getOrNull() ?: return
        if (persisted.items.isEmpty() || mediaController.mediaItemCount > 0) return

        val restored = persisted.items.map { row ->
            row.track ?: PlaybackRequest.decode(row.uri) ?: PlaybackRequest.restoreLegacy(
                row.id, row.title, row.artist, row.uri, row.artwork,
            )
        }
        // Restore positions rather than track IDs: a listener can queue the same song twice.
        val startIndex = persisted.index.coerceIn(restored.indices)
        val items = restored.mapIndexed { index, track ->
            val row = persisted.items[index]
            val item = track.toMediaItem(artistQueue = row.artistQueue)
            if (row.uri == track.localUri && row.uri.startsWith("content:")) item.buildUpon().setUri(row.uri).build()
            else item
        }.toMutableList()
        if (mediaController.shuffleModeEnabled) {
            val restoredOrder = persisted.shuffleOrder
            if (restoredOrder != null) {
                val first = items.first()
                val metadata = first.mediaMetadata.buildUpon().setExtras(
                    Bundle().apply {
                        first.mediaMetadata.extras?.let(::putAll)
                        putIntArray(SHUFFLE_ORDER_EXTRA, restoredOrder.toIntArray())
                    },
                ).build()
                items[0] = first.buildUpon().setMediaMetadata(metadata).build()
            }
        }
        savedQueue = persisted
        registerTracks(restored)
        mediaController.setMediaItems(items, startIndex, persisted.positionMs.coerceAtLeast(0L))
        mediaController.pause()
        mediaController.prepare()
    }

    private fun syncPosition(player: Player) {
        val status = recovery.state.value?.takeIf { it.trackId == player.currentMediaItem?.mediaId }
        val recovering = status != null && status.failure == null
        _state.update {
            it.copy(
                errorMessage = status?.failure,
                isPlaying = player.isPlaying,
                isBuffering = recovering || player.playbackState == Player.STATE_BUFFERING,
                isRecovering = recovering,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.toUsableDuration(),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            )
        }
    }

    private fun Long.toUsableDuration(): Long =
        if (this == C.TIME_UNSET || this < 0L) 0L else this

    private companion object {
        const val TAG = "BeatlyPlayer"
        const val SAME_ARTIST_AT_ONCE = 10
        const val POSITION_INTERVAL_MS = 500L
        const val SAVE_POSITION_INTERVAL_MS = 5_000L
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

@Serializable
internal data class PersistedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val artwork: String? = null,
    val track: Track? = null,
    val artistQueue: Boolean = false,
)

@Serializable
internal data class PersistedQueue(
    val items: List<PersistedTrack>,
    val index: Int,
    val positionMs: Long = 0L,
    val shuffleOrder: List<Int>? = null,
)
