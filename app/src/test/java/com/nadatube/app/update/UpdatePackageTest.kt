package com.nadatube.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdatePackageTest {
    @get:Rule val tmp = TemporaryFolder()

    private val okSize = 20L shl 20
    private val pkg = "com.nadatube.app"

    // ---------------------------------------------------------------- package validation

    @Test
    fun `a complete apk for this package and version is accepted`() {
        assertEquals(ApkCheck.Ok, ApkValidator.validate(okSize, okSize, ApkInfo(pkg, 11), pkg, 11))
        assertEquals(ApkCheck.Ok, ApkValidator.validate(okSize, null, ApkInfo(pkg, 11), pkg, null))
    }

    @Test
    fun `implausible or truncated sizes are rejected before parsing`() {
        val info = ApkInfo(pkg, 11)
        assertTrue(ApkValidator.validate(0, null, info, pkg, 11) is ApkCheck.Invalid)
        assertTrue(ApkValidator.validate(4_096, null, info, pkg, 11) is ApkCheck.Invalid) // e.g. an HTML error page
        assertTrue(ApkValidator.validate(ApkValidator.MAX_BYTES + 1, null, info, pkg, 11) is ApkCheck.Invalid)
        assertTrue(ApkValidator.validate(okSize - 1, okSize, info, pkg, 11) is ApkCheck.Invalid)
    }

    @Test
    fun `unreadable, foreign or wrong version packages are rejected with Indonesian messages`() {
        val unreadable = ApkValidator.validate(okSize, okSize, null, pkg, 11) as ApkCheck.Invalid
        assertTrue(unreadable.message.contains("bukan paket aplikasi"))
        val foreign = ApkValidator.validate(okSize, okSize, ApkInfo("com.other", 11), pkg, 11) as ApkCheck.Invalid
        assertTrue(foreign.message.contains("bukan pembaruan NadaTube"))
        val stale = ApkValidator.validate(okSize, okSize, ApkInfo(pkg, 10), pkg, 11) as ApkCheck.Invalid
        assertTrue(stale.message.contains("(10)") && stale.message.contains("(11)"))
    }

    @Test
    fun `signer comparison is only decisive when both sides are known`() {
        assertEquals(true, ApkValidator.signersMatch(setOf("aa"), setOf("aa")))
        assertEquals(false, ApkValidator.signersMatch(setOf("aa"), setOf("bb")))
        assertNull(ApkValidator.signersMatch(null, setOf("aa")))
        assertNull(ApkValidator.signersMatch(emptySet(), setOf("aa")))
        assertNull(ApkValidator.signersMatch(setOf("aa"), null))
    }

    // ---------------------------------------------------------------- cache policy

    @Test
    fun `cache names round trip and stray names are not versions`() {
        assertEquals("NadaTube-11.apk", UpdateCachePolicy.apkName(11))
        assertEquals(11, UpdateCachePolicy.versionOf("NadaTube-11.apk"))
        assertNull(UpdateCachePolicy.versionOf("NadaTube-11.apk.part"))
        assertNull(UpdateCachePolicy.versionOf("other.apk"))
    }

    @Test
    fun `installed versions, partial downloads and strays are cleaned, newer apks kept`() {
        val names = listOf("NadaTube-10.apk", "NadaTube-11.apk", "NadaTube-12.apk", "NadaTube-12.apk.part", "junk.tmp")
        assertEquals(
            listOf("NadaTube-10.apk", "NadaTube-11.apk", "NadaTube-12.apk.part", "junk.tmp"),
            UpdateCachePolicy.filesToDelete(names, installedVersionCode = 11),
        )
        // Before a new download only the requested version may survive.
        assertEquals(
            listOf("NadaTube-10.apk", "NadaTube-11.apk", "NadaTube-12.apk.part", "junk.tmp"),
            UpdateCachePolicy.filesToDelete(names, installedVersionCode = 9, keepVersionCode = 12),
        )
    }

    @Test
    fun `once the update is installed nothing is left behind`() {
        val dir = tmp.newFolder("updates")
        val cache = UpdateCache(dir)
        cache.apkFile(11).writeText("apk")
        cache.partFile(12).writeText("part")
        assertEquals(setOf("NadaTube-11.apk", "NadaTube-12.apk.part"), cache.cleanup(installedVersionCode = 11).toSet())
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun `a not yet installed update survives the launch cleanup`() {
        val cache = UpdateCache(tmp.newFolder("updates"))
        cache.apkFile(11).writeText("apk")
        cache.cleanup(installedVersionCode = 10)
        assertTrue(cache.apkFile(11).exists())
        cache.clear()
        assertFalse(cache.apkFile(11).exists())
    }

    @Test
    fun `cleanup of a missing directory is a no-op`() {
        assertEquals(emptyList<String>(), UpdateCache(tmp.root.resolve("absent")).cleanup(11))
    }
}
