package com.nadatube.app.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadatube.app.AppContainer
import com.nadatube.app.data.PlaylistSummary
import com.nadatube.app.extractor.StreamQuality
import com.nadatube.app.model.SearchFilter
import com.nadatube.app.model.SearchItem
import com.nadatube.app.model.Track
import com.nadatube.app.ui.components.AccentPlayButton
import com.nadatube.app.ui.components.Artwork
import com.nadatube.app.ui.components.NadaChip
import com.nadatube.app.ui.components.Pill
import com.nadatube.app.ui.components.PlaylistCover
import com.nadatube.app.ui.components.PlaylistNameDialog
import com.nadatube.app.ui.components.SectionHeader
import com.nadatube.app.ui.components.TrackRow
import com.nadatube.app.ui.components.WavyBackground
import com.nadatube.app.ui.components.rememberTrackStates
import com.nadatube.app.ui.settings.SettingsButton
import com.nadatube.app.ui.settings.ThemeSheet
import com.nadatube.app.ui.settings.ThemeToggleButton
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.launch
import java.util.Calendar

enum class Mood(val label: String, val query: String?) {
    ALL("Semua", null),
    CHILL("Santai", "lagu santai akustik indonesia"),
    FOCUS("Fokus", "lofi focus study music"),
    WORKOUT("Latihan", "workout motivation songs"),
    SLEEP("Tidur", "calm sleep piano music"),
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

@Composable
fun HomeScreen(
    container: AppContainer,
    onSearch: (String) -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylist: (Long, String) -> Unit,
) {
    var mood by rememberSaveable { mutableStateOf(Mood.ALL) }
    var mix by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val recent by container.library.recentlyPlayed.collectAsState(initial = emptyList())
    val playlists by container.library.playlists.collectAsState(initial = emptyList())
    val quality by container.settings.quality.collectAsState()
    val sponsorOn by container.settings.sponsorBlockEnabled.collectAsState()
    val player by container.player.state.collectAsState()
    val rowState = rememberTrackStates(container)
    val scope = rememberCoroutineScope()
    var showThemeSheet by remember { mutableStateOf(false) }
    var newPlaylist by remember { mutableStateOf(false) }
    if (showThemeSheet) ThemeSheet(container.settings, container.updater) { showThemeSheet = false }
    val seed = recent.firstOrNull()?.videoId
    LaunchedEffect(mood, seed) {
        loading = true
        mix = runCatching {
            val q = mood.query
            when {
                q == null && seed != null -> container.innerTube.radio(seed).drop(1)
                else -> container.innerTube.search(q ?: "lagu populer indonesia terbaru", SearchFilter.SONGS)
                    .items.filterIsInstance<SearchItem.Song>().map { it.track }
            }
        }.getOrDefault(emptyList())
        loading = false
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Nada.AccentSoft.copy(alpha = 0.55f), 0.18f to Nada.Canvas)),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(greeting(), style = MaterialTheme.typography.headlineSmall, color = Nada.Ink, modifier = Modifier.weight(1f))
                    val themeMode by container.settings.themeMode.collectAsState()
                    ThemeToggleButton(onClick = { showThemeSheet = true }, mode = themeMode)
                    Spacer(Modifier.width(8.dp))
                    SettingsButton(onClick = { showThemeSheet = true })
                }
                Spacer(Modifier.height(12.dp))
                AudioStatusHeader(quality, sponsorOn)
                Spacer(Modifier.height(12.dp))
                QuickSearchBar(onSearch)
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Mood.entries) { m -> NadaChip(m.label, selected = m == mood, onClick = { mood = m }) }
            }
        }
        if (recent.isNotEmpty()) {
            item {
                SectionHeader("Baru Diputar", action = "Lihat semua", onAction = onOpenHistory)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(recent, key = { _, it -> it.videoId }) { i, t ->
                        TrackCard(t, isCurrent = player.track?.videoId == t.videoId) { container.player.play(recent, i, withRadio = false) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        item {
            SectionHeader("Playlist Kamu", action = if (playlists.isNotEmpty()) "Buat baru" else null, onAction = { newPlaylist = true })
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (playlists.isEmpty()) item { CreatePlaylistCard { newPlaylist = true } }
                items(playlists, key = { "pl-${it.id}" }) { p -> PlaylistCard(p) { onOpenPlaylist(p.id, p.name) } }
            }
            Spacer(Modifier.height(8.dp))
        }
        item {
            DailyMixCard(
                mood = mood,
                tracks = mix,
                loading = loading,
                onPlay = { container.player.play(mix, 0, withRadio = false); onOpenPlayer() },
                onShuffle = { container.player.play(mix.shuffled(), 0, withRadio = false); onOpenPlayer() },
            )
        }
        if (mix.isNotEmpty()) {
            item {
                Spacer(Modifier.height(20.dp))
                SectionHeader(if (mood == Mood.ALL) "Rekomendasi untukmu" else "Pilihan ${mood.label.lowercase()}")
                Spacer(Modifier.height(4.dp))
            }
            itemsIndexed(mix.take(12), key = { _, t -> "mix-${t.videoId}" }) { i, t ->
                TrackRow(t, container, state = rowState(t), onClick = { container.player.play(mix, i, withRadio = false) })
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
}

@Composable
private fun TrackCard(t: Track, isCurrent: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(136.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        Artwork(t.thumbnailUrl, Modifier.size(136.dp), corner = 8.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            t.title, style = MaterialTheme.typography.titleSmall, color = if (isCurrent) Nada.Accent else Nada.Ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(t.artist, style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlaylistCard(p: PlaylistSummary, onClick: () -> Unit) {
    Column(Modifier.width(136.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        PlaylistCover(p.covers, Modifier.size(136.dp), corner = 8.dp)
        Spacer(Modifier.height(8.dp))
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Playlist • ${p.trackCount} lagu", style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1)
    }
}

@Composable
private fun CreatePlaylistCard(onClick: () -> Unit) {
    Column(Modifier.width(136.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)) {
        Box(Modifier.size(136.dp).clip(RoundedCornerShape(8.dp)).background(Nada.Elevated), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Add, null, tint = Nada.Ink, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text("Buat playlist", style = MaterialTheme.typography.titleSmall)
        Text("Kumpulkan lagu favoritmu", style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AudioStatusHeader(quality: StreamQuality, sponsorOn: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill("Bebas iklan", color = Nada.Green, background = Nada.GreenSoft, dot = true)
        Pill(if (quality == StreamQuality.BEST) "Opus 160 kbps" else "Hemat data")
        if (sponsorOn) Pill("SponsorBlock", color = Nada.AmberInk, background = Nada.AmberSoft)
    }
}

@Composable
private fun QuickSearchBar(onSearch: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    TextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Cari lagu atau tempel link YouTube", color = Nada.Muted) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Nada.Muted) },
        trailingIcon = {
            IconButton(onClick = {
                clipboard.getText()?.text?.let { text = it; onSearch(it) }
            }) { Icon(Icons.Rounded.ContentPaste, "Tempel link", tint = Nada.Accent) }
        },
        singleLine = true,
        shape = RoundedCornerShape(8.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) onSearch(text) }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Nada.Elevated, unfocusedContainerColor = Nada.Elevated,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Nada.Accent,
        ),
    )
}

@Composable
private fun DailyMixCard(mood: Mood, tracks: List<Track>, loading: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit) {
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(188.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF1E8C47), Color(0xFF135A2E), Color(0xFF0E2A19)))),
    ) {
        WavyBackground(Modifier.fillMaxSize(), phase)
        Column(Modifier.padding(16.dp).fillMaxSize()) {
            Text("MIX HARIAN", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(4.dp))
            Text(
                if (mood == Mood.ALL) "Mix Harianmu" else "Mix ${mood.label}",
                style = MaterialTheme.typography.headlineSmall, color = Color.White,
            )
            Text(
                when {
                    loading -> "Menyusun lagu untukmu…"
                    tracks.isEmpty() -> "Tidak dapat memuat mix. Periksa koneksi."
                    else -> tracks.map { it.artist }.filter { it.isNotBlank() }.distinct().take(3).joinToString(", ") + " dan lainnya"
                },
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp) }
                } else {
                    AccentPlayButton(onPlay, size = 52.dp, enabled = tracks.isNotEmpty(), contentDescription = "Putar mix")
                }
                Spacer(Modifier.width(10.dp))
                IconButton(onClick = onShuffle, enabled = tracks.isNotEmpty()) { Icon(Icons.Rounded.Shuffle, "Acak", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(98.dp).height(56.dp)) {
                    tracks.take(3).forEachIndexed { i, tr ->
                        Artwork(
                            tr.thumbnailUrl,
                            Modifier.offset(x = (i * 22).dp).size(56.dp).border(2.dp, Color.Black.copy(alpha = 0.4f), RoundedCornerShape(6.dp)),
                            corner = 6.dp,
                        )
                    }
                }
            }
        }
    }
}
