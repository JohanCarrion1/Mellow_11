package com.beatly.app.core.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/** Only consume a mark on a fresh transition. A resume or manual rewind must stay put. */
internal class IntroStart : Player.Listener {
    private var pending: String? = null
    var marks: Map<String, Long>? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        pending = mediaItem?.mediaId
    }

    override fun onEvents(player: Player, events: Player.Events) = applyIfReady(player)

    fun applyIfReady(player: Player) {
        val id = pending ?: return
        val loaded = marks ?: return
        if (id != player.currentMediaItem?.mediaId || id !in loaded) {
            pending = null
            return
        }
        if (player.duration <= 0 || !player.isCurrentMediaItemSeekable) {
            if (player.playbackState == Player.STATE_READY) pending = null
            return
        }
        pending = null
        val start = loaded.getValue(id)
        if (shouldStartAtMark(start, player.duration, player.currentPosition)) player.seekTo(start)
    }
}

internal fun shouldStartAtMark(mark: Long, duration: Long, position: Long): Boolean =
    duration > 2_000 && mark in 1_000..(duration - 1_000) && position in 0L..100L
