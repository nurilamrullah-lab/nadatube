package com.nadatube.app.playback

import com.nadatube.app.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedQueueTest {
    private fun t(id: String, title: String, artist: String) = Track(id, title, artist)

    private val seed = t("seed", "Dahlia", "Sal Priadi")

    @Test
    fun `same title from other artists and duplicates are skipped`() {
        val related = listOf(
            t("seed", "Dahlia", "Sal Priadi"),
            t("d2", "Dahlia (Official Music Video)", "Artis Lain"),
            t("d3", "DAHLIA", "Band Lain"),
            t("r1", "Gala Bunga Matahari", "Sal Priadi"),
            t("r1", "Gala Bunga Matahari", "Sal Priadi"),
            t("r2", "Kita Usahakan Lagi", "Batas Senja"),
            t("r3", "Gala Bunga Matahari (Live)", "Sal Priadi"),
        )
        val next = RelatedQueue.build(seed, related, history = emptyList(), frequent = emptyList(), queued = listOf(seed))
        assertEquals(listOf("r1", "r2", "r3"), next.map { it.videoId })
    }

    @Test
    fun `songs already in the queue are not added again`() {
        val queued = listOf(seed, t("q1", "Amin Paling Serius", "Sal Priadi"))
        val related = listOf(t("q1", "Amin Paling Serius", "Sal Priadi"), t("q2", "Amin Paling Serius", "Nadin Amizah"), t("r1", "Lagu Baru", "X"))
        val next = RelatedQueue.build(seed, related, emptyList(), emptyList(), queued)
        assertEquals(listOf("r1"), next.map { it.videoId })
    }

    @Test
    fun `frequently played artists move up`() {
        val related = listOf(t("a", "Lagu A", "Asing"), t("b", "Lagu B", "Asing"), t("c", "Lagu C", "Favorit"), t("d", "Lagu D", "Asing"))
        val frequent = listOf(t("f1", "F1", "Favorit"), t("f2", "F2", "Favorit & Teman"), t("f3", "F3", "Favorit"))
        val next = RelatedQueue.build(seed, related, emptyList(), frequent, listOf(seed))
        assertEquals("c", next.first().videoId)
        assertEquals(4, next.size)
    }

    @Test
    fun `falls back to older history, same artist first, when related songs are unavailable`() {
        val history = listOf(
            t("h0", "Baru 0", "Lain"), t("h1", "Baru 1", "Lain"), t("h2", "Baru 2", "Lain"),
            t("h3", "Baru 3", "Lain"), t("h4", "Baru 4", "Lain"),
            t("h5", "Lama 5", "Lain"), t("h6", "Lama 6", "Sal Priadi"), t("h7", "Dahlia", "Cover"),
        )
        val next = RelatedQueue.build(seed, related = emptyList(), history = history, frequent = emptyList(), queued = listOf(seed))
        // Older entries first (same artist leading), recently played ones only as a last resort.
        assertEquals(listOf("h6", "h5", "h0", "h1", "h2", "h3", "h4"), next.map { it.videoId })
    }

    @Test
    fun `history tops up a short related list and the batch is capped`() {
        val related = listOf(t("r1", "R1", "A"))
        val history = (0 until 40).map { t("h$it", "H$it", "B") }
        val next = RelatedQueue.build(seed, related, history, emptyList(), listOf(seed), limit = 10)
        assertEquals(10, next.size)
        assertEquals("r1", next.first().videoId)
        assertTrue(next.drop(1).all { it.videoId.startsWith("h") })
    }

    @Test
    fun `nothing available yields an empty batch instead of failing`() {
        assertEquals(emptyList<Track>(), RelatedQueue.build(seed, emptyList(), emptyList(), emptyList(), listOf(seed)))
    }

    @Test
    fun `keys ignore noise, case and featured artists`() {
        assertEquals(RelatedQueue.titleKey(t("1", "Dahlia", "X")), RelatedQueue.titleKey(t("2", "DAHLIA (Official Audio)", "Y")))
        assertEquals("raisa", RelatedQueue.artistKey("Raisa & Isyana Sarasvati"))
        assertEquals("tulus", RelatedQueue.artistKey("Tulus feat. Gita Gutawa"))
    }
}
