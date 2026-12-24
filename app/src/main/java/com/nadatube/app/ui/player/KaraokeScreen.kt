package com.nadatube.app.ui.player

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VoiceOverOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nadatube.app.AppContainer
import com.nadatube.app.lyrics.KaraokeTiming
import com.nadatube.app.lyrics.LrcParser
import com.nadatube.app.lyrics.LyricSubtitle
import com.nadatube.app.model.LyricLine
import com.nadatube.app.model.Lyrics
import com.nadatube.app.ui.components.formatDuration
import com.nadatube.app.ui.theme.DarkPalette
import kotlinx.coroutines.isActive

/** Karaoke always uses the dark look, whatever the app theme. */
private object Karaoke {
    val Background = Color(0xFF0A0A0A)
    val Sung = DarkPalette.green
    val Active = Color.White
    val Unsung = Color.White.copy(alpha = 0.72f)
    val Upcoming = Color.White.copy(alpha = 0.5f)
    val Past = Color.White.copy(alpha = 0.3f)
    val Muted = DarkPalette.muted
    val Card = DarkPalette.elevated
    val Border = DarkPalette.border
}

private sealed interface LyricsLoad {
    data object Loading : LyricsLoad
    data class Done(val lyrics: Lyrics?) : LyricsLoad
}

@Composable
fun KaraokeScreen(container: AppContainer, onClose: () -> Unit) {
    val state by container.player.state.collectAsState()
    val vocalRemover by container.nowPlaying.vocalRemover.collectAsState()
    val track = state.track

    // Singing along: the screen must not dim or lock while this is open. Karaoke is always dark, so
    // the system bar icons go light even under the light app theme (restored on exit).
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        val window = (view.context as? android.app.Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNav = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            view.keepScreenOn = false
            lightStatus?.let { bars.isAppearanceLightStatusBars = it }
            lightNav?.let { bars.isAppearanceLightNavigationBars = it }
        }
    }

    val load by produceState<LyricsLoad>(LyricsLoad.Loading, track?.videoId) {
        value = LyricsLoad.Loading
        val t = track ?: return@produceState
        value = LyricsLoad.Done(runCatching { container.lyrics.lyrics(t) }.getOrNull())
    }

    // Per-frame playhead while playing; re-anchored on every state refresh (seek, pause, song change).
    val position = remember { mutableLongStateOf(state.positionMs) }
    LaunchedEffect(state.isPlaying, state.positionMs, track?.videoId, state.speed) {
        val anchorMs = state.positionMs
        val anchorAt = SystemClock.elapsedRealtime()
        fun now(): Long = container.player.currentPositionMs()
            ?: (anchorMs + if (state.isPlaying) ((SystemClock.elapsedRealtime() - anchorAt) * state.speed).toLong() else 0L)
        position.longValue = now()
        while (state.isPlaying && isActive) {
            withFrameMillis { }
            position.longValue = now()
        }
    }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to DarkPalette.accentSoft, 0.45f to Karaoke.Background, 1f to Karaoke.Background),
        ),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Tutup karaoke", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("MODE KARAOKE", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, color = Karaoke.Sung)
                    Text(
                        track?.let { LyricSubtitle.songLine(it.title, it.artist) } ?: "Belum ada lagu diputar",
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(48.dp))
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    track == null -> Notice("Putar lagu dulu, lalu buka mode karaoke.")
                    else -> when (val l = load) {
                        LyricsLoad.Loading -> Notice("Mencari lirik…")
                        is LyricsLoad.Done -> {
                            val lines = l.lyrics?.lines.orEmpty()
                            if (lines.isEmpty()) NoSyncedLyrics(l.lyrics?.plain)
                            else KaraokeLyrics(lines, { position.longValue }, state.durationMs, onSeek = container.player::seekTo)
                        }
                    }
                }
            }

            VocalRemoverRow(vocalRemover) { container.nowPlaying.vocalRemover.value = it }
            Spacer(Modifier.height(8.dp))
            KaraokeSeekBar(state.positionMs, state.durationMs, container.player::seekTo)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = container.player::previous, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Sebelumnya", tint = Color.White, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.width(20.dp))
                Box(
                    Modifier.size(60.dp).clip(CircleShape).background(Color.White).clickable { container.player.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isBuffering) CircularProgressIndicator(Modifier.size(26.dp), color = Karaoke.Background, strokeWidth = 3.dp)
                    else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Putar/jeda", tint = Karaoke.Background, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.width(20.dp))
                IconButton(onClick = container.player::next, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Berikutnya", tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(text, color = Karaoke.Muted, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
}

@Composable
private fun NoSyncedLyrics(plain: String?) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text("♪", fontSize = 40.sp, color = Karaoke.Sung)
        Spacer(Modifier.height(12.dp))
        Text(
            "Maaf, lirik tersinkron untuk lagu ini belum tersedia, jadi warna lirik tidak bisa berjalan.",
            color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Peredam vokal di bawah tetap bisa dipakai untuk bernyanyi.",
            color = Karaoke.Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        if (!plain.isNullOrBlank()) {
            Spacer(Modifier.height(24.dp))
            Text(plain, color = Karaoke.Upcoming, fontSize = 16.sp, lineHeight = 26.sp, textAlign = TextAlign.Center)
        }
    }
}

/**
 * VCD-style lyrics: the active line large with a colour sweep word by word, the previous line faded
 * above and the next lines below. Only the active line/word indices trigger recomposition; the sweep
 * inside a word is drawn from [position] each frame.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KaraokeLyrics(lines: List<LyricLine>, position: () -> Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val active by remember(lines) { derivedStateOf { LrcParser.activeIndex(lines, position() + LyricSubtitle.LEAD_MS) } }

    AnimatedContent(
        active,
        transitionSpec = { (slideInVertically { it / 4 } + fadeIn(tween(220))) togetherWith (slideOutVertically { -it / 4 } + fadeOut(tween(180))) },
        label = "karaoke-line",
    ) { index ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            // Previous line (or an intro hint before the first line).
            if (index > 0) {
                SideLine(lines[index - 1].text, Karaoke.Past, 17.sp) { onSeek(lines[index - 1].timeMs) }
            } else if (index < 0) {
                val first = lines.first().timeMs
                val wait by remember(lines) { derivedStateOf { ((first - position()) / 1000).coerceAtLeast(0) } }
                Text(
                    if (wait in 1..5) "Bersiap… $wait" else "♪ Bersiap bernyanyi",
                    color = Karaoke.Sung, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(20.dp))

            if (index >= 0) {
                val words = remember(lines, index, durationMs) { KaraokeTiming.words(lines, index, durationMs) }
                if (words.isEmpty()) {
                    Text("♪  ♪  ♪", color = Karaoke.Sung, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                } else {
                    val activeWord by remember(words) { derivedStateOf { KaraokeTiming.activeWord(words, position()) } }
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        words.forEachIndexed { i, word ->
                            KaraokeWord(word, isActive = i == activeWord, position = position)
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            // Upcoming lines, like the second row on a karaoke VCD.
            lines.drop(index + 1).filter { it.text.isNotBlank() }.take(2).forEachIndexed { n, line ->
                SideLine(line.text, if (n == 0) Karaoke.Upcoming else Karaoke.Past, if (n == 0) 20.sp else 17.sp) { onSeek(line.timeMs) }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SideLine(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit, onClick: () -> Unit) {
    Text(
        text.ifBlank { "♪" },
        color = color, fontSize = size, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}

private val WordStyle = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)

/** One word: unsung colour underneath, sung green drawn on top and clipped to the sung fraction. */
@Composable
private fun KaraokeWord(word: KaraokeTiming.Word, isActive: Boolean, position: () -> Long) {
    val scale by animateFloatAsState(if (isActive) 1.14f else 1f, tween(160), label = "word-scale")
    Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
        Text(
            word.text,
            style = if (isActive) WordStyle.copy(shadow = Shadow(Color.White.copy(alpha = 0.35f), blurRadius = 12f)) else WordStyle,
            color = if (isActive) Karaoke.Active else Karaoke.Unsung,
        )
        Text(
            word.text,
            style = WordStyle.copy(shadow = Shadow(Karaoke.Sung.copy(alpha = 0.45f), blurRadius = 14f)),
            color = Karaoke.Sung,
            modifier = Modifier.drawWithContent {
                val fill = KaraokeTiming.fill(word, position())
                if (fill > 0f) clipRect(right = size.width * fill) { this@drawWithContent.drawContent() }
            },
        )
    }
}

@Composable
private fun VocalRemoverRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, if (enabled) Karaoke.Sung else Karaoke.Border, RoundedCornerShape(16.dp))
            .background(if (enabled) DarkPalette.accentSoft else Karaoke.Card)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (enabled) Icons.Rounded.VoiceOverOff else Icons.Rounded.RecordVoiceOver, null, tint = if (enabled) Karaoke.Sung else Color.White)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Peredam vokal", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(
                if (enabled) "Vokal asli diredam. Hasilnya tergantung mixing lagu." else "Redam suara penyanyi asli, gantian kamu yang bernyanyi.",
                fontSize = 13.sp, lineHeight = 18.sp, color = Karaoke.Muted,
            )
        }
        Spacer(Modifier.width(8.dp))
        // The row handles the toggle so the whole card is one accessible switch.
        Switch(
            checked = enabled, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = Karaoke.Sung, checkedThumbColor = Color.Black),
        )
    }
}

@Composable
private fun KaraokeSeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val total = durationMs.coerceAtLeast(1)
    val value = if (dragging) dragValue else (positionMs.toFloat() / total).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = value,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { onSeek((dragValue * total).toLong()); dragging = false },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Karaoke.Sung, inactiveTrackColor = Karaoke.Border),
            modifier = Modifier.height(32.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration((value * total).toLong()), fontSize = 12.sp, color = Karaoke.Muted)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), fontSize = 12.sp, color = Karaoke.Muted)
        }
    }
}
