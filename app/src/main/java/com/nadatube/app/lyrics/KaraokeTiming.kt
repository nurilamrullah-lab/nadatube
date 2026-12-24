package com.nadatube.app.lyrics

import com.nadatube.app.model.LyricLine

/**
 * Per-word timing for the karaoke view. LRCLIB lyrics are timed per line only, so each line's span
 * (its timestamp up to the next line's, or the song's end for the last line) is split across its words
 * in proportion to their length. This is an estimate, not real word timing.
 */
object KaraokeTiming {
    data class Word(val text: String, val startMs: Long, val endMs: Long)

    /** Span for the last line when the song duration is unknown or not past the line's start. */
    const val FALLBACK_LAST_LINE_MS = 5_000L

    private val SPACES = Regex("\\s+")

    /** End of line [index]: the next line's timestamp, or the song's end for the last line. */
    fun lineEndMs(lines: List<LyricLine>, index: Int, durationMs: Long): Long {
        val start = lines[index].timeMs
        val end = lines.getOrNull(index + 1)?.timeMs
            ?: durationMs.takeIf { it > start }
            ?: (start + FALLBACK_LAST_LINE_MS)
        return end.coerceAtLeast(start + 1)
    }

    /** Words of line [index] with estimated start/end times; empty for a blank (instrumental) line. */
    fun words(lines: List<LyricLine>, index: Int, durationMs: Long): List<Word> {
        if (index !in lines.indices) return emptyList()
        return split(lines[index].text, lines[index].timeMs, lineEndMs(lines, index, durationMs))
    }

    /** Splits [text] over [startMs]..[endMs], each word getting a share proportional to [weight]. */
    fun split(text: String, startMs: Long, endMs: Long): List<Word> {
        val tokens = text.trim().split(SPACES).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val weights = tokens.map(::weight)
        val total = weights.sum().toDouble()
        val span = (endMs - startMs).coerceAtLeast(0)
        var acc = 0
        return tokens.mapIndexed { i, token ->
            val s = startMs + (span * (acc / total)).toLong()
            acc += weights[i]
            // The last word ends exactly at the line end, free of rounding drift.
            val e = if (i == tokens.lastIndex) startMs + span else startMs + (span * (acc / total)).toLong()
            Word(token, s, e)
        }
    }

    /** Letters and digits count; punctuation does not take singing time. Every word gets at least 1. */
    fun weight(token: String): Int = token.count(Char::isLetterOrDigit).coerceAtLeast(1)

    /** How much of [word] has been sung at [positionMs], 0..1. */
    fun fill(word: Word, positionMs: Long): Float = when {
        positionMs <= word.startMs -> 0f
        positionMs >= word.endMs -> 1f
        else -> (positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)
    }

    /** Index of the word being sung at [positionMs]: -1 before the first, the last one after the line. */
    fun activeWord(words: List<Word>, positionMs: Long): Int {
        if (words.isEmpty() || positionMs < words.first().startMs) return -1
        val i = words.indexOfFirst { positionMs < it.endMs }
        return if (i < 0) words.lastIndex else i
    }
}
