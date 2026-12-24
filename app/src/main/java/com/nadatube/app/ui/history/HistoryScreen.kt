package com.nadatube.app.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nadatube.app.AppContainer
import com.nadatube.app.data.HistoryEntry
import com.nadatube.app.data.HistoryTime
import com.nadatube.app.ui.components.ConfirmDialog
import com.nadatube.app.ui.components.EmptyState
import com.nadatube.app.ui.components.TrackRow
import com.nadatube.app.ui.components.rememberTrackStates
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.launch

/** "Baru Diputar": every played song once, newest first; tap to play it again. */
@Composable
fun HistoryScreen(container: AppContainer, onBack: () -> Unit) {
    val history by container.library.history.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali", tint = Nada.Ink) }
            Text("Baru Diputar", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (history.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Hapus riwayat", tint = Nada.Muted) }
            }
        }
        HistoryList(container, history, Modifier.weight(1f))
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Hapus riwayat?",
            text = "Semua lagu di \"Baru Diputar\" akan dihapus. Playlist, favorit, dan unduhan tidak terpengaruh.",
            confirmLabel = "Hapus",
            onDismiss = { confirmClear = false },
        ) {
            scope.launch {
                container.library.clearHistory()
                container.messages.tryEmit("Riwayat dihapus")
            }
        }
    }
}

@Composable
fun HistoryList(container: AppContainer, history: List<HistoryEntry>, modifier: Modifier = Modifier) {
    val rowState = rememberTrackStates(container)
    val now = remember(history) { System.currentTimeMillis() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (history.isEmpty()) {
            item { EmptyState(Icons.Rounded.History, "Riwayat kosong", "Lagu yang kamu putar akan muncul di sini.") }
        }
        itemsIndexed(history, key = { _, it -> "h-${it.track.videoId}" }) { i, h ->
            TrackRow(
                h.track, container, state = rowState(h.track),
                subtitle = listOf(h.track.artist, HistoryTime.label(h.playedAt, now)).filter { it.isNotBlank() }.joinToString(" • "),
                onClick = { container.player.play(history.map { it.track }, i, withRadio = false) },
            )
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}
