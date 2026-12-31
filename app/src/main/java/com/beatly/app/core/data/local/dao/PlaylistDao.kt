package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissingTracks(tracks: List<TrackEntity>)

    @Insert
    suspend fun insertPlaylistTracks(entries: List<PlaylistTrackEntity>)

    @Query("SELECT COALESCE(MAX(createdAt), 0) FROM playlists WHERE ownerId = :ownerId")
    suspend fun latestCreationTime(ownerId: String): Long

    @Transaction
    suspend fun createPlaylist(ownerId: String, name: String): Long =
        insertPlaylist(PlaylistEntity(name = name, ownerId = ownerId,
            createdAt = maxOf(System.currentTimeMillis(), latestCreationTime(ownerId) + 1)))

    @Transaction
    suspend fun importPlaylists(ownerId: String, playlists: List<Pair<String, List<TrackEntity>>>): List<Long> =
        playlists.map { (name, tracks) ->
            val id = createPlaylist(ownerId, name)
            insertMissingTracks(tracks)
            insertPlaylistTracks(tracks.mapIndexed { position, track ->
                PlaylistTrackEntity(playlistId = id, trackId = track.id, position = position)
            })
            id
        }

    @Query("DELETE FROM playlists WHERE ownerId = :ownerId AND id = :playlistId")
    suspend fun deletePlaylist(ownerId: String, playlistId: Long)

    @Query("SELECT * FROM playlists WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    suspend fun allPlaylists(ownerId: String): List<PlaylistEntity>

    @Query("SELECT pt.* FROM playlist_tracks pt JOIN playlists p ON p.id = pt.playlistId WHERE p.ownerId = :ownerId ORDER BY pt.playlistId, pt.position, pt.trackId")
    suspend fun allEntries(ownerId: String): List<PlaylistTrackEntity>

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearTracks(playlistId: Long)

    @Query("SELECT pt.* FROM playlist_tracks pt JOIN playlists p ON p.id = pt.playlistId WHERE p.ownerId = :ownerId ORDER BY pt.playlistId, pt.position, pt.trackId")
    fun observeEntries(ownerId: String): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position, trackId")
    suspend fun entriesFor(playlistId: Long): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlists WHERE ownerId = :ownerId AND createdAt = :createdAt ORDER BY id LIMIT 1")
    suspend fun findByCreatedAt(ownerId: String, createdAt: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    fun observePlaylists(ownerId: String): Flow<List<PlaylistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE ownerId = :ownerId AND id = :playlistId)")
    suspend fun ownsPlaylist(ownerId: String, playlistId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId IN (SELECT id FROM playlists WHERE ownerId = :ownerId AND id = :playlistId) AND trackId = :trackId")
    suspend fun removeTrack(ownerId: String, playlistId: Long, trackId: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks pt JOIN playlists p ON p.id = pt.playlistId WHERE p.ownerId = :ownerId AND pt.playlistId = :playlistId")
    fun observeTrackCount(ownerId: String, playlistId: Long): Flow<Int>

    @Transaction
    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN playlist_tracks pt ON t.id = pt.trackId " +
            "INNER JOIN playlists p ON p.id = pt.playlistId " +
            "WHERE p.ownerId = :ownerId AND pt.playlistId = :playlistId " +
            "ORDER BY pt.position ASC",
    )
    fun observePlaylistTracks(ownerId: String, playlistId: Long): Flow<List<TrackEntity>>
}
