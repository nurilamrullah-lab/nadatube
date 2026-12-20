package com.nadatube.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nadatube.app.AppContainer
import com.nadatube.app.data.PlaylistSummary
import com.nadatube.app.model.Track
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.launch

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Nada.Elevated, Nada.Border))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = Nada.Faint)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Playlist cover: a 2×2 collage once there are four distinct thumbnails, otherwise the first one. */
@Composable
fun PlaylistCover(covers: List<String>, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    if (covers.size < 4) {
        Artwork(covers.firstOrNull(), modifier, corner)
        return
    }
    Column(modifier.clip(RoundedCornerShape(corner)).background(Nada.Elevated)) {
        covers.take(4).chunked(2).forEach { row ->
            Row(Modifier.weight(1f)) {
                row.forEach { url -> Artwork(url, Modifier.weight(1f).fillMaxSize(), corner = 0.dp) }
            }
        }
    }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = Nada.Ink, background: Color = Nada.Elevated, dot: Boolean = false) {
    Row(
        modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** Spotify-style filter chip: green when selected, raised grey otherwise. */
@Composable
fun NadaChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(if (selected) Nada.Accent else Nada.Elevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) Nada.OnAccent else Nada.Ink, maxLines = 1)
    }
}

/** "HQ 160k Opus" style badge. */
@Composable
fun QualityBadge(label: String, hq: Boolean = true, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (hq) Nada.AccentSoft else Nada.Elevated)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hq) {
            Text("HQ", style = MaterialTheme.typography.labelSmall, color = Nada.AccentInk, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (hq) Nada.AccentInk else Nada.Muted)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Nada.Ink, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, style = MaterialTheme.typography.labelLarge, color = Nada.Muted,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/** Card surface used across screens. */
fun Modifier.nadaCard(corner: Dp = 8.dp): Modifier =
    this.clip(RoundedCornerShape(corner)).background(Nada.Card)

/** Little animated equalizer shown on the currently playing row. */
@Composable
fun PlayingBars(modifier: Modifier = Modifier, playing: Boolean = true, color: Color = Nada.Accent) {
    val t = rememberInfiniteTransition(label = "bars")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Canvas(modifier.size(14.dp)) {
        val w = size.width / 5
        for (i in 0 until 3) {
            val p = if (playing) (kotlin.math.sin((phase + i * 0.33f) * 2 * Math.PI).toFloat() + 1f) / 2f else 0.3f
            val h = size.height * (0.3f + 0.7f * p)
            drawRoundRect(color, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

data class TrackRowState(
    val isCurrent: Boolean = false,
    val isPlaying: Boolean = false,
    val isFavorite: Boolean = false,
    val isDownloaded: Boolean = false,
    val badge: String? = null,
    val badgeHq: Boolean = true,
)

/** Spotify-style song row; tap plays, long-press or ⋮ opens the song menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    container: AppContainer,
    modifier: Modifier = Modifier,
    state: TrackRowState = TrackRowState(),
    index: Int? = null,
    onClick: () -> Unit,
    showQuickActions: Boolean = false,
    subtitle: String? = null,
    extraMenu: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var playlistSheet by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }, onLongClickLabel = "Opsi lagu")
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(28.dp)) {
                if (state.isCurrent) PlayingBars(playing = state.isPlaying)
                else Text("${index + 1}", style = MaterialTheme.typography.bodyMedium, color = Nada.Muted)
            }
        }
        Artwork(track.thumbnailUrl, Modifier.size(48.dp), corner = 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, style = MaterialTheme.typography.bodyLarge,
                color = if (state.isCurrent) Nada.Accent else Nada.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.isCurrent && index == null) PlayingBars(playing = state.isPlaying, modifier = Modifier.size(12.dp))
                if (state.isDownloaded && !showQuickActions) Icon(Icons.Rounded.CheckCircle, "Tersedia offline", tint = Nada.Accent, modifier = Modifier.size(14.dp))
                if (state.badge != null) QualityBadge(state.badge, hq = state.badgeHq)
                Text(
                    subtitle ?: listOfNotNull(track.artist.ifEmpty { null }, formatDuration(track.durationMs).takeIf { track.durationMs > 0 }).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showQuickActions) {
            IconButton(onClick = { container.player.addToQueue(track) }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Tambah ke antrean", tint = Nada.Muted)
            }
            IconButton(onClick = { scope.launch { container.library.download(track) } }, modifier = Modifier.size(38.dp)) {
                Icon(
                    if (state.isDownloaded) Icons.Rounded.CheckCircle else Icons.Rounded.DownloadForOffline,
                    "Unduh offline", tint = if (state.isDownloaded) Nada.Accent else Nada.Muted,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(if (showQuickActions) 36.dp else 44.dp)) { Icon(Icons.Rounded.MoreVert, "Opsi", tint = Nada.Muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Putar") }, leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) }, onClick = { menu = false; onClick() })
                DropdownMenuItem(text = { Text("Tambah ke playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) }, onClick = { menu = false; playlistSheet = true })
                DropdownMenuItem(text = { Text("Putar berikutnya") }, leadingIcon = { Icon(Icons.Rounded.SkipNext, null) }, onClick = { menu = false; container.player.playNext(track) })
                DropdownMenuItem(text = { Text("Tambah ke antrean") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) }, onClick = { menu = false; container.player.addToQueue(track) })
                DropdownMenuItem(
                    text = { Text(if (state.isFavorite) "Hapus dari favorit" else "Tambah ke favorit") },
                    leadingIcon = { Icon(if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
                    onClick = { menu = false; scope.launch { container.library.setFavorite(track, !state.isFavorite) } },
                )
                if (!state.isDownloaded) {
                    DropdownMenuItem(text = { Text("Unduh offline") }, leadingIcon = { Icon(Icons.Rounded.DownloadForOffline, null) }, onClick = { menu = false; scope.launch { container.library.download(track) } })
                }
                extraMenu.forEach { (label, action) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                }
            }
        }
    }
    if (playlistSheet) AddToPlaylistSheet(track, container) { playlistSheet = false }
}

/** Pick a target playlist for [track], or create a new one with it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(track: Track, container: AppContainer, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val playlists by container.library.playlists.collectAsState(initial = emptyList())
    val containing by remember(track.videoId) { container.library.playlistIdsContaining(track.videoId) }.collectAsState(initial = emptySet())
    var creating by remember { mutableStateOf(false) }

    fun add(p: PlaylistSummary) = scope.launch {
        val added = container.library.addToPlaylist(p.id, track)
        container.messages.tryEmit(if (added) "Ditambahkan ke ${p.name}" else "Sudah ada di ${p.name}")
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Nada.Elevated, contentColor = Nada.Ink) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Tambahkan ke playlist", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
            Text(track.title, style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Playlist baru", style = MaterialTheme.typography.labelLarge, color = Nada.Canvas,
                    modifier = Modifier.clip(CircleShape).background(Nada.Ink).clickable { creating = true }.padding(horizontal = 22.dp, vertical = 11.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth()) {
                if (playlists.isEmpty()) {
                    item {
                        Text(
                            "Belum ada playlist. Buat yang pertama!", style = MaterialTheme.typography.bodyMedium, color = Nada.Muted,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    val inside = p.id in containing
                    Row(
                        Modifier.fillMaxWidth().clickable { add(p) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlaylistCover(p.covers, Modifier.size(48.dp), corner = 6.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.trackCount} lagu", style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
                        }
                        if (inside) Icon(Icons.Rounded.CheckCircle, "Sudah ada", tint = Nada.Accent)
                    }
                }
            }
        }
    }
    if (creating) {
        PlaylistNameDialog(title = "Beri nama playlist kamu", confirmLabel = "Buat", onDismiss = { creating = false }) { name ->
            scope.launch {
                val id = container.library.createPlaylist(name)
                container.library.addToPlaylist(id, track)
                container.library.playlist(id)?.let { container.messages.tryEmit("Ditambahkan ke ${it.name}") }
                creating = false
                onDismiss()
            }
        }
    }
}

@Composable
fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nada.Elevated,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it }, label = { Text("Nama playlist") }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Nada.Accent, focusedLabelColor = Nada.Accent, cursorColor = Nada.Accent),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name) }) { Text(confirmLabel, color = if (name.isNotBlank()) Nada.Accent else Nada.Faint) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = Nada.Muted) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Nada.Elevated,
        title = { Text(title) },
        text = { Text(text, color = Nada.Muted) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirmLabel, color = Nada.Rose) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = Nada.Muted) } },
    )
}

/** Empty-state card used by library-style lists. */
@Composable
fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).clip(RoundedCornerShape(8.dp)).background(Nada.Card).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = Nada.Muted, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Nada.Muted)
    }
}

/** Round green play button (Spotify's primary action). */
@Composable
fun AccentPlayButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 56.dp, enabled: Boolean = true, contentDescription: String = "Putar semua") {
    Box(
        modifier.size(size).clip(CircleShape).background(if (enabled) Nada.Accent else Nada.Elevated).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.PlayArrow, contentDescription, tint = if (enabled) Nada.OnAccent else Nada.Faint, modifier = Modifier.size(size * 0.55f)) }
}
