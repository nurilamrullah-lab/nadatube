package com.nadatube.app.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.nadatube.app.NadaTubeApp
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Serves thumbnails to Android Auto, which only shows browse artwork from local content:// URIs.
 * `content://<pkg>.artwork/<encoded https url>` is downloaded once into the cache and served from disk.
 * Only YouTube image hosts are proxied, so other apps can't use this as a general fetcher.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("read-only")
        val url = remoteUrl(uri) ?: throw FileNotFoundException("unsupported artwork uri")
        val ctx = context ?: throw FileNotFoundException("no context")
        val file = cached(ctx, url)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun cached(ctx: Context, url: String): File {
        val dir = File(ctx.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, sha1(url))
        if (file.length() > 0) return file
        val client = (ctx.applicationContext as NadaTubeApp).container.httpClient
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw FileNotFoundException("HTTP ${response.code}")
                val tmp = File.createTempFile("art", ".tmp", dir)
                tmp.outputStream().use { body.byteStream().copyTo(it) }
                if (!tmp.renameTo(file)) tmp.delete()
            }
        } catch (e: java.io.IOException) {
            throw FileNotFoundException(e.message)
        }
        trim(dir)
        return file.takeIf { it.length() > 0 } ?: throw FileNotFoundException(url)
    }

    private fun trim(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }

    override fun getType(uri: Uri): String = "image/*"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        private const val DIR = "artwork"
        private const val MAX_FILES = 300
        private val ALLOWED_HOSTS = listOf("ytimg.com", "googleusercontent.com", "ggpht.com")

        fun authority(context: Context) = "${context.packageName}.artwork"

        /** Maps a remote thumbnail to a URI Android Auto can display; other URLs are passed through. */
        fun uriFor(context: Context, url: String?): Uri? {
            url ?: return null
            if (!isAllowed(url)) return Uri.parse(url)
            return Uri.Builder().scheme("content").authority(authority(context)).appendPath(url).build()
        }

        internal fun remoteUrl(uri: Uri): String? = uri.lastPathSegment?.takeIf(::isAllowed)

        internal fun isAllowed(url: String): Boolean {
            val parsed = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            val host = parsed.host?.lowercase() ?: return false
            return parsed.scheme == "https" && ALLOWED_HOSTS.any { host == it || host.endsWith(".$it") }
        }

        private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
