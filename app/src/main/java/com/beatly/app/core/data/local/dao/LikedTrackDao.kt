package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LikedTrackDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(like: LikedTrackEntity)

    @Query("DELETE FROM liked_tracks WHERE ownerId = :ownerId AND trackId IN (:trackIds)")
    suspend fun delete(ownerId: String, trackIds: List<String>)

    @Query("SELECT * FROM liked_tracks WHERE ownerId = :ownerId")
    suspend fun all(ownerId: String): List<LikedTrackEntity>

    @Query("SELECT * FROM liked_tracks WHERE ownerId = :ownerId ORDER BY trackId")
    fun observeEntries(ownerId: String): Flow<List<LikedTrackEntity>>

    @Query("SELECT * FROM liked_tracks WHERE ownerId = :ownerId AND trackId = :trackId")
    suspend fun find(ownerId: String, trackId: String): LikedTrackEntity?

    @Transaction
    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN liked_tracks l ON t.id = l.trackId " +
            "WHERE l.ownerId = :ownerId ORDER BY l.likedAt DESC, l.trackId",
    )
    fun observeLiked(ownerId: String): Flow<List<TrackEntity>>

    @Query("SELECT t.* FROM tracks t JOIN liked_tracks l ON t.id = l.trackId WHERE l.ownerId = :ownerId")
    suspend fun likedTracks(ownerId: String): List<TrackEntity>
}
