package com.beatly.app.feature.search.presentation

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPaginationTest {
    private fun track(id: String) = Track(id, "Song $id", "Artist", "", TrackSource.DEEZER)

    @Test
    fun newCatalogSongsAllowMorePagesWhenTheOtherSourcesAreEmpty() {
        val first = track("1")
        val second = track("2")
        val state = SearchUiState(tracks = listOf(first), isLoadingMore = true, hasMoreCatalog = true)
        val next = state.nextPage(listOf(first, second), listOf(second), emptyList())

        assertEquals(listOf(first, second), next.tracks)
        assertEquals(2, next.page)
        assertTrue(next.hasMoreCatalog)
        assertFalse(next.hasMoreSources)
        assertFalse(next.isLoadingMore)
        assertFalse(next.endReached)
    }

    @Test
    fun repeatingTheSameResultsStopsPagination() {
        val first = track("1")
        val state = SearchUiState(tracks = listOf(first), hasMoreCatalog = true, hasMoreSources = true)
        val next = state.nextPage(listOf(first), listOf(first), listOf(first))

        assertTrue(next.endReached)
        assertFalse(next.hasMoreCatalog)
        assertFalse(next.hasMoreSources)
    }
}
