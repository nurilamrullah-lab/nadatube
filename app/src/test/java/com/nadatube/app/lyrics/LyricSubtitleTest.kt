package com.nadatube.app.lyrics

import androidx.media3.common.MediaMetadata
import com.nadatube.app.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSubtitleTest {
    private val lines = listOf(
        LyricLine(5_000, "Baris satu"),
        LyricLine(9_000, "  Baris dua  "),
        LyricLine(14_000, ""),
        LyricLine(20_000, "Baris tiga"),
    )

    @Test
    fun `no line before the first timestamp or without synced lyrics`() {
        assertNull(LyricSubtitle.lineAt(lines, 0))
        assertNull(LyricSubtitle.lineAt(lines, 4_000))
        assertNull(LyricSubtitle.lineAt(emptyList(), 10_000))
    }

    @Test
    fun `picks the active line, slightly early, trimmed`() {
        assertEquals("Baris satu", LyricSubtitle.lineAt(lines, 4_700)) // within the 300 ms lead
        assertEquals("Baris satu", LyricSubtitle.lineAt(lines, 8_000))
        assertEquals("Baris dua", LyricSubtitle.lineAt(lines, 9_000))
        assertEquals("Baris tiga", LyricSubtitle.lineAt(lines, 600_000))
    }

    @Test
    fun `instrumental gap shows a note`() {
        assertEquals(LyricSubtitle.INSTRUMENTAL, LyricSubtitle.lineAt(lines, 15_000))
    }

    @Test
    fun `seeking backwards and forwards resolves the right line`() {
        assertEquals("Baris tiga", LyricSubtitle.lineAt(lines, 21_000))
        assertEquals("Baris satu", LyricSubtitle.lineAt(lines, 6_000))
        assertNull(LyricSubtitle.lineAt(lines, 1_000))
    }

    @Test
    fun `next change is the next timestamp minus the lead`() {
        assertEquals(4_700L, LyricSubtitle.nextChangeMs(lines, 0))
        assertEquals(8_700L, LyricSubtitle.nextChangeMs(lines, 5_000))
        assertEquals(19_700L, LyricSubtitle.nextChangeMs(lines, 15_000))
        assertNull(LyricSubtitle.nextChangeMs(lines, 20_000))
    }

    @Test
    fun `delay follows playback speed and is bounded`() {
        assertEquals(1_000L, LyricSubtitle.delayUntil(2_000, 1_000, 1f))
        assertEquals(500L, LyricSubtitle.delayUntil(2_000, 1_000, 2f))
        assertEquals(50L, LyricSubtitle.delayUntil(1_000, 1_000, 1f))
        assertEquals(LyricSubtitle.MAX_DELAY_MS, LyricSubtitle.delayUntil(60_000, 0, 1f))
    }

    @Test
    fun `lyric becomes the title, song and artist move below it`() {
        val base = MediaMetadata.Builder().setTitle("Dahlia").setArtist("Sal Priadi").setAlbumTitle("Album").build()
        val m = LyricSubtitle.withLine(base, "Baris satu")
        assertEquals("Baris satu", m.title)
        assertEquals("Baris satu", m.displayTitle)
        assertEquals("Dahlia • Sal Priadi", m.artist)
        assertEquals("Dahlia • Sal Priadi", m.subtitle)
        assertEquals("Album", m.albumTitle)
    }

    @Test
    fun `song line skips blanks`() {
        assertEquals("Dahlia", LyricSubtitle.songLine("Dahlia", " "))
        assertEquals("Sal Priadi", LyricSubtitle.songLine(null, "Sal Priadi"))
    }

    @Test
    fun `next line is the following sung line, skipping instrumental gaps`() {
        assertNull(LyricSubtitle.nextLineAt(lines, 0)) // before the first line nothing changes
        assertEquals("Baris dua", LyricSubtitle.nextLineAt(lines, 5_000))
        assertEquals("Baris dua", LyricSubtitle.nextLineAt(lines, 8_600)) // just before the 300 ms lead
        assertEquals("Baris tiga", LyricSubtitle.nextLineAt(lines, 8_700)) // "" at 14 s is skipped
        assertEquals("Baris tiga", LyricSubtitle.nextLineAt(lines, 15_000))
        assertNull(LyricSubtitle.nextLineAt(lines, 20_000)) // last line
        assertNull(LyricSubtitle.nextLineAt(emptyList(), 10_000))
    }

    @Test
    fun `next lyric line replaces title and artist below the active line`() {
        val base = MediaMetadata.Builder().setTitle("Dahlia").setArtist("Sal Priadi")
            .setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        val m = LyricSubtitle.withLine(base, "Baris satu", "Baris dua")
        assertEquals("Baris satu", m.title)
        assertEquals("Baris satu", m.displayTitle)
        assertEquals("Baris dua", m.artist)
        assertEquals("Baris dua", m.subtitle)
        assertTrue(base.artworkData.contentEquals(m.artworkData))
        // No (or blank) next line: 1.5.0 behaviour.
        assertEquals("Dahlia • Sal Priadi", LyricSubtitle.withLine(base, "Baris satu", null).artist)
        assertEquals("Dahlia • Sal Priadi", LyricSubtitle.withLine(base, "Baris satu", "  ").subtitle)
    }
}
