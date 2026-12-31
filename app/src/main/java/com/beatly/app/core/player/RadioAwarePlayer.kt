package com.beatly.app.core.player

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/** Shares ExoPlayer's queue order across the app, notification and lock screen. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class RadioAwarePlayer(
    private val player: Player,
    private val updateShuffleOrder: (PlaybackShuffleOrder) -> Unit,
    private val radio: () -> RadioController?,
) : ForwardingPlayer(player) {

    private val visited = LinkedHashSet<String>()

    init {
        updateShuffleOrder(PlaybackShuffleOrder.EMPTY)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.let { visited.add(it.mediaId) }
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
        player.seekToPreviousMediaItem()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    override fun seekToPrevious() {
        if (player.currentPosition > RESTART_AFTER_MS || !player.hasPreviousMediaItem()) {
            player.seekTo(0L)
        } else {
            seekToPreviousMediaItem()
        }
    }

    private companion object {
        const val RESTART_AFTER_MS = 3_000L
    }
}

internal fun Player.canContinueWithRadio(autoplay: Boolean): Boolean =
    autoplay && mediaItemCount > 0 && repeatMode == Player.REPEAT_MODE_OFF
