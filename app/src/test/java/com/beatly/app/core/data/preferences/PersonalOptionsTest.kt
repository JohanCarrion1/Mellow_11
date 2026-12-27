package com.beatly.app.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalOptionsTest {
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
    private val prefs = UserPreferences(store)
    private val song = RecentTrack("1", "One", "Artist", "", "")

    @Test fun pauseStopsHistoryAndRecentsWithoutErasingOlderEntries() = runBlocking {
        prefs.recordListen(song, 1)
        prefs.setOption(PersonalOption.PAUSE_LISTENS, true)
        prefs.recordListen(song, 2)
        prefs.addRecentTrack(song)
        assertEquals(1, prefs.listeningHistory.first().single().playCount)
        assertEquals(0, prefs.recentTracks.first().size)
        prefs.setOption(PersonalOption.PAUSE_LISTENS, false)
        prefs.recordListen(song, 3)
        prefs.addRecentTrack(song)
        assertEquals(2, prefs.listeningHistory.first().single().playCount)
        assertEquals(1, prefs.recentTracks.first().size)
        prefs.clearListeningHistory()
        assertEquals(0, prefs.recentTracks.first().size)
        assertEquals(0, prefs.listeningHistory.first().size)
    }

    @Test fun searchAndLayoutOptionsPersistIndependently() = runBlocking {
        prefs.addSearchQuery("first")
        prefs.setOption(PersonalOption.PAUSE_SEARCH, true)
        prefs.setOption(PersonalOption.GRID, true)
        val restored = UserPreferences(store)
        restored.addSearchQuery("second")
        assertEquals(listOf("first"), restored.recentSearches.first())
        restored.clearSearchHistory()
        assertEquals(emptyList<String>(), prefs.recentSearches.first())
        assertEquals(setOf(PersonalOption.GRID, PersonalOption.PAUSE_SEARCH), prefs.personalOptions.first())
    }

    @Test fun introMarksAreIndependentAndRemovable() = runBlocking {
        prefs.setIntroMark("first", 12_345L)
        prefs.setIntroMark("second", 8_100L)
        val restored = UserPreferences(store)
        assertEquals(12_345L, restored.introMarks.first()["first"])
        restored.setIntroMark("first", null)
        assertEquals(mapOf("second" to 8_100L), prefs.introMarks.first())
    }
}
