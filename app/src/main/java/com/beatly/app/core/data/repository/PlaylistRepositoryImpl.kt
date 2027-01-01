package com.beatly.app.core.data.repository

import androidx.room.withTransaction
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.local.BeatlyDatabase
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.PlaylistMembership
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistRepositoryImpl(
    private val database: BeatlyDatabase,
    private val auth: SupabaseAuth,
    private val likes: LikeRepository,
) : PlaylistRepository {
    private val trackDao = database.trackDao()
    private val playlistDao = database.playlistDao()

    override fun observePlaylists(): Flow<List<Playlist>> =
        auth.activeUser.flatMapLatest { userId ->
            playlistDao.observePlaylists(userId.orEmpty()).map { entities -> entities.map { it.toDomain() } }
                .onStart { emit(emptyList()) }
        }

    override fun observeMemberships(trackId: String): Flow<List<PlaylistMembership>> =
        auth.activeUser.flatMapLatest { userId -> playlistDao.observeMemberships(userId.orEmpty(), trackId) }

    override suspend fun updateMemberships(track: Track, playlists: Map<Long, Boolean>, liked: Boolean?) {
        val ownerId = auth.activeUser.value.orEmpty()
        database.withTransaction {
            for ((id, saved) in playlists) {
                if (saved) addTrackIfMissing(ownerId, id, track)
                else playlistDao.removeTrack(ownerId, id, track.id)
            }
            check(ownerId == auth.activeUser.value.orEmpty())
            liked?.let { likes.setLiked(track, it) }
            check(ownerId == auth.activeUser.value.orEmpty())
        }
    }

    override fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        auth.activeUser.flatMapLatest { userId ->
            playlistDao.observePlaylistTracks(userId.orEmpty(), playlistId)
                .map { entities -> entities.map { it.toDomain() } }.onStart { emit(emptyList()) }
        }

    override fun observeTrackCount(playlistId: Long): Flow<Int> =
        auth.activeUser.flatMapLatest { userId ->
            playlistDao.observeTrackCount(userId.orEmpty(), playlistId).onStart { emit(0) }
        }

    override suspend fun createPlaylist(name: String): Long =
        playlistDao.createPlaylist(auth.activeUser.value.orEmpty(), name.trim())

    override suspend fun importPlaylist(name: String, tracks: List<Track>): Long =
        importPlaylists(listOf(name to tracks)).single()

    override suspend fun importPlaylists(playlists: List<Pair<String, List<Track>>>): List<Long> =
        playlistDao.importPlaylists(auth.activeUser.value.orEmpty(), playlists.map { (name, tracks) ->
            name.trim() to tracks.distinctBy(Track::id).map { it.toEntity() }
        })

    override suspend fun deletePlaylist(playlistId: Long) =
        playlistDao.deletePlaylist(auth.activeUser.value.orEmpty(), playlistId)

    override suspend fun addTrack(playlistId: Long, track: Track) {
        val ownerId = auth.activeUser.value.orEmpty()
        database.withTransaction { addTrackIfMissing(ownerId, playlistId, track) }
    }

    private suspend fun addTrackIfMissing(ownerId: String, playlistId: Long, track: Track) {
        if (!playlistDao.ownsPlaylist(ownerId, playlistId) || playlistDao.containsTrack(playlistId, track.id)) return
        trackDao.upsert(track.toEntity())
        val nextPosition = playlistDao.maxPosition(playlistId) + 1
        playlistDao.insertPlaylistTrack(PlaylistTrackEntity(playlistId, track.id, nextPosition))
    }

    override suspend fun removeTrack(playlistId: Long, trackId: String) =
        playlistDao.removeTrack(auth.activeUser.value.orEmpty(), playlistId, trackId)
}
