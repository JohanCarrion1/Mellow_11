package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.beatly.app.core.data.local.entity.PlaybackSourceEntity

@Dao
interface PlaybackSourceDao {
    @Query("SELECT * FROM playback_sources WHERE trackId = :trackId")
    suspend fun find(trackId: String): PlaybackSourceEntity?

    @Upsert
    suspend fun upsert(row: PlaybackSourceEntity)

    @Query("DELETE FROM playback_sources WHERE trackId IN (SELECT trackId FROM playback_sources ORDER BY confirmedAt DESC, trackId LIMIT -1 OFFSET 4000)")
    suspend fun trim()

    @Transaction
    suspend fun remember(row: PlaybackSourceEntity) {
        upsert(row)
        trim()
    }
}
