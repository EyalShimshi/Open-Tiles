package io.github.eyalshimshi.opentiles.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.data.NeonColor

/** The fixed colors of the neon look; the accent comes from [LocalNeon]. */
object Neon {
    val Background = Color(0xFF05040B)
    val Surface = Color(0xFF0C0A17)
    val SurfaceHigh = Color(0xFF17132D)
    val Text = Color(0xFFF4F1FF)
    val TextMuted = Color(0xFFA29BC7)
    val Danger = Color(0xFFFF2E63)
    val Gold = Color(0xFFFFE14D)
}

/** The app's neon [accent] and the [partner] color it is paired with. */
@Immutable
class NeonPalette(val accent: Color, val partner: Color)

fun neonPalette(color: NeonColor) = NeonPalette(Color(color.argb), Color(color.partner))

val LocalNeon = staticCompositionLocalOf { neonPalette(NeonColor.CYAN) }

/** Whether flashes, bursts and pulses are on. */
val LocalEffects = staticCompositionLocalOf { true }

/** Audiowide (SIL Open Font License) for titles, numbers and buttons; other text uses the system font. */
val DisplayFont = FontFamily(Font(R.font.audiowide))

/** Sharp corners: a cut on two opposite corners for panels, plain rectangles elsewhere. */
object NeonShapes {
    val Button = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)
    val Panel = CutCornerShape(topEnd = 16.dp, bottomStart = 16.dp)
}

private val Square = RoundedCornerShape(0.dp)

private val NeonTypography: Typography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = DisplayFont),
        displayMedium = base.displayMedium.copy(fontFamily = DisplayFont),
        displaySmall = base.displaySmall.copy(fontFamily = DisplayFont),
        headlineLarge = base.headlineLarge.copy(fontFamily = DisplayFont),
        headlineMedium = base.headlineMedium.copy(fontFamily = DisplayFont),
        headlineSmall = base.headlineSmall.copy(fontFamily = DisplayFont, letterSpacing = 1.sp),
        titleLarge = base.titleLarge.copy(fontFamily = DisplayFont, letterSpacing = 1.sp),
        labelLarge = base.labelLarge.copy(fontFamily = DisplayFont, letterSpacing = 1.5.sp),
    )
}

/** Always dark, always sharp: the app's neon look in the chosen color. */
@Composable
fun OpenTilesTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val palette = remember(settings.neonColor) { neonPalette(settings.neonColor) }
    val scheme = remember(palette) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Neon.Background,
            primaryContainer = Neon.SurfaceHigh,
            onPrimaryContainer = palette.accent,
            secondary = palette.partner,
            onSecondary = Neon.Background,
            secondaryContainer = Neon.SurfaceHigh,
            onSecondaryContainer = palette.partner,
            tertiary = palette.partner,
            onTertiary = Neon.Background,
            background = Neon.Background,
            onBackground = Neon.Text,
            surface = Neon.Background,
            onSurface = Neon.Text,
            surfaceVariant = Neon.SurfaceHigh,
            onSurfaceVariant = Neon.TextMuted,
            surfaceContainerLowest = Neon.Background,
            surfaceContainerLow = Neon.Surface,
            surfaceContainer = Neon.Surface,
            surfaceContainerHigh = Neon.SurfaceHigh,
            surfaceContainerHighest = Neon.SurfaceHigh,
            outline = palette.accent.copy(alpha = 0.6f),
            outlineVariant = palette.accent.copy(alpha = 0.2f),
            error = Neon.Danger,
            onError = Neon.Background,
        )
    }
    CompositionLocalProvider(LocalNeon provides palette, LocalEffects provides settings.effects) {
        MaterialTheme(
            colorScheme = scheme,
            typography = NeonTypography,
            shapes = Shapes(extraSmall = Square, small = Square, medium = Square, large = Square, extraLarge = Square),
            content = content,
        )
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
)

fun boardColors(style: BoardStyle, app: NeonPalette, song: NeonPalette): BoardColors = when (style) {
    BoardStyle.CLASSIC -> BoardColors(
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
        holdLine = app.accent,
        line = Color(0x400B0B12),
        pressed = Color(0x0D000000),
        miss = Neon.Danger,
        text = Color(0xFF0B0B12),
        textMuted = Color(0xFF5A5A6E),
        flash = app.accent,
        perfect = Color(0xFF0B0B12),
        great = Color(0xFF3A3A50),
        good = Color(0xFF6A6A80),
    )
    BoardStyle.NEON, BoardStyle.SONG -> {
        val palette = if (style == BoardStyle.SONG) song else app
        BoardColors(
            board = Neon.Background,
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
            miss = Neon.Danger,
            text = Neon.Text,
            textMuted = Neon.TextMuted,
            flash = palette.accent,
            perfect = palette.accent,
            great = palette.partner,
            good = Neon.Text,
        )
    }
}

private fun blend(from: Color, to: Color, amount: Float): Color = Color(
    red = from.red + (to.red - from.red) * amount,
    green = from.green + (to.green - from.green) * amount,
    blue = from.blue + (to.blue - from.blue) * amount,
    alpha = 1f,
)
