package com.beatly.app.core.data.mapper

import com.beatly.app.core.data.remote.dto.DeezerTrackDto
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.util.ArtistFilter

internal fun DeezerTrackDto.toTrack(): Track? {
    val trackId = id ?: return null
    val performers = contributors.orEmpty().filter {
        val role = it.role?.trim().orEmpty().lowercase()
        role.isEmpty() || role in performerRoles
    }
    val names = (listOfNotNull(artist?.name) + performers.mapNotNull { it.name })
        .map(String::trim).filter(String::isNotEmpty).distinctBy(ArtistFilter::key)
    return Track(
        id = "deezer:$trackId",
        title = title?.takeIf(String::isNotBlank) ?: "Pista",
        artist = artist?.name.orEmpty(),
        audioUrl = preview?.takeIf(String::isNotBlank).orEmpty(),
        source = TrackSource.DEEZER,
        artworkUrl = album?.coverXl ?: album?.coverBig,
        durationSeconds = duration,
        album = album?.title,
        popularity = rank,
        previewOnly = true,
        artistId = artist?.id?.toString(),
        albumId = album?.id?.toString(),
        creditedArtistIds = performers.mapNotNullTo(mutableSetOf()) { it.id?.toString() },
        creditedArtistNames = names,
    )
}

private val performerRoles = setOf("main", "artist", "featured", "featuring", "performer", "vocals", "remixer")
