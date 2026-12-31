package com.beatly.app.core.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.beatly.app.core.data.local.dao.DownloadDao
import com.beatly.app.core.data.local.dao.LikedTrackDao
import com.beatly.app.core.data.local.dao.PlaybackSourceDao
import com.beatly.app.core.data.local.dao.PlaylistDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.PlaybackSourceEntity
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity

@Database(
    entities = [
        TrackEntity::class,
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        DownloadEntity::class,
        PlaybackSourceEntity::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 3, to = 4)],
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class BeatlyDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun likedTrackDao(): LikedTrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun downloadDao(): DownloadDao
    abstract fun playbackSourceDao(): PlaybackSourceDao
}

internal class LibraryAccountMigration(private val legacyOwner: () -> String?) : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val ownerId = legacyOwner().orEmpty()
        db.execSQL(
            """CREATE TABLE liked_tracks_scoped (
                ownerId TEXT NOT NULL, trackId TEXT NOT NULL, likedAt INTEGER NOT NULL,
                PRIMARY KEY(ownerId, trackId),
                FOREIGN KEY(trackId) REFERENCES tracks(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""",
        )
        db.execSQL("INSERT INTO liked_tracks_scoped SELECT ?, trackId, likedAt FROM liked_tracks", arrayOf(ownerId))
        db.execSQL("DROP TABLE liked_tracks")
        db.execSQL("ALTER TABLE liked_tracks_scoped RENAME TO liked_tracks")
        db.execSQL("CREATE INDEX index_liked_tracks_trackId ON liked_tracks(trackId)")
        db.execSQL("ALTER TABLE playlists ADD COLUMN ownerId TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE playlists SET ownerId = ?", arrayOf(ownerId))
        db.execSQL("CREATE INDEX index_playlists_ownerId_createdAt ON playlists(ownerId, createdAt)")
    }
}
