package io.github.eyalshimshi.opentiles.ui.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import kotlin.math.floor
import kotlin.math.min

/** The families the design gallery groups designs into. */
enum class DesignFamily(@param:StringRes val label: Int) {
    NEON(R.string.family_neon),
    SYNTHWAVE(R.string.family_synthwave),
    ARCADE(R.string.family_arcade),
    PIANO(R.string.family_piano),
    MINIMAL(R.string.family_minimal),
    LIGHT(R.string.family_light),
    LUXURY(R.string.family_luxury),
    NATURE(R.string.family_nature),
    TERMINAL(R.string.family_terminal),
    GLASS(R.string.family_glass),
    ROUNDED(R.string.family_rounded),
    COMIC(R.string.family_comic),
}

/** A design's colors outside the game board. */
@Immutable
class DesignPalette(
    /** Light text on a dark background (or the other way round), for the system bars too. */
    val dark: Boolean,
    val background: Color,
    /** Panels, rows and dialogs. */
    val surface: Color,
    val surfaceHigh: Color,
    /** Buttons, lines, titles: the design's main color. */
    val accent: Color,
    /** The accent's partner, for gradients and second actions. */
    val partner: Color,
    /** Text and icons on a filled accent button. */
    val onAccent: Color,
    val text: Color,
    val textMuted: Color,
    /** Errors, misses, Remove. */
    val danger: Color,
    /** Stars and New best. */
    val gold: Color,
    /** A hard outline around buttons and panels (comic), or transparent for none. */
    val ink: Color = Color.Transparent,
) {
    /**
     * Dialogs, menus over the game and messages: [surface] laid on [background], so nothing behind
     * them shows through where the surface is see-through (the glass designs).
     */
    val raised: Color = surface.compositeOver(background)
}

/**
 * A design's fonts: [display] for titles and big numbers, [label] for buttons, section titles and
 * small display text, [body] for everything else (null: the system font). Each is scaled, since
 * some are much wider or smaller than others; Hebrew falls back to the system font where a font
 * has none.
 */
@Immutable
class DesignType(
    val display: FontFamily,
    val label: FontFamily = display,
    val body: FontFamily? = null,
    val displayScale: Float = 1f,
    val labelScale: Float = 1f,
    val bodyScale: Float = 1f,
    /** Letter spacing of headlines and of buttons, in sp. */
    val headlineSpacing: Float = 1f,
    val labelSpacing: Float = 1.5f,
    /** For the system font used as a display font: how bold. */
    val weight: FontWeight? = null,
) {
    fun typography(): Typography = Typography().let { base ->
        fun TextStyle.display(spacing: Float? = null) = scaled(display, displayScale, spacing, weight)
        fun TextStyle.body() = if (body == null && bodyScale == 1f) this else scaled(body ?: fontFamily, bodyScale, null, null)
        base.copy(
            displayLarge = base.displayLarge.display(),
            displayMedium = base.displayMedium.display(),
            displaySmall = base.displaySmall.display(),
            headlineLarge = base.headlineLarge.display(),
            headlineMedium = base.headlineMedium.display(),
            headlineSmall = base.headlineSmall.display(headlineSpacing),
            titleLarge = base.titleLarge.display(headlineSpacing),
            titleMedium = base.titleMedium.body(),
            titleSmall = base.titleSmall.body(),
            bodyLarge = base.bodyLarge.body(),
            bodyMedium = base.bodyMedium.body(),
            bodySmall = base.bodySmall.body(),
            labelLarge = base.labelLarge.scaled(label, labelScale, labelSpacing, weight),
            labelMedium = base.labelMedium.body(),
            labelSmall = base.labelSmall.body(),
        )
    }
}

private fun TextStyle.scaled(family: FontFamily?, scale: Float, spacing: Float?, weight: FontWeight?): TextStyle = copy(
    fontFamily = family,
    fontSize = fontSize.scaledBy(scale),
    lineHeight = lineHeight.scaledBy(scale),
    letterSpacing = if (spacing != null) spacing.sp else letterSpacing,
    fontWeight = weight ?: fontWeight,
)

private fun TextUnit.scaledBy(scale: Float): TextUnit = if (scale == 1f || !isSpecified) this else (value * scale).sp

/** The corners of buttons, panels, chips and the knobs of switches and sliders. */
enum class ShapeStyle {
    /** Plain rectangles. */
    SHARP,

    /** Today's look: buttons cut on two opposite corners, panels on the other two. */
    CUT,

    /** All four corners cut a little, like a machined plate. */
    CHAMFER,

    /** Rounded corners (breaks the app's sharp rule on purpose). */
    ROUNDED,

    /** Fully round ends. */
    PILL,

    /** Stepped corners, as if drawn in big pixels. */
    PIXEL,
}

/** The shapes of one [ShapeStyle]. */
@Immutable
class DesignShapes private constructor(
    val style: ShapeStyle,
    val button: Shape,
    val panel: Shape,
    /** Icon buttons, chips, choices and check boxes. */
    val small: Shape,
) {
    /** Knobs and ends are round. */
    val round: Boolean get() = style == ShapeStyle.ROUNDED || style == ShapeStyle.PILL

    companion object {
        private val SHAPES = ShapeStyle.entries.associateWith { style ->
            when (style) {
                ShapeStyle.SHARP -> DesignShapes(style, RectangleShape, RectangleShape, RectangleShape)
                ShapeStyle.CUT -> DesignShapes(
                    style,
                    button = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp),
                    panel = CutCornerShape(topEnd = 16.dp, bottomStart = 16.dp),
                    small = RectangleShape,
                )
                ShapeStyle.CHAMFER -> DesignShapes(style, CutCornerShape(9.dp), CutCornerShape(12.dp), CutCornerShape(5.dp))
                ShapeStyle.ROUNDED -> DesignShapes(style, RoundedCornerShape(14.dp), RoundedCornerShape(18.dp), RoundedCornerShape(10.dp))
                ShapeStyle.PILL -> DesignShapes(style, RoundedCornerShape(50), RoundedCornerShape(24.dp), RoundedCornerShape(50))
                ShapeStyle.PIXEL -> DesignShapes(style, PixelShape(4.dp), PixelShape(5.dp), PixelShape(3.dp))
            }
        }

        fun of(style: ShapeStyle): DesignShapes = SHAPES.getValue(style)
    }
}

/** A rectangle whose corners step in twice, like a box drawn in pixels of [step]. */
class PixelShape(private val step: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val s = floor(min(with(density) { step.toPx() }, min(size.width, size.height) / 5f))
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(2 * s, 0f)
            lineTo(w - 2 * s, 0f)
            lineTo(w - 2 * s, s)
            lineTo(w - s, s)
            lineTo(w - s, 2 * s)
            lineTo(w, 2 * s)
            lineTo(w, h - 2 * s)
            lineTo(w - s, h - 2 * s)
            lineTo(w - s, h - s)
            lineTo(w - 2 * s, h - s)
            lineTo(w - 2 * s, h)
            lineTo(2 * s, h)
            lineTo(2 * s, h - s)
            lineTo(s, h - s)
            lineTo(s, h - 2 * s)
            lineTo(0f, h - 2 * s)
            lineTo(0f, 2 * s)
            lineTo(s, 2 * s)
            lineTo(s, s)
            lineTo(2 * s, s)
            close()
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean = other is PixelShape && other.step == step

    override fun hashCode(): Int = step.hashCode()
}

/**
 * One complete look of the app: colors, fonts and shapes for every screen, and the game board's
 * skin. [Designs] has them all.
 */
@Immutable
class Design(
    val id: String,
    @param:StringRes val name: Int,
    /** One line about it, for the gallery. */
    @param:StringRes val summary: Int,
    val family: DesignFamily,
    val palette: DesignPalette,
    val type: DesignType,
    val shapeStyle: ShapeStyle,
    /** How strongly buttons, panels and titles glow: 0 for flat, 1 for today's neon. */
    val glow: Float,
    val board: BoardSkin,
    /** The design comes in the eight neon colors (Settings → Design → Neon color). */
    val neonColors: Boolean = false,
    /** Results and artwork frames take the song's artwork colors. */
    val songAccents: Boolean = true,
    /** The board's background, standing still, is drawn behind every screen too. */
    val backdrop: Boolean = false,
    /** A hard shadow under buttons and panels (comic), or 0 for none. */
    val shadow: Dp = 0.dp,
) {
    val shapes: DesignShapes = DesignShapes.of(shapeStyle)

    /** The accent and its partner, as the components and screens read them ([LocalNeon]). */
    val neon: NeonPalette = NeonPalette(palette.accent, palette.partner)

    val typography: Typography by lazy { type.typography() }

    val colorScheme: ColorScheme by lazy { colorScheme(palette) }
}

private fun colorScheme(p: DesignPalette): ColorScheme = if (p.dark) {
    darkColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.surfaceHigh,
        onPrimaryContainer = p.accent,
        secondary = p.partner,
        onSecondary = p.background,
        secondaryContainer = p.surfaceHigh,
        onSecondaryContainer = p.partner,
        tertiary = p.partner,
        onTertiary = p.background,
        background = p.background,
        onBackground = p.text,
        surface = p.background,
        onSurface = p.text,
        surfaceVariant = p.surfaceHigh,
        onSurfaceVariant = p.textMuted,
        surfaceContainerLowest = p.background,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceHigh,
        surfaceContainerHighest = p.surfaceHigh,
        outline = p.accent.copy(alpha = 0.6f),
        outlineVariant = p.accent.copy(alpha = 0.2f),
        error = p.danger,
        onError = p.background,
    )
} else {
    lightColorScheme(
        primary = p.accent,
        onPrimary = p.onAccent,
        primaryContainer = p.surfaceHigh,
        onPrimaryContainer = p.accent,
        secondary = p.partner,
        onSecondary = p.background,
        secondaryContainer = p.surfaceHigh,
        onSecondaryContainer = p.partner,
        tertiary = p.partner,
        onTertiary = p.background,
        background = p.background,
        onBackground = p.text,
        surface = p.background,
        onSurface = p.text,
        surfaceVariant = p.surfaceHigh,
        onSurfaceVariant = p.textMuted,
        surfaceContainerLowest = p.background,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceHigh,
        surfaceContainerHighest = p.surfaceHigh,
        outline = p.accent.copy(alpha = 0.6f),
        outlineVariant = p.accent.copy(alpha = 0.2f),
        error = p.danger,
        onError = p.background,
    )
}
