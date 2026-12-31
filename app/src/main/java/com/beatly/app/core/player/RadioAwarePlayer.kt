package com.beatly.app.core.player

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline

/** Shares ExoPlayer's queue order across the app, notification and lock screen. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class RadioAwarePlayer(
    private val player: Player,
    private val updateShuffleOrder: (PlaybackShuffleOrder) -> Unit,
    private val radio: () -> RadioController?,
) : ForwardingPlayer(player) {

    private val visited = LinkedHashSet<String>()
    private var repeatBoundary: RepeatBoundary? = null

    private data class RepeatBoundary(
        val finished: PlaybackShuffleOrder,
        val plan: PlaybackShuffleOrder.NextRound,
        val lastUid: Any,
        val nextUid: Any,
    )

    init {
        updateShuffleOrder(PlaybackShuffleOrder.EMPTY)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let { visited.add(it.mediaId) }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                    )
                ) updateRepeatBoundary()
            }
        })
    }

    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled && !player.shuffleModeEnabled && player.mediaItemCount > 0) {
            val indices = (0 until player.mediaItemCount).associateBy { player.getMediaItemAt(it).mediaId }
            val played = visited.mapNotNull(indices::get)
            updateShuffleOrder(PlaybackShuffleOrder.startAt(player.mediaItemCount, player.currentMediaItemIndex, played))
        }
        player.shuffleModeEnabled = shuffleModeEnabled
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        repeatBoundary = null
        visited.clear()
        val first = mediaItems.firstOrNull()
        val extras = first?.mediaMetadata?.extras
        val saved = extras?.getIntArray(SHUFFLE_ORDER_EXTRA)?.toList()
        val restored = PlaybackShuffleOrder.restore(saved, mediaItems.size)
        val items = if (first != null && extras != null && saved != null) {
            val clean = Bundle(extras).apply { remove(SHUFFLE_ORDER_EXTRA) }
            val item = first.buildUpon().setMediaMetadata(first.mediaMetadata.buildUpon().setExtras(clean).build()).build()
            listOf(item) + mediaItems.drop(1)
        } else {
            mediaItems
        }

        player.setMediaItems(items, startIndex, startPositionMs)
        if (items.isEmpty()) return
        val current = player.currentMediaItemIndex
        if (restored != null && saved != null) {
            updateShuffleOrder(restored)
            visited.clear()
            saved.takeWhile { it != current }.forEach { visited.add(items[it].mediaId) }
        } else if (player.shuffleModeEnabled) {
            updateShuffleOrder(PlaybackShuffleOrder.startAt(items.size, current))
        }
        items.getOrNull(current)?.let { visited.add(it.mediaId) }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        if (resetPosition) {
            setMediaItems(mediaItems, 0, C.TIME_UNSET)
        } else {
            setMediaItems(mediaItems, C.INDEX_UNSET, C.TIME_UNSET)
        }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>) = setMediaItems(mediaItems, true)

    override fun clearMediaItems() {
        repeatBoundary = null
        visited.clear()
        player.clearMediaItems()
    }

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
        val current = player.currentMediaItemIndex
        val playNext = player.shuffleModeEnabled && player.mediaItemCount > 0 && index == current + 1
        player.addMediaItems(index, mediaItems)
        if (playNext && mediaItems.isNotEmpty()) {
            val order = PlaybackShuffleOrder.restore(player.currentTimeline.shuffledMediaIndices(), player.mediaItemCount)
            order?.let { updateShuffleOrder(it.moveAfter(current, index until index + mediaItems.size)) }
        }
    }

    private fun canAdvanceLater(): Boolean = player.canContinueWithRadio(radio()?.autoplayOn == true)

    override fun getAvailableCommands(): Player.Commands {
        val commands = super.getAvailableCommands()
        if (!canAdvanceLater()) return commands
        return commands.buildUpon()
            .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun hasNextMediaItem(): Boolean = player.hasNextMediaItem() || canAdvanceLater()

    override fun seekToNext() = seekToNextMediaItem()

    override fun seekToNextMediaItem() {
        if (!player.hasNextMediaItem()) {
            if (canAdvanceLater()) radio()?.skipToNext()
            return
        }
        player.seekToNextMediaItem()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    override fun seekToPreviousMediaItem() {
        if (!player.hasPreviousMediaItem()) return
        val boundary = repeatBoundary
        val current = player.currentMediaItemIndex
        if (boundary != null && current == boundary.finished.getLastIndex()) {
            player.seekTo(boundary.finished.getPreviousIndex(current), C.TIME_UNSET)
        } else {
            player.seekToPreviousMediaItem()
        }
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    override fun seekToPrevious() {
        if (player.currentPosition > RESTART_AFTER_MS || !player.hasPreviousMediaItem()) {
            player.seekTo(0L)
        } else {
            seekToPreviousMediaItem()
        }
    }

    private fun updateRepeatBoundary() {
        val repeats = player.shuffleModeEnabled && player.repeatMode == Player.REPEAT_MODE_ALL
        val boundary = repeatBoundary
        if (!repeats && boundary == null) return
        val timeline = player.currentTimeline
        val current = player.currentMediaItemIndex
        val indices = timeline.shuffledMediaIndices()
        val currentUid = timeline.uidAt(current)

        if (boundary != null) {
            val boundaryStillApplies = boundary.plan.atBoundary.matches(indices) &&
                timeline.uidAt(boundary.finished.getLastIndex()) == boundary.lastUid &&
                timeline.uidAt(boundary.plan.next.getFirstIndex()) == boundary.nextUid
            if (boundaryStillApplies && repeats && currentUid == boundary.lastUid) return
            repeatBoundary = null
            if (boundaryStillApplies) {
                if (repeats && currentUid == boundary.nextUid) {
                    visited.clear()
                    player.currentMediaItem?.let { visited.add(it.mediaId) }
                    updateShuffleOrder(boundary.plan.next)
                } else {
                    updateShuffleOrder(boundary.finished)
                }
                return
            }
        }

        if (!repeats || currentUid == null || current != indices.lastOrNull()) return
        val finished = PlaybackShuffleOrder.restore(indices, timeline.windowCount) ?: return
        val plan = finished.planNextRound() ?: return
        val nextUid = timeline.uidAt(plan.next.getFirstIndex()) ?: return
        repeatBoundary = RepeatBoundary(finished, plan, currentUid, nextUid)
        updateShuffleOrder(plan.atBoundary)
    }

    private fun Timeline.uidAt(index: Int): Any? =
        if (index in 0 until windowCount) getWindow(index, Timeline.Window()).uid else null

    private companion object {
        const val RESTART_AFTER_MS = 3_000L
    }
}

internal fun Player.canContinueWithRadio(autoplay: Boolean): Boolean =
    autoplay && mediaItemCount > 0 && repeatMode == Player.REPEAT_MODE_OFF
