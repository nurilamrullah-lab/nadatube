package com.nadatube.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nadatube.app.BuildConfig
import com.nadatube.app.data.SettingsStore
import com.nadatube.app.ui.theme.Nada
import com.nadatube.app.ui.theme.ThemeMode
import com.nadatube.app.update.AppUpdater
import com.nadatube.app.update.UpdateResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

fun ThemeMode.icon(): ImageVector = when (this) {
    ThemeMode.LIGHT -> Icons.Rounded.LightMode
    ThemeMode.DARK -> Icons.Rounded.DarkMode
    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
}

/** Header button that shows the active mode and opens the picker. */
@Composable
fun ThemeToggleButton(onClick: () -> Unit, mode: ThemeMode, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(44.dp).clip(CircleShape).background(Nada.AccentSoft),
    ) { Icon(mode.icon(), "Pilih tema: ${mode.label}", tint = Nada.Accent) }
}

/** Header button that opens the settings sheet (theme + app update). */
@Composable
fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(44.dp).clip(CircleShape).background(Nada.Elevated),
    ) { Icon(Icons.Rounded.Settings, "Pengaturan", tint = Nada.Ink) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSheet(settings: SettingsStore, updater: AppUpdater, onDismiss: () -> Unit) {
    val current by settings.themeMode.collectAsState()
    // Open fully so the "Aplikasi" section is not hidden below a half-expanded sheet.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Nada.Card) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Pengaturan", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text("Tampilan", style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
            Text("Pilihan tersimpan dan dipakai lagi saat aplikasi dibuka.", style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
            Spacer(Modifier.height(8.dp))
            ThemeMode.entries.forEach { mode ->
                val selected = mode == current
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, if (selected) Nada.Accent else Nada.Border, RoundedCornerShape(16.dp))
                        .background(if (selected) Nada.AccentSoft else Nada.Canvas)
                        .clickable { settings.setThemeMode(mode) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(mode.icon(), null, tint = if (selected) Nada.Accent else Nada.InkSoft)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(mode.label, style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
                    }
                    if (selected) Icon(Icons.Rounded.Check, "Dipilih", tint = Nada.Accent)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Android Auto", style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
            Spacer(Modifier.height(8.dp))
            CarLyricsRow(settings)
            Spacer(Modifier.height(18.dp))
            Text("Aplikasi", style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
            Spacer(Modifier.height(8.dp))
            CheckUpdateRow(updater, onUpdateFound = onDismiss)
        }
    }
}

@Composable
private fun CarLyricsRow(settings: SettingsStore) {
    val enabled by settings.carLyricsEnabled.collectAsState()
    val nextLine by settings.carNextLineEnabled.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingToggleRow(
            Icons.Rounded.Lyrics,
            "Tampilkan lirik di Android Auto",
            "Baris lirik tampil besar di layar mobil, judul dan artis di bawahnya. Juga berlaku di notifikasi HP.",
            enabled,
            settings::setCarLyricsEnabled,
        )
        SettingToggleRow(
            Icons.Rounded.Subtitles,
            "Tampilkan baris lirik berikutnya",
            if (enabled) "Baris berikutnya menggantikan judul • artis di bawah lirik, supaya penumpang bisa ikut bernyanyi."
            else "Aktif bila lirik di Android Auto dinyalakan.",
            nextLine,
            settings::setCarNextLineEnabled,
            enabled = enabled,
        )
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val on = checked && enabled
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Nada.Border, RoundedCornerShape(16.dp))
            .background(Nada.Canvas)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (on) Nada.Accent else Nada.InkSoft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) Nada.Ink else Nada.Muted)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
        }
        Spacer(Modifier.width(8.dp))
        // The row handles the toggle so the whole card is one accessible switch.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Nada.Accent))
    }
}

@Composable
internal fun CheckUpdateRow(updater: AppUpdater, onUpdateFound: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Nada.Border, RoundedCornerShape(16.dp))
            .background(Nada.Canvas)
            .clickable(enabled = !checking) {
                checking = true
                // Pin to the main thread: the composition scope's dispatcher may resume on the thread that
                // finished the network call, and Toast / sheet state must only be touched on the main thread.
                scope.launch(Dispatchers.Main.immediate) {
                    val result = updater.checkNow()
                    checking = false
                    when (result) {
                        // The update dialog itself is shown by the app shell; close the sheet so it is not hidden.
                        is UpdateResult.Available -> onUpdateFound()
                        UpdateResult.UpToDate -> Toast.makeText(context, "Sudah versi terbaru", Toast.LENGTH_SHORT).show()
                        UpdateResult.Failed -> Toast.makeText(context, "Gagal memeriksa pembaruan. Periksa koneksi internet.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.SystemUpdate, null, tint = Nada.InkSoft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Cek pembaruan", style = MaterialTheme.typography.titleSmall, color = Nada.Ink)
            Text(
                if (checking) "Memeriksa…" else "Versi terpasang ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = Nada.Muted,
            )
        }
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = Nada.Accent, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.ChevronRight, null, tint = Nada.Muted)
        }
    }
}
