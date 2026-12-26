package com.nadatube.app.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateCheckerTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()

    private val manifestJson = """
        {"versionCode": 6, "versionName": "1.3.0", "url": "https://168.110.216.189.sslip.io/unduh/NadaTube.apk", "notes": "Pembaruan otomatis"}
    """.trimIndent()

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.shutdown()

    private fun checker(installed: Int) = UpdateChecker(http, server.url("/unduh/nadatube-version.json").toString(), installed)

    // ---------------------------------------------------------------- parsing

    @Test
    fun `parses a complete manifest`() {
        val m = UpdateManifest.parse(manifestJson)!!
        assertEquals(6, m.versionCode)
        assertEquals("1.3.0", m.versionName)
        assertEquals("https://168.110.216.189.sslip.io/unduh/NadaTube.apk", m.url)
        assertEquals("Pembaruan otomatis", m.notes)
    }

    @Test
    fun `the shipped server manifest is valid and newer than 1_2_0`() {
        val file = listOf("../server/nadatube-version.json", "server/nadatube-version.json").map { java.io.File(it) }.first { it.exists() }
        val m = UpdateManifest.parse(file.readText())!!
        assertTrue(UpdateManifest.isNewer(m, installedVersionCode = 5))
        assertTrue(m.url.startsWith("https://"))
        assertTrue(m.notes.isNotBlank())
    }

    @Test
    fun `the shipped manifest matches this build and carries a changelog`() {
        val file = listOf("../server/nadatube-version.json", "server/nadatube-version.json").map { java.io.File(it) }.first { it.exists() }
        val m = UpdateManifest.parse(file.readText())!!
        assertEquals(com.nadatube.app.BuildConfig.VERSION_CODE, m.versionCode)
        assertEquals(com.nadatube.app.BuildConfig.VERSION_NAME, m.versionName)
        assertTrue(m.changelog.isNotEmpty())
    }

    @Test
    fun `changelog is read as trimmed bullets`() {
        val m = UpdateManifest.parse(
            """{"versionCode":11,"url":"https://x.test/a.apk","notes":"Ringkas","changelog":[" Satu ","","• Dua","- Tiga",5]}""",
        )!!
        assertEquals(listOf("Satu", "Dua", "Tiga"), m.changelog)
        assertEquals("Ringkas", m.notes)
    }

    @Test
    fun `old manifests without changelog and odd changelog shapes still parse`() {
        assertEquals(emptyList<String>(), UpdateManifest.parse(manifestJson)!!.changelog)
        assertEquals(emptyList<String>(), UpdateManifest.parse("""{"versionCode":11,"url":"https://x.test/a.apk","changelog":null}""")!!.changelog)
        assertEquals(emptyList<String>(), UpdateManifest.parse("""{"versionCode":11,"url":"https://x.test/a.apk","changelog":{"a":1}}""")!!.changelog)
        assertEquals(
            listOf("Satu", "Dua"),
            UpdateManifest.parse("""{"versionCode":11,"url":"https://x.test/a.apk","changelog":"Satu\nDua"}""")!!.changelog,
        )
    }

    @Test
    fun `an up to date answer triggers cache cleanup, an update does not`() = runBlocking {
        var cleaned = 0
        server.enqueue(MockResponse().setBody(manifestJson))
        AppUpdater(checker(6), CoroutineScope(Dispatchers.Unconfined)) { cleaned++ }.checkOnLaunch()!!.join()
        assertEquals(1, cleaned)
        server.enqueue(MockResponse().setBody(manifestJson))
        AppUpdater(checker(5), CoroutineScope(Dispatchers.Unconfined)) { cleaned++ }.checkNow()
        assertEquals(1, cleaned)
        server.enqueue(MockResponse().setBody(manifestJson))
        AppUpdater(checker(7), CoroutineScope(Dispatchers.Unconfined)) { cleaned++ }.checkNow()
        assertEquals(2, cleaned)
    }

    @Test
    fun `unknown fields are ignored and optional fields default`() {
        val m = UpdateManifest.parse("""{"versionCode":7,"url":"https://x.test/a.apk","sha256":"abc"}""")!!
        assertEquals(7, m.versionCode)
        assertEquals("7", m.displayName)
        assertEquals("", m.notes)
    }

    @Test
    fun `unusable manifests are rejected`() {
        assertNull(UpdateManifest.parse(""))
        assertNull(UpdateManifest.parse("<html>404</html>"))
        assertNull(UpdateManifest.parse("""{"versionName":"1.3.0","url":"https://x.test/a.apk"}"""))
        assertNull(UpdateManifest.parse("""{"versionCode":"enam","url":"https://x.test/a.apk"}"""))
        assertNull(UpdateManifest.parse("""{"versionCode":6}"""))
        assertNull(UpdateManifest.parse("""{"versionCode":0,"url":"https://x.test/a.apk"}"""))
        assertNull(UpdateManifest.parse("""{"versionCode":6,"url":"file:///sdcard/a.apk"}"""))
        assertNull(UpdateManifest.parse("""{"versionCode":6,"url":"javascript:alert(1)"}"""))
    }

    // ---------------------------------------------------------------- comparison

    @Test
    fun `only a strictly higher versionCode is an update`() {
        val m = UpdateManifest(versionCode = 6, versionName = "1.3.0", url = "https://x.test/a.apk")
        assertTrue(UpdateManifest.isNewer(m, installedVersionCode = 5))
        assertFalse(UpdateManifest.isNewer(m, installedVersionCode = 6))
        assertFalse(UpdateManifest.isNewer(m, installedVersionCode = 7))
    }

    // ---------------------------------------------------------------- network

    @Test
    fun `newer manifest is available`() = runBlocking {
        server.enqueue(MockResponse().setBody(manifestJson))
        val r = checker(installed = 5).check()
        assertEquals(6, (r as UpdateResult.Available).manifest.versionCode)
        assertEquals("/unduh/nadatube-version.json", server.takeRequest().path)
    }

    @Test
    fun `same or older version is up to date`() = runBlocking {
        server.enqueue(MockResponse().setBody(manifestJson))
        assertEquals(UpdateResult.UpToDate, checker(installed = 6).check())
        server.enqueue(MockResponse().setBody(manifestJson))
        assertEquals(UpdateResult.UpToDate, checker(installed = 9).check())
    }

    @Test
    fun `missing manifest, bad body and network errors fail quietly`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(UpdateResult.Failed, checker(5).check())
        server.enqueue(MockResponse().setBody("not json"))
        assertEquals(UpdateResult.Failed, checker(5).check())
        val url = server.url("/x").toString()
        server.shutdown()
        assertEquals(UpdateResult.Failed, UpdateChecker(http, url, 5).check())
    }

    // ---------------------------------------------------------------- session behaviour

    @Test
    fun `automatic check runs once per session and stays silent unless newer`() = runBlocking {
        val updater = AppUpdater(checker(5), CoroutineScope(Dispatchers.Unconfined))
        server.enqueue(MockResponse().setBody(manifestJson))
        updater.checkOnLaunch()!!.join()
        assertNotNull(updater.available.value)

        updater.dismiss() // "Nanti saja"
        assertNull(updater.checkOnLaunch())
        assertNull(updater.available.value)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `automatic check shows nothing on failure or when up to date`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        val failing = AppUpdater(checker(5), CoroutineScope(Dispatchers.Unconfined))
        failing.checkOnLaunch()!!.join()
        assertNull(failing.available.value)

        server.enqueue(MockResponse().setBody(manifestJson))
        val current = AppUpdater(checker(6), CoroutineScope(Dispatchers.Unconfined))
        current.checkOnLaunch()!!.join()
        assertNull(current.available.value)
    }

    @Test
    fun `manual check reopens the dialog after Nanti saja`() = runBlocking {
        val updater = AppUpdater(checker(5), CoroutineScope(Dispatchers.Unconfined))
        server.enqueue(MockResponse().setBody(manifestJson))
        updater.checkOnLaunch()!!.join()
        updater.dismiss()

        server.enqueue(MockResponse().setBody(manifestJson))
        assertTrue(updater.checkNow() is UpdateResult.Available)
        assertEquals("1.3.0", updater.available.value?.versionName)
    }

    @Test
    fun `disabled auto check never hits the network`() {
        val updater = AppUpdater(checker(5), CoroutineScope(Dispatchers.Unconfined))
        updater.autoCheckEnabled = false
        assertNull(updater.checkOnLaunch())
        assertEquals(0, server.requestCount)
    }
}
