package io.github.eyalshimshi.opentiles.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.data.ThemeMode

@Composable
fun isDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Whether decorative motion is enabled in Settings. */
val LocalAnimationsEnabled = staticCompositionLocalOf { true }

/** Accent colors offered in Settings. The first one is Material's baseline purple (the default). */
val ACCENT_PRESETS: List<Int> = listOf(
    0xFF6750A4.toInt(),
    0xFF0061A4.toInt(),
    0xFF006A6A.toInt(),
    0xFF386A20.toInt(),
    0xFF8B5000.toInt(),
    0xFF9C4146.toInt(),
    0xFFB4236C.toInt(),
    0xFF0038B8.toInt(),
)

/**
 * Wallpaper colors when dynamic color is on (Android 12 and newer); otherwise a scheme generated
 * from the chosen accent (the Material 3 baseline by default). Pure black keeps backgrounds black
 * on OLED screens while accents stay colored.
 */
@Composable
fun OpenTilesTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isDarkTheme(settings)
    val context = LocalContext.current
    val accent = settings.accentColor
    val base = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dark -> dynamicDarkColorScheme(context)
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> dynamicLightColorScheme(context)
        accent != null && accent != ACCENT_PRESETS.first() -> remember(accent, dark) { SeedScheme.colorScheme(Color(accent), dark) }
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    val scheme = if (dark && settings.pureBlack) base.withPureBlack() else base
    CompositionLocalProvider(LocalAnimationsEnabled provides settings.animations) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

fun ColorScheme.withPureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0C),
    surfaceContainer = Color(0xFF111114),
    surfaceContainerHigh = Color(0xFF18181B),
    surfaceContainerHighest = Color(0xFF1F1F23),
)

/** A song's seed color: from its artwork, or a preset picked by its title. */
fun songSeed(seedColor: Int?, title: String): Int =
    seedColor ?: ACCENT_PRESETS[Math.floorMod(title.hashCode(), ACCENT_PRESETS.size)]

/** The game screen's colors, generated from the song's seed with the app's tones and contrast. */
fun songColorScheme(seed: Int, dark: Boolean, pureBlack: Boolean): ColorScheme {
    val scheme = SeedScheme.colorScheme(Color(seed), dark)
    return if (dark && pureBlack) scheme.withPureBlack() else scheme
}

/** Colors of the game board for each [BoardStyle]. */
@Immutable
class BoardColors(
    val board: Color,
    /** Top of the board's background gradient; the same as [board] when it is flat. */
    val boardTop: Color,
    val divider: Color,
    val tile: Color,
    /** Top of a tile's gradient; the same as [tile] when tiles are flat. */
    val tileTop: Color,
    /** Glow around tiles, or transparent. */
    val glow: Color,
    val tileHit: Color,
    val hold: Color,
    val holdStripe: Color,
    val holdFill: Color,
    val line: Color,
    val pressed: Color,
    val miss: Color,
    val score: Color,
    val text: Color,
    val textMuted: Color,
)

fun boardColors(style: BoardStyle, scheme: ColorScheme): BoardColors = when (style) {
    BoardStyle.CLASSIC -> BoardColors(
        board = scheme.surface,
        boardTop = scheme.surface,
        divider = scheme.outlineVariant,
        tile = scheme.onSurface,
        tileTop = scheme.onSurface,
        glow = Color.Transparent,
        tileHit = scheme.surfaceVariant,
        hold = scheme.onSurface,
        holdStripe = scheme.primaryContainer,
        holdFill = scheme.primary,
        line = scheme.primary.copy(alpha = 0.5f),
        pressed = scheme.primary.copy(alpha = 0.1f),
        miss = scheme.error,
        score = scheme.primary,
        text = scheme.onSurface,
        textMuted = scheme.onSurfaceVariant,
    )
    BoardStyle.SONG -> BoardColors(
        board = scheme.surface,
        boardTop = scheme.surfaceContainer,
        divider = scheme.outlineVariant,
        tile = scheme.primary,
        tileTop = scheme.primary,
        glow = Color.Transparent,
        tileHit = scheme.primaryContainer,
        hold = scheme.primary,
        holdStripe = scheme.onPrimary.copy(alpha = 0.6f),
        holdFill = scheme.tertiary,
        line = scheme.onSurfaceVariant.copy(alpha = 0.5f),
        pressed = scheme.primary.copy(alpha = 0.12f),
        miss = scheme.error,
        score = scheme.primary,
        text = scheme.onSurface,
        textMuted = scheme.onSurfaceVariant,
    )
    BoardStyle.NEON -> BoardColors(
        board = NEON_BOARD,
        boardTop = scheme.primaryContainer.copy(alpha = 0.45f).compositeOverBlack(),
        divider = scheme.primary.copy(alpha = 0.18f),
        tile = scheme.tertiary,
        tileTop = scheme.primary,
        glow = scheme.primary.copy(alpha = 0.35f),
        tileHit = scheme.primary.copy(alpha = 0.25f),
        hold = scheme.tertiary,
        holdStripe = Color.White.copy(alpha = 0.7f),
        holdFill = scheme.primary,
        line = scheme.primary,
        pressed = scheme.primary.copy(alpha = 0.18f),
        miss = scheme.error,
        score = scheme.primary,
        text = Color.White,
        textMuted = Color.White.copy(alpha = 0.7f),
    )
}

private val NEON_BOARD = Color(0xFF07060D)

private fun Color.compositeOverBlack(): Color = Color(red * alpha, green * alpha, blue * alpha, 1f)
