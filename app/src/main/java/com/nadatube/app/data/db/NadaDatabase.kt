package com.nadatube.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [TrackEntity::class, HistoryEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class, DownloadEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class NadaDatabase : RoomDatabase() {
    abstract fun tracks(): TrackDao
    abstract fun history(): HistoryDao
    abstract fun playlists(): PlaylistDao
    abstract fun downloads(): DownloadDao

    companion object {
        const val NAME = "nadatube.db"

        /** v1 logged every play; v2 keeps one row per track with its latest play time. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `history_new` (`videoId` TEXT NOT NULL, `playedAt` INTEGER NOT NULL, PRIMARY KEY(`videoId`))")
                db.execSQL("INSERT INTO `history_new` (`videoId`, `playedAt`) SELECT `videoId`, MAX(`playedAt`) FROM `history` GROUP BY `videoId`")
                db.execSQL("DROP TABLE `history`")
                db.execSQL("ALTER TABLE `history_new` RENAME TO `history`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_playedAt` ON `history` (`playedAt`)")
            }
        }

        fun create(context: Context, name: String = NAME): NadaDatabase =
            Room.databaseBuilder(context, NadaDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
