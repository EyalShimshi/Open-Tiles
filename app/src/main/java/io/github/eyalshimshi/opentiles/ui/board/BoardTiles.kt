package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.max
import kotlin.math.min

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
 * away as a ghost.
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
) {
    val colors = p.colors
    when (state) {
        LongTileState.WAITING -> {
            holdBody(p, lane, left, top, bottom, width)
            // The head: hit it like a tap tile, then keep the finger down.
            paintTile(p, lane, left, headTop, width, bottom - headTop, seed, glow = false)
            holdCap(p, lane, left, top, width)
        }
        LongTileState.HOLDING -> {
            val contact = min(lineY, bottom)
            if (effects && bottom > contact) holdShape(p, left, contact, width, bottom, colors.tileHit, 1f)
            val front = max(top, contact - lead)
            if (front - top > p.edge * 3) holdBody(p, lane, left, top, front, width)
            holdLit(p, left, front, contact, width, effects)
            holdCap(p, lane, left, top, width)
        }
        LongTileState.BROKEN -> {
            if (effects && bottom > lineY) holdShape(p, left, max(top, lineY), width, bottom, colors.tileHit, 0.35f)
            val visibleBottom = min(bottom, lineY)
            if (visibleBottom > top) {
                holdShape(p, left, top, width, visibleBottom, colors.tileHit, 0.35f)
                if (p.skin.hold == HoldStyle.NEON || p.skin.hold == HoldStyle.OUTLINE) {
                    drawRect(p.fill[lane], Offset(left, top), Size(width, visibleBottom - top), alpha = 0.6f, style = p.outline)
                }
                if (p.skin.hold != HoldStyle.BEADS) {
                    val center = left + width / 2
                    drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, visibleBottom - p.gap * 3), strokeWidth = p.holdLine, alpha = 0.3f)
                }
            }
        }
        LongTileState.DONE -> if (effects) holdShape(p, left, top, width, bottom, colors.tileHit, 1f)
    }
}

/** A long tile's body from [top] to [bottom], in the hold style, waiting or still ahead of the finger. */
private fun DrawScope.holdBody(p: BoardPainter, lane: Int, left: Float, top: Float, bottom: Float, width: Float) {
    if (bottom - top <= 0f) return
    val colors = p.colors
    val topLeft = Offset(left, top)
    val body = Size(width, bottom - top)
    val center = left + width / 2
    val fill = p.fill[lane]
    when (p.skin.hold) {
        HoldStyle.NEON -> {
            // Translucent, outlined and glowing, with a bright center line.
            if (p.neon) {
                drawRect(colors.glow, topLeft, body, alpha = 0.12f, style = p.glowWide)
                drawRect(colors.glow, topLeft, body, alpha = 0.25f, style = p.glowNarrow)
            }
            drawRect(colors.holdBody, topLeft, body, alpha = 0.75f)
            drawRect(fill, topLeft, body, alpha = 0.6f, style = p.outline)
            if (bottom - top > p.gap * 6) {
                drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, bottom - p.gap * 3), strokeWidth = p.holdLine, alpha = 0.85f)
            }
        }
        HoldStyle.SOLID -> {
            drawRect(colors.holdBody, topLeft, body, alpha = 0.75f)
            if (bottom - top > p.gap * 6) {
                drawLine(colors.holdLine, Offset(center, top + p.gap * 3), Offset(center, bottom - p.gap * 3), strokeWidth = p.holdLine * 0.6f, alpha = 0.6f)
            }
        }
        HoldStyle.OUTLINE -> {
            val inset = p.frame.width / 2
            drawRect(fill, topLeft, body, alpha = 0.1f)
            drawRect(fill, Offset(left + inset, top + inset), Size(width - 2 * inset, bottom - top - 2 * inset), alpha = 0.65f, style = p.frame)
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
            holdShape(p, left, top, width, bottom, fill, 0.65f)
        }
        HoldStyle.BEADS -> holdShape(p, left, top, width, bottom, fill, 0.75f)
    }
}

/** The lit part of a long tile being held: filled from the finger ([bottom]) up to a bright front at [top]. */
private fun DrawScope.holdLit(p: BoardPainter, left: Float, top: Float, bottom: Float, width: Float, effects: Boolean) {
    if (bottom - top <= 0f) return
    val colors = p.colors
    val glows = effects && p.neon
    val center = left + width / 2
    when (p.skin.hold) {
        HoldStyle.NEON, HoldStyle.SOLID, HoldStyle.OUTLINE -> {
            // Lit up to a round front, like a fingertip (round 8: it was square).
            val path = dome(p.path2, left, top, width, bottom, min(width / 2, bottom - top))
            if (glows) {
                drawPath(path, colors.glow, alpha = 0.2f, style = p.glowWide)
                drawPath(path, colors.glow, alpha = 0.5f, style = p.glowNarrow)
            }
            drawPath(path, colors.flash, alpha = 0.9f)
            drawLine(Color.White, Offset(center, top + min(width / 2, bottom - top) * 0.5f), Offset(center, bottom), strokeWidth = p.holdLine, alpha = 0.9f)
            // The front's bright rim.
            drawPath(path, Color.White, alpha = 0.85f, style = p.frame)
        }
        HoldStyle.RIBBON, HoldStyle.BEADS -> {
            val ribbon = width * RIBBON
            if (glows) drawRect(colors.glow, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), alpha = 0.45f, style = p.glowNarrow)
            holdShape(p, left, top, width, bottom, p.lit, 0.95f)
            val front = ribbon * 1.4f
            drawPath(dome(p.path2, center - front / 2, top, front, top + front * 0.5f, front * 0.5f), Color.White, alpha = 0.9f)
        }
    }
}

/**
 * [path] (reset) as a shape from [bottom] up to [top] across [width] from [left], its top a half
 * ellipse [rise] tall (a semicircle when [rise] is half the width), drawn with curves so it needs no
 * new objects.
 */
private fun dome(path: Path, left: Float, top: Float, width: Float, bottom: Float, rise: Float): Path {
    val right = left + width
    val center = left + width / 2
    val radiusX = width / 2
    val shoulder = top + rise
    val kx = radiusX * ELLIPSE_K
    val ky = rise * ELLIPSE_K
    path.reset()
    path.moveTo(left, bottom)
    path.lineTo(left, shoulder)
    path.cubicTo(left, shoulder - ky, center - kx, top, center, top)
    path.cubicTo(center + kx, top, right, shoulder - ky, right, shoulder)
    path.lineTo(right, bottom)
    path.close()
    return path
}

/** A long tile's end cap: a bright bar across its top, where the finger may let go. */
private fun DrawScope.holdCap(p: BoardPainter, lane: Int, left: Float, top: Float, width: Float) {
    val colors = p.colors
    when (p.skin.hold) {
        HoldStyle.RIBBON, HoldStyle.BEADS -> {
            val cap = width * RIBBON * 1.4f
            val center = left + width / 2
            if (p.round) {
                drawRoundRect(p.fill[lane], Offset(center - cap / 2, top), Size(cap, p.edge * 3), CornerRadius(p.edge * 1.5f))
            } else {
                drawRect(p.fill[lane], Offset(center - cap / 2, top), Size(cap, p.edge * 3))
            }
        }
        else -> {
            drawRect(colors.holdLine, Offset(left, top), Size(width, p.edge * 2))
            drawRect(p.fill[lane], Offset(left, top + p.edge * 2), Size(width, p.edge), alpha = 0.8f)
        }
    }
}

/** A long tile's body silhouette from [top] to [bottom] in one [color]. */
private fun DrawScope.holdShape(p: BoardPainter, left: Float, top: Float, width: Float, bottom: Float, color: Color, alpha: Float) {
    if (bottom - top <= 0f || alpha <= 0f) return
    val center = left + width / 2
    when (p.skin.hold) {
        HoldStyle.RIBBON -> {
            val ribbon = width * RIBBON
            if (p.round) {
                drawRoundRect(color, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), CornerRadius(ribbon / 2), alpha = alpha)
            } else {
                drawRect(color, Offset(center - ribbon / 2, top), Size(ribbon, bottom - top), alpha = alpha)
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
        else -> drawRect(color, Offset(left, top), Size(width, bottom - top), alpha = alpha)
    }
}

/** A long tile held to its end, flashing as a whole for a moment. */
internal fun DrawScope.paintHoldFlash(p: BoardPainter, left: Float, top: Float, width: Float, height: Float, alpha: Float) {
    if (p.skin.hold == HoldStyle.RIBBON || p.skin.hold == HoldStyle.BEADS) {
        holdShape(p, left, top, width, top + height, p.lit, alpha)
    } else {
        drawRect(p.lit, Offset(left, top), Size(width, height), alpha = alpha)
    }
}

/**
 * Where a long tile in [fromLane] turns into its slide tile in [toLane], at [joinY] (round 8: the
 * one look kept, the owner's pick): the long tile's center line bends, up its lane, across into
 * the next, and up into the slide tile as an arrow.
 */
internal fun DrawScope.paintSlideLink(p: BoardPainter, fromLane: Int, toLane: Int, joinY: Float, rowHeight: Float, laneWidth: Float) {
    val fromX = (fromLane + 0.5f) * laneWidth
    val toX = (toLane + 0.5f) * laneWidth
    val thick = laneWidth * ELBOW_THICK
    val turnY = joinY - rowHeight * ELBOW_TURN
    val head = thick * 1.6f
    // Its arrow always points up from the bend, even on a short preview with wide lanes.
    val tipY = min(joinY - rowHeight * ELBOW_TIP, turnY - thick - head)
    val color = slideBand(p, toLane)
    val left = min(fromX, toX) - thick / 2
    val right = max(fromX, toX) + thick / 2
    for (pass in (if (p.neon) 0 else 1)..1) {
        val glow = pass == 0
        val grow = if (glow) thick * 0.6f else 0f
        val alpha = if (glow) 0.3f else 0.95f
        val tint = if (glow) p.colors.glow else color
        drawRect(tint, Offset(fromX - thick / 2 - grow, turnY - thick / 2 - grow), Size(thick + 2 * grow, joinY + rowHeight * 0.3f - turnY + thick / 2 + grow), alpha = alpha)
        drawRect(tint, Offset(left - grow, turnY - thick / 2 - grow), Size(right - left + 2 * grow, thick + 2 * grow), alpha = alpha)
        drawRect(tint, Offset(toX - thick / 2 - grow, tipY + head - grow), Size(thick + 2 * grow, turnY + thick / 2 - tipY - head + 2 * grow), alpha = alpha)
    }
    val path = p.path
    path.reset()
    path.moveTo(toX - head, tipY + head)
    path.lineTo(toX, tipY)
    path.lineTo(toX + head, tipY + head)
    path.close()
    drawPath(path, color, alpha = 0.95f)
}

/** The slide band: the long tile's line color on the neon boards, the slide tile's color on the others. */
private fun slideBand(p: BoardPainter, lane: Int): Color = if (p.skin.tile == TileStyle.NEON) p.colors.holdLine else p.fill[lane]

/** The line where tiles are hit, pulsing with [pulse]. */
internal fun DrawScope.paintHitLine(p: BoardPainter, lineY: Float, pulse: Float) {
    val colors = p.colors
    val width = size.width
    val from = Offset(0f, lineY)
    val to = Offset(width, lineY)
    when (p.skin.line) {
        LineStyle.GLOW -> {
            // Today's line: it glows, and pulses on every beat.
            if (p.neon) {
                drawLine(colors.line.copy(alpha = 0.12f + 0.25f * pulse), from, to, strokeWidth = p.lineWidth * 6)
                drawLine(colors.line.copy(alpha = 0.25f + 0.35f * pulse), from, to, strokeWidth = p.lineWidth * 2.5f)
            }
            drawLine(colors.line, from, to, strokeWidth = p.lineWidth * (1f + 0.5f * pulse))
        }
        LineStyle.SOLID -> drawLine(colors.line, from, to, strokeWidth = p.lineWidth * (1.2f + 0.6f * pulse))
        LineStyle.DASHED -> {
            if (p.neon) drawLine(colors.line, from, to, strokeWidth = p.lineWidth * 4, alpha = 0.1f + 0.2f * pulse)
            drawLine(colors.line, from, to, strokeWidth = p.dashed.width * (1f + 0.4f * pulse), pathEffect = p.dashed.pathEffect)
        }
        LineStyle.DOUBLE -> {
            val apart = 2.5f * p.density
            drawRect(colors.line, Offset(0f, lineY - apart), Size(width, 2 * apart), alpha = 0.1f + 0.2f * pulse)
            drawLine(colors.line, Offset(0f, lineY - apart), Offset(width, lineY - apart), strokeWidth = p.thin * 1.5f, alpha = 0.75f + 0.25f * pulse)
            drawLine(colors.line, Offset(0f, lineY + apart), Offset(width, lineY + apart), strokeWidth = p.thin * 1.5f, alpha = 0.75f + 0.25f * pulse)
        }
        LineStyle.PIXEL -> {
            val side = p.pixelSize() * 2f * (1f + 0.25f * pulse)
            val step = p.pixelSize() * 3f
            var x = (width % step) / 2
            while (x < width) {
                drawRect(colors.line, Offset(x, lineY - side / 2), Size(side, side))
                x += step
            }
        }
        LineStyle.FELT -> {
            val felt = 6f * p.density
            drawRect(Color.Black, Offset(0f, lineY + felt / 2), Size(width, 2f * p.density), alpha = 0.25f)
            drawRect(colors.line, Offset(0f, lineY - felt / 2), Size(width, felt))
            drawRect(Color.White, Offset(0f, lineY - felt / 2), Size(width, p.thin), alpha = 0.15f + 0.3f * pulse)
        }
        LineStyle.BAR -> {
            val bar = 4f * p.density * (1f + 0.3f * pulse)
            if (p.neon) drawRect(colors.line, Offset(0f, lineY - bar * 2.5f), Size(width, bar * 5f), alpha = 0.1f + 0.2f * pulse)
            withTransform({
                translate(0f, lineY - bar / 2)
                scale(scaleX = width, scaleY = 1f, pivot = Offset.Zero)
            }) {
                drawRect(p.barGradient, size = Size(1f, bar))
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

/** A slide's bend: the line's thickness (share of a lane), where it turns and where its arrow's tip is (rows above the join). */
private const val ELBOW_THICK = 0.16f
private const val ELBOW_TURN = 0.22f
private const val ELBOW_TIP = 0.75f

/** How far a cubic curve's control points sit to draw a quarter ellipse. */
private const val ELLIPSE_K = 0.5523f
