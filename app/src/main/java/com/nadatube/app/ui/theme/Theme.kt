package com.nadatube.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String, val description: String) {
    LIGHT("Terang (Light)", "Kanvas terang dengan aksen hijau"),
    DARK("Gelap (Dark)", "Gaya Spotify: hitam pekat, aksen hijau"),
    SYSTEM("Ikuti Sistem (System Default)", "Mengikuti pengaturan perangkat");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> systemDark
    }

    companion object {
        /** Fresh installs (and unreadable values) get the Spotify-style dark look. */
        val DEFAULT = DARK

        fun of(value: String?): ThemeMode = entries.firstOrNull { it.name == value } ?: DEFAULT
    }
}

data class NadaPalette(
    val dark: Boolean,
    val canvas: Color,
    val card: Color,
    /** Raised surface: chips, menus, the mini player. */
    val elevated: Color,
    val border: Color,
    val accent: Color,
    val accentLight: Color,
    val accentSoft: Color,
    val accentSoft2: Color,
    val accentInk: Color,
    /** Icons/text drawn on top of [accent] (black on Spotify green). */
    val onAccent: Color,
    val ink: Color,
    val inkSoft: Color,
    val muted: Color,
    val faint: Color,
    val green: Color,
    val greenSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val amberInk: Color,
    val rose: Color,
    val roseSoft: Color,
)

val LightPalette = NadaPalette(
    dark = false,
    canvas = Color(0xFFF8F9FA), card = Color(0xFFFFFFFF), elevated = Color(0xFFEEEFF1), border = Color(0xFFE5E7EB),
    accent = Color(0xFF15883E), accentLight = Color(0xFF1DB954), accentSoft = Color(0xFFE7F7ED),
    accentSoft2 = Color(0xFFCFEFDB), accentInk = Color(0xFF0B5A28), onAccent = Color.White,
    ink = Color(0xFF111827), inkSoft = Color(0xFF374151), muted = Color(0xFF6B7280), faint = Color(0xFF9CA3AF),
    green = Color(0xFF15883E), greenSoft = Color(0xFFE7F7ED),
    amber = Color(0xFFF59E0B), amberSoft = Color(0xFFFFFBEB), amberInk = Color(0xFFB45309),
    rose = Color(0xFFE11D48), roseSoft = Color(0xFFFFF1F2),
)

/** Spotify-style dark: #121212 canvas, #181818/#232323 surfaces, #1DB954 accent. */
val DarkPalette = NadaPalette(
    dark = true,
    canvas = Color(0xFF121212), card = Color(0xFF181818), elevated = Color(0xFF232323), border = Color(0xFF2A2A2A),
    accent = Color(0xFF1DB954), accentLight = Color(0xFF1ED760), accentSoft = Color(0xFF163A24),
    accentSoft2 = Color(0xFF1F4D31), accentInk = Color(0xFF1ED760), onAccent = Color.Black,
    ink = Color(0xFFFFFFFF), inkSoft = Color(0xFFDEDEDE), muted = Color(0xFFB3B3B3), faint = Color(0xFF7C7C7C),
    green = Color(0xFF1ED760), greenSoft = Color(0xFF163A24),
    amber = Color(0xFFFBBF24), amberSoft = Color(0xFF2B2310), amberInk = Color(0xFFFCD34D),
    rose = Color(0xFFF15E6C), roseSoft = Color(0xFF2D1519),
)

/**
 * Colour tokens used across the UI. Backed by snapshot state, so every read — in composition or
 * inside a draw lambda — re-runs when the theme switches, without threading the palette through
 * every composable.
 */
object Nada {
    var palette by mutableStateOf(DarkPalette)
        internal set

    val Canvas get() = palette.canvas
    val Card get() = palette.card
    val Elevated get() = palette.elevated
    val Border get() = palette.border
    val Accent get() = palette.accent
    val AccentLight get() = palette.accentLight
    val AccentSoft get() = palette.accentSoft
    val AccentSoft2 get() = palette.accentSoft2
    val AccentInk get() = palette.accentInk
    val OnAccent get() = palette.onAccent
    val Ink get() = palette.ink
    val InkSoft get() = palette.inkSoft
    val Muted get() = palette.muted
    val Faint get() = palette.faint
    val Green get() = palette.green
    val GreenSoft get() = palette.greenSoft
    val Amber get() = palette.amber
    val AmberSoft get() = palette.amberSoft
    val AmberInk get() = palette.amberInk
    val Rose get() = palette.rose
    val RoseSoft get() = palette.roseSoft
    val IsDark get() = palette.dark
}

private fun scheme(p: NadaPalette): ColorScheme {
    val seed = if (p.dark) {
        darkColorScheme(primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.accentInk)
    } else {
        lightColorScheme(primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.accentInk)
    }
    return seed.copy(
        secondary = p.accentLight, onSecondary = p.onAccent,
        secondaryContainer = p.accentSoft, onSecondaryContainer = p.accentInk,
        tertiary = p.green,
        background = p.canvas, onBackground = p.ink,
        surface = p.card, onSurface = p.ink,
        surfaceVariant = p.elevated, onSurfaceVariant = p.muted,
        surfaceContainer = p.elevated, surfaceContainerLow = p.card,
        surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.elevated,
        outline = p.border, outlineVariant = p.border, error = p.rose,
    )
}

private val base = FontFamily.SansSerif

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = base, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = base, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = base, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 0.4.sp),
)

private val shapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun NadaTubeTheme(mode: ThemeMode = ThemeMode.DEFAULT, content: @Composable () -> Unit) {
    val palette = if (mode.isDark(isSystemInDarkTheme())) DarkPalette else LightPalette
    // Written before children compose so the first frame already uses the right colours.
    if (Nada.palette !== palette) Nada.palette = palette
    MaterialTheme(colorScheme = scheme(palette), typography = typography, shapes = shapes, content = content)
}
