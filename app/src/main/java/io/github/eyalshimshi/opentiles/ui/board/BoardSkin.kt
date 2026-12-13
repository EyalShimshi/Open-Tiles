package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.NeonPalette
import io.github.eyalshimshi.opentiles.ui.theme.artworkPalette
import io.github.eyalshimshi.opentiles.ui.theme.neonBoardColors

/** What fills the board behind the tiles. */
enum class BoardBackground {
    /** One color. */
    SOLID,

    /** Today's neon board: a glow of the partner color above the line. */
    HAZE,

    /** A fine square grid. */
    GRID,

    /** Twinkling stars drifting down with the tiles. */
    STARS,

    /** A striped sunset sun over a perspective grid rushing toward you. */
    SUNSET,

    /** A sky fading into a horizon, with a perspective grid below it (and stars on dark boards). */
    HORIZON,

    /** Paper with a fine grain and a red margin; the beat lines are its ruled lines. */
    PAPER,

    /** Columns of falling glyphs. */
    MATRIX,

    /** A vertical gradient. */
    GRADIENT,

    /** Big soft out-of-focus lights. */
    BOKEH,

    /** Bubbles rising and wobbling. */
    BUBBLES,

    /** Small glowing dots wandering and blinking. */
    FIREFLIES,

    /** Waving bands of light in a night sky. */
    AURORA,

    /** A printed dot pattern. */
    HALFTONE,

    /** Comic rays from the top, with printed dots. */
    SUNBURST,

    /** A handheld game's screen: a fine pixel grid. */
    LCD,

    /** Black lacquer with a soft reflection. */
    LACQUER,

    /** Snow falling on a cold night. */
    SNOW,

    /** A day sky with drifting clouds. */
    CLOUDS,

    /** An old monitor: darker toward the corners. */
    CRT,
}

/** How a tap tile (and a long tile's head) is drawn. */
enum class TileStyle {
    /** Today's tile: solid, lighter at the top, a bright lower edge, glowing on dark boards. */
    NEON,

    /** Flat, with a darker lower edge. */
    SOLID,

    /** A vertical gradient from the tile color up to its top color. */
    GRADIENT,

    /** A bright frame around a faint fill. */
    OUTLINE,

    /** Frosted glass: a see-through fill, a shine at the top and a light edge. */
    GLASS,

    /** A piano key with a bevel and a lip. */
    KEY,

    /** Blocky, with stepped corners and pixel shading. */
    PIXEL,

    /** A thick black outline, a hard shadow, printed dots and a shine. */
    COMIC,

    /** Gold foil or chrome: metallic bands and a sheen sweeping across. */
    METAL,

    /** A glossy rounded bubble. */
    BUBBLE,

    /** Ink on paper: slightly rough edges and hatching. */
    INK,

    /** A screen block crossed by scanlines. */
    SCANLINE,
}

/** How a long tile's body is drawn (its head is a tile of the skin's [TileStyle]). */
enum class HoldStyle {
    /** Today's: a see-through body with a bright center line. */
    NEON,

    /** An opaque body with a center line. */
    SOLID,

    /** A frame with a dashed center line. */
    OUTLINE,

    /** A narrow ribbon up the middle of the lane. */
    RIBBON,

    /** A string of beads up the middle of the lane. */
    BEADS,
}

/** How the line where tiles are hit is drawn. */
enum class LineStyle {
    /** Today's: glowing, pulsing on the beat. */
    GLOW,
    SOLID,
    DASHED,

    /** Two thin lines. */
    DOUBLE,

    /** A row of square pixels. */
    PIXEL,

    /** A strip of piano felt. */
    FELT,

    /** A thick bar in a gradient. */
    BAR,
}

/** What a hit looks like. */
enum class HitStyle {
    /** Today's: pressed in, then shattered into shards, with a diamond shockwave. */
    SHARDS,

    /** Cut in two by a laser; the halves slide apart. */
    SLICE,

    /** Rings spreading from the finger. */
    RIPPLE,

    /** The tile breaks into square pixels. */
    PIXELS,

    /** A burst of confetti. */
    CONFETTI,

    /** An ink splat. */
    INK,

    /** Twinkling four-pointed stars. */
    SPARKLES,

    /** Torn into shifted slices with split colors. */
    GLITCH,

    /** The tile pops into bubbles. */
    BUBBLES,

    /** A comic "pow" starburst with speed lines. */
    POW,

    /** A plain flash and a square spreading out. */
    FLASH,
}

/**
 * A design's game board: its colors and how each part is drawn. [BoardPainter] draws it; the game
 * screen, Tap Studio and the design gallery's previews all use the same painter.
 */
@Immutable
class BoardSkin(
    val colors: BoardColors,
    val background: BoardBackground,
    val tile: TileStyle,
    val hold: HoldStyle,
    val line: LineStyle,
    val hit: HitStyle,
    /** The background's pattern: stars, grid lines, rays, the top of the sun… */
    val pattern: Color,
    /** The pattern's second color: the bottom of the sun, a second kind of star… */
    val pattern2: Color,
    /** Each lane's own tile color, or null for [BoardColors.tile] in every lane. */
    val laneColors: List<Color>? = null,
    /** Colors of confetti, sparkles and bubbles. */
    val sparks: List<Color> = listOf(colors.perfect, colors.great, colors.good),
    /** Fine horizontal lines over the whole board, like an old screen. */
    val scanlines: Boolean = false,
    /** A column of light shoots up the lane on every hit. */
    val beams: Boolean = false,
    /** The board takes the colors of the song's artwork (Album art). */
    val songColors: Boolean = false,
) {
    /** This skin for a song whose artwork has [seedColor]: recolored only when [songColors] is on. */
    fun forSong(seedColor: Int?, fallback: NeonPalette): BoardSkin {
        if (!songColors || seedColor == null) return this
        val palette = artworkPalette(seedColor, fallback)
        val colors = neonBoardColors(palette)
        return BoardSkin(
            colors = colors,
            background = background,
            tile = tile,
            hold = hold,
            line = line,
            hit = hit,
            pattern = palette.accent,
            pattern2 = palette.partner,
            laneColors = laneColors,
            sparks = listOf(colors.perfect, colors.great, colors.good),
            scanlines = scanlines,
            beams = beams,
            songColors = true,
        )
    }
}
