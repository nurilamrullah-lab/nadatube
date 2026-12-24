package com.nadatube.app.playback

import androidx.media3.common.AudioAttributes
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import com.nadatube.app.lyrics.LyricSubtitle
import com.nadatube.app.model.LyricLine
import com.nadatube.app.model.Lyrics
import com.nadatube.app.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The player handed to the media session. While a synced lyric line is active it reports the line as
 * the title (the large text on Android Auto's now-playing screen) and, below it, either the next lyric
 * line or "<title> • <artist>"; artwork is untouched. Only the session-level metadata changes:
 * queue items (and therefore the app UI, history and the car's queue/browse lists) keep the real
 * title and artist. The media notification shows the same session metadata.
 */
class LyricsSessionPlayer(player: Player) : ForwardingPlayer(player) {
    private data class Line(val mediaId: String, val text: String, val next: String?)

    private var line: Line? = null
    private val listeners = LinkedHashSet<Player.Listener>()

    /**
     * Shows [text] for [mediaId] with [next] (the upcoming lyric line, or null for title • artist) below
     * it; a null [text] restores the normal metadata. Notifies the session only on a visible change.
     */
    fun setLine(mediaId: String?, text: String?, next: String? = null) {
        val nextLine = if (mediaId != null && text != null) Line(mediaId, text, next) else null
        if (nextLine == line) return
        val before = mediaMetadata
        line = nextLine
        val after = mediaMetadata
        if (before == after) return
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        listeners.toList().forEach {
            it.onMediaMetadataChanged(after)
            it.onEvents(this, events)
        }
    }

    override fun getMediaMetadata(): MediaMetadata {
        val base = super.getMediaMetadata()
        val l = line ?: return base
        // A stale line from the previous song must never be shown over the next one.
        if (currentMediaItem?.mediaId != l.mediaId) return base
        return LyricSubtitle.withLine(base, l.text, l.next)
    }

    override fun addListener(listener: Player.Listener) {
        listeners += listener
        super.addListener(MetadataListener(listener))
    }

    override fun removeListener(listener: Player.Listener) {
        listeners -= listener
        super.removeListener(MetadataListener(listener))
    }

    /**
     * Metadata events from the real player carry its own metadata; substitute ours so the line survives
     * them. Every callback is forwarded explicitly: Kotlin `by` delegation skips Java default methods.
     */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    private inner class MetadataListener(private val d: Player.Listener) : Player.Listener {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = d.onMediaMetadataChanged(this@LyricsSessionPlayer.mediaMetadata)
        override fun onEvents(player: Player, events: Player.Events) = d.onEvents(player, events)
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = d.onTimelineChanged(timeline, reason)
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = d.onMediaItemTransition(mediaItem, reason)
        override fun onTracksChanged(tracks: Tracks) = d.onTracksChanged(tracks)
        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) = d.onPlaylistMetadataChanged(mediaMetadata)
        override fun onIsLoadingChanged(isLoading: Boolean) = d.onIsLoadingChanged(isLoading)
        override fun onLoadingChanged(isLoading: Boolean) = d.onLoadingChanged(isLoading)
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) = d.onAvailableCommandsChanged(availableCommands)
        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) = d.onTrackSelectionParametersChanged(parameters)
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) = d.onPlayerStateChanged(playWhenReady, playbackState)
        override fun onPlaybackStateChanged(playbackState: Int) = d.onPlaybackStateChanged(playbackState)
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = d.onPlayWhenReadyChanged(playWhenReady, reason)
        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = d.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
        override fun onIsPlayingChanged(isPlaying: Boolean) = d.onIsPlayingChanged(isPlaying)
        override fun onRepeatModeChanged(repeatMode: Int) = d.onRepeatModeChanged(repeatMode)
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = d.onShuffleModeEnabledChanged(shuffleModeEnabled)
        override fun onPlayerError(error: PlaybackException) = d.onPlayerError(error)
        override fun onPlayerErrorChanged(error: PlaybackException?) = d.onPlayerErrorChanged(error)
        override fun onPositionDiscontinuity(reason: Int) = d.onPositionDiscontinuity(reason)
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
            d.onPositionDiscontinuity(oldPosition, newPosition, reason)
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = d.onPlaybackParametersChanged(playbackParameters)
        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = d.onSeekBackIncrementChanged(seekBackIncrementMs)
        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) = d.onSeekForwardIncrementChanged(seekForwardIncrementMs)
        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) = d.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
        override fun onVideoSizeChanged(videoSize: VideoSize) = d.onVideoSizeChanged(videoSize)
        override fun onSurfaceSizeChanged(width: Int, height: Int) = d.onSurfaceSizeChanged(width, height)
        override fun onRenderedFirstFrame() = d.onRenderedFirstFrame()
        override fun onAudioSessionIdChanged(audioSessionId: Int) = d.onAudioSessionIdChanged(audioSessionId)
        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) = d.onAudioAttributesChanged(audioAttributes)
        override fun onVolumeChanged(volume: Float) = d.onVolumeChanged(volume)
        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = d.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        override fun onCues(cues: MutableList<Cue>) = d.onCues(cues)
        override fun onCues(cueGroup: CueGroup) = d.onCues(cueGroup)
        override fun onMetadata(metadata: Metadata) = d.onMetadata(metadata)
        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) = d.onDeviceInfoChanged(deviceInfo)
        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = d.onDeviceVolumeChanged(volume, muted)

        override fun equals(other: Any?) = other is MetadataListener && other.d == d
        override fun hashCode() = d.hashCode()
    }
}

/**
 * Drives [LyricsSessionPlayer]: loads synced lyrics for the current song and pushes the active line
 * (plus the next one when [showNext] is on) when it changes (timed to the next LRC timestamp,
 * re-synced on seek, pause, speed and song change).
 */
class LyricsSubtitleController(
    private val scope: CoroutineScope,
    private val player: Player,
    private val output: LyricsSessionPlayer,
    private val enabled: StateFlow<Boolean>,
    private val showNext: StateFlow<Boolean> = MutableStateFlow(false),
    private val fetch: suspend (Track) -> Lyrics?,
) {
    private var mediaId: String? = null
    private var lines: List<LyricLine> = emptyList()
    private var fetchJob: Job? = null
    private var tickJob: Job? = null
    private var settingsJob: Job? = null
    private var nextSettingJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = loadCurrent()
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = reschedule()
        override fun onIsPlayingChanged(isPlaying: Boolean) = reschedule()
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = reschedule()
    }

    fun start() {
        player.addListener(listener)
        settingsJob = scope.launch { enabled.collect { loadCurrent() } }
        nextSettingJob = scope.launch { showNext.collect { update() } }
    }

    fun stop() {
        player.removeListener(listener)
        settingsJob?.cancel()
        nextSettingJob?.cancel()
        fetchJob?.cancel()
        tickJob?.cancel()
    }

    private fun loadCurrent() {
        val item = player.currentMediaItem
        if (!enabled.value || item == null) {
            fetchJob?.cancel()
            mediaId = null
            lines = emptyList()
            reschedule()
            return
        }
        if (item.mediaId == mediaId) return reschedule()
        fetchJob?.cancel()
        val id = item.mediaId
        mediaId = id
        lines = emptyList()
        reschedule()
        val track = MediaItems.toTrack(item)
        fetchJob = scope.launch {
            val result = try {
                fetch(track)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (mediaId != id) return@launch
            lines = result?.lines.orEmpty()
            reschedule()
        }
    }

    private fun reschedule() {
        tickJob?.cancel()
        update()
        if (!player.isPlaying || lines.isEmpty()) return
        tickJob = scope.launch {
            while (isActive) {
                val pos = player.currentPosition
                val next = LyricSubtitle.nextChangeMs(lines, pos) ?: break
                delay(LyricSubtitle.delayUntil(next, pos, player.playbackParameters.speed))
                update()
            }
        }
    }

    private fun update() {
        val current = player.currentMediaItem?.mediaId
        val active = enabled.value && current != null && current == mediaId
        val pos = player.currentPosition
        val text = if (active) LyricSubtitle.lineAt(lines, pos) else null
        val next = if (active && showNext.value) LyricSubtitle.nextLineAt(lines, pos) else null
        output.setLine(current, text, next)
    }
}
