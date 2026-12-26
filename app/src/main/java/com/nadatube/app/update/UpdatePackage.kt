package com.nadatube.app.update

import java.io.File

/** What PackageManager could read from a downloaded archive. */
data class ApkInfo(val packageName: String, val versionCode: Long)

/** Outcome of checking a downloaded update; every failure carries a message for the user. */
sealed interface ApkCheck {
    data object Ok : ApkCheck
    data class Invalid(val message: String) : ApkCheck
}

object ApkValidator {
    /** Smaller than any real NadaTube build: catches error pages and truncated files. */
    const val MIN_BYTES = 512L * 1024
    const val MAX_BYTES = 300L * 1024 * 1024

    fun isPlausibleSize(bytes: Long): Boolean = bytes in MIN_BYTES..MAX_BYTES

    /**
     * [expectedBytes] is the server's Content-Length when it sent one; [info] is null when the file
     * could not be parsed as a package at all.
     */
    fun validate(
        fileBytes: Long,
        expectedBytes: Long?,
        info: ApkInfo?,
        expectedPackage: String,
        expectedVersionCode: Int?,
    ): ApkCheck = when {
        !isPlausibleSize(fileBytes) || (expectedBytes != null && expectedBytes > 0 && expectedBytes != fileBytes) ->
            ApkCheck.Invalid("File pembaruan tidak lengkap atau rusak. Silakan coba lagi.")
        info == null ->
            ApkCheck.Invalid("File yang diunduh bukan paket aplikasi yang valid. Silakan coba lagi.")
        info.packageName != expectedPackage ->
            ApkCheck.Invalid("File yang diunduh bukan pembaruan NadaTube.")
        expectedVersionCode != null && info.versionCode != expectedVersionCode.toLong() ->
            ApkCheck.Invalid("Versi file (${info.versionCode}) tidak sama dengan pembaruan yang ditawarkan ($expectedVersionCode). Coba lagi nanti.")
        else -> ApkCheck.Ok
    }

    /**
     * True/false when both certificate sets are known, null when either is unknown (old Android
     * versions cannot always read an archive's signers). Fingerprints are compared as sets.
     */
    fun signersMatch(archive: Set<String>?, installed: Set<String>?): Boolean? {
        if (archive.isNullOrEmpty() || installed.isNullOrEmpty()) return null
        return archive == installed
    }
}

/** Naming and cleanup rules for the private update cache: one `NadaTube-<versionCode>.apk` at most. */
object UpdateCachePolicy {
    private val APK_NAME = Regex("""NadaTube-(\d+)\.apk""")

    fun apkName(versionCode: Int) = "NadaTube-$versionCode.apk"
    fun partName(versionCode: Int) = "NadaTube-$versionCode.apk.part"

    fun versionOf(fileName: String): Int? = APK_NAME.matchEntire(fileName)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Files to remove. Anything that is not a finished update APK goes (partial downloads, stray files);
     * an APK goes once the installed app has reached its version, or when it is not [keepVersionCode].
     */
    fun filesToDelete(fileNames: List<String>, installedVersionCode: Int, keepVersionCode: Int? = null): List<String> =
        fileNames.filter { name ->
            val v = versionOf(name)
            v == null || v <= installedVersionCode || (keepVersionCode != null && v != keepVersionCode)
        }
}

/** The private `cache/updates` directory shared with the installer through FileProvider. */
class UpdateCache(val dir: File) {
    fun apkFile(versionCode: Int) = File(dir, UpdateCachePolicy.apkName(versionCode))
    fun partFile(versionCode: Int) = File(dir, UpdateCachePolicy.partName(versionCode))

    /** Removes everything except, optionally, the finished APK for [keepVersionCode]. Returns deleted names. */
    fun cleanup(installedVersionCode: Int, keepVersionCode: Int? = null): List<String> {
        val names = dir.list()?.toList().orEmpty()
        return UpdateCachePolicy.filesToDelete(names, installedVersionCode, keepVersionCode)
            .filter { File(dir, it).deleteRecursively() }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun ensureDir(): File = dir.apply { mkdirs() }
}
