package com.beatly.app.core.data.repository

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.LikedRecordings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LikedRecordingsTest {
    private val saved = Track("deezer:123", "Noche Clara", "Sol Azul", "", TrackSource.DEEZER, durationSeconds = 190)
    private val otherSource = saved.copy(
        id = "video:abc", title = "Sol Azul - Noche Clara (Official Video)", artist = "Sol Azul - Topic",
        source = TrackSource.INVIDIOUS, durationSeconds = 192,
    )

    @Test fun sameRecordingFromAnotherProviderUsesTheExistingFavorite() {
        val favorites = LikedRecordings(listOf(saved))
        assertTrue(otherSource in favorites)
        assertEquals(listOf(saved.id), favorites.idsFor(otherSource))
    }

    @Test fun recordingsWithDifferentVersionsOrArtistsStaySeparate() {
        val favorites = LikedRecordings(listOf(saved))
        assertFalse(otherSource.copy(title = "Noche Clara | En vivo") in favorites)
        assertFalse(otherSource.copy(artist = "Sol Verde") in favorites)
        assertFalse(otherSource.copy(durationSeconds = 30) in favorites)
    }
}
