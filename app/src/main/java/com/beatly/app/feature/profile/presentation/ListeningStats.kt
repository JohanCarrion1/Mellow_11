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
    return ListeningStats(history.size, history.sumOf { it.playCount.toLong() }, artists)
}

internal enum class ActivityFilter(val label: String) {
    ALL("Todas"), LIKED("Me gusta"), REPEATED("Repetidas"),
}

internal enum class Ranking(val label: String) {
    TRACKS("Canciones"), ARTISTS("Artistas"), ALBUMS("Álbumes"), RECENT("Recientes"),
}

internal fun activityTracks(history: List<RecentTrack>, filter: ActivityFilter, likes: Set<String>) =
    history.filter {
        when (filter) {
            ActivityFilter.ALL -> true
            ActivityFilter.LIKED -> it.id in likes
            ActivityFilter.REPEATED -> it.playCount > 1
        }
    }.sortedByDescending { it.playCount }

internal data class ListeningGroup(val title: String, val artist: String?, val tracks: List<RecentTrack>) {
    val plays = tracks.sumOf { it.playCount.toLong() }
}

internal fun listeningGroups(tracks: List<RecentTrack>, ranking: Ranking): List<ListeningGroup> {
    if (ranking != Ranking.ARTISTS && ranking != Ranking.ALBUMS) return emptyList()
    val albums = ranking == Ranking.ALBUMS
    return tracks.groupBy {
        if (albums) it.album.orEmpty().trim() to it.artist.trim() else it.artist.trim() to null
    }.filterKeys { it.first.isNotBlank() }
        .map { (key, entries) -> ListeningGroup(key.first, key.second, entries) }
        .sortedByDescending { it.plays }
}
