package com.nadatube.app.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadatube.app.AppContainer
import com.nadatube.app.data.HistoryTime
import com.nadatube.app.data.PlaylistSummary
import com.nadatube.app.data.db.DownloadStatus
import com.nadatube.app.download.StorageSummary
import com.nadatube.app.ui.components.Artwork
import com.nadatube.app.ui.components.ConfirmDialog
import com.nadatube.app.ui.components.EmptyState
import com.nadatube.app.ui.components.NadaChip
import com.nadatube.app.ui.components.PlaylistCover
import com.nadatube.app.ui.components.PlaylistNameDialog
import com.nadatube.app.ui.components.TrackRow
import com.nadatube.app.ui.components.nadaCard
import com.nadatube.app.ui.components.rememberTrackStates
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.launch

private val FILTERS = listOf("Playlist", "Diunduh", "Favorit", "Riwayat")

/** "Koleksi Kamu": playlists first, then downloads, favorites and play history. */
@Composable
fun LibraryScreen(container: AppContainer, onOpenPlaylist: (Long, String) -> Unit, onOpenHistory: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val downloads by container.library.downloads.collectAsState(initial = emptyList())
    val playlists by container.library.playlists.collectAsState(initial = emptyList())
    val favorites by container.library.favorites.collectAsState(initial = emptyList())
    val history by container.library.history.collectAsState(initial = emptyList())
    val rowState = rememberTrackStates(container)
    val scope = rememberCoroutineScope()
    var storage by remember { mutableStateOf<StorageSummary?>(null) }
    var newPlaylist by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<PlaylistSummary?>(null) }
    var deleting by remember { mutableStateOf<PlaylistSummary?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    LaunchedEffect(downloads) { storage = runCatching { container.storageSummary() }.getOrNull() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Nada.Accent), contentAlignment = Alignment.Center) {
                    Text("N", style = MaterialTheme.typography.titleSmall, color = Nada.OnAccent)
                }
                Spacer(Modifier.width(12.dp))
                Text("Koleksi Kamu", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { newPlaylist = true }) { Icon(Icons.Rounded.Add, "Buat playlist", tint = Nada.Ink, modifier = Modifier.size(28.dp)) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(FILTERS) { i, label -> NadaChip(label, selected = tab == i, onClick = { tab = i }) }
            }
        }
        when (tab) {
            0 -> {
                item {
                    LibraryRow(
                        title = "Baru Diputar", subtitle = "Riwayat • ${history.size} lagu", onClick = onOpenHistory,
                        cover = { IconCover(Icons.Rounded.History) },
                    )
                }
                items(playlists, key = { "pl-${it.id}" }) { p ->
                    PlaylistRow(
                        p, onClick = { onOpenPlaylist(p.id, p.name) },
                        onRename = { renaming = p }, onDelete = { deleting = p },
                    )
                }
                if (playlists.isEmpty()) {
                    item {
                        LibraryRow(
                            title = "Buat playlist", subtitle = "Kumpulkan lagu favoritmu dalam playlist lokal", onClick = { newPlaylist = true },
                            cover = { IconCover(Icons.Rounded.Add) },
                        )
                    }
                }
            }
            1 -> {
                item {
                    storage?.let { Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { StoragePanel(it) { scope.launch { container.clearCache(); storage = container.storageSummary() } } } }
                }
                val playable = downloads.filter { it.isPlayable }.map { it.track }
                if (downloads.isEmpty()) item { EmptyState(Icons.Rounded.CloudDownload, "Belum ada unduhan", "Ketuk ikon unduh pada lagu untuk mendengarkan tanpa internet.") }
                itemsIndexed(downloads, key = { _, d -> "dl-${d.track.videoId}" }) { _, d ->
                    when (d.status) {
                        DownloadStatus.COMPLETED -> TrackRow(
                            d.track, container, state = rowState(d.track).copy(badge = d.formatLabel.ifEmpty { null }, badgeHq = d.bitrateKbps >= 160),
                            onClick = { container.player.play(playable, playable.indexOfFirst { it.videoId == d.track.videoId }.coerceAtLeast(0), withRadio = false) },
                            extraMenu = listOf("Hapus unduhan" to { scope.launch { container.library.deleteDownload(d.track.videoId) }; Unit }),
                        )
                        else -> PendingDownloadRow(d.track.title, d.track.artist, d.track.thumbnailUrl, d.status, d.progress) {
                            scope.launch { container.library.deleteDownload(d.track.videoId) }
                        }
                    }
                }
            }
            2 -> {
                if (favorites.isEmpty()) item { EmptyState(Icons.Rounded.Favorite, "Belum ada favorit", "Ketuk ikon hati di pemutar untuk menyimpan lagu.") }
                itemsIndexed(favorites, key = { _, t -> "fav-${t.videoId}" }) { i, t ->
                    TrackRow(t, container, state = rowState(t), onClick = { container.player.play(favorites, i, withRadio = false) })
                }
            }
            else -> {
                if (history.isEmpty()) item { EmptyState(Icons.Rounded.History, "Riwayat kosong", "Lagu yang kamu putar akan muncul di sini.") }
                else item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { confirmClearHistory = true }) { Text("Hapus riwayat", color = Nada.Muted) }
                    }
                }
                val now = System.currentTimeMillis()
                itemsIndexed(history, key = { _, it -> "h-${it.track.videoId}" }) { i, h ->
                    TrackRow(
                        h.track, container, state = rowState(h.track),
                        subtitle = listOf(h.track.artist, HistoryTime.label(h.playedAt, now)).filter { it.isNotBlank() }.joinToString(" • "),
                        onClick = { container.player.play(history.map { it.track }, i, withRadio = false) },
                    )
                }
            }
        }
    }

    if (newPlaylist) {
        PlaylistNameDialog(title = "Beri nama playlist kamu", confirmLabel = "Buat", onDismiss = { newPlaylist = false }) { name ->
            newPlaylist = false
            scope.launch {
                val id = container.library.createPlaylist(name)
                container.library.playlist(id)?.let { onOpenPlaylist(id, it.name) }
            }
        }
    }
    renaming?.let { p ->
        PlaylistNameDialog(title = "Ganti nama playlist", confirmLabel = "Simpan", initial = p.name, onDismiss = { renaming = null }) { name ->
            renaming = null
            scope.launch { container.library.renamePlaylist(p.id, name) }
        }
    }
    deleting?.let { p ->
        ConfirmDialog(
            title = "Hapus playlist?", text = "\"${p.name}\" akan dihapus dari Koleksi Kamu. Lagu-lagunya tetap ada di riwayat dan unduhan.",
            confirmLabel = "Hapus", onDismiss = { deleting = null },
        ) {
            scope.launch {
                container.library.deletePlaylist(p.id)
                container.messages.tryEmit("Playlist \"${p.name}\" dihapus")
            }
        }
    }
    if (confirmClearHistory) {
        ConfirmDialog(
            title = "Hapus riwayat?", text = "Semua lagu di \"Baru Diputar\" akan dihapus. Playlist, favorit, dan unduhan tidak terpengaruh.",
            confirmLabel = "Hapus", onDismiss = { confirmClearHistory = false },
        ) {
            scope.launch {
                container.library.clearHistory()
                container.messages.tryEmit("Riwayat dihapus")
            }
        }
    }
}

@Composable
private fun IconCover(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.size(60.dp).clip(RoundedCornerShape(6.dp)).background(Nada.AccentSoft2), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Nada.AccentInk, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun LibraryRow(title: String, subtitle: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickableCompat(onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
private fun PlaylistRow(p: PlaylistSummary, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().combinedClickableCompat(onClick, onLongClick = { menu = true }).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaylistCover(p.covers, Modifier.size(60.dp), corner = 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Playlist • ${p.trackCount} lagu", style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Opsi playlist", tint = Nada.Muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Ganti nama") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Hapus playlist") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun StoragePanel(s: StorageSummary, onClearCache: () -> Unit) {
    Column(Modifier.fillMaxWidth().nadaCard().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Nada.Elevated), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Storage, null, tint = Nada.Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Penyimpanan", style = MaterialTheme.typography.titleSmall)
                Text("${StorageSummary.formatBytes(s.freeBytes)} tersedia di perangkat", style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        StorageLine("Unduhan (${s.downloadCount} lagu)", StorageSummary.formatBytes(s.downloadsBytes), s.usedFraction, Nada.Accent)
        Spacer(Modifier.height(10.dp))
        StorageLine(
            "Cache terenkripsi", "${StorageSummary.formatBytes(s.cacheBytes)} / ${StorageSummary.formatBytes(s.cacheLimitBytes)}",
            s.cacheFraction, Nada.Muted,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClearCache) { Text("Bersihkan cache", color = Nada.Accent) }
        }
    }
}

@Composable
private fun StorageLine(label: String, value: String, fraction: Float, color: Color) {
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Nada.InkSoft, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = Nada.Ink)
    }
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { fraction.coerceAtLeast(0.01f) },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
        color = color, trackColor = Nada.Border,
    )
}

@Composable
private fun PendingDownloadRow(title: String, artist: String, thumb: String?, status: DownloadStatus, progress: Float, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(thumb, Modifier.size(48.dp), corner = 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (status) {
                    DownloadStatus.QUEUED -> "Menunggu…"
                    DownloadStatus.DOWNLOADING -> "Mengunduh ${(progress * 100).toInt()}% • $artist"
                    DownloadStatus.FAILED -> "Gagal — akan dicoba lagi"
                    DownloadStatus.COMPLETED -> artist
                },
                style = MaterialTheme.typography.bodySmall, color = if (status == DownloadStatus.FAILED) Nada.Rose else Nada.Muted, maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape), color = Nada.Accent, trackColor = Nada.Border)
        }
        IconButton(onClick = onCancel) {
            Icon(if (status == DownloadStatus.FAILED) Icons.Rounded.ErrorOutline else Icons.Rounded.Delete, "Batalkan", tint = Nada.Muted)
        }
    }
}
