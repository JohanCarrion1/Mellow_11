package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface LikeRepository {
    fun observeLiked(): Flow<List<Track>>
    fun observeLikedIds(): Flow<Set<String>> = observeLiked().map { tracks -> tracks.mapTo(mutableSetOf(), Track::id) }
    suspend fun toggleLike(track: Track)
    suspend fun setLiked(track: Track, liked: Boolean)
}

internal class LikedRecordings(private val tracks: List<Track> = emptyList()) {
    private val ids = tracks.mapTo(hashSetOf(), Track::id)

    operator fun contains(track: Track): Boolean =
        track.id in ids || tracks.any { sameRecording(it, track) }

    fun idsFor(track: Track): List<String> =
        tracks.filter { it.id == track.id || sameRecording(it, track) }.map(Track::id)

    private fun sameRecording(saved: Track, candidate: Track): Boolean {
        if (saved.source == candidate.source) return false
        if (!TrackMatcher.durationMatches(saved.durationSeconds, candidate.durationSeconds)) return false
        val savedArtist = TrackMatcher.normalize(saved.artist)
        val offeredArtist = TrackMatcher.normalize(candidate.artist)
        if (savedArtist.isBlank() || savedArtist != offeredArtist &&
            !TrackMatcher.isOfficialUpload(saved.artist, candidate.artist) &&
            !TrackMatcher.isOfficialUpload(candidate.artist, saved.artist)
        ) return false
        return titleKey(saved) == titleKey(candidate) &&
            TrackMatcher.isMatch(saved.title, candidate.title, saved.artist, candidate.artist)
    }

    private fun titleKey(track: Track): String {
        val title = TrackMatcher.canonicalTitle(track.title)
        val separator = title.indexOf(" - ")
        val song = if (separator >= 0 && TrackMatcher.isOfficialUpload(track.artist, title.substring(0, separator))) {
            title.substring(separator + 3)
        } else title
        return TrackMatcher.normalize(song)
    }
}
