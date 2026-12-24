package com.nadatube.app.playback

import com.nadatube.app.lyrics.TitleCleaner
import com.nadatube.app.model.Track

/**
 * Builds the autoplay continuation for a queue started from search or a single song, YouTube-style:
 * related songs (YouTube Music radio for the seed) nudged toward artists the owner plays most, with
 * play history as the fallback when the related list is unavailable.
 */
object RelatedQueue {
    /** Songs appended per refill. */
    const val BATCH = 25

    /** Refill when this many songs or fewer are left after the current one. */
    const val REFILL_THRESHOLD = 3

    /** Most recent history entries treated as "just played" and only used as a last resort. */
    const val RECENT_SKIP = 5

    /** Each frequent-artist play count moves a related song this many places up (capped by [MAX_ARTIST_WEIGHT]). */
    private const val ARTIST_BOOST = 2
    private const val MAX_ARTIST_WEIGHT = 3

    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")
    private val ARTIST_SPLIT = Regex("""\s*(?:,|&|\bx\b|\bfeat\.?|\bft\.?|\bdan\b)\s*""", RegexOption.IGNORE_CASE)

    /** Comparable song title: YouTube noise removed, case and punctuation ignored. */
    fun titleKey(track: Track): String =
        TitleCleaner.clean(track.title, track.artist).lowercase().replace(NON_ALNUM, " ").trim()

    /** Main artist only, so "Raisa & Isyana" and "Raisa" count as the same artist. */
    fun artistKey(artist: String): String = artist.split(ARTIST_SPLIT).first().lowercase().replace(NON_ALNUM, " ").trim()

    /**
     * Songs to append after [queued] (the whole current queue, seed included).
     *
     * @param related radio/watch-next list for [seed]; empty when it could not be fetched
     * @param history play history, most recent first
     * @param frequent most-played songs, used to weight artists
     */
    fun build(
        seed: Track,
        related: List<Track>,
        history: List<Track>,
        frequent: List<Track>,
        queued: List<Track>,
        limit: Int = BATCH,
    ): List<Track> {
        val ids = HashSet<String>()
        val titles = HashSet<String>()
        (queued + seed).forEach { ids += it.videoId; titles += titleKey(it) }
        val picked = mutableListOf<Track>()

        fun offer(t: Track) {
            if (picked.size >= limit || t.videoId in ids) return
            // Same title as anything already queued (other artists' covers, re-uploads): skip.
            val title = titleKey(t)
            if (title.isEmpty() || title in titles) return
            ids += t.videoId
            titles += title
            picked += t
        }

        val weight = frequent.map { artistKey(it.artist) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
        related.withIndex()
            .sortedBy { (i, t) -> i - ARTIST_BOOST * minOf(weight[artistKey(t.artist)] ?: 0, MAX_ARTIST_WEIGHT) }
            .forEach { offer(it.value) }

        if (picked.size < limit) {
            val seedArtist = artistKey(seed.artist)
            val (older, recent) = history.drop(RECENT_SKIP) to history.take(RECENT_SKIP)
            val (sameArtist, others) = older.partition { artistKey(it.artist) == seedArtist }
            (sameArtist + others + recent).forEach(::offer)
        }
        return picked
    }
}
