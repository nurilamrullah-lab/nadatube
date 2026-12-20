package com.nadatube.app.ui.search

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadatube.app.AppContainer
import com.nadatube.app.extractor.StreamQuality
import com.nadatube.app.extractor.YouTubeUrlParser
import com.nadatube.app.model.SearchFilter
import com.nadatube.app.model.SearchItem
import com.nadatube.app.ui.components.Artwork
import com.nadatube.app.ui.components.NadaChip
import com.nadatube.app.ui.components.TrackRow
import com.nadatube.app.ui.components.rememberTrackStates
import com.nadatube.app.ui.theme.Nada
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    container: AppContainer,
    initialQuery: String,
    onOpenCollection: (kind: String, id: String, title: String) -> Unit,
    onLink: (String) -> Boolean,
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.SONGS) }
    var results by remember { mutableStateOf<List<SearchItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val quality by container.settings.quality.collectAsState()
    val rowState = rememberTrackStates(container)
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { if (initialQuery.isEmpty()) runCatching { focus.requestFocus() } }

    // Live search with debounce; pasted links play immediately.
    LaunchedEffect(query, filter) {
        val q = query.trim()
        if (q.isEmpty()) { results = emptyList(); error = null; return@LaunchedEffect }
        if (YouTubeUrlParser.parse(q) != null && q.contains("/")) {
            onLink(q)
            return@LaunchedEffect
        }
        delay(350)
        loading = true
        error = null
        runCatching { container.innerTube.search(q, filter).items }
            .onSuccess { results = it }
            .onFailure { error = "Pencarian gagal: ${it.message}" }
        loading = false
    }

    val badge = if (quality == StreamQuality.BEST) "160k Opus" else "70k Opus"

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Text("Cari", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("Apa yang ingin kamu dengarkan?", color = Nada.Canvas.copy(alpha = 0.6f)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Nada.Canvas) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Hapus", tint = Nada.Canvas) }
                },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (!onLink(query)) Unit }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Nada.Ink, unfocusedContainerColor = Nada.Ink,
                    focusedTextColor = Nada.Canvas, unfocusedTextColor = Nada.Canvas, cursorColor = Nada.Accent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SearchFilter.entries) { f -> NadaChip(f.label, selected = f == filter, onClick = { filter = f }) }
        }
        Box(Modifier.fillMaxSize()) {
            when {
                loading && results.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Nada.Accent)
                error != null -> Text(error!!, color = Nada.Muted, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                query.isBlank() -> BrowseGenres(onPick = { query = it; filter = SearchFilter.SONGS })
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(results, key = { "${filter.name}-${it.id}" }) { item ->
                        when (item) {
                            is SearchItem.Song -> TrackRow(
                                item.track, container,
                                state = rowState(item.track).copy(badge = badge),
                                onClick = { container.player.play(item.track) },
                                showQuickActions = true,
                            )
                            is SearchItem.Album -> CollectionRow(item.thumbnailUrl, item.title, listOfNotNull("Album", item.artist, item.year).joinToString(" • "), false) {
                                onOpenCollection("album", item.id, item.title)
                            }
                            is SearchItem.Playlist -> CollectionRow(item.thumbnailUrl, item.title, "Playlist • ${item.author}", false) {
                                onOpenCollection("playlist", item.id, item.title)
                            }
                            is SearchItem.Artist -> CollectionRow(item.thumbnailUrl, item.name, item.subtitle.ifBlank { "Artis" }, true) {
                                query = item.name
                                filter = SearchFilter.SONGS
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionRow(thumb: String?, title: String, subtitle: String, round: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(thumb, Modifier.size(56.dp), corner = if (round) 28.dp else 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Nada.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Nada.Muted)
    }
}

private data class Genre(val label: String, val query: String, val color: Color)

private val GENRES = listOf(
    Genre("Pop Indonesia", "lagu pop indonesia terbaru", Color(0xFFDC148C)),
    Genre("Dangdut", "dangdut koplo terpopuler", Color(0xFFE8115B)),
    Genre("Indie", "musik indie indonesia", Color(0xFF8D67AB)),
    Genre("Akustik", "lagu akustik santai", Color(0xFF27856A)),
    Genre("K-Pop", "kpop hits", Color(0xFF148A08)),
    Genre("Lofi", "lofi hip hop", Color(0xFF1E3264)),
    Genre("Rock", "lagu rock indonesia", Color(0xFFBA5D07)),
    Genre("Jazz", "jazz santai", Color(0xFF477D95)),
)

/** Spotify-style "Jelajahi semua" tiles shown before the user types. */
@Composable
private fun BrowseGenres(onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        item {
            Text("Jelajahi semua", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            Text(
                "Atau tempel link YouTube untuk langsung memutar — audio saja, tanpa iklan.",
                style = MaterialTheme.typography.bodySmall, color = Nada.Muted, modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        items(GENRES.chunked(2)) { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { g ->
                    Box(
                        Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(8.dp)).background(g.color)
                            .clickable { onPick(g.query) }.padding(12.dp),
                    ) { Text(g.label, style = MaterialTheme.typography.titleMedium, color = Color.White) }
                }
            }
        }
    }
}
