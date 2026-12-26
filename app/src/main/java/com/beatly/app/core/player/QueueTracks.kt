package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.TrackMatcher

internal fun Track.queueRecordingKey(): String {
    val clean = TrackMatcher.canonicalTitle(title)
    val parts = clean.split(" - ", " – ", " — ", limit = 2)
    val song = if (parts.size == 2 && TrackMatcher.normalize(parts[0]) == TrackMatcher.normalize(artist)) {
        parts[1]
    } else {
        clean
    }
    return TrackMatcher.dedupeKey(song, artist).takeUnless { it == "|" } ?: id
}

/** Keep one copy of each recording, with priority given to the version the listener tapped. */
internal fun List<Track>.distinctForQueue(selected: Track? = null): List<Track> {
    val ids = HashSet<String>()
    val recordings = HashSet<String>()
    val selectedKey = selected?.queueRecordingKey()

    return filter { track ->
        val key = track.queueRecordingKey()
        if (selected != null && track !== selected && (track.id == selected.id || key == selectedKey)) {
            return@filter false
        }
        if (track.id in ids || key in recordings) return@filter false
        ids.add(track.id)
        recordings.add(key)
        true
    }
}
