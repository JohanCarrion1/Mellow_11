package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import java.net.URLEncoder

/** A page the listener can open in the official service. Never a media URL. */
internal data class OfficialSongPage(val service: String, val url: String) {
    companion object {
        fun forTrack(track: Track): OfficialSongPage? {
            if (track.source == TrackSource.DEEZER && track.id.startsWith("deezer:")) {
                val id = track.id.removePrefix("deezer:")
                if (id.toLongOrNull()?.takeIf { it > 0 }?.toString() == id) {
                    return OfficialSongPage("Deezer", "https://www.deezer.com/track/$id")
                }
            }

            val title = track.title.trim()
            val artist = track.artist.trim()
            if (title.isEmpty() || artist.isEmpty()) return null
            val query = URLEncoder.encode("$title $artist", "UTF-8")
            return OfficialSongPage("YouTube Music", "https://music.youtube.com/search?q=$query")
        }
    }
}
