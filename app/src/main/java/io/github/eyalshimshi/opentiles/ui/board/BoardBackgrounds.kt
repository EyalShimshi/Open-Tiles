package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The board's fill and its pattern, for [BoardPainter.drawBackground]. */
internal fun DrawScope.paintBackground(p: BoardPainter, scrolledPx: Float, lineY: Float) {
    if (size.width <= 0f || size.height <= 0f) return
    val colors = p.colors
    val t = p.nowMs
    when (p.skin.background) {
        BoardBackground.SOLID, BoardBackground.HAZE -> drawRect(colors.board)
        BoardBackground.GRID -> {
            drawRect(colors.board)
            grid(p, scrolledPx)
        }
        BoardBackground.STARS -> {
            drawRect(colors.board)
            stars(p, scrolledPx, size.height, square = p.skin.tile == TileStyle.PIXEL)
        }
        BoardBackground.SUNSET -> sunset(p, t)
        BoardBackground.HORIZON -> horizon(p, t, scrolledPx)
        BoardBackground.PAPER -> {
            drawRect(colors.board)
            drawRect(p.textures.grain)
            val margin = 14f * p.density
            drawLine(p.skin.pattern2, Offset(margin, 0f), Offset(margin, size.height), strokeWidth = 1.5f * p.density)
        }
        BoardBackground.MATRIX -> {
            drawRect(colors.board)
            matrix(p, t)
        }
        BoardBackground.GRADIENT -> stretched(p.skyGradient, 0f, size.height)
        BoardBackground.BOKEH -> {
            drawRect(colors.board)
            bokeh(p, t, scrolledPx)
        }
        BoardBackground.BUBBLES -> {
            stretched(p.skyGradient, 0f, size.height)
            bubbles(p, t)
        }
        BoardBackground.FIREFLIES -> {
            stretched(p.skyGradient, 0f, size.height)
            fireflies(p, t)
        }
        BoardBackground.AURORA -> {
            drawRect(colors.board)
            stars(p, scrolledPx * 0.2f, size.height * 0.7f, square = false)
            aurora(p, t)
        }
        BoardBackground.HALFTONE -> {
            drawRect(colors.board)
            val cell = 18f * p.density * 2f
            translate(top = wrap(scrolledPx * 0.3f, cell) - cell) {
                drawRect(p.textures.halftone, size = Size(size.width, size.height + cell), alpha = 0.55f)
            }
        }
        BoardBackground.SUNBURST -> {
            drawRect(colors.board)
            sunburst(p, t)
            drawRect(p.textures.halftone2, alpha = 0.16f)
        }
        BoardBackground.LCD -> {
            drawRect(colors.board)
            drawRect(p.textures.lcd)
        }
        BoardBackground.LACQUER -> {
            stretched(p.lacquerGradient, 0f, size.height)
            val path = p.path
            path.reset()
            path.moveTo(size.width * 0.55f, 0f)
            path.lineTo(size.width * 0.8f, 0f)
            path.lineTo(size.width * 0.3f, size.height)
            path.lineTo(size.width * 0.05f, size.height)
            path.close()
            drawPath(path, p.skin.pattern, alpha = 0.035f)
        }
        BoardBackground.SNOW -> {
            drawRect(colors.board)
            snow(p, t)
        }
        BoardBackground.CLOUDS -> {
            stretched(p.daySky, 0f, size.height)
            clouds(p, t)
        }
        BoardBackground.CRT -> {
            drawRect(colors.board)
            val roll = wrap((t / CRT_ROLL_MS).toFloat(), 1f) * (size.height + 80f * p.density) - 40f * p.density
            drawRect(p.skin.pattern, topLeft = Offset(0f, roll), size = Size(size.width, 40f * p.density), alpha = 0.035f)
            drawRect(sized(p, CRT_CORNERS) { crtCorners() })
        }
    }
    // Today's neon haze: the partner color above the line (and on any board that has a haze).
    if (colors.haze.alpha > 0f) stretched(p.hazeGradient, 0f, lineY)
}

/** A gradient made from 0 to 1, stretched from [from] to [to] down the board. */
internal fun DrawScope.stretched(brush: Brush, from: Float, to: Float) {
    if (to <= from) return
    withTransform({
        translate(0f, from)
        scale(scaleX = 1f, scaleY = to - from, pivot = Offset.Zero)
    }) {
        drawRect(brush, size = Size(size.width, 1f))
    }
}

/** A gradient that depends on the board's size, remade only when the size changes. */
private inline fun DrawScope.sized(p: BoardPainter, slot: Int, make: DrawScope.() -> Brush): Brush {
    if (p.sizedFor != size) {
        p.sizedFor = size
        p.sized.fill(null)
    }
    return p.sized[slot] ?: make().also { p.sized[slot] = it }
}

private fun DrawScope.crtCorners(): Brush = Brush.radialGradient(
    0.55f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.6f),
    center = Offset(size.width / 2, size.height / 2),
    radius = hypot(size.width, size.height) / 2,
)

private fun DrawScope.grid(p: BoardPainter, scrolledPx: Float) {
    val cell = size.width / 8
    val color = p.skin.pattern.copy(alpha = 0.1f)
    var x = cell
    while (x < size.width) {
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = p.thin)
        x += cell
    }
    var y = wrap(scrolledPx, cell)
    while (y < size.height) {
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = p.thin)
        y += cell
    }
}

/** Twinkling stars down to [bottom], drifting down with the board at their own speeds. */
private fun DrawScope.stars(p: BoardPainter, scrolledPx: Float, bottom: Float, square: Boolean) {
    val s = p.specks
    val t = p.nowMs.toFloat()
    for (i in 0 until SPECKS) {
        val y = wrap(s.y[i] * bottom + scrolledPx * (0.1f + 0.4f * s.speed[i]), bottom)
        val x = s.x[i] * size.width
        val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t / 700f + s.phase[i]))
        val color = if (i % 3 == 0) p.skin.pattern2 else p.skin.pattern
        val r = p.density * (0.6f + 1.2f * s.size[i])
        if (square) {
            val side = (r * 1.6f).coerceAtLeast(p.density)
            drawRect(color, Offset(x - side / 2, y - side / 2), Size(side, side), alpha = twinkle)
        } else {
            drawCircle(color, radius = r, center = Offset(x, y), alpha = twinkle)
        }
    }
}

/** A striped sun on the horizon over a grid rushing toward you, under a glowing sky. */
private fun DrawScope.sunset(p: BoardPainter, t: Double) {
    val colors = p.colors
    val horizon = size.height * 0.5f
    drawRect(colors.board)
    stretched(p.horizonGradient, 0f, horizon)
    val cx = size.width / 2
    val r = size.width * 0.32f
    drawCircle(p.skin.pattern2, radius = r * 1.3f, center = Offset(cx, horizon), alpha = 0.08f)
    // The sun: its upper half, from the pattern's color at the top to the second one at the horizon.
    withTransform({
        translate(cx - r, horizon - r)
        scale(scaleX = 1f, scaleY = r, pivot = Offset.Zero)
    }) {
        drawArc(p.sunGradient, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset.Zero, size = Size(2 * r, 2f))
    }
    // Gaps across its lower part, drifting up.
    val drift = wrap((t / SUN_STRIPE_MS).toFloat(), 1f)
    for (k in 0 until 6) {
        val share = (k + drift) / 6f
        val y = horizon - r * 0.55f * share
        val gap = p.density * (0.6f + 3.4f * (1f - share))
        drawRect(colors.board, Offset(cx - r, y - gap / 2), Size(2 * r, gap))
    }
    drawRect(colors.board, Offset(0f, horizon), Size(size.width, size.height - horizon))
    perspectiveGrid(p, horizon, p.skin.pattern2, wrap((t / GRID_MS).toFloat(), 1f))
    drawLine(p.skin.pattern2, Offset(0f, horizon), Offset(size.width, horizon), strokeWidth = 1.5f * p.density, alpha = 0.8f)
}

/** A sky fading into a horizon, with a grid below it and stars above on dark boards. */
private fun DrawScope.horizon(p: BoardPainter, t: Double, scrolledPx: Float) {
    val horizon = size.height * 0.58f
    drawRect(p.colors.board)
    if (p.colors.board.brightness() < 0.2f) stars(p, scrolledPx * 0.15f, horizon, square = false)
    stretched(p.horizonGradient, 0f, horizon)
    perspectiveGrid(p, horizon, p.skin.pattern, wrap((t / (GRID_MS * 0.7)).toFloat(), 1f))
    drawLine(p.skin.pattern2, Offset(0f, horizon), Offset(size.width, horizon), strokeWidth = 2f * p.density, alpha = 0.9f)
}

private fun DrawScope.perspectiveGrid(p: BoardPainter, horizon: Float, color: Color, phase: Float) {
    val cx = size.width / 2
    val depth = size.height - horizon
    for (i in -6..6) {
        drawLine(color, Offset(cx + i * size.width * 0.02f, horizon), Offset(cx + i * size.width * 0.24f, size.height), strokeWidth = p.thin, alpha = 0.45f)
    }
    for (k in 0 until 10) {
        val z = (k + phase) / 10f
        val y = horizon + depth * z * z
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = p.thin * (0.6f + 1.2f * z), alpha = 0.55f * z)
    }
}

/** Columns of falling glyphs, bright at the head, fading up the tail. */
private fun DrawScope.matrix(p: BoardPainter, t: Double) {
    val tex = p.textures
    val glyphs = tex.glyphs
    val columns = 14
    val columnWidth = size.width / columns
    val cellHeight = columnWidth * 1.2f
    val tail = 10
    val dstWidth = (columnWidth * 0.8f).toInt().coerceAtLeast(1)
    val dstHeight = (cellHeight * 0.9f).toInt().coerceAtLeast(1)
    val source = IntSize(tex.glyphWidth, tex.glyphHeight)
    val glyphCount = TEXTURE_GLYPHS
    for (column in 0 until columns) {
        val speed = 0.35f + 0.5f * noise(column * 31 + 7)
        val span = size.height + tail * cellHeight
        val head = wrap(t.toFloat() / 1000f * speed * size.height + noise(column * 17 + 3) * span, span)
        val headCell = (head / cellHeight).toInt()
        for (back in 0 until tail) {
            val cell = headCell - back
            val y = cell * cellHeight
            if (y < -cellHeight || y > size.height) continue
            val flicker = (t / 160.0).toInt() * (if ((cell + column) % 3 == 0) 1 else 0)
            val glyph = (noise(column * 977 + cell * 31 + flicker) * glyphCount).toInt().coerceIn(0, glyphCount - 1)
            val alpha = if (back == 0) 0.6f else 0.32f * (1f - back / tail.toFloat())
            drawImage(
                image = glyphs,
                srcOffset = IntOffset(glyph * tex.glyphWidth, 0),
                srcSize = source,
                dstOffset = IntOffset((column * columnWidth + columnWidth * 0.1f).toInt(), y.toInt()),
                dstSize = IntSize(dstWidth, dstHeight),
                alpha = alpha,
                colorFilter = if (back == 0) p.glyphHead else p.glyphTint,
            )
        }
    }
}

/** Big soft lights, drifting slowly. */
private fun DrawScope.bokeh(p: BoardPainter, t: Double, scrolledPx: Float) {
    val s = p.specks
    val time = t.toFloat()
    for (i in 0 until 9) {
        val radius = size.width * (0.16f + 0.24f * s.size[i])
        val x = (s.x[i] + 0.06f * sin(time / 5200f + s.phase[i])) * size.width
        val span = size.height + 2 * radius
        val y = wrap(s.y[i] * span + scrolledPx * 0.08f, span) - radius
        spot(p.blobs[i % p.blobs.size], x, y, radius)
    }
}

/** A soft round light ([brush] made at radius 1) at ([x], [y]). */
private fun DrawScope.spot(brush: Brush, x: Float, y: Float, radius: Float) {
    withTransform({
        translate(x, y)
        scale(scaleX = radius, scaleY = radius, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = 1f, center = Offset.Zero)
    }
}

private fun DrawScope.bubbles(p: BoardPainter, t: Double) {
    val s = p.specks
    val time = t.toFloat()
    val ring = p.outline
    for (i in 0 until 18) {
        val radius = p.density * (3f + 6f * s.size[i])
        val span = size.height + 2 * radius
        val y = size.height + radius - wrap(time * (0.03f + 0.05f * s.speed[i]) * p.density + s.y[i] * span, span)
        val x = s.x[i] * size.width + sin(time / 900f + s.phase[i]) * 6f * p.density
        drawCircle(p.skin.pattern, radius = radius, center = Offset(x, y), alpha = 0.35f, style = ring)
        drawCircle(p.skin.pattern, radius = radius * 0.25f, center = Offset(x - radius * 0.35f, y - radius * 0.35f), alpha = 0.5f)
    }
}

private fun DrawScope.fireflies(p: BoardPainter, t: Double) {
    val s = p.specks
    val time = t.toFloat()
    for (i in 0 until 18) {
        val x = (s.x[i] + 0.05f * sin(time / 2100f + s.phase[i] * 1.7f)) * size.width
        val y = (s.y[i] + 0.04f * cos(time / 2600f + s.phase[i] * 2.3f)) * size.height
        val blink = sin(time / 900f + s.phase[i]).coerceAtLeast(0f)
        val glow = blink * blink
        if (glow < 0.02f) continue
        withTransform({
            translate(x, y)
            scale(scaleX = 9f * p.density, scaleY = 9f * p.density, pivot = Offset.Zero)
        }) {
            drawCircle(p.firefly, radius = 1f, center = Offset.Zero, alpha = glow)
        }
        drawCircle(p.skin.pattern, radius = 1.6f * p.density, center = Offset(x, y), alpha = glow)
    }
}

/** Waving bands of light across the upper board. */
private fun DrawScope.aurora(p: BoardPainter, t: Double) {
    val time = t.toFloat()
    val path = p.path
    val steps = 16
    for (band in 0 until 3) {
        val base = size.height * (0.12f + 0.13f * band)
        val amplitude = size.height * 0.05f
        val thickness = size.height * 0.24f
        val speed = 1f + 0.4f * band
        val brush = sized(p, band) {
            val color = when (band) {
                0 -> p.skin.pattern
                1 -> p.skin.pattern2
                else -> lerp(p.skin.pattern, p.skin.pattern2, 0.5f)
            }
            Brush.verticalGradient(
                0f to color.copy(alpha = 0f),
                0.2f to color.copy(alpha = 0.42f),
                1f to color.copy(alpha = 0f),
                startY = base - amplitude,
                endY = base + thickness + amplitude,
            )
        }
        path.reset()
        for (step in 0..steps) {
            val x = size.width * step / steps
            val y = base + amplitude * sin(x / size.width * 2f * PI.toFloat() * (1f + band * 0.3f) + time / 3000f * speed + band)
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (step in steps downTo 0) {
            val x = size.width * step / steps
            val y = base + thickness + amplitude * sin(x / size.width * 2f * PI.toFloat() * (0.8f + band * 0.2f) + time / 3600f * speed + band * 2f)
            path.lineTo(x, y)
        }
        path.close()
        drawPath(path, brush)
    }
}

/** Comic rays from above the board, turning slowly. */
private fun DrawScope.sunburst(p: BoardPainter, t: Double) {
    val cx = size.width / 2
    val cy = -size.height * 0.1f
    val reach = hypot(size.width, size.height) * 1.2f
    val turn = wrap((t / SUNBURST_TURN_MS).toFloat(), 1f) * 2f * PI.toFloat()
    val path = p.path
    val rays = 12
    for (ray in 0 until rays) {
        val from = turn + ray * 2f * PI.toFloat() / rays
        val to = from + PI.toFloat() / rays
        path.reset()
        path.moveTo(cx, cy)
        path.lineTo(cx + cos(from) * reach, cy + sin(from) * reach)
        path.lineTo(cx + cos(to) * reach, cy + sin(to) * reach)
        path.close()
        drawPath(path, p.skin.pattern, alpha = 0.6f)
    }
}

private fun DrawScope.snow(p: BoardPainter, t: Double) {
    val s = p.specks
    val time = t.toFloat()
    for (i in 0 until 48) {
        val x = (s.x[i] + 0.04f * sin(time / 1800f + s.phase[i])) * size.width
        val y = wrap(s.y[i] * size.height + time * (0.015f + 0.03f * s.speed[i]) * p.density, size.height)
        drawCircle(p.skin.pattern, radius = p.density * (1f + 1.6f * s.size[i]), center = Offset(x, y), alpha = 0.55f)
    }
}

private fun DrawScope.clouds(p: BoardPainter, t: Double) {
    val s = p.specks
    val time = t.toFloat()
    for (i in 0 until 5) {
        val width = size.width * (0.3f + 0.2f * s.size[i])
        val span = size.width + 2 * width
        val x = wrap(s.x[i] * span + time * (0.004f + 0.006f * s.speed[i]) * p.density, span) - width
        val y = size.height * (0.08f + 0.6f * s.y[i])
        val puff = width * 0.28f
        drawCircle(p.skin.pattern, radius = puff, center = Offset(x + width * 0.3f, y), alpha = 0.7f)
        drawCircle(p.skin.pattern, radius = puff * 1.3f, center = Offset(x + width * 0.55f, y - puff * 0.35f), alpha = 0.7f)
        drawCircle(p.skin.pattern, radius = puff, center = Offset(x + width * 0.8f, y), alpha = 0.7f)
        drawRect(p.skin.pattern, Offset(x + width * 0.3f, y), Size(width * 0.5f, puff), alpha = 0.7f)
    }
}

/** [value] wrapped into 0 until [span], also when it is negative (before the song starts). */
internal fun wrap(value: Float, span: Float): Float = if (span <= 0f) 0f else ((value % span) + span) % span

/** How bright a color looks, from 0 to 1. */
internal fun Color.brightness(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private const val CRT_ROLL_MS = 7000.0
private const val SUN_STRIPE_MS = 2600.0
private const val GRID_MS = 900.0
private const val SUNBURST_TURN_MS = 60_000.0
private const val CRT_CORNERS = 3
private val TEXTURE_GLYPHS = BoardTextures.GLYPHS.length

