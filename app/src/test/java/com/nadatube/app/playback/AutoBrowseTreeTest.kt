package com.nadatube.app.playback

import android.net.Uri
import androidx.media3.common.MediaMetadata
import com.nadatube.app.data.PlaylistSummary
import com.nadatube.app.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoBrowseTreeTest {

    private fun track(id: String) = Track(id, "Lagu $id", "Artis $id", durationMs = 1_000, thumbnailUrl = "https://i.ytimg.com/vi/$id/hq.jpg")

    private class FakeLibrary : AutoLibrary {
        var recent = listOf<Track>()
        var favorites = listOf<Track>()
        var playlists = listOf<PlaylistSummary>()
        var playlistTracks = mapOf<Long, List<Track>>()
        var searchResult: () -> List<Track> = { emptyList() }
        var searches = 0

        override suspend fun recent() = recent
        override suspend fun favorites() = favorites
        override suspend fun playlists() = playlists
        override suspend fun playlistTracks(playlistId: Long) = playlistTracks[playlistId].orEmpty()
        override suspend fun track(videoId: String) = (recent + favorites + playlistTracks.values.flatten()).firstOrNull { it.videoId == videoId }
        override suspend fun search(query: String): List<Track> {
            searches++
            return searchResult()
        }
    }

    private val lib = FakeLibrary()
    private val tree = AutoBrowseTree(lib) { url -> url?.let { Uri.parse("content://art/${Uri.encode(it)}") } }

    @Test
    fun `root is a browsable, non-playable folder with three categories`() = runBlocking {
        val root = tree.root()
        assertEquals(AutoBrowseTree.ROOT, root.mediaId)
        assertTrue(root.mediaMetadata.isBrowsable!!)
        assertFalse(root.mediaMetadata.isPlayable!!)

        val children = tree.children(AutoBrowseTree.ROOT)!!
        assertEquals(listOf(AutoBrowseTree.RECENT, AutoBrowseTree.PLAYLISTS, AutoBrowseTree.FAVORITES), children.map { it.mediaId })
        assertEquals(listOf("Baru Diputar", "Playlist Kamu", "Koleksi"), children.map { it.mediaMetadata.title.toString() })
        children.forEach {
            assertTrue(it.mediaMetadata.isBrowsable!!)
            assertFalse(it.mediaMetadata.isPlayable!!)
        }
    }

    @Test
    fun `recent songs are playable with metadata, artwork and ids scoped to their list`() = runBlocking {
        lib.recent = listOf(track("a"), track("b"))
        val songs = tree.children(AutoBrowseTree.RECENT)!!

        assertEquals(listOf("${AutoBrowseTree.RECENT}/a", "${AutoBrowseTree.RECENT}/b"), songs.map { it.mediaId })
        val a = songs.first().mediaMetadata
        assertEquals("Lagu a", a.title.toString())
        assertEquals("Artis a", a.artist.toString())
        assertEquals("content", a.artworkUri?.scheme)
        assertTrue(a.isPlayable!!)
        assertFalse(a.isBrowsable!!)
        assertEquals(MediaMetadata.MEDIA_TYPE_MUSIC, a.mediaType)
        // Stable: browsing again yields the same ids.
        assertEquals(songs.map { it.mediaId }, tree.children(AutoBrowseTree.RECENT)!!.map { it.mediaId })
    }

    @Test
    fun `playlists are browsable folders that open to their songs`() = runBlocking {
        lib.playlists = listOf(PlaylistSummary(7, "Santai", 2, listOf("https://i.ytimg.com/vi/x/hq.jpg")))
        lib.playlistTracks = mapOf(7L to listOf(track("x"), track("y")))

        val playlists = tree.children(AutoBrowseTree.PLAYLISTS)!!
        assertEquals(listOf("nadatube:playlist:7"), playlists.map { it.mediaId })
        val p = playlists.single().mediaMetadata
        assertEquals("Santai", p.title.toString())
        assertEquals("2 lagu", p.subtitle.toString())
        assertTrue(p.isBrowsable!!)
        assertFalse(p.isPlayable!!)
        assertTrue(p.artworkUri != null)

        val songs = tree.children("nadatube:playlist:7")!!
        assertEquals(listOf("nadatube:playlist:7/x", "nadatube:playlist:7/y"), songs.map { it.mediaId })
        assertTrue(songs.all { it.mediaMetadata.isPlayable == true })
    }

    @Test
    fun `favorites category lists saved songs`() = runBlocking {
        lib.favorites = listOf(track("f"))
        assertEquals(listOf("${AutoBrowseTree.FAVORITES}/f"), tree.children(AutoBrowseTree.FAVORITES)!!.map { it.mediaId })
    }

    @Test
    fun `unknown ids have no children`() = runBlocking {
        assertNull(tree.children("nope"))
        assertNull(tree.children("nadatube:playlist:abc"))
        assertNull(tree.item("nope"))
    }

    @Test
    fun `items can be looked up by id`() = runBlocking {
        lib.playlists = listOf(PlaylistSummary(3, "Kerja", 1, emptyList()))
        lib.playlistTracks = mapOf(3L to listOf(track("k")))
        assertEquals("Playlist Kamu", tree.item(AutoBrowseTree.PLAYLISTS)!!.mediaMetadata.title.toString())
        assertEquals("Kerja", tree.item("nadatube:playlist:3")!!.mediaMetadata.title.toString())
        assertEquals("Lagu k", tree.item("nadatube:playlist:3/k")!!.mediaMetadata.title.toString())
    }

    @Test
    fun `tapping a song queues its list from that song`() = runBlocking {
        lib.playlistTracks = mapOf(7L to listOf(track("x"), track("y"), track("z")))
        val queue = tree.resolveQueue("nadatube:playlist:7/y")!!
        assertEquals(listOf("x", "y", "z"), queue.tracks.map { it.videoId })
        assertEquals(1, queue.startIndex)
    }

    @Test
    fun `a song no longer in its list still plays on its own`() = runBlocking {
        lib.recent = listOf(track("a"))
        lib.playlistTracks = mapOf(7L to emptyList())
        val queue = tree.resolveQueue("nadatube:playlist:7/a")!!
        assertEquals(listOf("a"), queue.tracks.map { it.videoId })
        assertEquals(0, queue.startIndex)
        assertNull(tree.resolveQueue("nadatube:playlist:7/missing"))
    }

    @Test
    fun `playing a folder starts at the top, empty folders play nothing`() = runBlocking {
        lib.recent = listOf(track("a"), track("b"))
        assertEquals(AutoQueue(lib.recent, 0), tree.resolveQueue(AutoBrowseTree.RECENT))
        assertNull(tree.resolveQueue(AutoBrowseTree.FAVORITES))
    }

    @Test
    fun `search returns playable songs and queues from the tapped result`() = runBlocking {
        lib.searchResult = { listOf(track("s1"), track("s2")) }
        val results = tree.search("  dewa 19 ")
        assertEquals(listOf("${AutoBrowseTree.SEARCH}/s1", "${AutoBrowseTree.SEARCH}/s2"), results.map { it.mediaId })
        assertTrue(results.all { it.mediaMetadata.isPlayable == true })

        assertEquals(results.map { it.mediaId }, tree.lastSearchResults("dewa 19")!!.map { it.mediaId })
        assertNull(tree.lastSearchResults("lain"))

        val queue = tree.resolveQueue("${AutoBrowseTree.SEARCH}/s2")!!
        // A search pick plays alone and continues with related songs, not the other results.
        assertEquals(AutoQueue(listOf(track("s2")), 0, autoplay = true), queue)
        assertEquals(1, lib.searches)
    }

    @Test
    fun `voice search plays the top result with autoplay, lists play as lists`() = runBlocking {
        lib.searchResult = { listOf(track("s1"), track("s2")) }
        assertEquals(AutoQueue(listOf(track("s1")), 0, autoplay = true), tree.resolveSearchQueue("dahlia"))

        lib.recent = listOf(track("a"), track("b"), track("c"))
        assertEquals(AutoQueue(lib.recent, 1, autoplay = false), tree.resolveQueue("${AutoBrowseTree.RECENT}/b"))
    }

    @Test
    fun `autoplay mark survives on player items and lists stay unmarked`() {
        assertTrue(MediaItems.isAutoplay(MediaItems.from(track("a"), autoplay = true)))
        assertFalse(MediaItems.isAutoplay(MediaItems.from(track("a"))))
        assertEquals(track("a"), MediaItems.toTrack(MediaItems.from(track("a"), autoplay = true)).copy(album = null))
    }

    @Test
    fun `search failures and blank queries return no results instead of throwing`() = runBlocking {
        lib.searchResult = { throw IOException("offline") }
        assertEquals(emptyList<Any>(), tree.search("apa saja"))
        assertNull(tree.resolveSearchQueue("apa saja"))
        assertEquals(emptyList<Any>(), tree.search("   "))
    }

    @Test
    fun `song ids round-trip`() {
        assertEquals("nadatube:playlist:7" to "dQw4w9WgXcQ", AutoBrowseTree.parseSong("nadatube:playlist:7/dQw4w9WgXcQ"))
        assertNull(AutoBrowseTree.parseSong(AutoBrowseTree.RECENT))
        assertNull(AutoBrowseTree.parseSong("trailing/"))
        assertEquals(7L, AutoBrowseTree.playlistIdOf(AutoBrowseTree.playlistId(7)))
        assertNull(AutoBrowseTree.playlistIdOf(AutoBrowseTree.RECENT))
    }

    @Test
    fun `paging follows Media3 page and pageSize`() {
        val items = (1..5).toList()
        assertEquals(items, AutoBrowseTree.page(items, 0, Int.MAX_VALUE))
        assertEquals(listOf(3, 4), AutoBrowseTree.page(items, 1, 2))
        assertEquals(listOf(5), AutoBrowseTree.page(items, 2, 2))
        assertEquals(emptyList<Int>(), AutoBrowseTree.page(items, 3, 2))
    }

    @Test
    fun `artwork proxy only accepts https YouTube image hosts`() {
        assertTrue(ArtworkProvider.isAllowed("https://i.ytimg.com/vi/a/hq.jpg"))
        assertTrue(ArtworkProvider.isAllowed("https://lh3.googleusercontent.com/x=w544"))
        assertTrue(ArtworkProvider.isAllowed("https://yt3.ggpht.com/abc"))
        assertFalse(ArtworkProvider.isAllowed("http://i.ytimg.com/vi/a/hq.jpg"))
        assertFalse(ArtworkProvider.isAllowed("https://evil.example/ytimg.com.jpg"))
        assertFalse(ArtworkProvider.isAllowed("https://notytimg.com/a.jpg"))
        assertFalse(ArtworkProvider.isAllowed("file:///data/data/x"))
    }

    @Test
    fun `artwork uri round-trips through the content provider uri`() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val url = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj?x=1"
        val uri = ArtworkProvider.uriFor(ctx, url)!!
        assertEquals("content", uri.scheme)
        assertEquals("${ctx.packageName}.artwork", uri.authority)
        assertEquals(url, ArtworkProvider.remoteUrl(uri))
        assertEquals(Uri.parse("https://example.com/a.jpg"), ArtworkProvider.uriFor(ctx, "https://example.com/a.jpg"))
    }
}
