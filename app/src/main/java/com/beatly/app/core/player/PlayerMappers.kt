package com.beatly.app.core.player

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.beatly.app.core.domain.model.Track

fun Track.toMediaItem(artistQueue: Boolean = false): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(displayArtist)
        .apply {
            artworkUrl?.takeIf { it.isNotBlank() }?.let { setArtworkUri(it.toUri()) }
            if (artistQueue) setExtras(Bundle().apply { putBoolean(ARTIST_QUEUE_EXTRA, true) })
        }
        .build()

    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(PlaybackRequest.encode(this))
        .setMediaMetadata(metadata)
        .build()
}

internal val MediaItem.isFromArtistQueue: Boolean
    get() = mediaMetadata.extras?.getBoolean(ARTIST_QUEUE_EXTRA) == true

internal const val ARTIST_QUEUE_EXTRA = "com.beatly.app.ARTIST_QUEUE"
