package com.nadatube.app.lyrics

import com.nadatube.app.model.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KaraokeTimingTest {
    private val lines = listOf(
        LyricLine(10_000, "Aku ingin"),
        LyricLine(12_000, "begitu, saja!"),
        LyricLine(16_000, ""),
        LyricLine(20_000, "akhir"),
    )

    @Test
    fun `line span runs to the next timestamp, the last line to the song end`() {
        assertEquals(12_000L, KaraokeTiming.lineEndMs(lines, 0, 180_000))
        assertEquals(180_000L, KaraokeTiming.lineEndMs(lines, 3, 180_000))
        // Unknown or bogus duration: a short fallback span instead of zero.
        assertEquals(20_000L + KaraokeTiming.FALLBACK_LAST_LINE_MS, KaraokeTiming.lineEndMs(lines, 3, 0))
        assertEquals(20_000L + KaraokeTiming.FALLBACK_LAST_LINE_MS, KaraokeTiming.lineEndMs(lines, 3, 19_000))
    }

    @Test
    fun `words share the line span in proportion to their length`() {
        // "Aku" (3) + "ingin" (5) over 2000 ms → 750 ms and 1250 ms.
        val words = KaraokeTiming.words(lines, 0, 180_000)
        assertEquals(listOf("Aku", "ingin"), words.map { it.text })
        assertEquals(KaraokeTiming.Word("Aku", 10_000, 10_750), words[0])
        assertEquals(KaraokeTiming.Word("ingin", 10_750, 12_000), words[1])
    }

    @Test
    fun `punctuation takes no time and words are contiguous to the exact line end`() {
        // "begitu," → 6, "saja!" → 4 over 4000 ms.
        val words = KaraokeTiming.words(lines, 1, 180_000)
        assertEquals(12_000L, words[0].startMs)
        assertEquals(14_400L, words[0].endMs)
        assertEquals(14_400L, words[1].startMs)
        assertEquals(16_000L, words[1].endMs)

        val uneven = KaraokeTiming.split("satu dua tiga empat lima", 0, 1_001)
        uneven.zipWithNext().forEach { (a, b) -> assertEquals(a.endMs, b.startMs) }
        assertEquals(1_001L, uneven.last().endMs)
    }

    @Test
    fun `last line uses the song duration`() {
        val words = KaraokeTiming.words(lines, 3, 30_000)
        assertEquals(listOf(KaraokeTiming.Word("akhir", 20_000, 30_000)), words)
    }

    @Test
    fun `blank lines and odd spacing`() {
        assertTrue(KaraokeTiming.words(lines, 2, 180_000).isEmpty())
        assertTrue(KaraokeTiming.words(lines, 9, 180_000).isEmpty())
        assertEquals(listOf("a", "b"), KaraokeTiming.split("  a \t  b ", 0, 100).map { it.text })
        // A word of only symbols still gets some time.
        assertEquals(1, KaraokeTiming.weight("…"))
    }

    @Test
    fun `fill grows smoothly across a word`() {
        val w = KaraokeTiming.Word("ingin", 1_000, 2_000)
        assertEquals(0f, KaraokeTiming.fill(w, 500), 0f)
        assertEquals(0f, KaraokeTiming.fill(w, 1_000), 0f)
        assertEquals(0.25f, KaraokeTiming.fill(w, 1_250), 1e-6f)
        assertEquals(0.5f, KaraokeTiming.fill(w, 1_500), 1e-6f)
        assertEquals(1f, KaraokeTiming.fill(w, 2_000), 0f)
        assertEquals(1f, KaraokeTiming.fill(w, 9_000), 0f)
    }

    @Test
    fun `active word follows the playhead, including seeks back and forth`() {
        val words = KaraokeTiming.words(lines, 0, 180_000)
        assertEquals(-1, KaraokeTiming.activeWord(words, 9_000))
        assertEquals(0, KaraokeTiming.activeWord(words, 10_000))
        assertEquals(1, KaraokeTiming.activeWord(words, 11_000))
        assertEquals(0, KaraokeTiming.activeWord(words, 10_100)) // seek back
        assertEquals(1, KaraokeTiming.activeWord(words, 13_000)) // past the line: last word stays
        assertEquals(-1, KaraokeTiming.activeWord(emptyList(), 13_000))
    }
}
