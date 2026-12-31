package io.github.eyalshimshi.opentiles.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.NeonColor

/** The design the app is drawn in ([DesignTheme] provides it). */
val LocalDesign = staticCompositionLocalOf { Designs.Default }

/** The current design's colors outside the game board. */
object Neon {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.surface
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.surfaceHigh
    /** Panels that float over other things: always opaque. */
    val Raised: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.raised
    val Text: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.text
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.textMuted
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.danger
    val Gold: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.gold

    /** Text and icons on a filled accent button. */
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalDesign.current.palette.onAccent
}

/** The design's [accent] and the [partner] color it is paired with. */
@Immutable
class NeonPalette(val accent: Color, val partner: Color)

fun neonPalette(color: NeonColor) = NeonPalette(Color(color.argb), Color(color.partner))

/** The current design's accent and partner. */
val LocalNeon = staticCompositionLocalOf { neonPalette(NeonColor.CYAN) }

/** Whether flashes, bursts and pulses are on. */
val LocalEffects = staticCompositionLocalOf { true }

/** The design's font for buttons, numbers and small display text (Audiowide in Neon). */
val DisplayFont: FontFamily @Composable @ReadOnlyComposable get() = LocalDesign.current.type.label

/** The current design's shapes. */
object NeonShapes {
    val Button: Shape @Composable @ReadOnlyComposable get() = LocalDesign.current.shapes.button
    val Panel: Shape @Composable @ReadOnlyComposable get() = LocalDesign.current.shapes.panel

    /** Icon buttons, chips, choices and check boxes. */
    val Small: Shape @Composable @ReadOnlyComposable get() = LocalDesign.current.shapes.small
}

private val Square = RoundedCornerShape(0.dp)
private val SquareShapes = Shapes(extraSmall = Square, small = Square, medium = Square, large = Square, extraLarge = Square)

/** Draws [content] in [design]: its colors, fonts and shapes (the gallery's cards each have their own). */
@Composable
fun DesignTheme(design: Design, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDesign provides design, LocalNeon provides design.neon) {
        MaterialTheme(
            colorScheme = design.colorScheme,
            typography = design.typography,
            shapes = SquareShapes,
            content = content,
        )
    }
}

/** The app in the design chosen in Settings → Design. */
@Composable
fun OpenTilesTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val design = remember(settings.design, settings.neonColor) { Designs.resolve(settings.design, settings.neonColor) }
    CompositionLocalProvider(LocalEffects provides settings.effects) {
        DesignTheme(design, content)
    }
}

/** A color from a song's artwork, made as bright and saturated as a neon tube, with its partner. */
fun artworkPalette(seedColor: Int?, fallback: NeonPalette): NeonPalette {
    if (seedColor == null) return fallback
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor, hsv)
    val accent = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], maxOf(hsv[1], 0.8f), 1f))
    val partner = android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + 150f) % 360f, 0.85f, 1f))
    return NeonPalette(Color(accent), Color(partner))
}

/**
 * A song's colors in the current design: its artwork's color made neon on dark designs, or deep
 * enough to read on light ones; the design's own colors where it keeps to its palette.
 */
@Composable
@ReadOnlyComposable
fun songPalette(seedColor: Int?): NeonPalette {
    val design = LocalDesign.current
    if (!design.songAccents || seedColor == null) return design.neon
    if (design.palette.dark) return artworkPalette(seedColor, design.neon)
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor, hsv)
    val accent = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], maxOf(hsv[1], 0.7f), 0.6f))
    val partner = android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + 150f) % 360f, 0.75f, 0.55f))
    return NeonPalette(Color(accent), Color(partner))
}

/** Colors of the game board. */
@Immutable
class BoardColors(
    val board: Color,
    /** Glow at the top of the board; transparent on a plain board. */
    val haze: Color,
    val laneLine: Color,
    val beatLine: Color,
    val barLine: Color,
    val tile: Color,
    /** Top of a tile's gradient. */
    val tileTop: Color,
    /** Glow around tiles, or transparent. */
    val glow: Color,
    /** A tile that was hit, as it scrolls away. */
    val tileHit: Color,
    val holdBody: Color,
    val holdLine: Color,
    val line: Color,
    val pressed: Color,
    val miss: Color,
    val text: Color,
    val textMuted: Color,
    val flash: Color,
    val perfect: Color,
    val great: Color,
    val good: Color,
    /** Text and icons on a tile (the Start tile). */
    val onTile: Color = NeonTones.Background,
)


/** The Classic board: black tiles on white, with [accent] for long tiles' lines and flashes. */
fun classicBoardColors(accent: Color): BoardColors = BoardColors(
    board = Color(0xFFF7F7FA),
    haze = Color.Transparent,
    laneLine = Color(0xFFD9D9E2),
    beatLine = Color(0x0F000000),
    barLine = Color(0x1F000000),
    tile = Color(0xFF0B0B12),
    tileTop = Color(0xFF26263A),
    glow = Color.Transparent,
    tileHit = Color(0xFFCDCDD8),
    holdBody = Color(0xFF0B0B12),
    holdLine = accent,
    line = Color(0x400B0B12),
    pressed = Color(0x0D000000),
    miss = NeonTones.Danger,
    text = Color(0xFF0B0B12),
    textMuted = Color(0xFF5A5A6E),
    flash = accent,
    perfect = Color(0xFF0B0B12),
    great = Color(0xFF3A3A50),
    good = Color(0xFF6A6A80),
    onTile = Color.White,
)

/** Today's neon board in [palette]'s colors. */
fun neonBoardColors(palette: NeonPalette): BoardColors = BoardColors(
    board = NeonTones.Background,
    haze = palette.partner.copy(alpha = 0.10f),
    laneLine = palette.accent.copy(alpha = 0.14f),
    beatLine = palette.accent.copy(alpha = 0.08f),
    barLine = palette.accent.copy(alpha = 0.2f),
    tile = palette.accent,
    tileTop = blend(palette.accent, palette.partner, 0.55f),
    glow = palette.accent,
    tileHit = palette.accent.copy(alpha = 0.22f),
    holdBody = palette.accent.copy(alpha = 0.28f),
    holdLine = Color.White,
    line = palette.accent,
    pressed = palette.accent.copy(alpha = 0.1f),
    miss = NeonTones.Danger,
    text = NeonTones.Text,
    textMuted = NeonTones.TextMuted,
    flash = palette.accent,
    perfect = palette.accent,
    great = palette.partner,
    good = NeonTones.Text,
)

/** [from] moved [amount] of the way to [to], opaque. */
fun blend(from: Color, to: Color, amount: Float): Color = Color(
    red = from.red + (to.red - from.red) * amount,
    green = from.green + (to.green - from.green) * amount,
    blue = from.blue + (to.blue - from.blue) * amount,
    alpha = 1f,
)
