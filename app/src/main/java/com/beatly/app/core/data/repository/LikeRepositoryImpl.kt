package com.beatly.app.core.data.repository

import androidx.room.withTransaction
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.local.BeatlyDatabase
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.LikedRecordings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

@OptIn(ExperimentalCoroutinesApi::class)
class LikeRepositoryImpl(
    private val database: BeatlyDatabase,
    private val auth: SupabaseAuth,
) : LikeRepository {
    private val trackDao = database.trackDao()
    private val likedTrackDao = database.likedTrackDao()

    override fun observeLiked(): Flow<List<Track>> =
        auth.activeUser.flatMapLatest { userId ->
            likedTrackDao.observeLiked(userId.orEmpty())
                .map { entities -> entities.map { it.toDomain() } }
                .onStart { emit(emptyList()) }
        }

    override suspend fun toggleLike(track: Track) = updateLike(track, null)

    override suspend fun setLiked(track: Track, liked: Boolean) = updateLike(track, liked)

    private suspend fun updateLike(track: Track, liked: Boolean?) {
        val ownerId = auth.activeUser.value.orEmpty()
        database.withTransaction {
            val matches = LikedRecordings(likedTrackDao.likedTracks(ownerId).map { it.toDomain() }).idsFor(track)
            val save = liked ?: matches.isEmpty()
            if (!save) {
                for (batch in matches.chunked(400)) likedTrackDao.delete(ownerId, batch)
            } else if (matches.isEmpty()) {
                trackDao.upsert(track.toEntity())
                likedTrackDao.insert(LikedTrackEntity(ownerId, track.id, System.currentTimeMillis()))
            }
        }
    }
}
