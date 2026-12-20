package com.nadatube.app.ui.collection

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.nadatube.app.AppContainer
import com.nadatube.app.data.db.PlaylistEntity
import com.nadatube.app.model.Track
import com.nadatube.app.ui.components.AccentPlayButton
import com.nadatube.app.ui.components.ConfirmDialog
import com.nadatube.app.ui.components.EmptyState
import com.nadatube.app.ui.components.PlaylistCover
import com.nadatube.app.ui.components.PlaylistNameDialog
import com.nadatube.app.ui.components.TrackRow
import com.nadatube.app.ui.components.formatDuration
import com.nadatube.app.ui.components.rememberTrackStates
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Album / public playlist (kind = album|playlist) or a local playlist (kind = local). */
@Composable
fun CollectionScreen(container: AppContainer, kind: String, id: String, title: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val rowState = rememberTrackStates(container)
    val isLocal = kind == "local"
    val localId = if (isLocal) id.toLongOrNull() else null
    var remote by remember { mutableStateOf<List<Track>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val localFlow = remember(kind, id) { localId?.let { container.library.playlistTracks(it) } ?: flowOf(emptyList()) }
    val local by localFlow.collectAsState(initial = emptyList())
    val playlistFlow = remember(kind, id) { localId?.let { container.library.observePlaylist(it) } ?: flowOf<PlaylistEntity?>(null) }
    val playlist by playlistFlow.collectAsState(initial = null)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(kind, id) {
        if (!isLocal) {
            runCatching { container.innerTube.browse(id) }
                .onSuccess { remote = it }
                .onFailure { error = it.message }
        }
    }
    val tracks = if (isLocal) local else remote.orEmpty()
    val loading = !isLocal && remote == null && error == null
    val name = playlist?.name ?: title

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Nada.AccentSoft2, 0.45f to Nada.Canvas)),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(4.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali", tint = Nada.Ink) }
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PlaylistCover(
                        tracks.mapNotNull { it.thumbnailUrl }.distinct().take(4),
                        Modifier.size(220.dp).shadow(24.dp, RoundedCornerShape(6.dp)), corner = 6.dp,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(name, style = MaterialTheme.typography.headlineSmall, color = Nada.Ink)
                Spacer(Modifier.height(4.dp))
                val total = tracks.sumOf { it.durationMs }
                Text(
                    "${when (kind) { "album" -> "Album"; "local" -> "Playlist kamu"; else -> "Playlist" }} • ${tracks.size} lagu" +
                        if (total > 0) " • ${formatDuration(total)}" else "",
                    style = MaterialTheme.typography.bodySmall, color = Nada.Muted,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { tracks.forEach { container.library.download(it) } } }, enabled = tracks.isNotEmpty()) {
                        Icon(Icons.Rounded.DownloadForOffline, "Unduh semua", tint = Nada.Muted)
                    }
                    if (isLocal) {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Opsi playlist", tint = Nada.Muted) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Ganti nama") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; renaming = true })
                                DropdownMenuItem(text = { Text("Hapus playlist") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; deleting = true })
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { container.player.play(tracks.shuffled(), 0, withRadio = false) }, enabled = tracks.isNotEmpty()) {
                        Icon(Icons.Rounded.Shuffle, "Acak", tint = if (tracks.isNotEmpty()) Nada.Accent else Nada.Faint, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    AccentPlayButton(onClick = { container.player.play(tracks, 0, withRadio = false) }, enabled = tracks.isNotEmpty())
                }
                Spacer(Modifier.height(8.dp))
                if (loading) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Nada.Accent) }
                error?.let { Text("Gagal memuat: $it", color = Nada.Muted) }
            }
            if (isLocal && tracks.isEmpty()) {
                EmptyState(
                    Icons.AutoMirrored.Rounded.QueueMusic, "Playlist ini masih kosong",
                    "Tekan lama sebuah lagu (atau ⋮) di Cari, Baru Diputar, atau pemutar, lalu pilih \"Tambah ke playlist\".",
                )
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.videoId }) { i, t ->
            TrackRow(
                t, container, state = rowState(t), index = i,
                onClick = { container.player.play(tracks, i, withRadio = false) },
                extraMenu = if (localId != null) {
                    listOf("Hapus dari playlist" to { scope.launch { container.library.removeFromPlaylist(localId, t.videoId) }; Unit })
                } else emptyList(),
            )
        }
    }

    if (renaming && localId != null) {
        PlaylistNameDialog(title = "Ganti nama playlist", confirmLabel = "Simpan", initial = name, onDismiss = { renaming = false }) { new ->
            renaming = false
            scope.launch { container.library.renamePlaylist(localId, new) }
        }
    }
    if (deleting && localId != null) {
        ConfirmDialog(
            title = "Hapus playlist?", text = "\"$name\" akan dihapus dari Koleksi Kamu.",
            confirmLabel = "Hapus", onDismiss = { deleting = false },
        ) {
            scope.launch {
                container.library.deletePlaylist(localId)
                container.messages.tryEmit("Playlist \"$name\" dihapus")
                onBack()
            }
        }
    }
}
