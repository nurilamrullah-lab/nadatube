package com.nadatube.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.nadatube.app.AppContainer
import com.nadatube.app.MainActivity
import com.nadatube.app.NadaTubeApp
import com.nadatube.app.R
import com.nadatube.app.model.SearchFilter
import com.nadatube.app.model.SearchItem
import com.nadatube.app.model.Track
import com.nadatube.app.sponsorblock.SponsorSkipLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Background playback: ExoPlayer inside a MediaLibraryService. Media3 provides the MediaStyle
 * notification, lockscreen controls and headset/Bluetooth media buttons from the session; the
 * library side exposes [AutoBrowseTree] to Android Auto. Car selections become ordinary queue
 * items, so they go through the same stream/cache/SponsorBlock pipeline as the app.
 */
class PlaybackService : MediaLibraryService() {
    private lateinit var container: AppContainer
    private lateinit var player: ExoPlayer
    private lateinit var tree: AutoBrowseTree
    private lateinit var lyricsSubtitle: LyricsSubtitleController
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val effects = AudioEffectsController()
    private val vocalRemover = VocalRemoverProcessor()
    private var sponsorJob: Job? = null
    private var sponsorLoadJob: Job? = null
    private val skippedSegments = mutableSetOf<String>()
    private val retries = mutableMapOf<String, Int>()
    private var autoplayJob: Job? = null
    private var autoplayKey: String? = null
    private var autoplayJobSeed: String? = null

    override fun onCreate() {
        super.onCreate()
        container = (application as NadaTubeApp).container
        player = ExoPlayer.Builder(this, renderersFactory())
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory()))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(listener)

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        tree = AutoBrowseTree(autoLibrary()) { ArtworkProvider.uriFor(this, it) }
        val sessionPlayer = LyricsSessionPlayer(player)
        lyricsSubtitle = LyricsSubtitleController(
            scope, player, sessionPlayer, container.settings.carLyricsEnabled, container.settings.carNextLineEnabled,
        ) {
            container.lyrics.lyrics(it)
        }
        session = MediaLibrarySession.Builder(this, sessionPlayer, LibraryCallback()).setSessionActivity(openApp).build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )

        effects.onPlayerVolume = { player.volume = it }
        scope.launch { container.settings.equalizer.collect { effects.update(it) } }
        scope.launch { container.nowPlaying.vocalRemover.collect { vocalRemover.enabled = it } }
        container.sleepTimer.onExpire = { fadeOutAndPause() }
        effects.attach(player.audioSessionId)
        lyricsSubtitle.start()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        lyricsSubtitle.stop()
        scope.cancel()
        effects.release()
        container.sleepTimer.onExpire = {}
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ pipeline

    private fun renderersFactory() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                // Vocal remover first so the visualizer shows what is actually heard.
                .setAudioProcessors(arrayOf(vocalRemover, TeeAudioProcessor(container.visualizer)))
                .build()
    }

    /** See [StreamDataSources]. */
    private fun dataSourceFactory() = StreamDataSources.create(
        this, container.httpClient, container.streamResolver, container.audioCache,
        container.settings.cacheKey(), { container.settings.quality.value },
    )

    // ------------------------------------------------------------------ Android Auto browsing

    private fun autoLibrary() = object : AutoLibrary {
        override suspend fun recent() = container.library.recentlyPlayed.first()
        override suspend fun favorites() = container.library.favorites.first()
        override suspend fun playlists() = container.library.playlists.first()
        override suspend fun playlistTracks(playlistId: Long) = container.library.playlistTracks(playlistId).first()
        override suspend fun track(videoId: String) = container.library.track(videoId)
        override suspend fun search(query: String) =
            container.innerTube.search(query, SearchFilter.SONGS).items.filterIsInstance<SearchItem.Song>().map { it.track }
    }

    /** Same item shape as the app's own queue (downloads play from disk). */
    private suspend fun playerItem(track: Track, autoplay: Boolean = false): MediaItem =
        MediaItems.from(track, container.library.offlineFile(track.videoId)?.absolutePath, autoplay)

    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(block())
            } catch (e: CancellationException) {
                result.cancel(false)
            } catch (t: Throwable) {
                result.setException(t)
            }
        }
        return result
    }

    private fun <T : Any> libraryFuture(block: suspend () -> LibraryResult<T>): ListenableFuture<LibraryResult<T>> = future {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN)
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            // No "recent media" root for system playback resumption; only the regular browse tree.
            if (params?.isRecent == true) {
                return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            val rootParams = LibraryParams.Builder().setExtras(
                Bundle().apply {
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
                    putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                },
            ).build()
            return Futures.immediateFuture(LibraryResult.ofItem(tree.root(), rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture {
            val children = tree.children(parentId)
                ?: return@libraryFuture LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            LibraryResult.ofItemList(AutoBrowseTree.page(children, page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = libraryFuture {
            tree.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val count = tree.search(query).size
                session.notifySearchResultChanged(browser, query, count, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture {
            val results = tree.lastSearchResults(query) ?: tree.search(query)
            LibraryResult.ofItemList(AutoBrowseTree.page(results, page, pageSize), params)
        }

        /**
         * The app's own controller sends ready-made items (with a URI), which pass through unchanged.
         * Android Auto and other external controllers only send a mediaId or a search query.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
            return future {
                mediaItems.flatMap { item ->
                    if (item.localConfiguration != null) return@flatMap listOf(item)
                    val queue = resolve(item) ?: return@flatMap emptyList()
                    // "Add" on a single song adds only that song, not the rest of its list.
                    val tracks = if (AutoBrowseTree.parseSong(item.mediaId) != null) listOf(queue.tracks[queue.startIndex]) else queue.tracks
                    tracks.map { playerItem(it) }
                }.toMutableList()
            }
        }

        /** Tapping a song in the car queues the list it was shown in, starting at that song. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val single = mediaItems.singleOrNull()
            if (single == null || single.localConfiguration != null) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return future {
                val queue = resolve(single) ?: throw IllegalArgumentException("Nothing to play for '${single.mediaId}'")
                MediaSession.MediaItemsWithStartPosition(queue.tracks.map { playerItem(it, queue.autoplay) }, queue.startIndex, C.TIME_UNSET)
            }
        }

        private suspend fun resolve(item: MediaItem): AutoQueue? {
            if (item.mediaId.isNotEmpty()) return tree.resolveQueue(item.mediaId)
            // Voice "play <query>"; a bare "play music" has no query and resumes recent songs.
            val query = item.requestMetadata.searchQuery
            return if (query.isNullOrBlank()) tree.resolveQueue(AutoBrowseTree.RECENT) else tree.resolveSearchQueue(query)
        }
    }

    // ------------------------------------------------------------------ listeners

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                scope.launch { container.sleepTimer.onTrackEnded() }
            }
            onNewItem(mediaItem)
            extendAutoplay()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            extendAutoplay()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            effects.attach(audioSessionId)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) startSponsorLoop() else sponsorJob?.cancel()
            if (!isPlaying) container.visualizer.reset()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) scope.launch { container.sleepTimer.onTrackEnded() }
            if (playbackState == Player.STATE_READY) {
                player.currentMediaItem?.let { applyNormalization(it.mediaId) }
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val id = player.currentMediaItem?.mediaId ?: return
            val attempts = retries[id] ?: 0
            when (PlaybackRecovery.decide(PlaybackRecovery.httpCode(error), attempts, PlaybackRecovery.isExtractionFailure(error))) {
                // Rejected/expired URL: re-resolve (skipping the client that issued it) and
                // resume where playback stopped; prepare() keeps the current position.
                PlaybackRecovery.Action.REJECT_AND_RETRY -> {
                    container.streamResolver.reject(id)
                    retries[id] = attempts + 1
                    player.prepare()
                }
                PlaybackRecovery.Action.RETRY -> {
                    retries[id] = attempts + 1
                    player.prepare()
                }
                PlaybackRecovery.Action.GIVE_UP -> container.streamResolver.invalidate(id)
            }
        }
    }

    private fun onNewItem(item: MediaItem?) {
        retries.clear()
        skippedSegments.clear()
        container.nowPlaying.segments.value = emptyList()
        sponsorLoadJob?.cancel()
        item ?: return
        val track = MediaItems.toTrack(item)
        scope.launch { runCatching { container.library.recordPlay(track) } }
        sponsorLoadJob = scope.launch {
            if (!container.settings.sponsorBlockEnabled.value) return@launch
            val segments = runCatching { container.sponsorBlock.segments(track.videoId) }.getOrDefault(emptyList())
            if (player.currentMediaItem?.mediaId == track.videoId) container.nowPlaying.segments.value = segments
        }
        applyNormalization(track.videoId)
    }

    /**
     * Autoplay for queues started from search or a single song (phone and car alike): when few songs
     * are left, append related songs for the last one. Lists (playlist, Baru Diputar) carry no
     * autoplay mark and simply end.
     */
    private fun extendAutoplay() {
        val count = player.mediaItemCount
        if (count == 0) return
        val tail = player.getMediaItemAt(count - 1).mediaId
        if (autoplayJob?.isActive == true) {
            if (tail == autoplayJobSeed) return
            autoplayJob?.cancel() // queue replaced while loading
        }
        if (player.currentMediaItemIndex < count - 1 - RelatedQueue.REFILL_THRESHOLD) return
        val items = (0 until count).map(player::getMediaItemAt)
        if (items.none(MediaItems::isAutoplay)) return
        val seed = MediaItems.toTrack(items.last())
        // One attempt per tail song and current position, so a failed lookup is retried on the next
        // song rather than on every timeline event.
        val key = "${seed.videoId}#$count#${player.currentMediaItemIndex}"
        if (key == autoplayKey) return
        autoplayKey = key
        autoplayJobSeed = seed.videoId
        val queued = items.map(MediaItems::toTrack)
        autoplayJob = scope.launch {
            val related = orEmpty { container.innerTube.radio(seed.videoId) }
            val history = orEmpty { container.library.recentlyPlayed.first() }
            val frequent = orEmpty { container.library.mostPlayed(FREQUENT_LIMIT) }
            val next = RelatedQueue.build(seed, related, history, frequent, queued)
            // The queue was replaced (or the tail changed) while loading: drop the stale batch.
            val last = player.mediaItemCount - 1
            if (next.isEmpty() || last < 0 || player.getMediaItemAt(last).mediaId != seed.videoId) return@launch
            next.forEach { runCatching { container.library.remember(it) } }
            player.addMediaItems(next.map { playerItem(it, autoplay = true) })
        }
    }

    private suspend fun <T> orEmpty(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        emptyList()
    }

    private fun applyNormalization(videoId: String) {
        val enabled = container.settings.equalizer.value.normalize
        effects.setNormalizationGain(LoudnessNormalizer.gainDb(container.streamResolver.loudnessDb(videoId), enabled))
    }

    private fun startSponsorLoop() {
        sponsorJob?.cancel()
        sponsorJob = scope.launch {
            while (isActive) {
                checkSponsorSkip()
                delay(250)
            }
        }
    }

    private fun checkSponsorSkip() {
        if (!container.settings.sponsorBlockEnabled.value) return
        val segments = container.nowPlaying.segments.value
        if (segments.isEmpty()) return
        val segment = SponsorSkipLogic.segmentToSkip(
            player.currentPosition, segments, skippedSegments, container.settings.sponsorCategories.value,
        ) ?: return
        skippedSegments += segment.uuid
        val target = SponsorSkipLogic.seekTarget(segment, player.duration.coerceAtLeast(0))
        if (target == null) {
            if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(player.duration)
        } else {
            player.seekTo(target)
        }
        container.nowPlaying.skipped.tryEmit(segment)
    }

    private suspend fun fadeOutAndPause() {
        val start = player.volume
        for (i in 10 downTo 0) {
            player.volume = start * i / 10f
            delay(300)
        }
        player.pause()
        player.volume = start
    }

    private companion object {
        /** Most-played songs used to weight artists in the autoplay queue. */
        const val FREQUENT_LIMIT = 50
    }
}
