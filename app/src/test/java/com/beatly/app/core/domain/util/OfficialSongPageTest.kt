package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfficialSongPageTest {
    private val track = Track("deezer:42", "El Cielo Está Nublado", "Alicia Delgado", "", TrackSource.DEEZER)

    @Test fun usesTheOriginalCatalogId() {
        assertEquals("https://www.deezer.com/track/42", OfficialSongPage.forTrack(track)?.url)
    }

    @Test fun searchesByBothTitleAndArtistWhenThereIsNoExactPage() {
        val page = OfficialSongPage.forTrack(track.copy(id = "deezer:42/invalid"))
        assertEquals("https://music.youtube.com/search?q=El+Cielo+Est%C3%A1+Nublado+Alicia+Delgado", page?.url)
        assertNull(OfficialSongPage.forTrack(track.copy(id = "other:1", artist = "")))
    }
}
