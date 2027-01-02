package com.beatly.app.core.player

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.recommendation.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Autoplay: when the queue is about to run out, appends songs similar to what is playing. Lives in
 * the playback service so it keeps working with the screen off. Also feeds the taste profile.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RadioController(
    private val player: Player,
    private val scope: CoroutineScope,
    private val engine: RecommendationEngine,
    private val preferences: UserPreferences,
    private val registry: TrackRegistry,
) : Player.Listener {

    private var job: Job? = null
    private var emptyFor: String? = null
    private var waitingAt: Any? = null
    private var queueGeneration = 0L
    private var emptyRetries = 0

    /** True while autoplay is on: "next" may then wait for the radio instead of being unavailable. */
    @Volatile
    var autoplayOn = true
        private set

    /** "Next" at the end of the queue: fetch similar songs right now and jump to the first one. */
    fun skipToNext() {
        waitingAt = currentWindow() ?: return
        emptyFor = null
        emptyRetries = 0
        extendIfNeeded(force = true)
    }

    /** Songs this radio queued, and the last song the listener picked, which steers it. */
    private val addedByRadio = HashSet<String>()
    private var anchor: Track? = null

    init {
        scope.launch {
            preferences.autoplayEnabled.collect { enabled ->
                autoplayOn = enabled
                if (enabled) {
                    extendIfNeeded()
                } else {
                    waitingAt = null
                    job?.cancel()
                    job = null
                }
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            queueGeneration++
            addedByRadio.clear()
            anchor = null
            emptyFor = null
            emptyRetries = 0
        }
        if (waitingAt != currentWindow()) waitingAt = null
        extendIfNeeded()
    }

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) extendIfNeeded()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady) waitingAt = null
        extendIfNeeded()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        if (repeatMode != Player.REPEAT_MODE_OFF) waitingAt = null
        extendIfNeeded()
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = extendIfNeeded()

    private fun currentWindow(): Any? {
        val timeline = player.currentTimeline
        val index = player.currentMediaItemIndex
        return if (index in 0 until timeline.windowCount) timeline.getWindow(index, Timeline.Window()).uid else null
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_ENDED) return
        // The last song finished: learn from it and continue with the radio.
        player.currentMediaItem?.let { learn(it, 1.0) }
        emptyFor = null
        extendIfNeeded()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val old = oldPosition.mediaItem ?: return
        if (old.mediaId == newPosition.mediaItem?.mediaId) return
        when (reason) {
            Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> learn(old, 1.0)
            Player.DISCONTINUITY_REASON_SEEK -> {
                val seconds = trackOf(old)?.durationSeconds?.takeIf { it > 0 } ?: return
                learn(old, (oldPosition.positionMs / (seconds * 1000.0)).coerceIn(0.0, 1.0))
            }
        }
    }

    private fun learn(item: MediaItem, listened: Double) {
        val track = trackOf(item) ?: return
        scope.launch { networkResult { engine.recordPlay(track, listened) } }
    }

    private fun trackOf(item: MediaItem): Track? =
        registry[item.mediaId] ?: item.localConfiguration?.uri?.toString()?.let(PlaybackRequest::decode)

    private fun extendIfNeeded(force: Boolean = false) {
        if (job?.isActive == true || (!force && !needsMore())) return
        job = scope.launch {
            if (!preferences.autoplayEnabled.first()) return@launch
            if (!force && !needsMore()) return@launch
            val current = player.currentMediaItem ?: return@launch
            val requestedGeneration = queueGeneration
            val key = current.mediaId + "#" + player.mediaItemCount
            if (key == emptyFor) return@launch

            val timeline = player.currentTimeline
            val shuffle = player.shuffleModeEnabled
            val history = generateSequence(player.currentMediaItemIndex) { index ->
                timeline.getPreviousWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
                    .takeUnless { it == C.INDEX_UNSET }
            }.map { timeline.getWindow(it, Timeline.Window()).mediaItem }
            val seeds = history.take(3).mapNotNull(::trackOf).toList().asReversed()
            if (seeds.isEmpty()) return@launch
            val queued = (0 until player.mediaItemCount).mapNotNull { trackOf(player.getMediaItemAt(it)) }
            val heard = preferences.recentTracks.first().map { it.toTrack() }

            history.firstOrNull { it.mediaId !in addedByRadio }
                ?.let(::trackOf)?.let { anchor = it }
            val chosen = anchor

            // The very first batch of a new radio is the quick one, so the queue fills at once.
            val quick = addedByRadio.isEmpty()
            val next = withTimeoutOrNull(TIMEOUT_MS) {
                networkResult {
                    if (quick) engine.recommend(seeds, queued + heard, count = QUICK_COUNT, anchor = chosen, fast = true)
                    else engine.recommend(seeds, queued + heard, anchor = chosen)
                }
            }.orEmpty()

            if (requestedGeneration != queueGeneration) {
                job = null
                extendIfNeeded()
                return@launch
            }
            if (!player.canContinueWithRadio(autoplayOn)) return@launch
            val currentBeforeAppend = currentWindow()
            val waiting = waitingAt != null && waitingAt == currentBeforeAppend
            if (!needsMore() && !waiting) return@launch
            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            val known = items.mapTo(mutableSetOf()) { it.mediaId }
            val recordings = (items.mapNotNull(::trackOf) + heard).mapTo(mutableSetOf(), Track::queueRecordingKey)
            val fresh = next.filter { it.id !in known && it.queueRecordingKey() !in recordings }.distinctForQueue()

            if (fresh.isEmpty()) {
                emptyFor = key
                Log.d(TAG, "Sin recomendaciones por ahora")
                // Often just a bad moment of the connection: try again a few times before giving up.
                if (emptyRetries++ < MAX_EMPTY_RETRIES) {
                    delay(RETRY_DELAY_MS)
                    emptyFor = null
                    job = null
                    extendIfNeeded(force = waitingAt != null && waitingAt == currentWindow())
                } else {
                    waitingAt = null
                }
                return@launch
            }
            emptyRetries = 0
            registry.register(fresh)
            addedByRadio.addAll(fresh.map { it.id })
            val ended = player.playbackState == Player.STATE_ENDED && player.playWhenReady
            waitingAt = null
            player.addMediaItems(fresh.map { it.toMediaItem() })
            if ((waiting || ended) && currentWindow() == currentBeforeAppend && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
            trimPlayed()
        }
    }

    private fun needsMore(): Boolean {
        if (!player.canContinueWithRadio(autoplayOn)) return false
        // Do not spend data on a restored queue that is still paused.
        if (!player.playWhenReady) return false
        if (player.currentMediaItem?.isFromArtistQueue == true) {
            return player.playbackState == Player.STATE_ENDED && !player.hasNextMediaItem()
        }
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        var upcoming = 0
        while (upcoming <= LOW_WATER) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            upcoming++
        }
        return upcoming <= LOW_WATER
    }

    /** An endless radio must not grow the queue forever. */
    private fun trimPlayed() {
        val excess = player.currentMediaItemIndex - KEEP_PLAYED
        if (excess > 0 && !player.shuffleModeEnabled) player.removeMediaItems(0, excess)
    }

    private companion object {
        const val TAG = "BeatlyRadio"
        const val LOW_WATER = 2
        const val MAX_EMPTY_RETRIES = 3
        const val RETRY_DELAY_MS = 4_000L
        const val QUICK_COUNT = 10
        const val KEEP_PLAYED = 50
        const val TIMEOUT_MS = 45_000L
    }
}
