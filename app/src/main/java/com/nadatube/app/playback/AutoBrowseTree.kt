package com.nadatube.app.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.nadatube.app.data.PlaylistSummary
import com.nadatube.app.model.Track
import kotlin.coroutines.cancellation.CancellationException

/** What the car browser can see; backed by [com.nadatube.app.data.LibraryRepository] and the extractor. */
interface AutoLibrary {
    suspend fun recent(): List<Track>
    suspend fun favorites(): List<Track>
    suspend fun playlists(): List<PlaylistSummary>
    suspend fun playlistTracks(playlistId: Long): List<Track>
    suspend fun track(videoId: String): Track?
    suspend fun search(query: String): List<Track>
}

/**
 * A queue to hand to the player: [tracks] starting at [startIndex]. With [autoplay] the player keeps
 * appending related songs instead of ending (see [RelatedQueue]).
 */
data class AutoQueue(val tracks: List<Track>, val startIndex: Int, val autoplay: Boolean = false)

/**
 * Browse tree for Android Auto (MediaLibraryService):
 *
 * ```
 * root
 * ├── Baru Diputar   → tracks
 * ├── Playlist Kamu  → playlists → tracks
 * └── Koleksi        → favorite tracks
 * ```
 *
 * A song's mediaId is `<parentId>/<videoId>`, so tapping it in the car can queue the rest of the
 * list it was shown in. The player itself only ever sees plain videoIds (see [MediaItems.from]).
 */
class AutoBrowseTree(
    private val library: AutoLibrary,
    private val artwork: (String?) -> Uri? = { it?.let(Uri::parse) },
) {
    private var lastSearch: Pair<String, List<Track>> = "" to emptyList()

    fun root(): MediaItem = folder(ROOT, "NadaTube", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** Children of [parentId], or null when the id is unknown. */
    suspend fun children(parentId: String): List<MediaItem>? = when {
        parentId == ROOT -> listOf(
            folder(RECENT, "Baru Diputar", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, listStyle = true),
            folder(PLAYLISTS, "Playlist Kamu", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
            folder(FAVORITES, "Koleksi", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, listStyle = true),
        )
        parentId == PLAYLISTS -> library.playlists().map { p ->
            folder(
                playlistId(p.id), p.name, MediaMetadata.MEDIA_TYPE_PLAYLIST,
                subtitle = "${p.trackCount} lagu", artworkUrl = p.covers.firstOrNull(), listStyle = true,
            )
        }
        parentId == SEARCH -> lastSearch.second.map { song(SEARCH, it) }
        else -> tracksOf(parentId)?.map { song(parentId, it) }
    }

    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return root()
        parseSong(mediaId)?.let { (parent, videoId) ->
            val track = tracksOf(parent)?.firstOrNull { it.videoId == videoId } ?: library.track(videoId) ?: return null
            return song(parent, track)
        }
        children(ROOT)?.firstOrNull { it.mediaId == mediaId }?.let { return it }
        if (playlistIdOf(mediaId) != null) return children(PLAYLISTS)?.firstOrNull { it.mediaId == mediaId }
        return null
    }

    /** Runs a car search; failures yield an empty list rather than an error. */
    suspend fun search(query: String): List<MediaItem> {
        val q = query.trim()
        val tracks = if (q.isEmpty()) emptyList() else try {
            library.search(q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
        lastSearch = q to tracks
        return tracks.map { song(SEARCH, it) }
    }

    fun lastSearchResults(query: String): List<MediaItem>? =
        lastSearch.takeIf { it.first == query.trim() }?.second?.map { song(SEARCH, it) }

    /**
     * What to play for a car-selected [mediaId]: a song in a list (Baru Diputar, playlist, Koleksi)
     * plays from its position in that list, a list plays from the top. A search result plays alone
     * followed by related songs, not by the other results. Null when nothing playable matches.
     */
    suspend fun resolveQueue(mediaId: String): AutoQueue? {
        parseSong(mediaId)?.let { (parent, videoId) ->
            if (parent == SEARCH) {
                val track = lastSearch.second.firstOrNull { it.videoId == videoId } ?: library.track(videoId)
                return track?.let { AutoQueue(listOf(it), 0, autoplay = true) }
            }
            val list = tracksOf(parent).orEmpty()
            val index = list.indexOfFirst { it.videoId == videoId }
            if (index >= 0) return AutoQueue(list, index)
            return library.track(videoId)?.let { AutoQueue(listOf(it), 0, autoplay = true) }
        }
        tracksOf(mediaId)?.let { list -> return list.takeIf { it.isNotEmpty() }?.let { AutoQueue(it, 0) } }
        // A bare videoId, e.g. an external controller replaying an item from the current queue.
        return library.track(mediaId)?.let { AutoQueue(listOf(it), 0, autoplay = true) }
    }

    /** Voice "play …" requests: the top song result, followed by related songs. */
    suspend fun resolveSearchQueue(query: String): AutoQueue? {
        search(query)
        return lastSearch.second.firstOrNull()?.let { AutoQueue(listOf(it), 0, autoplay = true) }
    }

    private suspend fun tracksOf(parentId: String): List<Track>? = when (parentId) {
        RECENT -> library.recent()
        FAVORITES -> library.favorites()
        SEARCH -> lastSearch.second
        else -> playlistIdOf(parentId)?.let { library.playlistTracks(it) }
    }.let { it?.take(MAX_ITEMS) }

    private fun song(parentId: String, track: Track): MediaItem =
        MediaItem.Builder()
            .setMediaId(songId(parentId, track.videoId))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(artwork(track.thumbnailUrl))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build(),
            )
            .build()

    private fun folder(
        id: String,
        title: String,
        type: Int,
        subtitle: String? = null,
        artworkUrl: String? = null,
        listStyle: Boolean = false,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artwork(artworkUrl))
                .setIsPlayable(false)
                .setIsBrowsable(true)
                .setMediaType(type)
                .apply {
                    if (listStyle) {
                        setExtras(
                            Bundle().apply {
                                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                            },
                        )
                    }
                }
                .build(),
        )
        .build()

    companion object {
        const val ROOT = "nadatube:root"
        const val RECENT = "nadatube:recent"
        const val PLAYLISTS = "nadatube:playlists"
        const val FAVORITES = "nadatube:favorites"
        const val SEARCH = "nadatube:search"
        private const val PLAYLIST_PREFIX = "nadatube:playlist:"

        /** Android Auto truncates long lists anyway; this keeps binder payloads small. */
        const val MAX_ITEMS = 100

        fun playlistId(id: Long) = "$PLAYLIST_PREFIX$id"
        fun playlistIdOf(mediaId: String): Long? = mediaId.removePrefix(PLAYLIST_PREFIX).takeIf { mediaId.startsWith(PLAYLIST_PREFIX) }?.toLongOrNull()

        fun songId(parentId: String, videoId: String) = "$parentId/$videoId"

        /** `<parentId>/<videoId>` → (parentId, videoId); videoIds never contain '/'. */
        fun parseSong(mediaId: String): Pair<String, String>? {
            val cut = mediaId.lastIndexOf('/')
            if (cut <= 0 || cut == mediaId.lastIndex) return null
            return mediaId.substring(0, cut) to mediaId.substring(cut + 1)
        }

        /** Applies Media3's page/pageSize to [items]. */
        fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
            if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return if (page <= 0) items else emptyList()
            val from = page.toLong() * pageSize
            if (from >= items.size) return emptyList()
            return items.subList(from.toInt(), minOf(items.size, from.toInt() + pageSize))
        }
    }
}
