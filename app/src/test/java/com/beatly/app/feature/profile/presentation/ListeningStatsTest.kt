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

    @Test fun totalsIncludeUnknownArtistsButRankingOnlyListsThreeNamedArtists() {
        val summary = listeningSummary(listOf(
            track("1", "Avicii", 4), track("2", "Alesso", 6), track("3", "Avicii ", 3),
            track("4", " ", 12), track("5", "Morat", 2), track("6", "New West", 1),
        ))
        assertEquals(6, summary.songs)
        assertEquals(28L, summary.plays)
        assertEquals(listOf(ArtistPlays("Avicii", 7), ArtistPlays("Alesso", 6), ArtistPlays("Morat", 2)), summary.artists)
    }

    @Test fun zeroCountsNeverBecomeChartDenominators() {
        assertEquals(emptyList<ArtistPlays>(), listeningSummary(listOf(track("1", "Avicii", 0))).artists)
    }
}
