package com.nadatube.app.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadatube.app.update.UpdateManifest
import com.nadatube.app.ui.theme.Nada

@Composable
fun UpdateDialog(
    manifest: UpdateManifest,
    installedVersionName: String,
    onDownload: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        containerColor = Nada.Elevated,
        icon = {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Nada.AccentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = Nada.Accent)
            }
        },
        title = { Text("Pembaruan tersedia", color = Nada.Ink) },
        text = {
            Column(Modifier.fillMaxWidth()) {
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
                if (manifest.notes.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text("Yang baru", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Nada.Ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        manifest.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Nada.InkSoft,
                        modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                colors = ButtonDefaults.buttonColors(containerColor = Nada.Accent, contentColor = Nada.OnAccent),
            ) { Text("Unduh pembaruan", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onLater) { Text("Nanti saja", color = Nada.Muted) } },
    )
}

/** Opens the APK URL in the browser so the user downloads and installs it themselves. */
fun openUpdateUrl(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}
