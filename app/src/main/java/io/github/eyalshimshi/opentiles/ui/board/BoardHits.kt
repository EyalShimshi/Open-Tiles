package io.github.eyalshimshi.opentiles.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import io.github.eyalshimshi.opentiles.game.Judgement
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val Ink = Color(0xFF111111)
private val GlitchRed = Color(0xFFFF2A6D)
private val GlitchCyan = Color(0xFF22E4FF)

/** How long a [hit] style's effect lasts, in ms. */
internal fun strikeDuration(hit: HitStyle): Float = when (hit) {
    HitStyle.SHARDS -> PRESS_MS + SHATTER_MS
    HitStyle.SLICE -> SLICE_MS
    HitStyle.RIPPLE -> RING_DELAY_MS + RING_MS
    HitStyle.PIXELS -> PIXEL_MS
    HitStyle.CONFETTI -> CONFETTI_MS
    HitStyle.INK -> INK_MS
    HitStyle.SPARKLES -> SPARKLE_MS
    HitStyle.GLITCH -> GLITCH_MS
    HitStyle.BUBBLES -> BUBBLE_MS
    HitStyle.POW -> POW_MS
    HitStyle.FLASH -> FLASH_SQUARE_MS
}

/** How long a [hit] style's effect for a long tile held to its end lasts, in ms. */
internal fun endDuration(hit: HitStyle): Float = if (hit == HitStyle.SHARDS) END_RING_DELAY_MS + END_WAVE_MS else strikeDuration(hit)

/** How many particles a [hit] style's effect throws for a [kind] of strike. */
internal fun particlesOf(hit: HitStyle, kind: StrikeKind): Int = when (hit) {
    HitStyle.SHARDS -> if (kind == StrikeKind.HOLD) 0 else SHARDS
    HitStyle.PIXELS -> if (kind == StrikeKind.TAP) 12 else 8
    HitStyle.CONFETTI -> when (kind) {
        StrikeKind.TAP -> 14
        StrikeKind.HOLD -> 8
        StrikeKind.END -> 10
    }
    HitStyle.INK -> if (kind == StrikeKind.TAP) 7 else 4
    HitStyle.SPARKLES -> when (kind) {
        StrikeKind.TAP -> 7
        StrikeKind.HOLD -> 4
        StrikeKind.END -> 6
    }
    HitStyle.BUBBLES -> when (kind) {
        StrikeKind.TAP -> 6
        StrikeKind.HOLD -> 4
        StrikeKind.END -> 5
    }
    HitStyle.SLICE, HitStyle.RIPPLE, HitStyle.GLITCH, HitStyle.POW, HitStyle.FLASH -> 0
}

/** A hit's effect, for [BoardPainter.drawStrike]; returns the particles it used. */
internal fun DrawScope.paintStrike(
    p: BoardPainter,
    kind: StrikeKind,
    judgement: Judgement,
    age: Float,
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
): Int {
    if (age < 0f || age >= p.strikeLife(kind)) return 0
    val hasTile = kind == StrikeKind.TAP && right > left && bottom > top
    // The fingertip, or the nearest point well inside the tile when it was hit by its timing.
    val impactX = if (hasTile) fingerX.coerceIn(left + (right - left) * IMPACT_INSET, right - (right - left) * IMPACT_INSET) else fingerX
    val impactY = if (hasTile) fingerY.coerceIn(top + (bottom - top) * IMPACT_INSET, bottom - (bottom - top) * IMPACT_INSET) else fingerY
    val budget = if (particles) particlesOf(p.skin.hit, kind) else 0
    return when (p.skin.hit) {
        HitStyle.SHARDS -> shards(p, kind, judgement, age, left, top, right, bottom, hasTile, impactX, impactY, fingerX, fingerY, laneWidth, seed, budget)
        HitStyle.SLICE -> {
            slice(p, kind, age, lane, left, top, right, bottom, hasTile, impactX, impactY, laneWidth)
            0
        }
        HitStyle.RIPPLE -> {
            if (hasTile) pop(p, left, top, right, bottom, age, POP_MS, seed)
            val reach = if (kind == StrikeKind.END) 0.8f else waveReach(judgement) * 0.7f
            for (ring in 0 until if (kind == StrikeKind.END) 1 else 2) {
                val local = age - ring * RING_DELAY_MS
                if (local < 0f || local >= RING_MS) continue
                val progress = local / RING_MS
                val radius = laneWidth * (0.12f + (reach - 0.12f) * easeOut(progress))
                ring(p, impactX, impactY, radius, (1f - progress) * p.strength(judgement) * (if (ring == 0) 1f else 0.6f), progress, p.color(judgement))
            }
            if (kind == StrikeKind.END && age < POP_MS) drawCircle(p.lit, radius = laneWidth * 0.25f, center = Offset(impactX, impactY), alpha = 1f - age / POP_MS)
            0
        }
        HitStyle.PIXELS -> pixels(p, kind, age, lane, left, top, right, bottom, hasTile, impactX, impactY, laneWidth, seed, budget)
        HitStyle.CONFETTI -> {
            if (hasTile) pop(p, left, top, right, bottom, age, POP_MS, seed)
            confetti(p, age, impactX, impactY, laneWidth, seed, budget)
            budget
        }
        HitStyle.INK -> {
            ink(p, kind, judgement, age, impactX, impactY, laneWidth, seed, budget)
            budget
        }
        HitStyle.SPARKLES -> {
            if (hasTile) pop(p, left, top, right, bottom, age, POP_MS, seed)
            if (age < 200f) drawCircle(p.lit, radius = laneWidth * 0.4f, center = Offset(impactX, impactY), alpha = 0.45f * (1f - age / 200f))
            sparkles(p, age, impactX, impactY, laneWidth, seed, budget)
            if (kind == StrikeKind.END && age < RING_MS) {
                val progress = age / RING_MS
                ring(p, impactX, impactY, laneWidth * (0.15f + 0.6f * easeOut(progress)), 1f - progress, progress, p.colors.perfect)
            }
            budget
        }
        HitStyle.GLITCH -> {
            glitch(p, kind, age, left, top, right, bottom, hasTile, impactX, impactY, laneWidth, seed)
            0
        }
        HitStyle.BUBBLES -> {
            if (hasTile) pop(p, left, top, right, bottom, age, POP_MS, seed)
            if (age < RING_POP_MS) {
                val progress = age / RING_POP_MS
                ring(p, impactX, impactY, laneWidth * (0.3f + 0.6f * easeOut(progress)), 1f - progress, progress, p.sparkColor(0))
            }
            bubbles(p, kind, age, left, top, right, bottom, hasTile, impactX, impactY, laneWidth, seed, budget)
            budget
        }
        HitStyle.POW -> {
            if (hasTile) pop(p, left, top, right, bottom, age, POP_MS, seed)
            pow(p, kind, age, impactX, impactY, laneWidth, seed)
            0
        }
        HitStyle.FLASH -> {
            val progress = age / FLASH_SQUARE_MS
            val alpha = (1f - progress) * p.strength(judgement)
            val stroke = p.waves[min((progress * p.waves.size).toInt(), p.waves.size - 1)]
            if (hasTile) {
                pop(p, left, top, right, bottom, age, POP_MS, seed)
                val grow = min(right - left, bottom - top) * 0.35f * easeOut(progress)
                drawRect(p.color(judgement), Offset(left - grow, top - grow), Size(right - left + 2 * grow, bottom - top + 2 * grow), alpha = alpha, style = stroke)
            } else {
                val side = laneWidth * ((if (kind == StrikeKind.END) 0.25f else 0.3f) + 0.9f * easeOut(progress))
                drawRect(p.color(judgement), Offset(impactX - side / 2, impactY - side / 2), Size(side, side), alpha = alpha, style = stroke)
            }
            0
        }
    }
}

/**
 * Today's hit: the struck tile gives under the finger for a moment, lit, then breaks into shards
 * that crack out from the fingertip, spin, fall and fade, while a diamond shockwave spreads.
 */
private fun DrawScope.shards(
    p: BoardPainter,
    kind: StrikeKind,
    judgement: Judgement,
    age: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    hasTile: Boolean,
    impactX: Float,
    impactY: Float,
    fingerX: Float,
    fingerY: Float,
    laneWidth: Float,
    seed: Int,
    budget: Int,
): Int {
    var used = 0
    when (kind) {
        StrikeKind.TAP -> {
            if (hasTile) {
                // Pressed in: squashed toward the fingertip.
                val pressedLeft = impactX + (left - impactX) * PRESS_WIDTH
                val pressedTop = impactY + (top - impactY) * PRESS_HEIGHT
                val pressedRight = impactX + (right - impactX) * PRESS_WIDTH
                val pressedBottom = impactY + (bottom - impactY) * PRESS_HEIGHT
                if (age < PRESS_MS) {
                    pressed(p, pressedLeft, pressedTop, pressedRight, pressedBottom)
                } else if (budget > 0) {
                    shatter(p, pressedLeft, pressedTop, pressedRight, pressedBottom, impactX, impactY, (age - PRESS_MS) / SHATTER_MS, seed, laneWidth)
                    used = SHARDS
                }
            }
            shockwave(p, fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(judgement), age / WAVE_MS, p.color(judgement), p.strength(judgement))
        }
        StrikeKind.HOLD -> shockwave(p, fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(judgement), age / WAVE_MS, p.color(judgement), p.strength(judgement))
        StrikeKind.END -> {
            // Held to its end: the contact on the line breaks, smaller.
            val half = laneWidth * CONTACT / 2
            if (age < END_SHATTER_MS && budget > 0) {
                shatter(p, fingerX - half, fingerY - half, fingerX + half, fingerY + half, fingerX, fingerY, age / END_SHATTER_MS, seed, laneWidth * END_REACH)
                used = SHARDS
            }
            // Two big rings spread from it, the second a moment later.
            shockwave(p, fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * END_WAVE_REACH, age / END_WAVE_MS, p.colors.perfect, 1f)
            if (age >= END_RING_DELAY_MS) {
                shockwave(p, fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * END_WAVE_REACH * 0.65f, (age - END_RING_DELAY_MS) / END_WAVE_MS, p.lit, 0.9f)
            }
        }
    }
    return used
}

/** A struck tile in the moment it is pressed in: lit up, with a white edge. */
private fun DrawScope.pressed(p: BoardPainter, left: Float, top: Float, right: Float, bottom: Float) {
    val topLeft = Offset(left, top)
    val box = Size(right - left, bottom - top)
    if (p.neon) {
        drawRect(p.colors.glow, topLeft, box, alpha = 0.3f, style = p.glowWide)
        drawRect(p.colors.glow, topLeft, box, alpha = 0.6f, style = p.glowNarrow)
    }
    drawRect(p.lit, topLeft, box)
    drawRect(Color.White, topLeft, box, alpha = 0.9f, style = p.outline)
}

/**
 * Breaks a rectangle into [SHARDS] triangles that meet at the impact point, like glass struck
 * there, and throws them out from it: they spin, shrink, fall and fade as [progress] goes from 0
 * to 1. [seed] varies the cracks from tile to tile; [reach] (about a lane's width) sets how far
 * the shards fly.
 */
private fun DrawScope.shatter(
    p: BoardPainter,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    impactX: Float,
    impactY: Float,
    progress: Float,
    seed: Int,
    reach: Float,
) {
    val width = right - left
    val height = bottom - top
    // The rim, clockwise from the top left: each corner, and where a crack meets each side.
    val xs = p.rimX
    val ys = p.rimY
    xs[0] = left
    ys[0] = top
    xs[1] = left + width * crack(seed, 0)
    ys[1] = top
    xs[2] = right
    ys[2] = top
    xs[3] = right
    ys[3] = top + height * crack(seed, 1)
    xs[4] = right
    ys[4] = bottom
    xs[5] = left + width * crack(seed, 2)
    ys[5] = bottom
    xs[6] = left
    ys[6] = bottom
    xs[7] = left
    ys[7] = top + height * crack(seed, 3)
    val out = 1f - (1f - progress) * (1f - progress)
    val fall = reach * SHARD_FALL * progress * progress
    val shrink = 1f - SHARD_SHRINK * progress
    val alpha = (1f - progress) * (1f - 0.5f * progress)
    val path = p.path
    for (shard in 0 until SHARDS) {
        val next = (shard + 1) % SHARDS
        val centerX = (impactX + xs[shard] + xs[next]) / 3
        val centerY = (impactY + ys[shard] + ys[next]) / 3
        val awayX = centerX - impactX
        val awayY = centerY - impactY
        val distance = max(sqrt(awayX * awayX + awayY * awayY), 1f)
        val random = noise(seed * SHARDS + shard)
        val travel = (distance * SHARD_SPREAD + reach * SHARD_KICK * (0.5f + random)) * out
        val toX = centerX + awayX / distance * travel
        val toY = centerY + awayY / distance * travel + fall
        // Turned and shrunk around its middle, then moved there.
        val angle = (random - 0.5f) * 2f * SHARD_SPIN * progress
        val turnX = cos(angle) * shrink
        val turnY = sin(angle) * shrink
        path.reset()
        path.moveTo(
            toX + (impactX - centerX) * turnX - (impactY - centerY) * turnY,
            toY + (impactX - centerX) * turnY + (impactY - centerY) * turnX,
        )
        path.lineTo(
            toX + (xs[shard] - centerX) * turnX - (ys[shard] - centerY) * turnY,
            toY + (xs[shard] - centerX) * turnY + (ys[shard] - centerY) * turnX,
        )
        path.lineTo(
            toX + (xs[next] - centerX) * turnX - (ys[next] - centerY) * turnY,
            toY + (xs[next] - centerX) * turnY + (ys[next] - centerY) * turnX,
        )
        path.close()
        drawPath(path, if (shard % 3 == 0) p.lit else p.colors.flash, alpha = alpha)
    }
}

/**
 * A sharp diamond outline around ([x], [y]), spreading from [from] to [to] across as [progress]
 * goes from 0 to 1, thinning and fading.
 */
private fun DrawScope.shockwave(p: BoardPainter, x: Float, y: Float, from: Float, to: Float, progress: Float, color: Color, strength: Float) {
    if (progress >= 1f) return
    val spread = 1f - (1f - progress) * (1f - progress) * (1f - progress)
    val radius = (from + (to - from) * spread) / 2
    val alpha = (1f - progress) * strength
    val path = p.path
    path.reset()
    path.moveTo(x, y - radius)
    path.lineTo(x + radius, y)
    path.lineTo(x, y + radius)
    path.lineTo(x - radius, y)
    path.close()
    if (p.neon) drawPath(path, color, alpha = 0.3f * alpha, style = p.waveGlow)
    drawPath(path, color, alpha = alpha, style = p.waves[min((progress * p.waves.size).toInt(), p.waves.size - 1)])
}

/** The tile lit up for a moment as it's hit, fading over [duration]. */
private fun DrawScope.pop(p: BoardPainter, left: Float, top: Float, right: Float, bottom: Float, age: Float, duration: Float, seed: Int) {
    if (age >= duration) return
    val fade = 1f - age / duration
    if (p.neon) drawRect(p.colors.glow, Offset(left, top), Size(right - left, bottom - top), alpha = 0.35f * fade, style = p.glowNarrow)
    paintShape(p, left, top, right - left, bottom - top, p.lit, fade, seed)
}

/** A ring around ([x], [y]), thinning as [progress] goes to 1. */
private fun DrawScope.ring(p: BoardPainter, x: Float, y: Float, radius: Float, alpha: Float, progress: Float, color: Color) {
    if (alpha <= 0f) return
    val center = Offset(x, y)
    if (p.neon) drawCircle(color, radius = radius, center = center, alpha = 0.3f * alpha, style = p.waveGlow)
    drawCircle(color, radius = radius, center = center, alpha = alpha, style = p.waves[min((progress * p.waves.size).toInt(), p.waves.size - 1)])
}

/** Cut in two by a laser at the finger; the halves slide apart and fade. */
private fun DrawScope.slice(
    p: BoardPainter,
    kind: StrikeKind,
    age: Float,
    lane: Int,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    hasTile: Boolean,
    impactX: Float,
    impactY: Float,
    laneWidth: Float,
) {
    val progress = age / SLICE_MS
    val fade = 1f - progress
    val move = laneWidth * 0.35f * easeOut(progress)
    val width = right - left
    if (hasTile && kind == StrikeKind.TAP) {
        val topHalf = Size(width, impactY - top)
        val bottomHalf = Size(width, bottom - impactY)
        drawRect(p.lit, Offset(left - move * 0.3f, top - move), topHalf, alpha = fade * 0.85f)
        drawRect(p.lit, Offset(left + move * 0.3f, impactY + move), bottomHalf, alpha = fade * 0.85f)
        drawRect(p.fill[lane], Offset(left - move * 0.3f, top - move), topHalf, alpha = fade, style = p.frame)
        drawRect(p.fill[lane], Offset(left + move * 0.3f, impactY + move), bottomHalf, alpha = fade, style = p.frame)
    }
    val length = laneWidth * (if (kind == StrikeKind.TAP) 1.6f else 1.1f)
    val cut = (1f - progress * 1.6f).coerceIn(0f, 1f)
    if (cut <= 0f) return
    val from = Offset(impactX - length / 2, impactY)
    val to = Offset(impactX + length / 2, impactY)
    if (p.neon) drawLine(p.colors.flash, from, to, strokeWidth = 8f * p.density, alpha = 0.3f * cut)
    drawLine(Color.White, from, to, strokeWidth = p.density * (0.5f + 2f * cut), alpha = cut)
}

/** The tile breaks into square pixels that fly out, stepping on a pixel grid, and fade in steps. */
private fun DrawScope.pixels(
    p: BoardPainter,
    kind: StrikeKind,
    age: Float,
    lane: Int,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    hasTile: Boolean,
    impactX: Float,
    impactY: Float,
    laneWidth: Float,
    seed: Int,
    budget: Int,
): Int {
    val px = p.pixelSize()
    val progress = age / PIXEL_MS
    val out = easeOut(progress)
    val alpha = floor((1f - progress) * 4f) / 4f
    if (age < 120f) {
        val arm = px * 3
        drawRect(p.lit, Offset(impactX - arm, impactY - px / 2), Size(arm * 2, px))
        drawRect(p.lit, Offset(impactX - px / 2, impactY - arm), Size(px, arm * 2))
    }
    if (budget <= 0 || alpha <= 0f) {
        if (hasTile && age < 60f) paintShape(p, left, top, right - left, bottom - top, p.lit, 1f, seed)
        return 0
    }
    if (hasTile) {
        if (age < 60f) paintShape(p, left, top, right - left, bottom - top, p.lit, 1f, seed)
        val cellWidth = (right - left) / 3
        val cellHeight = (bottom - top) / 4
        for (piece in 0 until 12) {
            val x0 = left + cellWidth * (piece % 3 + 0.5f)
            val y0 = top + cellHeight * (piece / 3 + 0.5f)
            val dx = x0 - impactX
            val dy = y0 - impactY
            val distance = max(sqrt(dx * dx + dy * dy), 1f)
            val speed = laneWidth * (0.5f + 0.6f * noise(seed * 12 + piece))
            val x = x0 + dx / distance * speed * out
            val y = y0 + dy / distance * speed * out - laneWidth * 0.4f * out + laneWidth * 1.2f * progress * progress
            val side = max(px, floor(min(cellWidth, cellHeight) * 0.7f * (1f - 0.5f * progress) / px) * px)
            drawRect(if (piece % 3 == 0) p.lit else p.fill[lane], Offset(floor(x / px) * px, floor(y / px) * px), Size(side, side), alpha = alpha)
        }
        return 12
    }
    for (piece in 0 until 8) {
        val angle = piece * PI.toFloat() / 4
        val distance = laneWidth * (if (kind == StrikeKind.END) 0.7f else 0.9f) * out
        val x = impactX + cos(angle) * distance
        val y = impactY + sin(angle) * distance + laneWidth * 0.6f * progress * progress
        val side = max(px, floor(px * 3 * (1f - 0.5f * progress) / px) * px)
        drawRect(p.sparkColor(seed + piece), Offset(floor(x / px) * px, floor(y / px) * px), Size(side, side), alpha = alpha)
    }
    return 8
}

/** A fan of confetti bursting up, spinning, and fluttering down. */
private fun DrawScope.confetti(p: BoardPainter, age: Float, x0: Float, y0: Float, laneWidth: Float, seed: Int, count: Int) {
    val progress = age / CONFETTI_MS
    val alpha = 1f - progress * progress * progress
    val w = p.particle * 1.5f
    val h = p.particle * 0.7f
    for (piece in 0 until count) {
        val random = noise(seed * 14 + piece)
        val angle = -PI.toFloat() / 2 + (random - 0.5f) * PI.toFloat() * 1.1f
        val speed = 0.6f + 0.8f * noise(seed * 29 + piece)
        val distance = laneWidth * 1.8f * speed * easeOut(progress)
        val x = x0 + cos(angle) * distance
        val y = y0 + sin(angle) * distance + laneWidth * 1.6f * progress * progress
        val turn = (random * 2f - 1f) * 720f * progress + piece * 37f
        withTransform({ rotate(turn, pivot = Offset(x, y)) }) {
            drawRect(p.sparkColor(seed + piece), Offset(x - w / 2, y - h / 2), Size(w, h), alpha = alpha)
        }
    }
}

/** An ink splat: a blob with lobes and droplets around it. */
private fun DrawScope.ink(p: BoardPainter, kind: StrikeKind, judgement: Judgement, age: Float, x: Float, y: Float, laneWidth: Float, seed: Int, droplets: Int) {
    val scale = when (kind) {
        StrikeKind.TAP -> 1f
        StrikeKind.HOLD -> 0.7f
        StrikeKind.END -> 0.8f
    }
    val grow = easeOut(min(1f, age / 90f))
    val fade = if (age < 250f) 1f else (1f - (age - 250f) / (INK_MS - 250f)).coerceAtLeast(0f)
    val color = p.sparkColor(judgement.ordinal)
    val radius = laneWidth * scale * 0.34f * grow
    drawCircle(color, radius = radius, center = Offset(x, y), alpha = fade)
    for (lobe in 0 until 5) {
        val angle = noise(seed * 5 + lobe + 300) * 2f * PI.toFloat()
        drawCircle(color, radius = radius * 0.45f, center = Offset(x + cos(angle) * radius * 0.75f, y + sin(angle) * radius * 0.75f), alpha = fade)
    }
    val spread = easeOut(min(1f, age / 140f))
    for (drop in 0 until droplets) {
        val angle = noise(seed * 7 + drop) * 2f * PI.toFloat()
        val distance = laneWidth * scale * (0.4f + 0.4f * noise(seed * 11 + drop)) * spread
        val size = laneWidth * scale * (0.035f + 0.06f * noise(seed * 13 + drop))
        drawCircle(color, radius = size, center = Offset(x + cos(angle) * distance, y + sin(angle) * distance), alpha = fade)
    }
}

/** Four-pointed stars spreading out and twinkling. */
private fun DrawScope.sparkles(p: BoardPainter, age: Float, x0: Float, y0: Float, laneWidth: Float, seed: Int, count: Int) {
    val progress = age / SPARKLE_MS
    for (spark in 0 until count) {
        val random = noise(seed * 9 + spark)
        val angle = 2f * PI.toFloat() * spark / max(count, 1) + random * 0.6f
        val distance = laneWidth * (0.3f + 0.5f * random) * easeOut(progress)
        val twinkle = 0.75f + 0.25f * sin(progress * PI.toFloat() * 4f + spark)
        val radius = laneWidth * 0.13f * (0.6f + 0.4f * noise(seed * 3 + spark)) * (1f - 0.6f * progress) * twinkle
        star(p.path, x0 + cos(angle) * distance, y0 + sin(angle) * distance, radius)
        drawPath(p.path, p.sparkColor(seed + spark), alpha = 1f - progress)
    }
}

/** Torn into slices that jump sideways, with split red and cyan copies, and a flickering scan bar. */
private fun DrawScope.glitch(
    p: BoardPainter,
    kind: StrikeKind,
    age: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    hasTile: Boolean,
    impactX: Float,
    impactY: Float,
    laneWidth: Float,
    seed: Int,
) {
    val progress = age / GLITCH_MS
    val fade = 1f - progress
    val step = (age / 40f).toInt()
    val split = 2f * p.density
    val boxLeft: Float
    val boxTop: Float
    val boxWidth: Float
    val boxHeight: Float
    if (hasTile) {
        boxLeft = left
        boxTop = top
        boxWidth = right - left
        boxHeight = bottom - top
    } else {
        val side = laneWidth * (if (kind == StrikeKind.END) 0.45f else 0.55f)
        boxLeft = impactX - side / 2
        boxTop = impactY - side / 2
        boxWidth = side
        boxHeight = side
    }
    val slices = if (hasTile) 4 else 3
    val sliceHeight = boxHeight / slices
    for (slice in 0 until slices) {
        val shift = (noise(seed * 13 + slice * 7 + step * 3) - 0.5f) * laneWidth * 0.6f * fade
        val sliceTop = boxTop + sliceHeight * slice
        drawRect(GlitchRed, Offset(boxLeft + shift - split, sliceTop), Size(boxWidth, sliceHeight), alpha = 0.55f * fade)
        drawRect(GlitchCyan, Offset(boxLeft + shift + split, sliceTop), Size(boxWidth, sliceHeight), alpha = 0.55f * fade)
        drawRect(p.lit, Offset(boxLeft + shift, sliceTop), Size(boxWidth, sliceHeight), alpha = fade)
    }
    if (step % 2 == 0) drawRect(p.colors.flash, Offset(0f, impactY - p.density), Size(size.width, 2f * p.density), alpha = 0.5f * fade)
}

/** Bubbles rising and wobbling out of the tile (or the finger). */
private fun DrawScope.bubbles(
    p: BoardPainter,
    kind: StrikeKind,
    age: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    hasTile: Boolean,
    impactX: Float,
    impactY: Float,
    laneWidth: Float,
    seed: Int,
    count: Int,
) {
    val progress = age / BUBBLE_MS
    for (bubble in 0 until count) {
        val startX = if (hasTile) left + (right - left) * (0.2f + 0.6f * noise(seed * 6 + bubble)) else impactX + (noise(seed * 6 + bubble) - 0.5f) * laneWidth * 0.5f
        val startY = if (hasTile) top + (bottom - top) * (0.3f + 0.6f * noise(seed * 8 + bubble)) else impactY
        val rise = laneWidth * (0.9f + 0.8f * noise(seed * 4 + bubble)) * easeOut(progress)
        val x = startX + sin(progress * 6f + bubble) * laneWidth * 0.08f
        val y = startY - rise
        val radius = laneWidth * (0.06f + 0.08f * noise(seed * 2 + bubble)) * (1f + 0.3f * progress)
        val color = p.sparkColor(bubble)
        drawCircle(color, radius = radius, center = Offset(x, y), alpha = 1f - progress, style = p.outline)
        drawCircle(color, radius = radius * 0.28f, center = Offset(x - radius * 0.35f, y - radius * 0.35f), alpha = 1f - progress)
    }
    if (kind == StrikeKind.END) return
}

/** A comic "pow": a jagged starburst popping out, with speed lines. */
private fun DrawScope.pow(p: BoardPainter, kind: StrikeKind, age: Float, x: Float, y: Float, laneWidth: Float, seed: Int) {
    val scale = when (kind) {
        StrikeKind.TAP -> 1f
        StrikeKind.HOLD -> 0.7f
        StrikeKind.END -> 0.8f
    }
    val grow = easeOutBack(min(1f, age / 120f))
    val fade = if (age < 300f) 1f else (1f - (age - 300f) / (POW_MS - 300f)).coerceAtLeast(0f)
    val radius = laneWidth * 0.62f * scale * grow
    if (radius <= 0f) return
    val turn = noise(seed) * PI.toFloat()
    burst(p.path, x, y, radius, turn, seed)
    drawPath(p.path, p.sparkColor(0), alpha = fade)
    drawPath(p.path, Ink, alpha = fade, style = p.inkLine)
    burst(p.path, x, y, radius * 0.58f, turn + 0.3f, seed + 1)
    drawPath(p.path, p.sparkColor(1), alpha = fade)
    for (line in 0 until 8) {
        val angle = turn + line * PI.toFloat() / 4 + 0.2f
        drawLine(
            Ink,
            Offset(x + cos(angle) * radius * 1.08f, y + sin(angle) * radius * 1.08f),
            Offset(x + cos(angle) * radius * 1.4f, y + sin(angle) * radius * 1.4f),
            strokeWidth = 2f * p.density,
            alpha = fade,
        )
    }
}

/** A column of light up the hit lane from the fingertip, narrowing and fading. */
internal fun DrawScope.paintBeam(p: BoardPainter, lane: Int, laneWidth: Float, fromY: Float, age: Float, judgement: Judgement) {
    if (age < 0f || age >= BEAM_MS) return
    val progress = age / BEAM_MS
    val fade = (1f - progress) * (1f - progress)
    val beamWidth = (laneWidth - 2 * p.gap) * (1f - BEAM_NARROW * progress)
    val left = lane * laneWidth + (laneWidth - beamWidth) / 2
    val length = laneWidth * BEAM_LENGTH * (0.7f + 0.3f * progress)
    // The gradient runs from 0 to 1; stretched to the column's length.
    withTransform({
        translate(left, fromY - length)
        scale(scaleX = 1f, scaleY = length, pivot = Offset.Zero)
    }) {
        drawRect(p.beams[min(judgement.ordinal, p.beams.size - 1)], size = Size(beamWidth, 1f), alpha = fade * p.strength(judgement))
    }
}

/** Where a held long tile meets the line: a shape of the skin's hit style, throbbing on every beat. */
internal fun DrawScope.paintContact(p: BoardPainter, x: Float, y: Float, laneWidth: Float, beatPhase: Float) {
    val since = beatPhase.coerceIn(0f, 1f)
    val throb = (1f - since) * (1f - since)
    val side = laneWidth * (CONTACT + CONTACT_THROB * throb)
    val colors = p.colors
    when (p.skin.hit) {
        HitStyle.RIPPLE, HitStyle.BUBBLES, HitStyle.INK -> {
            val radius = side / 2
            val center = Offset(x, y)
            if (p.neon) drawCircle(colors.glow, radius = radius * 1.4f, center = center, alpha = 0.2f + 0.2f * throb)
            drawCircle(p.lit, radius = radius, center = center)
            drawCircle(Color.White, radius = radius * 0.45f, center = center, alpha = 0.55f + 0.45f * throb)
            drawCircle(colors.perfect, radius = radius * (1.3f + 0.4f * (1f - throb)), center = center, alpha = 0.5f * throb, style = p.outline)
        }
        HitStyle.SPARKLES, HitStyle.CONFETTI -> {
            if (p.neon) drawCircle(colors.glow, radius = side * 0.7f, center = Offset(x, y), alpha = 0.2f + 0.2f * throb)
            withTransform({ rotate(since * 90f, pivot = Offset(x, y)) }) {
                star(p.path, x, y, side * 0.75f)
                drawPath(p.path, p.lit)
            }
            drawCircle(Color.White, radius = side * 0.16f, center = Offset(x, y), alpha = 0.55f + 0.45f * throb)
        }
        HitStyle.POW -> {
            burst(p.path, x, y, side * 0.7f, since * 0.5f, 7)
            drawPath(p.path, p.sparkColor(0))
            drawPath(p.path, Ink, style = p.outline)
        }
        HitStyle.PIXELS -> {
            val px = p.pixelSize()
            val snapped = max(px * 3, floor(side / px) * px)
            val left = floor((x - snapped / 2) / px) * px
            val top = floor((y - snapped / 2) / px) * px
            drawRect(p.lit, Offset(left, top), Size(snapped, snapped))
            val core = max(px, floor(snapped * 0.4f / px) * px)
            drawRect(colors.flash, Offset(left + (snapped - core) / 2, top + (snapped - core) / 2), Size(core, core), alpha = 0.5f + 0.5f * throb)
        }
        HitStyle.GLITCH -> {
            val jitter = (noise((since * 8f).toInt() + 17) - 0.5f) * 3f * p.density
            val topLeft = Offset(x - side / 2, y - side / 2)
            val box = Size(side, side)
            drawRect(GlitchRed, topLeft + Offset(jitter - 2f * p.density, 0f), box, alpha = 0.6f)
            drawRect(GlitchCyan, topLeft + Offset(jitter + 2f * p.density, 0f), box, alpha = 0.6f)
            drawRect(p.lit, topLeft, box)
        }
        HitStyle.SHARDS, HitStyle.SLICE, HitStyle.FLASH -> {
            val topLeft = Offset(x - side / 2, y - side / 2)
            val square = Size(side, side)
            if (p.neon) {
                drawRect(colors.glow, topLeft, square, alpha = 0.2f + 0.2f * throb, style = p.glowWide)
                drawRect(colors.glow, topLeft, square, alpha = 0.5f + 0.3f * throb, style = p.glowNarrow)
            }
            drawRect(p.lit, topLeft, square)
            val core = side * 0.45f
            drawRect(Color.White, Offset(x - core / 2, y - core / 2), Size(core, core), alpha = 0.55f + 0.45f * throb)
        }
    }
}

/** One spark from a held long tile, in the shape of the skin's particles. */
internal fun DrawScope.paintSpark(p: BoardPainter, x: Float, y: Float, side: Float, alpha: Float, index: Int) {
    when (p.skin.hit) {
        HitStyle.RIPPLE, HitStyle.BUBBLES, HitStyle.INK ->
            drawCircle(if (index % 2 == 0) p.lit else p.colors.flash, radius = side / 2, center = Offset(x, y), alpha = alpha)
        HitStyle.SPARKLES, HitStyle.CONFETTI, HitStyle.POW -> {
            star(p.path, x, y, side * 0.8f)
            drawPath(p.path, p.sparkColor(index), alpha = alpha)
        }
        HitStyle.SHARDS, HitStyle.SLICE, HitStyle.PIXELS, HitStyle.GLITCH, HitStyle.FLASH ->
            drawRect(if (index % 2 == 0) p.lit else p.colors.flash, Offset(x - side / 2, y - side / 2), Size(side, side), alpha = alpha)
    }
}

/** A four-pointed star around ([x], [y]), into [path]. */
private fun star(path: Path, x: Float, y: Float, radius: Float) {
    val waist = radius * 0.28f
    path.reset()
    path.moveTo(x, y - radius)
    path.lineTo(x + waist, y - waist)
    path.lineTo(x + radius, y)
    path.lineTo(x + waist, y + waist)
    path.lineTo(x, y + radius)
    path.lineTo(x - waist, y + waist)
    path.lineTo(x - radius, y)
    path.lineTo(x - waist, y - waist)
    path.close()
}

/** A jagged twelve-pointed burst around ([x], [y]), into [path]. */
private fun burst(path: Path, x: Float, y: Float, radius: Float, turn: Float, seed: Int) {
    path.reset()
    for (point in 0 until 24) {
        val angle = turn + point * PI.toFloat() / 12
        val reach = if (point % 2 == 0) radius * (0.9f + 0.2f * noise(seed * 24 + point)) else radius * 0.55f
        val px = x + cos(angle) * reach
        val py = y + sin(angle) * reach
        if (point == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
}

/** How far a judgement's shockwave spreads, in lane widths: Perfect the farthest. */
private fun waveReach(judgement: Judgement): Float = when (judgement) {
    Judgement.PERFECT -> 1.6f
    Judgement.GREAT -> 1.45f
    Judgement.GOOD, Judgement.MISS -> 1.3f
}

/** Where a crack meets [side] of a broken tile, as a share of that side: within its middle half. */
private fun crack(seed: Int, side: Int): Float = 0.25f + 0.5f * noise(seed * 4 + side + 1)

private fun easeOut(progress: Float): Float = 1f - (1f - progress) * (1f - progress)

private fun easeOutBack(progress: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val x = progress - 1f
    return 1f + c3 * x * x * x + c1 * x * x
}

/** A struck tile is pressed in for [PRESS_MS], then shatters over [SHATTER_MS] (frame clock). */
private const val PRESS_MS = 70f
private const val SHATTER_MS = 380f

/** How much a pressed tile gives: its width and height, squashed toward the fingertip. */
private const val PRESS_WIDTH = 0.92f
private const val PRESS_HEIGHT = 0.85f

/** A tile hit by its timing breaks from a point this far inside it (a share of its size). */
private const val IMPACT_INSET = 0.12f

/**
 * A shard flies out [SHARD_SPREAD] times farther than it was from the fingertip, plus about
 * [SHARD_KICK] lane widths; it falls [SHARD_FALL] lane widths, turns up to [SHARD_SPIN] radians
 * and shrinks by [SHARD_SHRINK].
 */
private const val SHARD_SPREAD = 0.6f
private const val SHARD_KICK = 0.35f
private const val SHARD_FALL = 0.9f
private const val SHARD_SPIN = 1.6f
private const val SHARD_SHRINK = 0.45f

/** The shockwave spreads from [WAVE_FROM] lane widths across in [WAVE_MS]. */
private const val WAVE_MS = 260f
private const val WAVE_FROM = 0.3f

/** The light up a hit lane: how long it shows, how many lane widths tall it is, and how much it narrows. */
private const val BEAM_MS = 180f
private const val BEAM_LENGTH = 2.2f
private const val BEAM_NARROW = 0.35f

/** A held long tile's contact on the line, in lane widths, and how much bigger it throbs on the beat. */
private const val CONTACT = 0.42f
private const val CONTACT_THROB = 0.1f

/** A long tile held to its end: its contact shatters, and two big rings spread, the second [END_RING_DELAY_MS] later. */
private const val END_SHATTER_MS = 320f
private const val END_REACH = 0.6f
private const val END_WAVE_MS = 420f
private const val END_WAVE_REACH = 2.6f
private const val END_RING_DELAY_MS = 90f

private const val POP_MS = 140f
private const val RING_MS = 460f
private const val RING_DELAY_MS = 90f
private const val RING_POP_MS = 220f
private const val SLICE_MS = 380f
private const val PIXEL_MS = 520f
private const val CONFETTI_MS = 800f
private const val INK_MS = 650f
private const val SPARKLE_MS = 650f
private const val GLITCH_MS = 320f
private const val BUBBLE_MS = 700f
private const val POW_MS = 460f
private const val FLASH_SQUARE_MS = 360f
