package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.MAX_LANES
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a long tile is in its life. */
enum class LongTileState {
    /** Not reached yet, or not yet hit. */
    WAITING,

    /** A finger is on it. */
    HOLDING,

    /** Let go too early. */
    BROKEN,

    /** Held to its end. */
    DONE,
}

/** What a hit effect is for. */
enum class StrikeKind {
    /** A tap tile was hit. */
    TAP,

    /** A long tile's head was hit (the tile stays). */
    HOLD,

    /** A long tile was held to its end, on the line. */
    END,
}

/**
 * Draws a [BoardSkin]. Keep one per board: it holds the paths, brushes and textures it reuses, so
 * drawing a frame allocates nothing. Call its functions inside `with(painter) { … }` in a Canvas,
 * in this order each frame:
 *
 * 1. [drawBackground] (it also sets the clock and row height the rest animate with),
 * 2. [drawPressedLane], [drawBeam], [drawBeatLine], [drawLaneLines],
 * 3. the tiles: [drawTile], [drawHitTile], [drawMissTile], [drawLongTile], then [drawSlideLink],
 * 4. [drawHitLine], [drawMistakeCell],
 * 5. the touch effects: [drawStrike] (budget its particles with [MAX_PARTICLES]), [drawHoldSpark], [drawHoldContact], [drawHoldFlash],
 * 6. [drawMilestoneFlash], then [drawOverlay].
 *
 * Positions are in pixels on the board; times in milliseconds.
 */
class BoardPainter(val skin: BoardSkin, density: Float) {
    val colors: BoardColors = skin.colors

    /** Space around a tile in its row and lane. */
    val gap = 2f * density

    /** How far a mistake jolts the board sideways. */
    val shake = 7f * density

    /** How long a hit's effect lasts. */
    val strikeMs: Float = strikeDuration(skin.hit)

    /** How long a [kind] of strike's effect lasts (a long tile's end can last longer). */
    fun strikeLife(kind: StrikeKind): Float = if (kind == StrikeKind.END) endDuration(skin.hit) else strikeMs

    /** How many of [MAX_PARTICLES] a hit's effect uses. */
    val strikeParticles: Int = particlesOf(skin.hit, StrikeKind.TAP)

    internal val density = density
    internal val thin = 1f * density
    internal val lineWidth = 2.5f * density
    internal val edge = 2f * density
    internal val particle = 5f * density
    internal val glowWide = Stroke(12f * density)
    internal val glowNarrow = Stroke(5f * density)
    internal val outline = Stroke(1.5f * density)
    internal val frame = Stroke(2f * density)
    internal val cap = Stroke(4f * density)
    internal val inkLine = Stroke(3f * density)
    internal val holdLine = 3f * density
    internal val dashed = Stroke(width = 2.5f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * density, 7f * density)))
    internal val holdDashed = Stroke(width = 2f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f * density, 5f * density)))
    internal val roundCap = StrokeCap.Round

    /** Glowing parts: a board whose tiles glow. */
    internal val neon = colors.glow.alpha > 0f

    /** Rounded tiles, beads and knobs. */
    internal val round = skin.tile == TileStyle.BUBBLE

    /** A struck tile lit up: near white on a glowing board, the flash color on a flat one. */
    internal val lit = if (neon) lerp(colors.flash, Color.White, 0.6f) else colors.flash

    /** Each lane's tile color, and darker and lighter shades of it. */
    // Up to six lanes (round 11): designs with a color per lane repeat their colors.
    internal val fill = Array(MAX_LANES) { lane -> skin.laneColors?.let { it.getOrNull(lane % it.size.coerceAtLeast(1)) } ?: colors.tile }
    internal val dark = Array(MAX_LANES) { lane -> lerp(fill[lane], Color.Black, 0.35f) }
    internal val light = Array(MAX_LANES) { lane -> lerp(fill[lane], Color.White, 0.45f) }

    /** Shapes rebuilt in place while drawing. */
    internal val path = Path()
    internal val path2 = Path()
    internal val path3 = Path()

    /** A stroke of [width] for a slide's link, kept in [slot] (0 or 1) and made again only when its width changes. */
    internal fun linkStroke(width: Float, slot: Int = 0): Stroke {
        val cached = linkStrokes[slot]
        if (cached != null && cached.width == width) return cached
        return Stroke(width = width, join = StrokeJoin.Miter).also { linkStrokes[slot] = it }
    }
    private val linkStrokes = arrayOfNulls<Stroke>(2)

    /** The rim of a tile being broken: its corners and where the cracks meet its sides. */
    internal val rimX = FloatArray(SHARDS)
    internal val rimY = FloatArray(SHARDS)

    /** A shockwave's or ring's outline, from wide to thin as it spreads. */
    internal val waves = Array(WAVE_STROKES) { step -> Stroke(width = density * (WAVE_WIDE - (WAVE_WIDE - WAVE_THIN) * step / (WAVE_STROKES - 1))) }
    internal val waveGlow = Stroke(width = density * WAVE_GLOW)

    /** Gradients from 0 to 1, stretched when drawn: they never need remaking. */
    internal val shine = Brush.verticalGradient(0f to colors.tileTop.copy(alpha = 0.8f), 0.85f to colors.tileTop.copy(alpha = 0f), startY = 0f, endY = 1f)
    internal val glassShine = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.5f), 0.45f to Color.White.copy(alpha = 0f), startY = 0f, endY = 1f)
    internal val laneGradient = Array(MAX_LANES) { lane -> Brush.verticalGradient(0f to colors.tileTop, 1f to fill[lane], startY = 0f, endY = 1f) }
    internal val keyGradient = Array(MAX_LANES) { lane ->
        Brush.verticalGradient(0f to colors.tileTop, 0.7f to fill[lane], 1f to fill[lane], startY = 0f, endY = 1f)
    }
    internal val metalGradient = Array(MAX_LANES) { lane ->
        Brush.verticalGradient(
            0f to colors.tileTop,
            0.28f to fill[lane],
            0.5f to lerp(fill[lane], Color.White, 0.4f),
            0.62f to lerp(fill[lane], Color.Black, 0.3f),
            1f to fill[lane],
            startY = 0f,
            endY = 1f,
        )
    }
    internal val hazeGradient = Brush.verticalGradient(0f to colors.haze, 1f to Color.Transparent, startY = 0f, endY = 1f)
    internal val skyGradient = Brush.verticalGradient(0f to colors.board, 1f to skin.pattern2, startY = 0f, endY = 1f)
    internal val daySky = Brush.verticalGradient(0f to skin.pattern2, 1f to colors.board, startY = 0f, endY = 1f)
    internal val horizonGradient = Brush.verticalGradient(0f to colors.board, 1f to skin.pattern2.copy(alpha = 0.55f), startY = 0f, endY = 1f)
    internal val sunGradient = Brush.verticalGradient(0f to skin.pattern, 1f to skin.pattern2, startY = 0f, endY = 1f)
    internal val lacquerGradient = Brush.verticalGradient(0f to lerp(colors.board, Color.White, 0.07f), 1f to colors.board, startY = 0f, endY = 1f)
    internal val beams = arrayOf(beamColumn(colors.perfect), beamColumn(colors.great), beamColumn(colors.good))
    internal val blobs = arrayOf(softSpot(skin.pattern, 0.45f), softSpot(skin.pattern2, 0.45f), softSpot(colors.great, 0.4f))
    internal val firefly = softSpot(skin.pattern, 0.7f)

    /** The line's bar: the pattern colors on each side of the line's color, across the board (stretched). */
    internal val barGradient = Brush.horizontalGradient(0f to skin.pattern2, 0.5f to colors.line, 1f to skin.pattern, startX = 0f, endX = 1f)

    /** Tints for the falling glyphs. */
    internal val glyphTint = ColorFilter.tint(skin.pattern)
    internal val glyphHead = ColorFilter.tint(lerp(skin.pattern, Color.White, 0.7f))

    /** Textures, made the first time they're drawn. */
    internal val textures = BoardTextures(skin, density)

    /** Background specks: stars, snow, bubbles, fireflies and lights, placed once. */
    internal val specks = Specks(SPECKS)

    /** Gradients that depend on the board's size (the aurora's bands, the CRT's corners), remade when it changes. */
    internal var sizedFor = Size.Zero
    internal val sized = arrayOfNulls<Brush>(4)

    /** The time of the frame being drawn, set by [drawBackground]. */
    internal var nowMs = 0.0

    /** The height of one row, set by [drawBackground]: tiles' shine is as tall as a row. */
    internal var rowPx = 1f

    fun color(judgement: Judgement): Color = when (judgement) {
        Judgement.PERFECT -> colors.perfect
        Judgement.GREAT -> colors.great
        Judgement.GOOD, Judgement.MISS -> colors.good
    }

    /**
     * The board's fill and pattern. [scrolledPx] is how far the board has scrolled, for patterns
     * that drift with it; Neon's haze reaches down to [lineY] (0 for none).
     */
    fun DrawScope.drawBackground(timeMs: Double, scrolledPx: Float, lineY: Float, rowHeight: Float) {
        nowMs = timeMs
        rowPx = rowHeight.coerceAtLeast(1f)
        paintBackground(this@BoardPainter, scrolledPx, lineY)
    }

    /** A lane with a finger on it. */
    fun DrawScope.drawPressedLane(lane: Int, laneWidth: Float) {
        drawRect(colors.pressed, topLeft = Offset(lane * laneWidth, 0f), size = Size(laneWidth, size.height))
    }

    /** A beat line across the board; [bar] for the first beat of a bar (brighter). */
    fun DrawScope.drawBeatLine(y: Float, bar: Boolean) {
        drawLine(if (bar) colors.barLine else colors.beatLine, Offset(0f, y), Offset(size.width, y), strokeWidth = thin)
    }

    /** The lines between lanes. */
    fun DrawScope.drawLaneLines(laneWidth: Float) {
        val lanes = (size.width / laneWidth).roundToInt()
        for (lane in 1 until lanes) {
            drawLine(colors.laneLine, Offset(lane * laneWidth, 0f), Offset(lane * laneWidth, size.height), strokeWidth = thin)
        }
    }

    /** A tile waiting to be hit. [seed] (the tile's index) varies rough edges from tile to tile. */
    fun DrawScope.drawTile(lane: Int, left: Float, top: Float, width: Float, height: Float, seed: Int = lane) {
        paintTile(this@BoardPainter, lane.coerceIn(0, MAX_LANES - 1), left, top, width, height, seed, glow = true)
    }

    /**
     * A tile that was hit, as a faint ghost scrolling away. Without effects it flashes white first;
     * with them, [drawStrike] shows the tile itself being hit.
     */
    fun DrawScope.drawHitTile(lane: Int, left: Float, top: Float, width: Float, height: Float, ageMs: Float, effects: Boolean, seed: Int = lane) {
        paintShape(this@BoardPainter, left, top, width, height, colors.tileHit, 1f, seed)
        if (effects) return
        val age = ageMs.coerceAtLeast(0f)
        if (age < FLASH_MS) paintShape(this@BoardPainter, left, top, width, height, Color.White, 0.85f * (1f - age / FLASH_MS), seed)
    }

    /** A tile that got away (or a mistake's cell), in the miss color. */
    fun DrawScope.drawMissTile(left: Float, top: Float, width: Float, height: Float, alpha: Float = 1f, seed: Int = 0) {
        paintShape(this@BoardPainter, left, top, width, height, colors.miss, alpha, seed)
    }

    /**
     * A long tile from [top] to [bottom], its head from [headTop] to [bottom], with the line at
     * [lineY] and rows [rowHeight] tall: waiting, held (lit from the finger up to a front [lead]
     * pixels ahead, half a row by default), let go early, or held to its end (a ghost, with [effects]).
     * Its top is round; [rounded] false for one that ends in a slide: it reaches its slide tile's bottom edge, square ([drawSlideLink]).
     */
    fun DrawScope.drawLongTile(
        lane: Int,
        left: Float,
        top: Float,
        bottom: Float,
        width: Float,
        headTop: Float,
        lineY: Float,
        rowHeight: Float,
        state: LongTileState,
        effects: Boolean,
        seed: Int = lane,
        lead: Float = rowHeight * 0.5f,
        rounded: Boolean = true,
        closeIn: Boolean = !rounded,
    ) {
        paintLongTile(this@BoardPainter, lane.coerceIn(0, MAX_LANES - 1), left, top, bottom, width, headTop, lineY, rowHeight, state, effects, seed, lead, rounded, closeIn)
    }

    /** A long tile held to its end, flashing as a whole ([alpha] fading from about 1); [rounded] as in [drawLongTile]. */
    fun DrawScope.drawHoldFlash(left: Float, top: Float, width: Float, height: Float, alpha: Float, rounded: Boolean = true) {
        paintHoldFlash(this@BoardPainter, left, top, width, height, alpha, rounded)
    }

    /**
     * Where a long tile in [fromLane] meets its slide tile in [toLane], from [slideTop] to
     * [slideBottom] (round 10): the long tile reaches the slide tile's bottom edge, and [look] (one
     * of ten, Settings → Look) is drawn where they meet; brighter while the long tile is [held].
     * Draw it after the tiles.
     */
    fun DrawScope.drawSlideLink(
        look: SlideLook,
        fromLane: Int,
        toLane: Int,
        slideTop: Float,
        slideBottom: Float,
        laneWidth: Float,
        held: Boolean = false,
        /** For [SlideLook.BEND]: where the long tile ends ([slideColumnTop]), where its light is (NaN: not lit), and below which it is played. */
        columnTop: Float = slideBottom,
        litTop: Float = Float.NaN,
        playedFrom: Float = Float.POSITIVE_INFINITY,
        effects: Boolean = true,
    ) {
        paintSlideLink(
            this@BoardPainter,
            look,
            fromLane.coerceIn(0, MAX_LANES - 1),
            toLane.coerceIn(0, MAX_LANES - 1),
            slideTop,
            slideBottom,
            laneWidth,
            held,
            columnTop,
            litTop,
            playedFrom,
            effects,
        )
    }

    /** Round 7's looks mark the slide tile itself (chevrons, the long tile's colors, a target); [direction] 1: the finger slides in rightward. */
    fun DrawScope.drawSlideMark(look: SlideLook, left: Float, top: Float, width: Float, height: Float, direction: Float, lane: Int) {
        paintSlideMark(this@BoardPainter, left, top, width, height, direction, look, lane.coerceIn(0, MAX_LANES - 1))
    }

    /**
     * Where a long tile that ends in a slide ends, drawn in [look]: at its slide tile's bottom edge
     * ([slideBottom]) with the ten, at [leadTop] (half a row past its end, as any long tile) with
     * round 7's and 8's, and low enough for its band to slant up into the slide tile with round 9's,
     * a little above its head ([headTop]). [slideTop] is the top of the slide tile's first row.
     */
    fun slideColumnTop(look: SlideLook, leadTop: Float, slideTop: Float, slideBottom: Float, laneWidth: Float, headTop: Float): Float = when {
        look.reachesSlide -> slideBottom
        look == SlideLook.BEND -> {
            val width = laneWidth - 2 * gap
            val slope = (slideBottom - slideTop) / (width * (1f - SLIDE_JOIN))
            min(slideTop + slope * laneWidth, headTop - edge * 4)
        }
        else -> leadTop
    }

    /** The line where tiles are hit; [pulse] from 0 to 1 on the beat (0 with effects off); [dull] (round 8): faint, to draw behind the tiles. */
    fun DrawScope.drawHitLine(lineY: Float, pulse: Float, dull: Boolean = true) {
        if (!dull) {
            paintHitLine(this@BoardPainter, lineY, pulse)
            return
        }
        // Round 8: a quiet line behind the tiles; tiles only get away once they leave the screen.
        // Round 10: faded draw by draw, not through an offscreen layer, which cost every frame.
        paintHitLine(this@BoardPainter, lineY, pulse * DULL_PULSE, DULL_LINE)
    }

    /** A mistake's cell (a tap on the empty board, or a tile that cost a life), fading with [alpha]. */
    fun DrawScope.drawMistakeCell(left: Float, top: Float, width: Float, height: Float, alpha: Float) {
        paintShape(this@BoardPainter, left, top, width, height, colors.miss, alpha, 0)
    }

    /** A column of light up [lane] from [fromY], [ageMs] after a hit (when [BoardSkin.beams] is on). */
    fun DrawScope.drawBeam(lane: Int, laneWidth: Float, fromY: Float, ageMs: Float, judgement: Judgement) {
        if (skin.beams) paintBeam(this@BoardPainter, lane, laneWidth, fromY, ageMs, judgement)
    }

    /**
     * A hit's effect [ageMs] after it. The tile's rectangle when it was hit is [left]..[right],
     * [top]..[bottom]; the finger was at ([fingerX], [fingerY]); [seed] varies it from tile to tile.
     * Particles are drawn only if [particles] (the budget allows them); returns how many were used.
     */
    fun DrawScope.drawStrike(
        kind: StrikeKind,
        judgement: Judgement,
        ageMs: Float,
        lane: Int,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        fingerX: Float,
        fingerY: Float,
        laneWidth: Float,
        seed: Int,
        particles: Boolean,
    ): Int = paintStrike(this@BoardPainter, kind, judgement, ageMs, lane.coerceIn(0, MAX_LANES - 1), left, top, right, bottom, fingerX, fingerY, laneWidth, seed, particles)

    /** Where a held long tile meets the line, throbbing with [beatPhase] (0 on the beat, to 1). */
    fun DrawScope.drawHoldContact(centerX: Float, centerY: Float, laneWidth: Float, beatPhase: Float) {
        paintContact(this@BoardPainter, centerX, centerY, laneWidth, beatPhase)
    }

    /** One spark rising from a held long tile: [side] wide, the [index]th of its emission. */
    fun DrawScope.drawHoldSpark(x: Float, y: Float, side: Float, alpha: Float, index: Int) {
        paintSpark(this@BoardPainter, x, y, side, alpha, index)
    }

    /** The whole board flashing at a streak milestone, [fade] from 1 to 0. */
    fun DrawScope.drawMilestoneFlash(fade: Float) {
        drawRect(colors.flash.copy(alpha = 0.18f * fade))
    }

    /** What lies over everything: scanlines on old screens. */
    fun DrawScope.drawOverlay() {
        if (skin.scanlines) drawRect(textures.scanlines, alpha = 0.6f)
    }

    /** How strong a judgement's effects are: Perfect the strongest. */
    fun strength(judgement: Judgement): Float = when (judgement) {
        Judgement.PERFECT -> 1f
        Judgement.GREAT -> 0.8f
        Judgement.GOOD, Judgement.MISS -> 0.6f
    }

    internal fun sparkColor(index: Int): Color = skin.sparks[Math.floorMod(index, skin.sparks.size)]

    internal fun pixelSize(): Float = (3f * density).roundToInt().coerceAtLeast(2).toFloat()

    private fun beamColumn(color: Color): Brush {
        val tint = if (neon) color else colors.flash
        return Brush.verticalGradient(0f to tint.copy(alpha = 0f), 0.65f to tint.copy(alpha = 0.3f), 1f to tint.copy(alpha = 0.75f), startY = 0f, endY = 1f)
    }

    private fun softSpot(color: Color, alpha: Float): Brush =
        Brush.radialGradient(0f to color.copy(alpha = alpha), 1f to color.copy(alpha = 0f), center = Offset.Zero, radius = 1f)

    companion object {
        /** The faint line's opacity, and how much of its beat pulse it keeps. */
        const val DULL_LINE = 0.35f
        const val DULL_PULSE = 0.3f

        /** The most particles (shards, pixels, confetti…) flying at once. */
        const val MAX_PARTICLES = 48
    }
}

/** Fixed pseudo-random places for background specks, from 0 to 1. */
internal class Specks(count: Int) {
    val x = FloatArray(count) { noise(it * 3 + 11) }
    val y = FloatArray(count) { noise(it * 5 + 7) }
    val size = FloatArray(count) { noise(it * 7 + 3) }
    val speed = FloatArray(count) { noise(it * 11 + 5) }
    val phase = FloatArray(count) { noise(it * 13 + 1) * 6.283f }
}

/** A steady pseudo-random number from 0 to 1 for [seed]: the same tile always breaks the same way. */
internal fun noise(seed: Int): Float {
    var hash = seed * -0x61c88647
    hash = hash xor (hash ushr 16)
    hash *= 0x45d9f3b
    hash = hash xor (hash ushr 16)
    return (hash ushr 8) / 16_777_216f
}

internal const val SPECKS = 64
internal const val SHARDS = 6
internal const val FLASH_MS = 120f
internal const val WAVE_STROKES = 6
internal const val WAVE_WIDE = 4f
internal const val WAVE_THIN = 1f
internal const val WAVE_GLOW = 8f
