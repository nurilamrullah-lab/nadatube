package com.nadatube.app.update

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider

import com.nadatube.app.ui.settings.CheckUpdateRow
import com.nadatube.app.ui.theme.NadaTubeTheme
import com.nadatube.app.ui.update.UpdateDialog
import com.nadatube.app.ui.update.openUpdateUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateUiTest {
    @get:Rule val compose = createComposeRule()
    private val server = MockWebServer()
    private val manifest = """{"versionCode":6,"versionName":"1.3.0","url":"https://168.110.216.189.sslip.io/unduh/NadaTube.apk","notes":"Baru"}"""

    @After fun tearDown() = server.shutdown()

    private fun updater(installed: Int) =
        AppUpdater(UpdateChecker(OkHttpClient(), server.url("/v.json").toString(), installed), CoroutineScope(Dispatchers.Main))

    // The row is tested on its own: clicks inside a ModalBottomSheet window are not delivered under Robolectric.
    private fun showRow(updater: AppUpdater, onDismiss: () -> Unit = {}) {
        compose.setContent { NadaTubeTheme { CheckUpdateRow(updater, onUpdateFound = onDismiss) } }
    }

    // Results are delivered back on the main looper, which Robolectric (paused mode) only runs when idled;
    // compose.waitUntil alone does not idle it, while a real device's looper runs on its own.
    private fun waitOnMainLooper(condition: () -> Boolean) = compose.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun clickCheckAndWaitForToast(): String {
        compose.onNode(hasText("Cek pembaruan")).performClick()
        waitOnMainLooper { ShadowToast.getTextOfLatestToast() != null }
        return ShadowToast.getTextOfLatestToast()
    }

    @Test
    fun `manual check says up to date`() {
        server.enqueue(MockResponse().setBody(manifest))
        showRow(updater(installed = 6))
        assertEquals("Sudah versi terbaru", clickCheckAndWaitForToast())
    }

    @Test
    fun `manual check reports network failure`() {
        server.enqueue(MockResponse().setResponseCode(503))
        showRow(updater(installed = 6))
        assertTrue(clickCheckAndWaitForToast().startsWith("Gagal memeriksa pembaruan"))
    }

    // A slow response makes the click coroutine suspend before the network call finishes, so the
    // result comes back on a background thread unless the UI code returns to the main thread itself.
    @Test
    fun `slow up to date response still toasts on the main thread`() {
        server.enqueue(MockResponse().setBody(manifest).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        showRow(updater(installed = 6))
        assertEquals("Sudah versi terbaru", clickCheckAndWaitForToast())
    }

    @Test
    fun `slow failed response still toasts on the main thread`() {
        server.enqueue(MockResponse().setResponseCode(503).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        showRow(updater(installed = 6))
        assertTrue(clickCheckAndWaitForToast().startsWith("Gagal memeriksa pembaruan"))
    }

    @Test
    fun `slow newer version closes the sheet on the main thread`() {
        server.enqueue(MockResponse().setBody(manifest).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        val u = updater(installed = 5)
        var dismissedOnMain: Boolean? = null
        showRow(u) { dismissedOnMain = Looper.myLooper() == Looper.getMainLooper() }
        compose.onNode(hasText("Cek pembaruan")).performClick()
        waitOnMainLooper { dismissedOnMain != null }
        assertEquals(true, dismissedOnMain)
        assertEquals(6, u.available.value?.versionCode)
    }

    @Test
    fun `manual check with a newer version closes the sheet and raises the dialog`() {
        server.enqueue(MockResponse().setBody(manifest))
        val u = updater(installed = 5)
        var dismissed = false
        showRow(u) { dismissed = true }
        compose.onNode(hasText("Cek pembaruan")).performClick()
        waitOnMainLooper { dismissed }
        assertEquals(6, u.available.value?.versionCode)
        assertEquals(null, ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `dialog buttons and browser intent`() {
        val m = UpdateManifest.parse(manifest)!!
        var downloaded = false
        var later = false
        compose.setContent { NadaTubeTheme { UpdateDialog(m, "1.2.0", onDownload = { downloaded = true }, onLater = { later = true }) } }
        compose.onNode(hasText("Pembaruan tersedia")).assertExists()
        compose.onNode(hasText("Versi 1.3.0")).assertExists()
        compose.onNode(hasText("Versi terpasang: 1.2.0")).assertExists()
        compose.onNode(hasText("Baru")).assertExists()
        compose.onNode(hasText("Nanti saja")).performClick()
        assertTrue(later)
        compose.onNode(hasText("Unduh pembaruan")).performClick()
        assertTrue(downloaded)

        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        assertTrue(openUpdateUrl(app, m.url))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(m.url, started.dataString)
    }
}
