package com.nadatube.app.lyrics

import androidx.media3.common.MediaMetadata
import com.nadatube.app.model.LyricLine

/**
 * Picks the synced lyric line shown on Android Auto's now-playing screen (and the media notification):
 * the line becomes the title, the next lyric line (or "<title> • <artist>") the line below it.
 */
object LyricSubtitle {
    /** Shown for an empty LRC line mid-song (instrumental break). */
    const val INSTRUMENTAL = "♪"

    /** Switch slightly early, like the in-app lyrics view, so the line is up before it is sung. */
    const val LEAD_MS = 300L

    private const val MIN_DELAY_MS = 50L

    /** Re-check at least this often so the line never drifts far from the playhead. */
    const val MAX_DELAY_MS = 2_000L

    /** Text to show at [positionMs], or null for normal metadata (no synced lyrics, or before the first line). */
    fun lineAt(lines: List<LyricLine>, positionMs: Long): String? {
        val i = LrcParser.activeIndex(lines, positionMs + LEAD_MS)
        if (i < 0) return null
        return lines[i].text.trim().ifEmpty { INSTRUMENTAL }
    }

    /**
     * The next sung line after the active one at [positionMs] (instrumental gaps skipped), or null when
     * no line is active yet or none follows.
     */
    fun nextLineAt(lines: List<LyricLine>, positionMs: Long): String? {
        val i = LrcParser.activeIndex(lines, positionMs + LEAD_MS)
        if (i < 0) return null
        return lines.drop(i + 1).firstNotNullOfOrNull { l -> l.text.trim().takeIf { it.isNotEmpty() } }
    }

    /** Playhead position (media time) at which the shown line next changes, or null after the last line. */
    fun nextChangeMs(lines: List<LyricLine>, positionMs: Long): Long? {
        val i = LrcParser.activeIndex(lines, positionMs + LEAD_MS)
        return lines.getOrNull(i + 1)?.let { it.timeMs - LEAD_MS }
    }

    /** Wall-clock wait until [nextMs], accounting for playback speed. */
    fun delayUntil(nextMs: Long, positionMs: Long, speed: Float): Long {
        val media = (nextMs - positionMs).coerceAtLeast(0)
        return (media / speed.coerceAtLeast(0.1f)).toLong().coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
    }

    /** Small line under the lyric: "<title> • <artist>", skipping whichever is blank. */
    fun songLine(title: CharSequence?, artist: CharSequence?): String =
        listOfNotNull(title, artist).map { it.toString().trim() }.filter { it.isNotEmpty() }.joinToString(" • ")

    /**
     * Lyric line as the (large) title; below it the [next] lyric line when given, otherwise the song title
     * and artist. Artwork unchanged.
     */
    fun withLine(base: MediaMetadata, line: String, next: String? = null): MediaMetadata {
        val below = next?.trim()?.takeIf { it.isNotEmpty() } ?: songLine(base.title, base.artist)
        return base.buildUpon()
            .setTitle(line)
            .setDisplayTitle(line)
            .setArtist(below)
            .setSubtitle(below)
            .build()
    }
}
