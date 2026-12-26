package com.nadatube.app.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class UpdateInstallerTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val apkBytes = 1 shl 20

    /** Stands in for PackageManager: any file of the right size "is" NadaTube [version]. */
    private class FakeInspector(var info: ApkInfo? = ApkInfo("com.nadatube.app", 11), var signers: Set<String>? = setOf("key")) : ApkInspector {
        val inspected = mutableListOf<File>()
        override fun inspect(file: File) = info.also { inspected += file }
        override fun archiveSigners(file: File) = signers
        override fun installedSigners() = setOf("key")
    }

    private lateinit var cache: UpdateCache
    private val inspector = FakeInspector()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Before fun setUp() {
        server.start()
        cache = UpdateCache(tmp.newFolder("updates"))
    }

    @After fun tearDown() = server.shutdown()

    private fun manifest(code: Int = 11) = UpdateManifest(code, "1.6.1", server.url("/unduh/NadaTube.apk").toString())
    private fun installer(installed: Int = 10) =
        UpdateInstaller(UpdateDownloader(OkHttpClient()), cache, inspector, scope, "com.nadatube.app", installed)

    private fun apkResponse(size: Int = apkBytes) = MockResponse().setBody(Buffer().write(ByteArray(size) { (it % 251).toByte() }))

    private fun files() = cache.dir.list()!!.sorted()

    @Test
    fun `download lands in the private cache, reports progress and becomes ready`() = runBlocking {
        server.enqueue(apkResponse())
        val u = installer()
        u.download(manifest())!!.join()

        val ready = u.state.value as InstallState.Ready
        assertEquals(cache.apkFile(11), ready.file)
        assertEquals(apkBytes.toLong(), ready.file.length())
        assertFalse(ready.signerMismatch)
        assertEquals(listOf("NadaTube-11.apk"), files())
        assertEquals("/unduh/NadaTube.apk", server.takeRequest().path)
    }

    @Test
    fun `downloader reports rising percentages up to 100`() = runBlocking {
        server.enqueue(apkResponse())
        val seen = mutableListOf<DownloadProgress>()
        val total = UpdateDownloader(OkHttpClient()).download(
            manifest().url, cache.partFile(11), cache.apkFile(11), freeBytes = { Long.MAX_VALUE },
        ) { seen += it }
        assertEquals(apkBytes.toLong(), total)
        assertEquals(0, seen.first().percent)
        assertEquals(100, seen.last().percent)
        assertEquals(seen.map { it.percent }, seen.map { it.percent }.sortedBy { it })
        assertFalse(cache.partFile(11).exists())
    }

    @Test
    fun `not enough free space fails before writing`() = runBlocking {
        server.enqueue(apkResponse())
        val u = UpdateDownloader(OkHttpClient())
        val error = runCatching {
            u.download(manifest().url, cache.partFile(11), cache.apkFile(11), freeBytes = { 1024 }) {}
        }.exceptionOrNull()
        assertTrue(error is UpdateDownloadException && error.message!!.contains("Ruang penyimpanan"))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `old leftovers are removed before a new download`() = runBlocking {
        cache.apkFile(9).writeText("old")
        cache.partFile(10).writeText("half")
        server.enqueue(apkResponse())
        installer().download(manifest())!!.join()
        assertEquals(listOf("NadaTube-11.apk"), files())
    }

    @Test
    fun `an unreadable package is deleted and offered for retry`() = runBlocking {
        inspector.info = null
        server.enqueue(apkResponse())
        val u = installer()
        u.download(manifest())!!.join()
        val failed = u.state.value as InstallState.Failed
        assertTrue(failed.message.contains("bukan paket aplikasi"))
        assertEquals(emptyList<String>(), files())

        inspector.info = ApkInfo("com.nadatube.app", 11)
        server.enqueue(apkResponse())
        u.download(manifest())!!.join()
        assertTrue(u.state.value is InstallState.Ready)
    }

    @Test
    fun `a tiny body such as an error page is rejected`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>Not here</html>"))
        val u = installer()
        u.download(manifest())!!.join()
        assertTrue((u.state.value as InstallState.Failed).message.contains("rusak"))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `http errors become a readable failure`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        val u = installer()
        u.download(manifest())!!.join()
        assertTrue((u.state.value as InstallState.Failed).message.contains("HTTP 404"))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `cancelling stops the download and leaves no files`() = runBlocking {
        server.enqueue(apkResponse(4 shl 20).throttleBody(64 * 1024, 50, TimeUnit.MILLISECONDS))
        val u = installer()
        val job = u.download(manifest())!!
        withTimeout(10_000) {
            while ((u.state.value as? InstallState.Downloading)?.progress?.bytes?.let { it > 0 } != true) delay(10)
        }
        u.cancel()
        assertEquals(InstallState.Idle, u.state.value)
        withTimeout(10_000) { job.join() }
        assertEquals(InstallState.Idle, u.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `an already downloaded valid apk is reused without downloading again`() = runBlocking {
        cache.apkFile(11).writeBytes(ByteArray(apkBytes))
        val u = installer()
        u.prepare(manifest())!!.join()
        assertTrue(u.state.value is InstallState.Ready)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a broken cached apk is discarded when the dialog opens`() = runBlocking {
        cache.apkFile(11).writeText("broken")
        val u = installer()
        u.prepare(manifest())!!.join()
        assertEquals(InstallState.Idle, u.state.value)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `permission detour keeps the downloaded file`() = runBlocking {
        server.enqueue(apkResponse())
        val u = installer()
        u.download(manifest())!!.join()
        u.needsPermission()
        val waiting = u.state.value as InstallState.NeedsPermission
        assertEquals(cache.apkFile(11), waiting.file)
        assertEquals(cache.apkFile(11), u.permissionGranted())
        assertTrue(u.state.value is InstallState.Ready)
        assertTrue(cache.apkFile(11).exists())
    }

    @Test
    fun `a different signing key is flagged before installing`() = runBlocking {
        inspector.signers = setOf("other-key")
        server.enqueue(apkResponse())
        val u = installer()
        u.download(manifest())!!.join()
        assertTrue((u.state.value as InstallState.Ready).signerMismatch)
    }

    @Test
    fun `after the update is installed its apk is cleaned up`() = runBlocking {
        cache.apkFile(11).writeText("apk")
        installer(installed = 11).cleanupInstalled()!!.join()
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `an up to date check clears the cache`() = runBlocking {
        cache.apkFile(12).writeText("apk from a withdrawn release")
        installer(installed = 11).clearCache()!!.join()
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun `progress percent is clamped and unknown without a length`() {
        assertEquals(50, DownloadProgress(5, 10).percent)
        assertEquals(100, DownloadProgress(12, 10).percent)
        assertEquals(null, DownloadProgress(5, null).percent)
    }
}
