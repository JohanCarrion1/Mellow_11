package com.beatly.app.core.domain.model

data class Playlist(
    val id: Long,
    val name: String,
    val createdAt: Long,
)

data class PlaylistMembership(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val artworkUrl: String?,
    val containsTrack: Boolean,
)

enum class DownloadType {
    INTERNAL,
    LOCAL,
}

enum class AutomaticDownload(val type: DownloadType?, val label: String) {
    OFF(null, "Desactivada"),
    INTERNAL(DownloadType.INTERNAL, "En la app"),
    LOCAL(DownloadType.LOCAL, "MP3 en Música"),
}

data class Download(
    val trackId: String,
    val type: DownloadType,
    val filePath: String,
    val localUri: String?,
    val downloadedAt: Long,
)
