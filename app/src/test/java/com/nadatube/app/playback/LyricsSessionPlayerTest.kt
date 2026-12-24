package com.nadatube.app.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.nadatube.app.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LyricsSessionPlayerTest {

    /** Minimal real player with a mutable one-song playlist. */
    private class FakePlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        var item: MediaItem = MediaItems.from(Track("a", "Dahlia", "Sal Priadi"))
            set(value) {
                field = value
                invalidateState()
            }

        var repeat = Player.REPEAT_MODE_OFF
            set(value) {
                field = value
                invalidateState()
            }

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder(item.mediaId).setMediaItem(item).build()))
            .setCurrentMediaItemIndex(0)
            .setRepeatMode(repeat)
            .build()

        override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
    }

    private class Recorder : Player.Listener {
        val metadata = mutableListOf<MediaMetadata>()
        val repeatModes = mutableListOf<Int>()
        var eventsPlayer: Player? = null
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            metadata += mediaMetadata
        }
        override fun onRepeatModeChanged(repeatMode: Int) {
            repeatModes += repeatMode
        }
        override fun onEvents(player: Player, events: Player.Events) {
            eventsPlayer = player
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private val inner = FakePlayer()
    private val player = LyricsSessionPlayer(inner)
    private val recorder = Recorder().also { player.addListener(it); idle() }

    @Test
    fun `active line becomes the title with song and artist below`() {
        player.setLine("a", "Baris satu")
        assertEquals("Baris satu", player.mediaMetadata.title)
        assertEquals("Dahlia • Sal Priadi", player.mediaMetadata.artist)
        assertEquals("Baris satu", recorder.metadata.single().title)

        // Queue items (app UI, history, car queue) keep the real song.
        assertEquals("Dahlia", player.currentMediaItem!!.mediaMetadata.title)
        assertEquals("Sal Priadi", player.currentMediaItem!!.mediaMetadata.artist)
    }

    @Test
    fun `unchanged line does not notify again, clearing restores normal metadata`() {
        player.setLine("a", "Baris satu")
        player.setLine("a", "Baris satu")
        assertEquals(1, recorder.metadata.size)

        player.setLine("a", null)
        assertEquals(2, recorder.metadata.size)
        assertEquals("Dahlia", player.mediaMetadata.title)
        assertEquals("Sal Priadi", player.mediaMetadata.artist)
    }

    @Test
    fun `a line for another song is never shown`() {
        player.setLine("b", "Baris lagu lain")
        assertEquals("Dahlia", player.mediaMetadata.title)
        assertTrue(recorder.metadata.isEmpty())
    }

    @Test
    fun `metadata events from the real player keep the lyric line`() {
        player.setLine("a", "Baris satu")
        inner.item = MediaItems.from(Track("a", "Dahlia", "Sal Priadi", album = "Berhati"))
        idle()
        val last = recorder.metadata.last()
        assertEquals("Baris satu", last.title)
        assertEquals("Berhati", last.albumTitle)
    }

    @Test
    fun `other player events still reach session listeners`() {
        assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode) // SimpleBasePlayer builds its state lazily
        inner.repeat = Player.REPEAT_MODE_ALL
        idle()
        assertEquals(listOf(Player.REPEAT_MODE_ALL), recorder.repeatModes)
        assertTrue(recorder.eventsPlayer === player)
    }

    @Test
    fun `next lyric line is shown below the active line`() {
        player.setLine("a", "Baris satu", "Baris dua")
        assertEquals("Baris satu", player.mediaMetadata.title)
        assertEquals("Baris dua", player.mediaMetadata.artist)
        assertEquals("Baris dua", player.mediaMetadata.subtitle)

        // Only the next line changing is still a visible change.
        player.setLine("a", "Baris satu", null)
        assertEquals(2, recorder.metadata.size)
        assertEquals("Dahlia • Sal Priadi", player.mediaMetadata.artist)
        assertEquals("Dahlia", player.currentMediaItem!!.mediaMetadata.title)
    }

    @Test
    fun `removed listeners stop receiving updates`() {
        player.removeListener(recorder)
        player.setLine("a", "Baris satu")
        idle()
        assertTrue(recorder.metadata.isEmpty())
    }
}
