package com.nadatube.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nadatube.app.data.db.NadaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Users upgrading from 1.1.0 keep their history, favorites and playlists. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** Exact v1 schema from app/schemas/.../1.json. */
    private val v1 = listOf(
        "CREATE TABLE IF NOT EXISTS `tracks` (`videoId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `durationMs` INTEGER NOT NULL, `thumbnailUrl` TEXT, `isFavorite` INTEGER NOT NULL, `favoritedAt` INTEGER, `playCount` INTEGER NOT NULL, PRIMARY KEY(`videoId`))",
        "CREATE TABLE IF NOT EXISTS `history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `videoId` TEXT NOT NULL, `playedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_history_videoId` ON `history` (`videoId`)",
        "CREATE INDEX IF NOT EXISTS `index_history_playedAt` ON `history` (`playedAt`)",
        "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`playlistId` INTEGER NOT NULL, `videoId` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `videoId`), FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_videoId` ON `playlist_tracks` (`videoId`)",
        "CREATE TABLE IF NOT EXISTS `downloads` (`videoId` TEXT NOT NULL, `status` TEXT NOT NULL, `progress` REAL NOT NULL, `filePath` TEXT, `coverPath` TEXT, `mimeType` TEXT, `bitrateKbps` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `completedAt` INTEGER, `error` TEXT, PRIMARY KEY(`videoId`))",
        "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
        "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '8896b888e251e02d1fb8e9185a85794c')",
    )

    @Test
    fun `v1 play log becomes one entry per song with its latest play`() = runBlocking {
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { old ->
            v1.forEach(old::execSQL)
            listOf("a", "b").forEach {
                old.execSQL("INSERT INTO tracks VALUES ('$it', 'Lagu $it', 'Artis', NULL, 1000, NULL, ${if (it == "a") 1 else 0}, NULL, 1)")
            }
            old.execSQL("INSERT INTO history (videoId, playedAt) VALUES ('a', 10), ('b', 20), ('a', 30), ('a', 5)")
            old.execSQL("INSERT INTO playlists (id, name, createdAt) VALUES (1, 'Lama', 1)")
            old.execSQL("INSERT INTO playlist_tracks VALUES (1, 'b', 0, 1)")
            old.version = 1
        }

        val db = NadaDatabase.create(ctx, name)
        val repo = LibraryRepository(ctx, db)
        val history = repo.history.first()
        assertEquals(listOf("a" to 30L, "b" to 20L), history.map { it.track.videoId to it.playedAt })
        assertEquals(listOf("a"), repo.favorites.first().map { it.videoId })
        assertEquals(listOf("Lama"), repo.playlists.first().map { it.name })
        assertEquals(listOf("b"), repo.playlistTracks(1).first().map { it.videoId })
        db.close()
        ctx.deleteDatabase(name)
        Unit
    }
}
