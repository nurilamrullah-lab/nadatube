package com.nadatube.app.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nadatube.app.download.StorageSummary
import com.nadatube.app.ui.theme.Nada
import com.nadatube.app.update.InstallState
import com.nadatube.app.update.UpdateManifest
import java.io.File

@Composable
fun UpdateDialog(
    manifest: UpdateManifest,
    installedVersionName: String,
    state: InstallState = InstallState.Idle,
    onDownload: () -> Unit,
    onLater: () -> Unit,
    onCancel: () -> Unit = {},
    onInstall: () -> Unit = {},
    onOpenPermissionSettings: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
) {
    val busy = state is InstallState.Downloading || state is InstallState.Verifying
    AlertDialog(
        // A running download is stopped only through "Batalkan", never by tapping outside.
        onDismissRequest = { if (!busy) onLater() },
        containerColor = Nada.Elevated,
        icon = {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Nada.AccentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = Nada.Accent)
            }
        },
        title = { Text("Pembaruan tersedia", color = Nada.Ink) },
        text = {
            // Whole body scrolls too, so status and the browser link stay reachable on short screens.
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Versi ${manifest.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Nada.OnAccent,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Nada.Accent).padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Versi terpasang: $installedVersionName",
                    style = MaterialTheme.typography.bodySmall,
                    color = Nada.Muted,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                ReleaseDetails(manifest)
                InstallStatus(state)
                if (state is InstallState.Idle || state is InstallState.Failed || (state as? InstallState.Ready)?.signerMismatch == true) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onOpenBrowser, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(
                            "Unduh lewat browser",
                            style = MaterialTheme.typography.bodySmall,
                            color = Nada.Muted,
                            textDecoration = TextDecoration.Underline,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                InstallState.Idle -> PrimaryButton("Unduh & pasang", onDownload)
                is InstallState.Downloading, is InstallState.Verifying ->
                    TextButton(onClick = onCancel) { Text("Batalkan", color = Nada.Muted) }
                is InstallState.Ready -> PrimaryButton("Pasang sekarang", onInstall)
                is InstallState.NeedsPermission -> PrimaryButton("Buka pengaturan", onOpenPermissionSettings)
                is InstallState.Failed -> PrimaryButton("Coba lagi", onDownload)
            }
        },
        dismissButton = if (busy) null else {
            { TextButton(onClick = onLater) { Text("Nanti saja", color = Nada.Muted) } }
        },
    )
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = Nada.Accent, contentColor = Nada.OnAccent)) {
        Text(label, fontWeight = FontWeight.Bold)
    }
}

/** Notes, then one bullet per changelog entry; scrolls on its own so the buttons stay visible. */
@Composable
private fun ReleaseDetails(manifest: UpdateManifest) {
    if (manifest.notes.isBlank() && manifest.changelog.isEmpty()) return
    Spacer(Modifier.height(14.dp))
    Text("Yang baru", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Nada.Ink)
    Spacer(Modifier.height(4.dp))
    Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
        if (manifest.notes.isNotBlank()) {
            Text(manifest.notes, style = MaterialTheme.typography.bodyMedium, color = Nada.InkSoft)
        }
        if (manifest.changelog.isNotEmpty()) {
            if (manifest.notes.isNotBlank()) Spacer(Modifier.height(8.dp))
            manifest.changelog.forEach { item ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = Nada.Accent, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text(item, style = MaterialTheme.typography.bodyMedium, color = Nada.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun InstallStatus(state: InstallState) {
    when (state) {
        InstallState.Idle -> Unit
        is InstallState.Downloading -> {
            val p = state.progress
            StatusSpacer()
            Text(
                p.percent?.let { "Mengunduh pembaruan… $it%" } ?: "Mengunduh pembaruan…",
                style = MaterialTheme.typography.titleSmall,
                color = Nada.Ink,
            )
            Spacer(Modifier.height(8.dp))
            val percent = p.percent
            if (percent != null) {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Nada.Accent, trackColor = Nada.AccentSoft)
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Nada.Accent, trackColor = Nada.AccentSoft)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                p.total?.let { "${StorageSummary.formatBytes(p.bytes)} dari ${StorageSummary.formatBytes(it)}" } ?: StorageSummary.formatBytes(p.bytes),
                style = MaterialTheme.typography.bodySmall,
                color = Nada.Muted,
            )
        }
        is InstallState.Verifying -> {
            StatusSpacer()
            Text("Memeriksa file pembaruan…", style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Nada.Accent, trackColor = Nada.AccentSoft)
        }
        is InstallState.Ready -> {
            StatusSpacer()
            StatusText("Unduhan selesai dan sudah diperiksa. Ketuk \"Pasang sekarang\", lalu konfirmasi di layar pemasang Android.", Nada.Ink)
            if (state.signerMismatch) SignerWarning()
        }
        is InstallState.NeedsPermission -> {
            StatusSpacer()
            Text("Izinkan NadaTube memasang pembaruan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Nada.Ink)
            Spacer(Modifier.height(4.dp))
            StatusText(
                "Android meminta izin \"Pasang aplikasi tidak dikenal\" untuk NadaTube. Ketuk \"Buka pengaturan\", " +
                    "aktifkan \"Izinkan dari sumber ini\", lalu kembali ke NadaTube. Pemasangan langsung dilanjutkan tanpa mengunduh ulang.",
                Nada.InkSoft,
            )
        }
        is InstallState.Failed -> {
            StatusSpacer()
            StatusText(state.message, Nada.Rose)
        }
    }
}

@Composable
private fun SignerWarning() {
    Spacer(Modifier.height(8.dp))
    StatusText(
        "Tanda tangan pembaruan ini berbeda dengan NadaTube yang terpasang, jadi Android akan menolak menimpanya. " +
            "Hapus NadaTube versi lama dulu, lalu pasang lagi lewat \"Unduh lewat browser\".",
        Nada.AmberInk,
    )
}

@Composable
private fun StatusSpacer() = Spacer(Modifier.height(14.dp))

@Composable
private fun StatusText(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
}

const val APK_MIME_TYPE = "application/vnd.android.package-archive"

fun updateFileAuthority(context: Context) = "${context.packageName}.updates"

/** Hands a cached APK to the system installer through the update FileProvider. */
fun installIntent(context: Context, file: File): Intent {
    val uri = FileProvider.getUriForFile(context, updateFileAuthority(context), file)
    return Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, APK_MIME_TYPE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** The per-app "Install unknown apps" switch for NadaTube. */
fun unknownSourcesSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

fun canInstallPackages(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

fun startActivitySafely(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** Fallback only when the user chooses it: opens the APK URL in the browser. */
fun openUpdateUrl(context: Context, url: String): Boolean =
    startActivitySafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
