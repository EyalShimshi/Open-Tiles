package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private val Ink = Color(0xFF111111)

/** A tile in the skin's style; [glow] is off for a long tile's head (its body glows instead). */
internal fun DrawScope.paintTile(p: BoardPainter, lane: Int, left: Float, top: Float, width: Float, height: Float, seed: Int, glow: Boolean) {
    if (width <= 0f || height <= 0f) return
    val colors = p.colors
    val topLeft = Offset(left, top)
    val box = Size(width, height)
    val fill = p.fill[lane]
    val glows = glow && p.neon
    when (p.skin.tile) {
        TileStyle.NEON -> {
            // Today's tile: solid neon fading from a lighter top, with a bright lower edge, glowing.
            if (glows) {
                drawRect(colors.glow, topLeft, box, alpha = 0.10f, style = p.glowWide)
                drawRect(colors.glow, topLeft, box, alpha = 0.25f, style = p.glowNarrow)
            }
            drawRect(fill, topLeft, box)
            // The shine is a row tall, whatever the tile's height.
            withTransform({
                translate(left, top)
                scale(scaleX = 1f, scaleY = p.rowPx, pivot = Offset.Zero)
            }) {
                drawRect(p.shine, size = Size(width, height / p.rowPx))
            }
            drawRect(Color.White, Offset(left, top + height - p.edge), Size(width, p.edge), alpha = 0.45f)
        }
        TileStyle.SOLID -> {
            drawRect(fill, topLeft, box)
            val lip = min(height * 0.12f, 4f * p.density)
            drawRect(p.dark[lane], Offset(left, top + height - lip), Size(width, lip))
        }
        TileStyle.GRADIENT -> {
            if (glows) {
                drawRect(colors.glow, topLeft, box, alpha = 0.10f, style = p.glowWide)
                drawRect(colors.glow, topLeft, box, alpha = 0.22f, style = p.glowNarrow)
            }
            stretchedRect(p.laneGradient[lane], left, top, width, height)
            drawRect(Color.White, Offset(left, top + height - p.edge), Size(width, p.edge), alpha = 0.35f)
        }
        TileStyle.OUTLINE -> {
            if (glows) {
                drawRect(colors.glow, topLeft, box, alpha = 0.10f, style = p.glowWide)
                drawRect(colors.glow, topLeft, box, alpha = 0.25f, style = p.glowNarrow)
            }
            drawRect(fill, topLeft, box, alpha = 0.14f)
            val inset = p.frame.width / 2
            drawRect(fill, Offset(left + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), style = p.frame)
            drawRect(fill, Offset(left, top + height - p.edge * 2), Size(width, p.edge * 2))
            val tick = min(width, height) * 0.18f
            drawRect(fill, Offset(left, top), Size(tick, p.edge * 2))
            drawRect(fill, Offset(left + width - tick, top), Size(tick, p.edge * 2))
        }
        TileStyle.GLASS -> {
            if (glows) drawRect(colors.glow, topLeft, box, alpha = 0.14f, style = p.glowNarrow)
            drawRect(fill, topLeft, box, alpha = 0.24f)
            stretchedRect(p.glassShine, left, top, width, height)
            val inset = p.outline.width / 2
            drawRect(Color.White, Offset(left + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), alpha = 0.55f, style = p.outline)
            drawRect(Color.White, Offset(left, top + height - p.edge), Size(width, p.edge), alpha = 0.75f)
        }
        TileStyle.KEY -> {
            stretchedRect(p.keyGradient[lane], left, top, width, height)
            val ivory = fill.brightness() > 0.5f
            val lip = min(height * 0.14f, 8f * p.density)
            if (ivory) {
                drawRect(p.dark[lane], Offset(left, top + height - lip), Size(width, lip), alpha = 0.45f)
            } else {
                drawRect(p.light[lane], Offset(left, top + height - lip), Size(width, lip), alpha = 0.3f)
            }
            val line = 1.5f * p.density
            drawRect(Color.White, topLeft, Size(line, height - lip), alpha = if (ivory) 0.6f else 0.14f)
            drawRect(Color.Black, Offset(left + width - line, top), Size(line, height), alpha = 0.3f)
        }
        TileStyle.PIXEL -> {
            val px = p.pixelSize()
            pixelPath(p, left, top, width, height, px)
            drawPath(p.path, fill)
            drawRect(p.light[lane], Offset(left + px, top), Size(width - 2 * px, px))
            drawRect(p.light[lane], Offset(left, top + px), Size(px, height - 2 * px))
            drawRect(p.dark[lane], Offset(left + px, top + height - px), Size(width - 2 * px, px))
            drawRect(p.dark[lane], Offset(left + width - px, top + px), Size(px, height - 2 * px))
        }
        TileStyle.COMIC -> {
            val shadow = 3f * p.density
            drawRect(Ink, Offset(left + shadow, top + shadow), box, alpha = 0.9f)
            drawRect(fill, topLeft, box)
            translate(left, top) {
                drawRect(p.textures.tileDots, topLeft = Offset(0f, height * 0.55f), size = Size(width, height * 0.45f), alpha = 0.3f)
            }
            val path = p.path
            path.reset()
            path.moveTo(left + width * 0.14f, top + height * 0.1f)
            path.lineTo(left + width * 0.5f, top + height * 0.1f)
            path.lineTo(left + width * 0.42f, top + height * 0.1f + min(height * 0.1f, 10f * p.density))
            path.lineTo(left + width * 0.1f, top + height * 0.1f + min(height * 0.1f, 10f * p.density))
            path.close()
            drawPath(path, Color.White, alpha = 0.6f)
            val inset = p.inkLine.width / 2
            drawRect(Ink, Offset(left + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), style = p.inkLine)
        }
        TileStyle.METAL -> {
            if (glows) {
                drawRect(colors.glow, topLeft, box, alpha = 0.08f, style = p.glowWide)
                drawRect(colors.glow, topLeft, box, alpha = 0.18f, style = p.glowNarrow)
            }
            stretchedRect(p.metalGradient[lane], left, top, width, height)
            // A sheen sweeping across, each tile in its own time.
            val cycle = wrap((p.nowMs / SHEEN_MS + seed * 0.37).toFloat(), 1f)
            val x = left - width * 0.8f + cycle * width * 2.6f
            clipRect(left, top, left + width, top + height) {
                val path = p.path
                path.reset()
                path.moveTo(x, top + height)
                path.lineTo(x + width * 0.22f, top + height)
                path.lineTo(x + width * 0.52f, top)
                path.lineTo(x + width * 0.3f, top)
                path.close()
                drawPath(path, Color.White, alpha = 0.32f)
            }
            val inset = p.outline.width / 2
            drawRect(colors.tileTop, Offset(left + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), alpha = 0.8f, style = p.outline)
        }
        TileStyle.BUBBLE -> {
            val r = CornerRadius(bubbleRadius(p, width, height))
            drawRoundRect(fill, topLeft, box, r)
            drawRoundRect(p.dark[lane], Offset(left, top + height * 0.55f), Size(width, height * 0.45f), r, alpha = 0.18f)
            val glossHeight = min(height * 0.16f, 14f * p.density)
            drawRoundRect(Color.White, Offset(left + width * 0.12f, top + height * 0.08f), Size(width * 0.5f, glossHeight), CornerRadius(glossHeight / 2), alpha = 0.5f)
            drawRoundRect(p.dark[lane], topLeft, box, r, alpha = 0.5f, style = p.outline)
        }
        TileStyle.INK -> {
            translate(left, top) {
                roughPath(p, width, height, seed)
                drawPath(p.path, fill)
                drawPath(p.path, p.textures.hatch)
                drawPath(p.path, p.dark[lane], alpha = 0.8f, style = p.outline)
            }
        }
        TileStyle.SCANLINE -> {
            if (glows) {
                drawRect(colors.glow, topLeft, box, alpha = 0.10f, style = p.glowWide)
                drawRect(colors.glow, topLeft, box, alpha = 0.22f, style = p.glowNarrow)
            }
            drawRect(fill, topLeft, box, alpha = 0.85f)
            translate(left, top) { drawRect(p.textures.scanlines, size = box) }
            drawRect(colors.tileTop, topLeft, Size(width, p.edge), alpha = 0.9f)
            drawRect(Color.White, Offset(left, top + height - p.edge), Size(width, p.edge), alpha = 0.3f)
        }
    }
}

/** A tile's outline filled with one [color]: for ghosts, misses and mistakes. */
internal fun DrawScope.paintShape(p: BoardPainter, left: Float, top: Float, width: Float, height: Float, color: Color, alpha: Float, seed: Int) {
    if (width <= 0f || height <= 0f || alpha <= 0f) return
    when (p.skin.tile) {
        TileStyle.BUBBLE -> drawRoundRect(color, Offset(left, top), Size(width, height), CornerRadius(bubbleRadius(p, width, height)), alpha = alpha)
        TileStyle.PIXEL -> {
            pixelPath(p, left, top, width, height, p.pixelSize())
            drawPath(p.path, color, alpha = alpha)
        }
        TileStyle.INK -> translate(left, top) {
            roughPath(p, width, height, seed)
            drawPath(p.path, color, alpha = alpha)
        }
        TileStyle.COMIC -> {
            drawRect(color, Offset(left, top), Size(width, height), alpha = alpha)
            val inset = p.inkLine.width / 2
            drawRect(Ink, Offset(left + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), alpha = alpha * 0.5f, style = p.inkLine)
        }
        else -> drawRect(color, Offset(left, top), Size(width, height), alpha = alpha)
    }
}

/**
 * A long tile: a body in the skin's hold style, a head one row tall and an end cap. While held, it
 * is lit from the finger (on the line, or on the tile's bottom edge if it was touched before it got
 * there) up to a bright front [lead] pixels ahead, and the part already played is used up: a
 * faint ghost with effects on, gone without. Let go early, it dims; held to its end, it scrolls
 * away as a ghost. [rounded] (round 9): its top is round, as is its light's front. A long tile
 * that ends in a slide is square instead and reaches its slide tile's bottom edge (round 10); its
 * light closes in on the finger near the top so it gets there just as the slide is due, and the
 * link to the slide tile is [paintSlideLink].
 */
internal fun DrawScope.paintLongTile(
    p: BoardPainter,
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
    seed: Int,
    /** How far ahead of the finger the lit front is. */
    lead: Float,
    rounded: Boolean,
) {
    val colors = p.colors
    val rise = if (rounded) topRise(width) else 0f
    when (state) {
        LongTileState.WAITING -> {
            holdBody(p, lane, left, top, bottom, width, rise)
            // The head: hit it like a tap tile, then keep the finger down.
            paintTile(p, lane, left, headTop, width, bottom - headTop, seed, glow = false)
            if (rounded) holdCap(p, lane, left, top, width, rise)
        }
        LongTileState.HOLDING -> {
            val contact = min(lineY, bottom)
            if (effects && bottom > contact) holdShape(p, left, contact, width, bottom, colors.tileHit, 1f, 0f)
            val ahead = if (rounded) lead else min(lead, max(0f, contact - top) * 0.5f)
            val reach = contact - ahead
            val front = max(top, reach)
            // The front is as round as the top it meets; under a slide it flattens as it gets there.
            val frontRise = min(if (rounded) topRise(width) else min(topRise(width), max(0f, reach - top)), contact - front)
            if (front - top > p.edge * 3) holdBody(p, lane, left, top, min(contact, front + frontRise), width, rise)
            holdLit(p, left, front, contact, width, effects, frontRise)
            if (rounded) holdCap(p, lane, left, top, width, rise)
        }
        LongTileState.BROKEN -> {
            if (effects && bottom > lineY) holdShape(p, left, max(top, lineY), width, bottom, colors.tileHit, 0.35f, if (lineY <= top) rise else 0f)
            val visibleBottom = min(bottom, lineY)
            if (visibleBottom > top) {
                holdShape(p, left, top, width, visibleBottom, colors.tileHit, 0.35f, rise)
                if (p.skin.hold == HoldStyle.NEON || p.skin.hold == HoldStyle.OUTLINE) {
                    domeShape(p, left, top, width, visibleBottom, rise, p.fill[lane], 0.6f, p.outline)
                }
                if (p.skin.hold != HoldStyle.BEADS) {
                    val center = left + width / 2
                    drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, visibleBottom - p.gap * 3), strokeWidth = p.holdLine, alpha = 0.3f)
                }
            }
        }
        LongTileState.DONE -> if (effects) holdShape(p, left, top, width, bottom, colors.tileHit, 1f, rise)
    }
}

/** How tall a long tile's round top (and its light's front) is: a little flatter than a half circle (round 9). */
internal fun topRise(width: Float): Float = width * TOP_ROUND

/**
 * Fills [color] in a long tile's outline from [top], round [rise] pixels tall (0: square), to
 * [bottom], or strokes it with [stroke]: a rectangle below the round part, and a small path for
 * the round part alone. Tall stroked paths made anew every frame are slow to draw, and made the
 * board stutter (round 10).
 */
private fun DrawScope.domeShape(
    p: BoardPainter,
    left: Float,
    top: Float,
    width: Float,
    bottom: Float,
    rise: Float,
    color: Color,
    alpha: Float,
    stroke: Stroke? = null,
) {
    if (bottom <= top || alpha <= 0f) return
    // The round part ends on a whole pixel, so the rectangle below it meets it without a seam.
    val shoulder = max(top, floor(top + min(rise, bottom - top)))
    if (shoulder <= top) {
        if (stroke == null) {
            drawRect(color, Offset(left, top), Size(width, bottom - top), alpha = alpha)
        } else {
            drawRect(color, Offset(left, top), Size(width, bottom - top), alpha = alpha, style = stroke)
        }
        return
    }
    val path = p.path3
    if (stroke == null) {
        if (bottom > shoulder) drawRect(color, Offset(left, shoulder), Size(width, bottom - shoulder), alpha = alpha)
        drawPath(dome(path, left, top, width, shoulder, shoulder - top), color, alpha = alpha)
    } else {
        // The sides and the bottom (the rectangle's top edge is clipped away), then the round top.
        clipRect(top = shoulder) {
            drawRect(color, Offset(left, shoulder - stroke.width), Size(width, bottom - shoulder + stroke.width), alpha = alpha, style = stroke)
        }
        path.reset()
        arc(path, left, top, width, shoulder - top, start = true)
        drawPath(path, color, alpha = alpha, style = stroke)
    }
}

/** A long tile's body from [top] (round [rise] pixels tall; 0: square) to [bottom], in the hold style, waiting or still ahead of the finger. */
private fun DrawScope.holdBody(p: BoardPainter, lane: Int, left: Float, top: Float, bottom: Float, width: Float, rise: Float) {
    if (bottom - top <= 0f) return
    val colors = p.colors
    val center = left + width / 2
    val fill = p.fill[lane]
    when (p.skin.hold) {
        HoldStyle.NEON -> {
            // Translucent, outlined and glowing, with a bright center line.
            if (p.neon) {
                domeShape(p, left, top, width, bottom, rise, colors.glow, 0.12f, p.glowWide)
                domeShape(p, left, top, width, bottom, rise, colors.glow, 0.25f, p.glowNarrow)
            }
            domeShape(p, left, top, width, bottom, rise, colors.holdBody, 0.75f)
            domeShape(p, left, top, width, bottom, rise, fill, 0.6f, p.outline)
            if (bottom - top > p.gap * 6) {
                drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, bottom - p.gap * 3), strokeWidth = p.holdLine, alpha = 0.85f)
            }
        }
        HoldStyle.SOLID -> {
            domeShape(p, left, top, width, bottom, rise, colors.holdBody, 0.75f)
            if (bottom - top > p.gap * 6) {
                drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, bottom - p.gap * 3), strokeWidth = p.holdLine * 0.6f, alpha = 0.6f)
            }
        }
        HoldStyle.OUTLINE -> {
            val inset = p.frame.width / 2
            domeShape(p, left, top, width, bottom, rise, fill, 0.1f)
            domeShape(p, left + inset, top + inset, width - 2 * inset, bottom - inset, max(0f, rise - inset), fill, 0.65f, p.frame)
            if (bottom - top > p.gap * 6) {
                drawLine(
                    colors.holdLine,
                    Offset(center, top + p.gap * 3),
                    Offset(center, bottom - p.gap * 3),
                    strokeWidth = p.holdDashed.width,
                    pathEffect = p.holdDashed.pathEffect,
                    alpha = 0.8f,
                )
            }
        }
        HoldStyle.RIBBON -> {
            if (p.neon) {
                val ribbon = width * RIBBON
                drawRect(colors.glow, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), alpha = 0.22f, style = p.glowNarrow)
            }
            holdShape(p, left, top, width, bottom, fill, 0.65f, rise)
        }
        HoldStyle.BEADS -> holdShape(p, left, top, width, bottom, fill, 0.75f, rise)
    }
}

/** The lit part of a long tile being held: filled from the finger ([bottom]) up to a bright front at [top], round [rise] pixels tall (0: flat). */
private fun DrawScope.holdLit(p: BoardPainter, left: Float, top: Float, bottom: Float, width: Float, effects: Boolean, rise: Float) {
    if (bottom - top <= 0f) return
    val colors = p.colors
    val glows = effects && p.neon
    val center = left + width / 2
    when (p.skin.hold) {
        HoldStyle.NEON, HoldStyle.SOLID, HoldStyle.OUTLINE -> {
            // Lit up to a round front, like a fingertip (round 8; a little flatter since round 9).
            if (glows) {
                domeShape(p, left, top, width, bottom, rise, colors.glow, 0.2f, p.glowWide)
                domeShape(p, left, top, width, bottom, rise, colors.glow, 0.5f, p.glowNarrow)
            }
            domeShape(p, left, top, width, bottom, rise, colors.flash, 0.9f)
            drawLine(Color.White, Offset(center, top + rise * 0.5f), Offset(center, bottom), strokeWidth = p.holdLine, alpha = 0.9f)
            // The front's bright rim.
            domeShape(p, left, top, width, bottom, rise, Color.White, 0.85f, p.frame)
        }
        HoldStyle.RIBBON, HoldStyle.BEADS -> {
            val ribbon = width * RIBBON
            if (glows) drawRect(colors.glow, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), alpha = 0.45f, style = p.glowNarrow)
            holdShape(p, left, top, width, bottom, p.lit, 0.95f, rise)
            val front = ribbon * 1.4f
            drawPath(dome(p.path2, center - front / 2, top, front, top + front * 0.5f, front * TOP_ROUND), Color.White, alpha = 0.9f)
        }
    }
}

/**
 * [path] (reset) as a shape from [bottom] up to [top] across [width] from [left], its top a half
 * ellipse [rise] tall (a semicircle when [rise] is half the width; square when 0), drawn with
 * curves so it needs no new objects.
 */
private fun dome(path: Path, left: Float, top: Float, width: Float, bottom: Float, rise: Float): Path {
    path.reset()
    path.moveTo(left, bottom)
    arc(path, left, top, width, rise, start = false)
    path.lineTo(left + width, bottom)
    path.close()
    return path
}

/** Adds the half ellipse across [width] from [left], peaking at [top], [rise] pixels tall, to [path] (from its left end; [start]: as a new contour). */
private fun arc(path: Path, left: Float, top: Float, width: Float, rise: Float, start: Boolean) {
    val right = left + width
    val center = left + width / 2
    val shoulder = top + rise
    val kx = width / 2 * ELLIPSE_K
    val ky = rise * ELLIPSE_K
    if (start) path.moveTo(left, shoulder) else path.lineTo(left, shoulder)
    path.cubicTo(left, shoulder - ky, center - kx, top, center, top)
    path.cubicTo(center + kx, top, right, shoulder - ky, right, shoulder)
}

/** A long tile's end cap: a bright rim along its round top (a bar on the ribbon and bead styles), where the finger may let go. */
private fun DrawScope.holdCap(p: BoardPainter, lane: Int, left: Float, top: Float, width: Float, rise: Float) {
    val colors = p.colors
    when (p.skin.hold) {
        HoldStyle.RIBBON, HoldStyle.BEADS -> {
            val cap = width * RIBBON * 1.4f
            val center = left + width / 2
            if (p.round) {
                drawRoundRect(p.fill[lane], Offset(center - cap / 2, top), Size(cap, p.edge * 3), CornerRadius(p.edge * 1.5f))
            } else {
                drawPath(dome(p.path, center - cap / 2, top, cap, top + p.edge * 3, min(p.edge * 3, cap * TOP_ROUND)), p.fill[lane])
            }
        }
        else -> {
            val bar = p.cap.width
            val path = p.path
            path.reset()
            arc(path, left + bar / 2, top + bar / 2, width - bar, max(0f, rise - bar / 2), start = true)
            drawPath(path, colors.holdLine, style = p.cap)
            path.reset()
            val inner = bar + p.edge / 2
            arc(path, left + inner, top + inner, width - 2 * inner, max(0f, rise - inner), start = true)
            drawPath(path, p.fill[lane], alpha = 0.8f, style = p.frame)
        }
    }
}

/** A long tile's body silhouette from [top] (round [rise] pixels tall; 0: square) to [bottom] in one [color]. */
private fun DrawScope.holdShape(p: BoardPainter, left: Float, top: Float, width: Float, bottom: Float, color: Color, alpha: Float, rise: Float) {
    if (bottom - top <= 0f || alpha <= 0f) return
    val center = left + width / 2
    when (p.skin.hold) {
        HoldStyle.RIBBON -> {
            val ribbon = width * RIBBON
            when {
                p.round -> drawRoundRect(color, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), CornerRadius(ribbon / 2), alpha = alpha)
                else -> domeShape(p, center - ribbon / 2, top, ribbon, bottom, if (rise > 0f) ribbon * TOP_ROUND else 0f, color, alpha)
            }
        }
        HoldStyle.BEADS -> {
            val bead = width * 0.22f
            val step = width * 0.34f
            var y = bottom - step / 2
            var count = 0
            while (y - bead / 2 >= top && count < MAX_BEADS) {
                if (p.round) {
                    drawCircle(color, radius = bead / 2, center = Offset(center, y), alpha = alpha)
                } else {
                    drawRect(color, Offset(center - bead / 2, y - bead / 2), Size(bead, bead), alpha = alpha)
                }
                y -= step
                count++
            }
        }
        else -> domeShape(p, left, top, width, bottom, rise, color, alpha)
    }
}

/** A long tile held to its end, flashing as a whole for a moment; [rounded]: with its round top. */
internal fun DrawScope.paintHoldFlash(p: BoardPainter, left: Float, top: Float, width: Float, height: Float, alpha: Float, rounded: Boolean) {
    val rise = if (rounded) topRise(width) else 0f
    if (p.skin.hold == HoldStyle.RIBBON || p.skin.hold == HoldStyle.BEADS) {
        holdShape(p, left, top, width, top + height, p.lit, alpha, rise)
    } else {
        domeShape(p, left, top, width, top + height, rise, p.lit, alpha)
    }
}

/**
 * Where a long tile in [fromLane] meets its slide tile in [toLane] (round 10): the long tile
 * reaches the slide tile's bottom edge ([slideBottom]; its top is [slideTop]), and [look] is what
 * is drawn where they meet, in the slide tile's color (lighter while the long tile is [held]) or
 * white. Drawn as if the slide tile were to the right, mirrored when it is to the left. Draw it
 * after the tiles.
 */
internal fun DrawScope.paintSlideLink(
    p: BoardPainter,
    look: SlideLook,
    fromLane: Int,
    toLane: Int,
    slideTop: Float,
    slideBottom: Float,
    laneWidth: Float,
    held: Boolean,
) {
    if (fromLane == toLane || slideBottom <= slideTop) return
    val toRight = toLane > fromLane
    withTransform({
        translate(left = (if (toRight) fromLane else fromLane + 1) * laneWidth)
        scale(scaleX = if (toRight) 1f else -1f, scaleY = 1f, pivot = Offset.Zero)
    }) {
        slideLink(p, look, if (held) p.light[toLane] else p.fill[toLane], slideTop, slideBottom, laneWidth)
    }
}

/** [paintSlideLink] with the long tile's lane from 0 to [laneWidth] and the slide tile's lane to its right. */
private fun DrawScope.slideLink(p: BoardPainter, look: SlideLook, color: Color, top: Float, join: Float, laneWidth: Float) {
    val gap = p.gap
    val width = laneWidth - 2 * gap
    val height = join - top
    val longLeft = gap
    val longMiddle = laneWidth / 2
    val slideLeft = laneWidth + gap
    val slideRight = slideLeft + width
    val slideMiddle = laneWidth * 1.5f
    val seam = p.thin
    val path = p.path
    when (look) {
        SlideLook.RAMP -> {
            path.reset()
            path.moveTo(longLeft, join + seam)
            path.lineTo(longLeft, join)
            path.lineTo(slideLeft + seam, top)
            path.lineTo(slideLeft + seam, join + seam)
            path.close()
            drawPath(path, color)
        }
        SlideLook.HOOK -> drawRect(color, Offset(longLeft, join - height * 0.5f), Size(slideLeft + seam - longLeft, height * 0.5f + seam))
        SlideLook.PIPE -> {
            // A quarter ellipse from the top of the long tile's middle into the middle of the slide tile's side.
            val across = slideLeft - longMiddle
            val up = height * 0.5f
            path.reset()
            path.moveTo(longMiddle, join + seam)
            path.lineTo(longMiddle, join)
            path.cubicTo(longMiddle, join - up * ELLIPSE_K, slideLeft - across * ELLIPSE_K, join - up, slideLeft, join - up)
            path.lineTo(slideLeft + seam * 2, join - up)
            drawPath(path, color, style = p.linkStroke(width * 0.42f))
        }
        SlideLook.STRAP -> clipRect(bottom = join + seam) {
            clipRect(slideLeft + seam, top, slideRight, join, clipOp = ClipOp.Difference) {
                drawLine(color, Offset(longMiddle - laneWidth * 0.2f, join + height * 0.12f), Offset(slideMiddle, join - height * 0.6f), strokeWidth = width * 0.4f)
            }
        }
        SlideLook.ARROW -> {
            val tailX = longMiddle
            val tailY = join
            val tipX = slideMiddle - width * 0.08f
            val tipY = join - height * 0.62f
            val dx = tipX - tailX
            val dy = tipY - tailY
            val length = sqrt(dx * dx + dy * dy)
            val ux = dx / length
            val uy = dy / length
            val head = width * 0.34f
            val baseX = tipX - ux * head
            val baseY = tipY - uy * head
            drawLine(Ink, Offset(tailX, tailY), Offset(baseX, baseY), strokeWidth = width * 0.16f + p.edge * 2, alpha = 0.35f)
            drawLine(Color.White, Offset(tailX, tailY), Offset(baseX, baseY), strokeWidth = width * 0.16f, alpha = 0.95f)
            path.reset()
            path.moveTo(tipX, tipY)
            path.lineTo(baseX - uy * head * 0.62f, baseY + ux * head * 0.62f)
            path.lineTo(baseX + uy * head * 0.62f, baseY - ux * head * 0.62f)
            path.close()
            drawPath(path, Color.White, alpha = 0.95f)
        }
        SlideLook.CHEVRONS -> {
            val y = join - height * 0.35f
            val reach = width * 0.14f
            val beat = wrap((p.nowMs / CHEVRON_MS).toFloat(), 1f)
            for (index in 0 until 3) {
                val x = laneWidth + (index - 1) * width * 0.34f
                // Each lights up in turn, toward the slide tile.
                val since = wrap(beat - index / 3f, 1f)
                path.reset()
                path.moveTo(x - reach * 0.6f, y - reach)
                path.lineTo(x + reach * 0.4f, y)
                path.lineTo(x - reach * 0.6f, y + reach)
                drawPath(path, Color.White, alpha = 0.45f + 0.55f * (1f - since), style = p.linkStroke(width * 0.08f))
            }
        }
        SlideLook.SHADOW -> {
            drawRect(color, Offset(longLeft, top), Size(width, height), alpha = 0.22f)
            val inset = p.dashed.width / 2
            drawRect(color, Offset(longLeft + inset, top + inset), Size(width - 2 * inset, height - 2 * inset), alpha = 0.8f, style = p.dashed)
            val y = join - height * 0.5f
            val tipX = slideLeft + width * 0.3f
            val head = width * 0.16f
            drawLine(Color.White, Offset(longMiddle, y), Offset(tipX - head, y), strokeWidth = p.edge * 2, alpha = 0.9f)
            path.reset()
            path.moveTo(tipX, y)
            path.lineTo(tipX - head, y - head * 0.7f)
            path.lineTo(tipX - head, y + head * 0.7f)
            path.close()
            drawPath(path, Color.White, alpha = 0.9f)
        }
        SlideLook.DOTS -> {
            // A curve from the top of the long tile's middle to the slide tile's side, as diamonds growing on the way.
            val endX = slideLeft - gap
            val endY = join - height * 0.5f
            val controlX = longMiddle
            val controlY = join - height * 0.55f
            for (index in 0 until DOTS) {
                val t = (index + 0.6f) / DOTS
                val u = 1f - t
                val x = u * u * longMiddle + 2 * u * t * controlX + t * t * endX
                val y = u * u * join + 2 * u * t * controlY + t * t * endY
                val half = width * (0.05f + 0.035f * index)
                path.reset()
                path.moveTo(x, y - half)
                path.lineTo(x + half, y)
                path.lineTo(x, y + half)
                path.lineTo(x - half, y)
                path.close()
                drawPath(path, color)
            }
        }
        SlideLook.WAVE -> {
            // The long tile, as wide as it is, sweeps one lane over in a smooth S up to the slide tile's top.
            path.reset()
            for (step in 0..WAVE_STEPS) {
                val u = step.toFloat() / WAVE_STEPS
                val x = longLeft + laneWidth * u * u * (3 - 2 * u)
                val y = join - height * u
                if (step == 0) {
                    path.moveTo(x, join + seam)
                    path.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                }
            }
            for (step in WAVE_STEPS downTo 0) {
                val u = step.toFloat() / WAVE_STEPS
                path.lineTo(longLeft + width + laneWidth * u * u * (3 - 2 * u), join - height * u)
            }
            path.lineTo(longLeft + width, join + seam)
            path.close()
            clipRect(slideLeft + seam, top, slideRight, join, clipOp = ClipOp.Difference) { drawPath(path, color) }
        }
        SlideLook.ZAP -> {
            path.reset()
            path.moveTo(longMiddle, join + seam)
            path.lineTo(laneWidth + width * 0.06f, join - height * 0.36f)
            path.lineTo(laneWidth - width * 0.16f, join - height * 0.46f)
            path.lineTo(slideLeft + width * 0.36f, join - height * 0.88f)
            drawPath(path, color, alpha = 0.7f, style = p.linkStroke(width * 0.24f, slot = 1))
            drawPath(path, Color.White, alpha = 0.95f, style = p.linkStroke(width * 0.1f))
        }
    }
}

/** The line where tiles are hit, pulsing with [pulse], at [fade] of its strength (round 10: drawn faint directly, not through a layer). */
internal fun DrawScope.paintHitLine(p: BoardPainter, lineY: Float, pulse: Float, fade: Float = 1f) {
    val colors = p.colors
    val width = size.width
    val from = Offset(0f, lineY)
    val to = Offset(width, lineY)
    when (p.skin.line) {
        LineStyle.GLOW -> {
            // Today's line: it glows, and pulses on every beat.
            if (p.neon) {
                drawLine(colors.line, from, to, strokeWidth = p.lineWidth * 6, alpha = (0.12f + 0.25f * pulse) * fade)
                drawLine(colors.line, from, to, strokeWidth = p.lineWidth * 2.5f, alpha = (0.25f + 0.35f * pulse) * fade)
            }
            drawLine(colors.line, from, to, strokeWidth = p.lineWidth * (1f + 0.5f * pulse), alpha = fade)
        }
        LineStyle.SOLID -> drawLine(colors.line, from, to, strokeWidth = p.lineWidth * (1.2f + 0.6f * pulse), alpha = fade)
        LineStyle.DASHED -> {
            if (p.neon) drawLine(colors.line, from, to, strokeWidth = p.lineWidth * 4, alpha = (0.1f + 0.2f * pulse) * fade)
            drawLine(colors.line, from, to, strokeWidth = p.dashed.width * (1f + 0.4f * pulse), pathEffect = p.dashed.pathEffect, alpha = fade)
        }
        LineStyle.DOUBLE -> {
            val apart = 2.5f * p.density
            drawRect(colors.line, Offset(0f, lineY - apart), Size(width, 2 * apart), alpha = (0.1f + 0.2f * pulse) * fade)
            drawLine(colors.line, Offset(0f, lineY - apart), Offset(width, lineY - apart), strokeWidth = p.thin * 1.5f, alpha = (0.75f + 0.25f * pulse) * fade)
            drawLine(colors.line, Offset(0f, lineY + apart), Offset(width, lineY + apart), strokeWidth = p.thin * 1.5f, alpha = (0.75f + 0.25f * pulse) * fade)
        }
        LineStyle.PIXEL -> {
            val side = p.pixelSize() * 2f * (1f + 0.25f * pulse)
            val step = p.pixelSize() * 3f
            var x = (width % step) / 2
            while (x < width) {
                drawRect(colors.line, Offset(x, lineY - side / 2), Size(side, side), alpha = fade)
                x += step
            }
        }
        LineStyle.FELT -> {
            val felt = 6f * p.density
            drawRect(Color.Black, Offset(0f, lineY + felt / 2), Size(width, 2f * p.density), alpha = 0.25f * fade)
            drawRect(colors.line, Offset(0f, lineY - felt / 2), Size(width, felt), alpha = fade)
            drawRect(Color.White, Offset(0f, lineY - felt / 2), Size(width, p.thin), alpha = (0.15f + 0.3f * pulse) * fade)
        }
        LineStyle.BAR -> {
            val bar = 4f * p.density * (1f + 0.3f * pulse)
            if (p.neon) drawRect(colors.line, Offset(0f, lineY - bar * 2.5f), Size(width, bar * 5f), alpha = (0.1f + 0.2f * pulse) * fade)
            withTransform({
                translate(0f, lineY - bar / 2)
                scale(scaleX = width, scaleY = 1f, pivot = Offset.Zero)
            }) {
                drawRect(p.barGradient, size = Size(1f, bar), alpha = fade)
            }
        }
    }
}

/** A gradient made from 0 to 1, stretched over a tile. */
internal fun DrawScope.stretchedRect(brush: Brush, left: Float, top: Float, width: Float, height: Float) {
    withTransform({
        translate(left, top)
        scale(scaleX = 1f, scaleY = height, pivot = Offset.Zero)
    }) {
        drawRect(brush, size = Size(width, 1f))
    }
}

/** A rectangle with its corners stepped in by one pixel of [px], into [BoardPainter.path]. */
private fun pixelPath(p: BoardPainter, left: Float, top: Float, width: Float, height: Float, px: Float) {
    val right = left + width
    val bottom = top + height
    val path = p.path
    path.reset()
    path.moveTo(left + px, top)
    path.lineTo(right - px, top)
    path.lineTo(right - px, top + px)
    path.lineTo(right, top + px)
    path.lineTo(right, bottom - px)
    path.lineTo(right - px, bottom - px)
    path.lineTo(right - px, bottom)
    path.lineTo(left + px, bottom)
    path.lineTo(left + px, bottom - px)
    path.lineTo(left, bottom - px)
    path.lineTo(left, top + px)
    path.lineTo(left + px, top + px)
    path.close()
}

/** A hand-inked box from (0, 0) to ([width], [height]): its corners and sides a little off, the same for the same [seed]. */
private fun roughPath(p: BoardPainter, width: Float, height: Float, seed: Int) {
    val wobble = 1.8f * p.density
    fun off(index: Int) = (noise(seed * 16 + index) - 0.5f) * 2f * wobble
    val path = p.path
    path.reset()
    path.moveTo(off(0), off(1))
    path.lineTo(width * 0.5f + off(2), off(3) * 0.6f)
    path.lineTo(width + off(4), off(5))
    path.lineTo(width + off(6) * 0.6f, height * 0.5f + off(7))
    path.lineTo(width + off(8), height + off(9))
    path.lineTo(width * 0.5f + off(10), height + off(11) * 0.6f)
    path.lineTo(off(12), height + off(13))
    path.lineTo(off(14) * 0.6f, height * 0.5f + off(15))
    path.close()
}

private fun bubbleRadius(p: BoardPainter, width: Float, height: Float): Float = min(min(width, height) * 0.3f, 18f * p.density)

private const val SHEEN_MS = 2400.0
private const val RIBBON = 0.34f
private const val MAX_BEADS = 64

/** A long tile's round top is this share of its width tall (a half circle would be 0.5; round 9). */
private const val TOP_ROUND = 0.38f

/** Slide links (round 10): how long the chevrons take to light up in turn, how many dots, and how finely the wave is drawn. */
private const val CHEVRON_MS = 900.0
private const val DOTS = 5
private const val WAVE_STEPS = 12

/** How far a cubic curve's control points sit to draw a quarter ellipse. */
private const val ELLIPSE_K = 0.5523f
