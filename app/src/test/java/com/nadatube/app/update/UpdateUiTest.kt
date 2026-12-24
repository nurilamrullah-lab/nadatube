package com.nadatube.app.update

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider

import com.nadatube.app.ui.settings.CheckUpdateRow
import com.nadatube.app.ui.theme.NadaTubeTheme
import com.nadatube.app.ui.update.APK_MIME_TYPE
import com.nadatube.app.ui.update.UpdateDialog
import com.nadatube.app.ui.update.installIntent
import com.nadatube.app.ui.update.openUpdateUrl
import com.nadatube.app.ui.update.unknownSourcesSettingsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
        compose.onNode(hasText("Unduh & pasang")).performClick()
        assertTrue(downloaded)

        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        assertTrue(openUpdateUrl(app, m.url))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(m.url, started.dataString)
    }

    private val detailed = UpdateManifest(
        versionCode = 11, versionName = "1.6.1", url = "https://x.test/NadaTube.apk",
        notes = "Ringkasan rilis",
        changelog = listOf("Butir pertama", "Butir kedua"),
    )

    private fun showDialog(m: UpdateManifest, state: InstallState, onAction: (String) -> Unit = {}) {
        compose.setContent {
            NadaTubeTheme {
                UpdateDialog(
                    m, "1.6.0", state,
                    onDownload = { onAction("download") },
                    onLater = { onAction("later") },
                    onCancel = { onAction("cancel") },
                    onInstall = { onAction("install") },
                    onOpenPermissionSettings = { onAction("settings") },
                    onOpenBrowser = { onAction("browser") },
                )
            }
        }
    }

    @Test
    fun `dialog lists notes and every changelog item`() {
        val actions = mutableListOf<String>()
        showDialog(detailed, InstallState.Idle) { actions += it }
        compose.onNode(hasText("Versi 1.6.1")).assertExists()
        compose.onNode(hasText("Ringkasan rilis")).assertExists()
        compose.onNode(hasText("Butir pertama")).assertExists()
        compose.onNode(hasText("Butir kedua")).assertExists()
        compose.onNode(hasText("Unduh & pasang")).performClick()
        compose.onNode(hasText("Unduh lewat browser")).performScrollTo().performClick()
        assertEquals(listOf("download", "browser"), actions)
    }

    @Test
    fun `old manifest without changelog shows notes only`() {
        showDialog(detailed.copy(changelog = emptyList()), InstallState.Idle)
        compose.onNode(hasText("Ringkasan rilis")).assertExists()
        compose.onNode(hasText("Butir pertama")).assertDoesNotExist()
    }

    @Test
    fun `downloading shows percent and can only be cancelled`() {
        val actions = mutableListOf<String>()
        showDialog(detailed, InstallState.Downloading(11, DownloadProgress(5L shl 20, 20L shl 20))) { actions += it }
        compose.onNode(hasText("Mengunduh pembaruan… 25%")).assertExists()
        compose.onNode(hasText("5.0 MB dari 20.0 MB")).assertExists()
        compose.onNode(hasText("Nanti saja")).assertDoesNotExist()
        compose.onNode(hasText("Unduh lewat browser")).assertDoesNotExist()
        compose.onNode(hasText("Batalkan")).performClick()
        assertEquals(listOf("cancel"), actions)
    }

    @Test
    fun `ready, permission and failure states offer the matching action`() {
        val actions = mutableListOf<String>()
        var state by mutableStateOf<InstallState>(InstallState.Ready(11, java.io.File("x.apk")))
        compose.setContent {
            NadaTubeTheme {
                UpdateDialog(
                    detailed, "1.6.0", state,
                    onDownload = { actions += "download" }, onLater = {},
                    onInstall = { actions += "install" }, onOpenPermissionSettings = { actions += "settings" },
                )
            }
        }
        compose.onNode(hasText("Pasang sekarang")).performClick()

        state = InstallState.NeedsPermission(11, java.io.File("x.apk"))
        compose.onNode(hasText("Izinkan NadaTube memasang pembaruan")).assertExists()
        compose.onNode(hasText("Buka pengaturan")).performClick()

        state = InstallState.Failed(11, "File pembaruan tidak lengkap atau rusak. Silakan coba lagi.")
        compose.onNode(hasText("File pembaruan tidak lengkap atau rusak. Silakan coba lagi.")).assertExists()
        compose.onNode(hasText("Coba lagi")).performClick()
        assertEquals(listOf("install", "settings", "download"), actions)
    }

    @Test
    fun `installer intent shares the cached apk through the update provider`() {
        resetFileProviderCache()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val file = java.io.File(app.cacheDir, "updates/NadaTube-11.apk").apply { parentFile!!.mkdirs(); writeText("apk") }
        val intent = installIntent(app, file)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(APK_MIME_TYPE, intent.type)
        assertEquals("content", intent.data!!.scheme)
        assertEquals("${app.packageName}.updates", intent.data!!.authority)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

        val settings = unknownSourcesSettingsIntent(app)
        assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, settings.action)
        assertEquals("package:${app.packageName}", settings.dataString)
    }

    // FileProvider caches its roots statically, but each Robolectric test gets a fresh data directory.
    private fun resetFileProviderCache() {
        val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (field.get(null) as MutableMap<*, *>).clear()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `files outside the update cache cannot be shared`() {
        resetFileProviderCache()
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        installIntent(app, java.io.File(app.filesDir, "NadaTube-11.apk").apply { writeText("apk") })
    }
}
