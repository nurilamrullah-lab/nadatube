package com.nadatube.app.data

import com.nadatube.app.data.db.PlaylistThumb
import com.nadatube.app.model.Track

/** A play-history row as the UI shows it. */
data class HistoryEntry(val track: Track, val playedAt: Long)

/** A local playlist with what Library/Beranda need to render it. */
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int,
    /** Up to four distinct thumbnails in playlist order: one is a cover, four make a collage. */
    val covers: List<String>,
)

object PlaylistRules {
    const val DEFAULT_NAME = "Playlist baru"
    const val MAX_NAME_LENGTH = 60
    const val MAX_COVERS = 4

    fun normalizeName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH).trim().ifEmpty { DEFAULT_NAME }

    fun coversByPlaylist(thumbs: List<PlaylistThumb>): Map<Long, List<String>> =
        thumbs.groupBy { it.playlistId }
            .mapValues { (_, rows) -> rows.mapNotNull { it.thumbnailUrl }.distinct().take(MAX_COVERS) }
}

object HistoryTime {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    /** Short Indonesian "time ago" label, e.g. "5 mnt lalu", "Kemarin", "3 Des". */
    fun label(playedAt: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val diff = (now - playedAt).coerceAtLeast(0)
        val days = dayIndex(now, zone) - dayIndex(playedAt, zone)
        return when {
            diff < MINUTE -> "Baru saja"
            diff < HOUR -> "${diff / MINUTE} mnt lalu"
            days == 0L -> "${diff / HOUR} jam lalu"
            days == 1L -> "Kemarin"
            days < 7 -> "$days hari lalu"
            else -> {
                val c = java.util.Calendar.getInstance(zone).apply { timeInMillis = playedAt }
                val n = java.util.Calendar.getInstance(zone).apply { timeInMillis = now }
                val base = "${c.get(java.util.Calendar.DAY_OF_MONTH)} ${MONTHS[c.get(java.util.Calendar.MONTH)]}"
                if (c.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR)) base else "$base ${c.get(java.util.Calendar.YEAR)}"
            }
        }
    }

    private fun dayIndex(ms: Long, zone: java.util.TimeZone): Long = Math.floorDiv(ms + zone.getOffset(ms), DAY)
}
