package com.nadatube.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nadatube.app.data.db.NadaDatabase
import com.nadatube.app.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryRepositoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: NadaDatabase
    private lateinit var repo: LibraryRepository
    private var now = 1_000_000L

    private fun track(id: String, title: String = "Lagu $id") =
        Track(id, title, "Artis $id", durationMs = 200_000, thumbnailUrl = "https://img/$id.jpg")

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ctx, NadaDatabase::class.java).allowMainThreadQueries().build()
        repo = LibraryRepository(ctx, db) { now }
    }

    @After
    fun tearDown() = db.close()

    // ---------------------------------------------------------------- history

    @Test
    fun `plays are recorded newest first with full metadata`() = runBlocking {
        repo.recordPlay(track("a")); now += 1_000
        repo.recordPlay(track("b"))

        val history = repo.history.first()
        assertEquals(listOf("b", "a"), history.map { it.track.videoId })
        val b = history.first()
        assertEquals("Lagu b", b.track.title)
        assertEquals("Artis b", b.track.artist)
        assertEquals("https://img/b.jpg", b.track.thumbnailUrl)
        assertEquals(200_000L, b.track.durationMs)
        assertEquals(now, b.playedAt)
    }

    @Test
    fun `replaying a song moves it to the top instead of duplicating it`() = runBlocking {
        repo.recordPlay(track("a")); now += 1_000
        repo.recordPlay(track("b")); now += 1_000
        repo.recordPlay(track("c")); now += 1_000
        repo.recordPlay(track("a"))

        val history = repo.history.first()
        assertEquals(listOf("a", "c", "b"), history.map { it.track.videoId })
        assertEquals(now, history.first().playedAt)
        assertEquals(listOf("a", "c", "b"), repo.recentlyPlayed.first().map { it.videoId })
    }

    @Test
    fun `clearing history empties it but keeps playlists and favorites`() = runBlocking {
        val t = track("a")
        repo.recordPlay(t)
        repo.setFavorite(t, true)
        val pl = repo.createPlaylist("Santai")
        repo.addToPlaylist(pl, t)

        repo.clearHistory()

        assertTrue(repo.history.first().isEmpty())
        assertTrue(repo.recentlyPlayed.first().isEmpty())
        assertEquals(listOf("a"), repo.favorites.first().map { it.videoId })
        assertEquals(1, repo.playlists.first().single().trackCount)
    }

    @Test
    fun `history is capped so the table cannot grow forever`() = runBlocking {
        repeat(LibraryRepository.HISTORY_LIMIT + 5) { i -> repo.recordPlay(track("t$i")); now += 1 }
        val history = repo.history.first()
        assertEquals(LibraryRepository.HISTORY_LIMIT, history.size)
        assertEquals("t${LibraryRepository.HISTORY_LIMIT + 4}", history.first().track.videoId)
    }

    @Test
    fun `history survives closing and reopening the database`() = runBlocking {
        val name = "history-persist-test.db"
        ctx.deleteDatabase(name)
        NadaDatabase.create(ctx, name).let { fileDb ->
            LibraryRepository(ctx, fileDb) { 5L }.recordPlay(track("x"))
            fileDb.close()
        }
        NadaDatabase.create(ctx, name).let { reopened ->
            val history = LibraryRepository(ctx, reopened).history.first()
            assertEquals(listOf("x"), history.map { it.track.videoId })
            assertEquals(5L, history.single().playedAt)
            reopened.close()
        }
        ctx.deleteDatabase(name)
        Unit
    }

    // ---------------------------------------------------------------- playlists

    @Test
    fun `create rename and delete a playlist`() = runBlocking {
        val id = repo.createPlaylist("  Perjalanan   Malam ")
        assertEquals("Perjalanan Malam", repo.playlist(id)?.name)

        repo.renamePlaylist(id, "Pagi Cerah")
        assertEquals("Pagi Cerah", repo.playlists.first().single().name)
        assertEquals("Pagi Cerah", repo.observePlaylist(id).first()?.name)

        repo.addToPlaylist(id, track("a"))
        repo.deletePlaylist(id)
        assertTrue(repo.playlists.first().isEmpty())
        assertNull(repo.playlist(id))
        assertTrue("tracks of a deleted playlist are removed too", repo.playlistTracks(id).first().isEmpty())
    }

    @Test
    fun `blank names fall back to a default`() = runBlocking {
        val id = repo.createPlaylist("   ")
        assertEquals(PlaylistRules.DEFAULT_NAME, repo.playlist(id)?.name)
    }

    @Test
    fun `tracks keep insertion order and are not added twice`() = runBlocking {
        val id = repo.createPlaylist("Fokus")
        assertTrue(repo.addToPlaylist(id, track("a")))
        assertTrue(repo.addToPlaylist(id, track("b")))
        assertFalse("duplicate is rejected", repo.addToPlaylist(id, track("a")))
        assertTrue(repo.addToPlaylist(id, track("c")))

        assertEquals(listOf("a", "b", "c"), repo.playlistTracks(id).first().map { it.videoId })
        assertEquals(3, repo.playlists.first().single().trackCount)
        assertEquals(setOf(id), repo.playlistIdsContaining("a").first())
    }

    @Test
    fun `removing a track only affects that playlist`() = runBlocking {
        val one = repo.createPlaylist("Satu")
        val two = repo.createPlaylist("Dua")
        listOf("a", "b").forEach { repo.addToPlaylist(one, track(it)); repo.addToPlaylist(two, track(it)) }

        repo.removeFromPlaylist(one, "a")

        assertEquals(listOf("b"), repo.playlistTracks(one).first().map { it.videoId })
        assertEquals(listOf("a", "b"), repo.playlistTracks(two).first().map { it.videoId })
        assertEquals(setOf(two), repo.playlistIdsContaining("a").first())
    }

    @Test
    fun `playlist summaries carry counts and up to four covers in order`() = runBlocking {
        val small = repo.createPlaylist("Kecil"); now += 1
        val big = repo.createPlaylist("Besar")
        repo.addToPlaylist(small, track("s1"))
        listOf("b1", "b2", "b3", "b4", "b5").forEach { repo.addToPlaylist(big, track(it)) }

        val byName = repo.playlists.first().associateBy { it.name }
        assertEquals(listOf("Besar", "Kecil"), repo.playlists.first().map { it.name })
        assertEquals(5, byName.getValue("Besar").trackCount)
        assertEquals((1..4).map { "https://img/b$it.jpg" }, byName.getValue("Besar").covers)
        assertEquals(listOf("https://img/s1.jpg"), byName.getValue("Kecil").covers)
    }
}
