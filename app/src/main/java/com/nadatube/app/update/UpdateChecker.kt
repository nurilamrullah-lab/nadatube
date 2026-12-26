package com.nadatube.app.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Version manifest published next to the APK on the owner's server. */
@Serializable
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String = "",
    val url: String,
    val notes: String = "",
    /** One short line per change; older manifests have none and the dialog shows only [notes]. */
    val changelog: List<String> = emptyList(),
) {
    val displayName: String get() = versionName.ifBlank { versionCode.toString() }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Null for anything unusable: bad JSON, missing fields, non-positive code, non-http(s) URL. */
        fun parse(body: String): UpdateManifest? {
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
            // A malformed changelog must not hide the update itself, so it is normalised before decoding.
            val changelog = changelogItems(obj["changelog"])
            val m = runCatching {
                json.decodeFromJsonElement<UpdateManifest>(JsonObject(obj - "changelog"))
            }.getOrNull() ?: return null
            val url = m.url.trim()
            if (m.versionCode <= 0) return null
            if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) return null
            return m.copy(url = url, versionName = m.versionName.trim(), notes = m.notes.trim(), changelog = changelog)
        }

        private fun changelogItems(element: JsonElement?): List<String> {
            val raw = when (element) {
                is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                is JsonPrimitive -> if (element.isString) element.content.lines() else emptyList()
                else -> emptyList()
            }
            return raw.map { it.trim().replace(BULLET_PREFIX, "").trim() }.filter { it.isNotEmpty() }
        }

        private val BULLET_PREFIX = Regex("^[•*\\-]\\s+")

        fun isNewer(manifest: UpdateManifest, installedVersionCode: Int): Boolean = manifest.versionCode > installedVersionCode
    }
}

sealed interface UpdateResult {
    data class Available(val manifest: UpdateManifest) : UpdateResult
    data object UpToDate : UpdateResult
    /** Network error, HTTP error or an unreadable manifest. */
    data object Failed : UpdateResult
}

class UpdateChecker(
    http: OkHttpClient,
    private val manifestUrl: String,
    private val installedVersionCode: Int,
) {
    private val http = http.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun check(): UpdateResult = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(manifestUrl).cacheControl(CacheControl.FORCE_NETWORK).build()
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use UpdateResult.Failed
                val manifest = UpdateManifest.parse(r.body?.string().orEmpty()) ?: return@use UpdateResult.Failed
                if (UpdateManifest.isNewer(manifest, installedVersionCode)) UpdateResult.Available(manifest) else UpdateResult.UpToDate
            }
        }.getOrDefault(UpdateResult.Failed)
    }
}

/**
 * App-wide update state. The automatic check runs at most once per process, so the dialog is
 * not shown again in the same session after "Nanti saja"; a manual check always shows it.
 */
class AppUpdater(
    private val checker: UpdateChecker,
    private val scope: CoroutineScope,
    /** Called when the server has nothing newer, so leftover update APKs can be removed. */
    private val onUpToDate: () -> Unit = {},
) {
    private val _available = MutableStateFlow<UpdateManifest?>(null)
    val available: StateFlow<UpdateManifest?> = _available.asStateFlow()

    /** Tests turn this off so screen renders never depend on the live manifest. */
    var autoCheckEnabled = true
    private var autoChecked = false

    /** Returns the started job, or null when the check is skipped. */
    fun checkOnLaunch(): Job? {
        if (!autoCheckEnabled || autoChecked) return null
        autoChecked = true
        return scope.launch {
            // Silent on failure / up to date.
            when (val r = checker.check()) {
                is UpdateResult.Available -> _available.value = r.manifest
                UpdateResult.UpToDate -> onUpToDate()
                UpdateResult.Failed -> Unit
            }
        }
    }

    suspend fun checkNow(): UpdateResult = checker.check().also {
        if (it is UpdateResult.Available) _available.value = it.manifest
        if (it == UpdateResult.UpToDate) onUpToDate()
    }

    fun show(manifest: UpdateManifest) { _available.value = manifest }

    fun dismiss() { _available.value = null }
}
