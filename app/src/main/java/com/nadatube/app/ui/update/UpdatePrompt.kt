package com.nadatube.app.ui.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nadatube.app.update.AppUpdater
import com.nadatube.app.update.InstallState
import com.nadatube.app.update.UpdateInstaller
import com.nadatube.app.update.versionCode

/**
 * The update dialog plus its in-app flow: download into the private cache, verify, ask for the
 * "install unknown apps" permission when needed, then open the system installer. Used for both the
 * launch check and Pengaturan → Cek pembaruan, since both only publish a manifest to [updater].
 */
@Composable
fun UpdatePrompt(updater: AppUpdater, installer: UpdateInstaller, installedVersionName: String, onMessage: (String) -> Unit) {
    val manifest by updater.available.collectAsState()
    val rawState by installer.state.collectAsState()
    val m = manifest ?: return
    val context = LocalContext.current

    LaunchedEffect(m.versionCode) { installer.prepare(m) }

    val install: (java.io.File, Int) -> Unit = { file, versionCode ->
        if (!canInstallPackages(context)) {
            installer.needsPermission()
        } else if (!startActivitySafely(context, installIntent(context, file))) {
            installer.fail(versionCode, "Pemasang aplikasi Android tidak ditemukan di HP ini. Coba \"Unduh lewat browser\".")
        }
    }

    // Coming back from the permission screen continues the install with the file already downloaded.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && installer.state.value is InstallState.NeedsPermission && canInstallPackages(context)) {
                val versionCode = installer.state.value.versionCode ?: return@LifecycleEventObserver
                installer.permissionGranted()?.let { install(it, versionCode) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val state = rawState.takeIf { it.versionCode == m.versionCode } ?: InstallState.Idle
    UpdateDialog(
        m,
        installedVersionName = installedVersionName,
        state = state,
        onDownload = { installer.download(m) },
        onLater = {
            installer.reset()
            updater.dismiss()
        },
        onCancel = { installer.cancel() },
        onInstall = { (state as? InstallState.Ready)?.let { install(it.file, it.versionCode) } },
        onOpenPermissionSettings = {
            if (!startActivitySafely(context, unknownSourcesSettingsIntent(context))) {
                onMessage("Buka Pengaturan → Aplikasi → NadaTube → Pasang aplikasi tidak dikenal, lalu izinkan.")
            }
        },
        onOpenBrowser = {
            if (!openUpdateUrl(context, m.url)) onMessage("Tidak ada browser untuk membuka tautan unduhan")
        },
    )
}
