package com.nadatube.app.playback

import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackServiceTest {
    @Test
    fun `service exposes a media library session for Android Auto`() {
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        val info = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "com.google.android.projection.gearhead", 0, 0, 0, 0, false, android.os.Bundle.EMPTY,
        )
        val session = controller.get().onGetSession(info)
        assertTrue(session is MediaLibraryService.MediaLibrarySession)
        controller.destroy()
    }
}
