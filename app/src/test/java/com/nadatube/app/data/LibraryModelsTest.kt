package com.nadatube.app.data

import com.nadatube.app.data.db.PlaylistThumb
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class LibraryModelsTest {
    private val jakarta = TimeZone.getTimeZone("Asia/Jakarta")
    private val minute = 60_000L
    private val hour = 60 * minute

    // 2026-12-20 14:00 WIB
    private val now = 1_797_750_000_000L - 1_797_750_000_000L % (24 * hour) + 7 * hour

    @Test
    fun `history time labels are short and Indonesian`() {
        assertEquals("Baru saja", HistoryTime.label(now - 20_000, now, jakarta))
        assertEquals("5 mnt lalu", HistoryTime.label(now - 5 * minute, now, jakarta))
        assertEquals("3 jam lalu", HistoryTime.label(now - 3 * hour, now, jakarta))
        assertEquals("Kemarin", HistoryTime.label(now - 20 * hour, now, jakarta))
        assertEquals("3 hari lalu", HistoryTime.label(now - 3 * 24 * hour, now, jakarta))
        assertEquals("Baru saja", HistoryTime.label(now + 5_000, now, jakarta))
    }

    @Test
    fun `older plays show a date, with the year only when it differs`() {
        val cal = java.util.Calendar.getInstance(jakarta).apply { timeInMillis = now }
        val thisYear = cal.get(java.util.Calendar.YEAR)
        cal.add(java.util.Calendar.DAY_OF_YEAR, -10)
        val tenDays = HistoryTime.label(cal.timeInMillis, now, jakarta)
        val expected = "${cal.get(java.util.Calendar.DAY_OF_MONTH)} " +
            listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")[cal.get(java.util.Calendar.MONTH)]
        assertEquals(if (cal.get(java.util.Calendar.YEAR) == thisYear) expected else "$expected ${cal.get(java.util.Calendar.YEAR)}", tenDays)

        cal.add(java.util.Calendar.YEAR, -1)
        assertEquals(true, HistoryTime.label(cal.timeInMillis, now, jakarta).endsWith(" ${cal.get(java.util.Calendar.YEAR)}"))
    }

    @Test
    fun `playlist names are trimmed, collapsed and bounded`() {
        assertEquals("Perjalanan Malam", PlaylistRules.normalizeName("  Perjalanan \n  Malam "))
        assertEquals(PlaylistRules.DEFAULT_NAME, PlaylistRules.normalizeName("   "))
        assertEquals(PlaylistRules.MAX_NAME_LENGTH, PlaylistRules.normalizeName("x".repeat(200)).length)
    }

    @Test
    fun `covers group by playlist, skip missing and repeated art, max four`() {
        val thumbs = listOf(
            PlaylistThumb(1, "a"), PlaylistThumb(1, null), PlaylistThumb(1, "b"), PlaylistThumb(1, "a"),
            PlaylistThumb(1, "c"), PlaylistThumb(1, "d"), PlaylistThumb(1, "e"),
            PlaylistThumb(2, null),
        )
        val covers = PlaylistRules.coversByPlaylist(thumbs)
        assertEquals(listOf("a", "b", "c", "d"), covers[1])
        assertEquals(emptyList<String>(), covers[2])
    }
}
