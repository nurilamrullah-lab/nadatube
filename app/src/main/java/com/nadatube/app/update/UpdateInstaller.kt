package com.nadatube.app.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A failure whose message is already fit to show the user. */
class UpdateDownloadException(message: String) : IOException(message)

data class DownloadProgress(val bytes: Long, val total: Long?) {
    val percent: Int? get() = total?.takeIf { it > 0 }?.let { (bytes * 100 / it).toInt().coerceIn(0, 100) }
}

class UpdateDownloader(http: OkHttpClient) {
    private val http = http.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    /**
     * Streams [url] into [part], then renames it to [target]. Returns the server's Content-Length (null when
     * absent). The partial file is deleted on any failure or cancellation.
     */
    suspend fun download(
        url: String,
        part: File,
        target: File,
        freeBytes: () -> Long,
        onProgress: (DownloadProgress) -> Unit,
    ): Long? = withContext(Dispatchers.IO) {
        val call = http.newCall(Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build())
        // A blocking read does not notice coroutine cancellation by itself.
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw UpdateDownloadException("Server menolak unduhan (HTTP ${response.code}). Coba lagi nanti.")
                val body = response.body ?: throw UpdateDownloadException("Server tidak mengirim file pembaruan. Coba lagi nanti.")
                val total = body.contentLength().takeIf { it > 0 }
                if (total != null && total > ApkValidator.MAX_BYTES) throw UpdateDownloadException("File pembaruan tidak wajar (terlalu besar). Coba lagi nanti.")
                if (total != null && total > freeBytes()) {
                    throw UpdateDownloadException("Ruang penyimpanan HP tidak cukup untuk mengunduh pembaruan. Kosongkan sebagian ruang lalu coba lagi.")
                }
                onProgress(DownloadProgress(0, total))
                var bytes = 0L
                var lastPercent = -1
                var lastReported = 0L
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            bytes += n
                            if (bytes > ApkValidator.MAX_BYTES) throw UpdateDownloadException("File pembaruan tidak wajar (terlalu besar). Coba lagi nanti.")
                            val progress = DownloadProgress(bytes, total)
                            val percent = progress.percent
                            if (percent != null && percent != lastPercent || percent == null && bytes - lastReported >= 256 * 1024) {
                                lastPercent = percent ?: lastPercent
                                lastReported = bytes
                                onProgress(progress)
                            }
                        }
                    }
                }
                ensureActive()
                if (total != null && bytes != total) throw UpdateDownloadException("Unduhan terputus sebelum selesai. Silakan coba lagi.")
                target.delete()
                if (!part.renameTo(target)) throw UpdateDownloadException("Gagal menyimpan file pembaruan. Silakan coba lagi.")
                total
            }
        } catch (t: Throwable) {
            part.delete()
            throw t
        } finally {
            cancelHandle.dispose()
        }
    }
}

/** Reads metadata from a downloaded archive and from the installed app. */
interface ApkInspector {
    fun inspect(file: File): ApkInfo?
    /** SHA-256 fingerprints of the archive's signers, or null when they cannot be read. */
    fun archiveSigners(file: File): Set<String>?
    fun installedSigners(): Set<String>?
}

@Suppress("DEPRECATION")
class AndroidApkInspector(private val context: Context) : ApkInspector {
    private val pm: PackageManager get() = context.packageManager
    private val signingFlag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    override fun inspect(file: File): ApkInfo? = runCatching {
        pm.getPackageArchiveInfo(file.path, 0)?.let { ApkInfo(it.packageName, PackageInfoCompat.getLongVersionCode(it)) }
    }.getOrNull()

    override fun archiveSigners(file: File): Set<String>? = runCatching { fingerprints(pm.getPackageArchiveInfo(file.path, signingFlag)) }.getOrNull()

    override fun installedSigners(): Set<String>? = runCatching { fingerprints(pm.getPackageInfo(context.packageName, signingFlag)) }.getOrNull()

    private fun fingerprints(info: PackageInfo?): Set<String>? {
        val signatures = when {
            info == null -> null
            Build.VERSION.SDK_INT >= 28 -> info.signingInfo?.apkContentsSigners
            else -> info.signatures
        } ?: return null
        return signatures.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet().ifEmpty { null }
    }
}

sealed interface InstallState {
    data object Idle : InstallState
    data class Downloading(val versionCode: Int, val progress: DownloadProgress) : InstallState
    data class Verifying(val versionCode: Int) : InstallState
    /** Downloaded and verified; [signerMismatch] means Android will refuse it until the old app is removed. */
    data class Ready(val versionCode: Int, val file: File, val signerMismatch: Boolean = false) : InstallState
    /** Waiting for the "install unknown apps" permission; the verified file stays in the cache. */
    data class NeedsPermission(val versionCode: Int, val file: File, val signerMismatch: Boolean = false) : InstallState
    data class Failed(val versionCode: Int, val message: String) : InstallState
}

val InstallState.versionCode: Int?
    get() = when (this) {
        InstallState.Idle -> null
        is InstallState.Downloading -> versionCode
        is InstallState.Verifying -> versionCode
        is InstallState.Ready -> versionCode
        is InstallState.NeedsPermission -> versionCode
        is InstallState.Failed -> versionCode
    }

/** Downloads an update into the private cache, verifies it, and tracks where the install flow stands. */
class UpdateInstaller(
    private val downloader: UpdateDownloader,
    val cache: UpdateCache,
    private val inspector: ApkInspector,
    private val scope: CoroutineScope,
    private val packageName: String,
    private val installedVersionCode: Int,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state.asStateFlow()

    private var job: Job? = null
    private var prepareJob: Job? = null
    private val busy get() = job?.isActive == true

    /** Removes APKs the installed app has already reached and any partial downloads. */
    fun cleanupInstalled(): Job? = if (busy) null else scope.launch(io) { cache.cleanup(installedVersionCode) }

    /** The server has nothing newer, so nothing in the cache is worth keeping. */
    fun clearCache(): Job? = if (busy) null else scope.launch(io) {
        cache.clear()
        _state.value = InstallState.Idle
    }

    /** When the dialog opens: offer to install straight away if this version is already downloaded and valid. */
    fun prepare(manifest: UpdateManifest): Job? {
        val current = _state.value
        if (busy || (current.versionCode == manifest.versionCode && current !is InstallState.Failed)) return null
        _state.value = InstallState.Idle
        prepareJob?.cancel()
        return scope.launch {
            val file = cache.apkFile(manifest.versionCode)
            val ready = withContext(io) { if (file.isFile) verify(file, null, manifest) else null }
            if (ready != null && ready !is InstallState.Failed && !busy) _state.value = ready
        }.also { prepareJob = it }
    }

    fun download(manifest: UpdateManifest): Job? {
        if (busy) return null
        prepareJob?.cancel()
        val v = manifest.versionCode
        _state.value = InstallState.Downloading(v, DownloadProgress(0, null))
        val previous = job
        return scope.launch {
            // A cancelled download may still be deleting its files; let it finish before reusing the cache.
            previous?.cancelAndJoin()
            try {
                withContext(io) {
                    cache.ensureDir()
                    cache.clear()
                }
                val expected = downloader.download(
                    manifest.url, cache.partFile(v), cache.apkFile(v),
                    freeBytes = { cache.dir.usableSpace },
                ) { p -> if (isActive) _state.value = InstallState.Downloading(v, p) }
                _state.value = InstallState.Verifying(v)
                _state.value = withContext(io) { verify(cache.apkFile(v), expected, manifest) }
            } catch (e: CancellationException) {
                withContext(NonCancellable + io) { cache.clear() }
                throw e
            } catch (e: UpdateDownloadException) {
                _state.value = InstallState.Failed(v, e.message.orEmpty())
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                _state.value = InstallState.Failed(v, "Unduhan gagal. Periksa koneksi internet lalu coba lagi.")
            }
        }.also { job = it }
    }

    fun cancel() {
        job?.cancel()
        _state.value = InstallState.Idle
    }

    /** "Nanti saja": forget the flow but keep a verified APK so the next attempt skips the download. */
    fun reset() {
        if (busy) return
        _state.value = InstallState.Idle
    }

    fun needsPermission() {
        (_state.value as? InstallState.Ready)?.let { _state.value = InstallState.NeedsPermission(it.versionCode, it.file, it.signerMismatch) }
    }

    /** Back from settings with the permission granted; returns the file to hand to the installer. */
    fun permissionGranted(): File? {
        val s = _state.value as? InstallState.NeedsPermission ?: return null
        _state.value = InstallState.Ready(s.versionCode, s.file, s.signerMismatch)
        return s.file
    }

    fun fail(versionCode: Int, message: String) {
        _state.value = InstallState.Failed(versionCode, message)
    }

    private fun verify(file: File, expectedBytes: Long?, manifest: UpdateManifest): InstallState {
        val check = ApkValidator.validate(file.length(), expectedBytes, inspector.inspect(file), packageName, manifest.versionCode)
        if (check is ApkCheck.Invalid) {
            file.delete()
            return InstallState.Failed(manifest.versionCode, check.message)
        }
        val mismatch = ApkValidator.signersMatch(inspector.archiveSigners(file), inspector.installedSigners()) == false
        return InstallState.Ready(manifest.versionCode, file, mismatch)
    }
}
