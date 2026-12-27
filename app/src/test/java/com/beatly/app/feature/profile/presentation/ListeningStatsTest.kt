package com.beatly.app.feature.profile.presentation

import com.beatly.app.core.data.preferences.RecentTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningStatsTest {
    private fun track(id: String, artist: String, plays: Int) =
        RecentTrack(id, id, artist, "", "", playCount = plays)

    @Test fun emptyHistoryHasNoRanking() {
        assertEquals(ListeningStats(), listeningSummary(emptyList()))
    }

    @Test fun totalsIncludeUnknownArtistsButRankingListsAllNamedArtists() {
        val summary = listeningSummary(listOf(
            track("1", "Avicii", 4), track("2", "Alesso", 6), track("3", "Avicii ", 3),
            track("4", " ", 12), track("5", "Morat", 2), track("6", "New West", 1),
        ))
        assertEquals(6, summary.songs)
        assertEquals(28L, summary.plays)
        assertEquals(listOf(ArtistPlays("Avicii", 7), ArtistPlays("Alesso", 6), ArtistPlays("Morat", 2), ArtistPlays("New West", 1)), summary.artists)
    }

    @Test fun zeroCountsNeverBecomeChartDenominators() {
        assertEquals(emptyList<ArtistPlays>(), listeningSummary(listOf(track("1", "Avicii", 0))).artists)
    }

    @Test fun filtersApplyBeforeRanking() {
        val tracks = listOf(track("1","A",1), track("2","B",5), track("3","A",3))
        assertEquals(listOf("3","1"), activityTracks(tracks, ActivityFilter.LIKED, setOf("1","3")).map { it.id })
        assertEquals(listOf("2","3"), activityTracks(tracks, ActivityFilter.REPEATED, emptySet()).map { it.id })
        assertEquals(listeningGroups(tracks, Ranking.ARTISTS).first().title, "B")
    }

    @Test fun albumRankingSeparatesSameTitleByArtistAndSkipsMissingAlbums() {
        val tracks = listOf(track("1","A",2), track("2","B",3), track("3","A",4)).map { it.copy(album = "Live") }
        val groups = listeningGroups(tracks + track("4","C",10), Ranking.ALBUMS)
        assertEquals(listOf(6L,3L), groups.map { it.plays })
        assertEquals(listOf("1","3"), groups.first().tracks.map { it.id })
    }
}
