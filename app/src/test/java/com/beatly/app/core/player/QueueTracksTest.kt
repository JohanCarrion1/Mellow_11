package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueTracksTest {
    @Test
    fun oneRecordingFromTwoSourcesIsQueuedOnceAndDifferentVersionsSurvive() {
        val original = track("deezer:1", "Song")
        val otherSource = track("youtube:1", "Artist - Song (Video Oficial)").copy(artist = "Artist - Topic", source = TrackSource.INVIDIOUS)
        val live = track("deezer:2", "Song (Live)")
        val next = track("deezer:3", "Next")

        assertEquals(listOf(original, live, next), listOf(original, live, otherSource, next).distinctForQueue())
        assertEquals(listOf(live, otherSource, next),
            listOf(original, live, otherSource, next).distinctForQueue(otherSource))
    }

    private fun track(id: String, title: String) = Track(id, title, "Artist", "", TrackSource.DEEZER)
}
