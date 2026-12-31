package com.beatly.app.core.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.beatly.app.core.domain.model.TrackSource

@Entity(tableName = "playback_sources")
data class PlaybackSourceEntity(
    @PrimaryKey val trackId: String,
    val source: TrackSource,
    val sourceId: String,
    val confirmedAt: Long,
)
