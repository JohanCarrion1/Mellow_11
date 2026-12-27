package com.beatly.app.feature.profile.presentation

import com.beatly.app.core.data.preferences.RecentTrack

data class ArtistPlays(val name: String, val count: Long)

data class ListeningStats(
    val songs: Int = 0,
    val plays: Long = 0,
    val artists: List<ArtistPlays> = emptyList(),
)

internal fun listeningSummary(history: List<RecentTrack>): ListeningStats {
    val artists = history.filter { it.artist.isNotBlank() && it.playCount > 0 }
        .groupBy { it.artist.trim() }
        .map { (name, tracks) -> ArtistPlays(name, tracks.sumOf { it.playCount.toLong() }) }
        .sortedByDescending { it.count }
        .take(3)
    return ListeningStats(history.size, history.sumOf { it.playCount.toLong() }, artists)
}
