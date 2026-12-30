package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.GameController.Strike
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.LongTileState
import io.github.eyalshimshi.opentiles.ui.board.noise
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import io.github.eyalshimshi.opentiles.ui.board.StrikeKind
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sin

// The game board: what to draw where and when (tiles, long tiles, slides, the touch effects). How
// each thing looks comes from the design's board skin, through its BoardPainter.

/** Sizes in pixels, worked out once per density (also for X-ray). */
internal class Ink(density: Float) {
    val gap = 2f * density
    val thin = 1f * density
    val line = 2.5f * density
    val edge = 2f * density
    val particle = 5f * density
    val glowWide = Stroke(12f * density)
    val glowNarrow = Stroke(5f * density)
    val outline = Stroke(1.5f * density)
    val holdLine = 3f * density

    /** How far a mistake jolts the board sideways. */
    val shake = 7f * density
}

/**
 * The board at [frameNanos]: the lanes, the beat grid, the tiles and the line. It scrolls in time,
 * as [GameController.scroll] says ([GameController.msOnBoard] ms of the song from top to bottom at
 * the level's own speed), and a tile reaches the line at its time.
 *
 * Long tiles show [GameController.HOLD_LEAD_ROWS] of a row longer than they last, and while one is
 * held it is lit from the finger up to a front that far ahead: the front meets the tile's end just
 * as the finger should let go, and the end's flash plays there (round 6). Since round 7 a long
 * tile may be pressed anywhere on it: it is lit from where the finger is, and it ends when that
 * light meets its end ([GameSession.holdEndMs]). The line itself follows where the player taps
 * ([GameController.lineShare]).
 */
internal fun DrawScope.drawBoard(
    controller: GameController,
    frameNanos: Long,
    painter: BoardPainter,
    effects: Boolean,
    measurer: TextMeasurer,
    bonusStyle: TextStyle,
    slideLook: SlideLook = SlideLook.RAMP,
) = with(painter) {
    val width = size.width
    val height = size.height
    val laneWidth = width / controller.lanes
    val lineY = height * controller.lineShare
    val pxPerMs = (height / controller.msOnBoard).toFloat()
    val nowMs = controller.drawnMs
    val clock = controller.clock
    val session = controller.session
    val tiles = controller.tiles
    val scroll = controller.scroll
    val boardPosition = controller.boardPosition
    val fromMs = controller.bottomMs
    val toMs = controller.topMs
    fun yAt(timeMs: Double): Float = lineY - ((scroll.position(timeMs) - boardPosition) * pxPerMs).toFloat()
    val rowHeight = (controller.msPerRow * pxPerMs).toFloat()
    val holdLead = controller.holdLeadShare() * height

    drawBackground(nowMs, (boardPosition * pxPerMs).toFloat(), lineY, rowHeight)
    for (lane in 0 until controller.lanes) {
        if (controller.lanePressed[lane]) drawPressedLane(lane, laneWidth)
    }
    // A hit sends a short column of light up its lane, behind the tiles.
    if (effects) drawBeams(controller, frameNanos, laneWidth, painter)
    // The beat grid scrolls with the tiles; bar lines are brighter.
    var beat = ceil(clock.beatAt(fromMs)).toInt()
    val lastBeat = floor(clock.beatAt(toMs)).toInt()
    while (beat <= lastBeat) {
        drawBeatLine(yAt(clock.timeOf(beat.toDouble())), Math.floorMod(beat - controller.downbeat, controller.beatsPerBar) == 0)
        beat++
    }
    drawLaneLines(laneWidth)

    val failure = session.failure
    // The line, faint and behind the tiles (round 8): tiles get away only once they leave the
    // screen. It pulses a little on every beat (more on the first beat of a bar).
    val nowBeat = controller.drawnBeat
    val sinceBeat = nowBeat - floor(nowBeat)
    val bar = Math.floorMod(floor(nowBeat).toInt() - controller.downbeat, controller.beatsPerBar) == 0
    val pulse = if (effects && failure == null && nowMs > 0) (1.0 - sinceBeat / PULSE_BEATS).coerceAtLeast(0.0).toFloat() * (if (bar) 1f else 0.6f) else 0f
    drawHitLine(lineY, pulse)
    val failedMs = controller.msSinceFailure(frameNanos)
    val blinkOn = failure == null || failedMs > FAIL_BLINK_MS || ((failedMs / BLINK_STEP_MS).toInt() % 2 == 0)
    val first = controller.firstVisible(fromMs - controller.msPerRow)
    // Ghost and Sudden (round 11): the tiles fade through a mask, in a layer of their own.
    val masked = controller.ghost || controller.sudden
    if (masked) drawIntoCanvas { it.saveLayer(Rect(0f, 0f, width, height), maskLayer) }
    var index = first
    while (index < tiles.size && session.times[index] <= toMs) {
        val tile = tiles[index]
        val left = tile.lane * laneWidth + gap
        val tileWidth = laneWidth - 2 * gap
        val bottom = yAt(session.times[index]) - gap
        val headTop = if (tile.isHold) yAt(clock.timeOf(tile.beat + controller.tileBeats)) else 0f
        // A long tile that ends in a slide ends square, where the slide look wants it (round 10: at
        // its slide tile's bottom edge with the ten new looks), measured on the slide tile's first row.
        val slide = if (tile.isHold) session.slideAfter(index) else -1
        val leadTop = yAt(controller.tileEndMs[index]) + gap - (if (tile.isHold) holdLead else 0f)
        val top = if (slide >= 0) {
            slideColumnTop(slideLook, leadTop, yAt(clock.timeOf(tiles[slide].beat + controller.tileBeats)) + gap, yAt(session.times[slide]) - gap, laneWidth, headTop)
        } else {
            leadTop
        }
        if (bottom > top) {
            val judgement = session.judgementOf(index)
            when {
                judgement == Judgement.MISS -> {
                    // Zen shows no red: a tile that got away just scrolls by as one that was hit.
                    if (controller.zen) {
                        drawHitTile(tile.lane, left, top, tileWidth, bottom - top, Float.MAX_VALUE, effects, index)
                    } else if (blinkOn) {
                        drawMissTile(left, top, tileWidth, bottom - top, seed = index)
                    }
                }
                tile.isHold -> {
                    val state = when {
                        judgement == null -> LongTileState.WAITING
                        session.isHolding(index) -> LongTileState.HOLDING
                        session.isBroken(index) -> LongTileState.BROKEN
                        else -> LongTileState.DONE
                    }
                    // Pressed, the light reaches its front quickly, from the finger up.
                    val lit = if (state == LongTileState.HOLDING) holdLead * riseOf((nowMs - session.judgedAt(index)).toFloat()) else holdLead
                    // Held, it is lit from where the finger pressed it, wherever that is (round 7).
                    val contactY = if (state == LongTileState.HOLDING) controller.contactShareOf(index) * height else lineY
                    drawLongTile(tile.lane, left, top, bottom, tileWidth, headTop, contactY, rowHeight, state, effects, index, lit, rounded = slide < 0, closeIn = slide >= 0 && slideLook.reachesSlide)
                }
                judgement == null -> {
                    drawTile(tile.lane, left, top, tileWidth, bottom - top, index)
                }
                else -> drawHitTile(tile.lane, left, top, tileWidth, bottom - top, (nowMs - session.judgedAt(index)).toFloat(), effects, index)
            }
            // Round 7's looks mark a slide tile still to play, on its first row.
            if (tile.slide && judgement == null) {
                val rowTop = yAt(clock.timeOf(tile.beat + controller.tileBeats)) + gap
                drawSlideMark(slideLook, left, rowTop, tileWidth, bottom - rowTop, if (tile.lane % 2 == 1) 1f else -1f, tile.lane)
            }
        }
        index++
    }
    // Where a long tile meets its slide tile, the look chosen in Settings, while the slide tile is still to play.
    index = first
    while (index < tiles.size && session.times[index] <= toMs) {
        val slide = session.slideAfter(index)
        val judgement = session.judgementOf(index)
        if (slide >= 0 && session.judgementOf(slide) == null && !session.isBroken(index) && judgement != Judgement.MISS) {
            // Aimed at the slide tile's first row, so the look is the same when it is a long tile too.
            val slideTop = yAt(clock.timeOf(tiles[slide].beat + controller.tileBeats)) + gap
            val slideBottom = yAt(session.times[slide]) - gap
            val holding = session.isHolding(index)
            val contactY = if (holding) controller.contactShareOf(index) * height else lineY
            val columnTop = slideColumnTop(
                slideLook,
                yAt(controller.tileEndMs[index]) + gap - holdLead,
                slideTop,
                slideBottom,
                laneWidth,
                yAt(clock.timeOf(tiles[index].beat + controller.tileBeats)),
            )
            drawSlideLink(
                slideLook,
                tiles[index].lane,
                tiles[slide].lane,
                slideTop,
                slideBottom,
                laneWidth,
                holding,
                columnTop,
                litTop = when {
                    holding -> contactY - holdLead * riseOf((nowMs - session.judgedAt(index)).toFloat())
                    judgement != null -> lineY - holdLead
                    else -> Float.NaN
                },
                playedFrom = if (judgement != null) contactY else Float.POSITIVE_INFINITY,
                effects = effects,
            )
        }
        index++
    }
    if (masked) {
        drawRect(tileMask(controller.ghost, lineY, height), blendMode = BlendMode.DstIn)
        drawIntoCanvas { it.restore() }
    }

    // A tap on the empty board that ended a Classic game: that cell blinks red.
    if (failure is Failure.WrongTap && blinkOn) {
        drawCell(painter, failure.lane, yAt(clock.timeOf(failure.beat)), rowHeight, laneWidth, 0.85f)
    }
    // A mistake that didn't end the game: its cell flashes red and fades. A tile that got away has
    // left the screen by then (round 8), so its cell flashes at the bottom edge.
    val mistake = session.lastMistake
    if (mistake != null && failure == null && !controller.zen && nowMs - mistake.timeMs in 0.0..MISTAKE_FLASH_MS) {
        val fade = (1 - (nowMs - mistake.timeMs) / MISTAKE_FLASH_MS).toFloat()
        val centerY = yAt(clock.timeOf(mistake.beat)).coerceAtMost(size.height - rowHeight / 2)
        drawCell(painter, mistake.lane, centerY, rowHeight, laneWidth, 0.8f * fade)
    }
    // Where fingers struck: tiles hit, and long tiles held under the finger.
    if (effects) drawStrikes(controller, frameNanos, painter, laneWidth, lineY, pxPerMs)
    // Long tiles held to their end: the success, with their bonus.
    drawHoldEnds(controller, frameNanos, effects, painter, laneWidth, lineY, pxPerMs, rowHeight, measurer, bonusStyle, slideLook)
    // Streak milestones flash the board.
    val sinceMilestone = (nowMs - controller.hud.value.milestoneAt).toFloat()
    if (effects && sinceMilestone in 0f..MILESTONE_FLASH_MS) drawMilestoneFlash(1f - sinceMilestone / MILESTONE_FLASH_MS)
    drawOverlay()
}

/** A cell one row tall centered on [centerY] in [lane], in the miss color: where a mistake was. */
private fun DrawScope.drawCell(painter: BoardPainter, lane: Int, centerY: Float, rowHeight: Float, laneWidth: Float, alpha: Float) = with(painter) {
    drawMistakeCell(lane * laneWidth + gap, centerY - rowHeight / 2, laneWidth - 2 * gap, rowHeight, alpha)
}

/** A short column of light up each lane just hit, behind the tiles (effects on, where the skin has them). */
private fun DrawScope.drawBeams(controller: GameController, frameNanos: Long, laneWidth: Float, painter: BoardPainter) = with(painter) {
    for (strike in controller.strikes) {
        if (strike.index < 0 || strike.kind == Strike.Kind.END) continue
        val age = max(0f, (frameNanos - strike.nanos) / 1_000_000f)
        drawBeam(strike.lane, laneWidth, strike.y * size.height, age, strike.judgement)
    }
}

/**
 * Where fingers struck, on the frame clock (effects on): each hit in the skin's hit style, newest
 * first so the latest get the particles when there are many; and where a long tile is held, its
 * contact under the finger, throbbing on the beat and throwing sparks.
 */
private fun DrawScope.drawStrikes(
    controller: GameController,
    frameNanos: Long,
    painter: BoardPainter,
    laneWidth: Float,
    lineY: Float,
    pxPerMs: Float,
) = with(painter) {
    val strikes = controller.strikes
    val newest = controller.newestStrike
    var particles = BoardPainter.MAX_PARTICLES
    if (newest >= 0) {
        for (back in strikes.indices) {
            val strike = strikes[(newest - back + strikes.size) % strikes.size]
            if (strike.index < 0) break
            val kind = when (strike.kind) {
                Strike.Kind.TAP -> StrikeKind.TAP
                Strike.Kind.HOLD -> StrikeKind.HOLD
                Strike.Kind.END -> StrikeKind.END
            }
            val age = max(0f, (frameNanos - strike.nanos) / 1_000_000f)
            if (age >= strikeLife(kind)) continue
            particles -= drawStrike(
                kind = kind,
                judgement = strike.judgement,
                ageMs = age,
                lane = strike.lane,
                left = strike.lane * laneWidth + gap,
                top = strike.top * size.height + gap,
                right = (strike.lane + 1) * laneWidth - gap,
                bottom = strike.bottom * size.height - gap,
                fingerX = strike.x * size.width,
                fingerY = strike.y * size.height,
                laneWidth = laneWidth,
                seed = strike.index,
                particles = particles >= strikeParticles,
            )
        }
    }
    if (controller.failure != null) return@with
    val held = controller.heldTiles
    for (slot in held.indices) {
        val index = held[slot]
        if (index < 0 || !controller.session.isHolding(index)) continue
        val centerX = (controller.tiles[index].lane + 0.5f) * laneWidth
        // Touched before it reached the line, the contact rides the tile's bottom edge down to the line.
        val contactY = min(controller.contactShareOf(index) * size.height, lineY - ((controller.scroll.position(controller.session.times[index]) - controller.boardPosition) * pxPerMs).toFloat())
        drawHoldSparks(controller, index, centerX, contactY, laneWidth, painter)
        val nowBeat = controller.drawnBeat
        drawHoldContact(centerX, contactY, laneWidth, (nowBeat - floor(nowBeat)).toFloat())
    }
}

/** Sparks rising from a held long tile's contact at ([centerX], [baseY]), a few times a beat. */
private fun DrawScope.drawHoldSparks(controller: GameController, index: Int, centerX: Float, baseY: Float, laneWidth: Float, painter: BoardPainter) = with(painter) {
    val tile = controller.tiles[index]
    val nowMs = controller.drawnMs
    var emission = floor(controller.drawnBeat * SPARKS_PER_BEAT).toInt()
    var steps = 0
    while (steps < MAX_SPARK_STEPS) {
        val beat = emission.toDouble() / SPARKS_PER_BEAT
        if (beat < tile.beat) break
        val age = (nowMs - controller.clock.timeOf(beat)).toFloat()
        if (age >= HOLD_SPARK_MS) break
        if (age >= 0f && beat <= tile.endBeat) {
            val progress = age / HOLD_SPARK_MS
            val rise = 1f - (1f - progress) * (1f - progress)
            val side = particle * (1f - 0.5f * progress)
            for (spark in 0 until SPARKS_EACH) {
                val seed = index * 7919 + emission * SPARKS_EACH + spark
                val x = centerX + (noise(seed) - 0.5f) * laneWidth * SPARK_SPREAD * (0.3f + 0.7f * progress)
                val y = baseY - laneWidth * SPARK_RISE * (0.5f + noise(seed + 101)) * rise
                drawHoldSpark(x, y, side, 1f - progress, spark)
            }
        }
        emission--
        steps++
    }
}

/**
 * Long tiles held to their end, on the frame clock: the whole tile flashes and its bonus ("+4")
 * pops up over the line, rising and fading. Without effects: a shorter flash and a still bonus.
 */
private fun DrawScope.drawHoldEnds(
    controller: GameController,
    frameNanos: Long,
    effects: Boolean,
    painter: BoardPainter,
    laneWidth: Float,
    lineY: Float,
    pxPerMs: Float,
    rowHeight: Float,
    measurer: TextMeasurer,
    bonusStyle: TextStyle,
    slideLook: SlideLook,
) = with(painter) {
    val newest = controller.newestStrike
    if (newest < 0) return@with
    val strikes = controller.strikes
    val flashMs = if (effects) HOLD_FLASH_MS else HOLD_FLASH_CALM_MS
    for (back in strikes.indices) {
        val strike = strikes[(newest - back + strikes.size) % strikes.size]
        if (strike.index < 0) break
        if (strike.kind != Strike.Kind.END) continue
        val age = max(0f, (frameNanos - strike.nanos) / 1_000_000f)
        if (age >= HOLD_BONUS_MS) continue
        if (age < flashMs) {
            val session = controller.session
            fun yOf(timeMs: Double): Float = lineY - ((controller.scroll.position(timeMs) - controller.boardPosition) * pxPerMs).toFloat()
            val bottom = yOf(session.times[strike.index]) - gap
            val slide = session.slideAfter(strike.index)
            val leadTop = yOf(controller.tileEndMs[strike.index]) + gap - controller.holdLeadShare() * size.height
            val top = if (slide >= 0) {
                val tiles = controller.tiles
                slideColumnTop(
                    slideLook,
                    leadTop,
                    yOf(controller.clock.timeOf(tiles[slide].beat + controller.tileBeats)) + gap,
                    yOf(session.times[slide]) - gap,
                    laneWidth,
                    yOf(controller.clock.timeOf(tiles[strike.index].beat + controller.tileBeats)),
                )
            } else {
                leadTop
            }
            if (bottom > top) drawHoldFlash(strike.lane * laneWidth + gap, top, laneWidth - 2 * gap, bottom - top, 0.85f * (1f - age / flashMs), rounded = slide < 0)
        }
        if (strike.bonus > 0) {
            val text = measurer.measure("+${strike.bonus}", style = bonusStyle)
            val progress = age / HOLD_BONUS_MS
            val x = (strike.lane + 0.5f) * laneWidth
            val y = strike.y * size.height - rowHeight * BONUS_HEIGHT - (if (effects) rowHeight * BONUS_RISE * (1f - (1f - progress) * (1f - progress)) else 0f)
            val alpha = if (progress < 0.6f) 1f else (1f - progress) / 0.4f
            val pop = if (effects) 1f + (BONUS_POP - 1f) * (1f - (age / BONUS_POP_MS).coerceIn(0f, 1f)) else 1f
            scale(pop, Offset(x, y)) {
                drawText(text, topLeft = Offset(x - text.size.width / 2f, y - text.size.height / 2f), alpha = alpha)
            }
        }
    }
}

/** The layer the tiles are drawn in under Ghost and Sudden. */
private val maskLayer = Paint()

/**
 * Where tiles show under Ghost (fading out as they near the line, gone in its last stretch) or
 * Sudden (only from halfway down, fading in): the board's height, line at [lineY].
 */
private fun tileMask(ghost: Boolean, lineY: Float, height: Float): Brush {
    val line = (lineY / height).coerceIn(0.1f, 1f)
    return if (ghost) {
        Brush.verticalGradient(0f to Color.White, line * GHOST_FROM to Color.White, line * GHOST_GONE to Color.Transparent, 1f to Color.Transparent, endY = height)
    } else {
        Brush.verticalGradient(0f to Color.Transparent, line * SUDDEN_FROM to Color.Transparent, line * SUDDEN_SHOWN to Color.White, 1f to Color.White, endY = height)
    }
}

/** Ghost: tiles start fading at this share of the way to the line and are gone at the next; Sudden: they show from this share on, fully from the next. */
private const val GHOST_FROM = 0.45f
private const val GHOST_GONE = 0.72f
private const val SUDDEN_FROM = 0.35f
private const val SUDDEN_SHOWN = 0.55f

/** How far a long tile's light has risen to its front [ageMs] after the press: quickly, slowing at the end. */
private fun riseOf(ageMs: Float): Float {
    val progress = (ageMs / HOLD_RISE_MS).coerceIn(0f, 1f)
    return 1f - (1f - progress) * (1f - progress)
}

/** A long tile's light takes this long to rise from the finger to its front. */
private const val HOLD_RISE_MS = 90f

/** The board's sideways jolt [nanosSince] a mistake, as a share of its widest swing: quick swings that die down. */
internal fun shakeOffset(nanosSince: Long): Float {
    val progress = (nanosSince / 1_000_000f / SHAKE_MS).coerceAtLeast(0f)
    if (progress >= 1f) return 0f
    return (1f - progress) * (1f - progress) * sin(progress * SHAKE_SWINGS * 2f * PI.toFloat())
}

private const val PULSE_BEATS = 0.3
private const val FAIL_BLINK_MS = 1000.0
private const val BLINK_STEP_MS = 125.0
private const val MILESTONE_FLASH_MS = 450f
private const val MISTAKE_FLASH_MS = 600.0

/** Sparks from a held long tile: [SPARKS_EACH] at a time, [SPARKS_PER_BEAT] times a beat, each living [HOLD_SPARK_MS]. */
private const val SPARKS_PER_BEAT = 3
private const val SPARKS_EACH = 2
private const val HOLD_SPARK_MS = 420f
private const val SPARK_SPREAD = 0.6f
private const val SPARK_RISE = 0.9f
private const val MAX_SPARK_STEPS = 8

/** A mistake jolts the board for [SHAKE_MS], swinging [SHAKE_SWINGS] times. */
private const val SHAKE_MS = 280f
private const val SHAKE_SWINGS = 3.5f

/** A long tile held to its end flashes for [HOLD_FLASH_MS] ([HOLD_FLASH_CALM_MS] without effects); its bonus shows for [HOLD_BONUS_MS]. */
private const val HOLD_FLASH_MS = 320f
private const val HOLD_FLASH_CALM_MS = 200f
private const val HOLD_BONUS_MS = 750f

/** The bonus pops from [BONUS_POP] times its size, settling in [BONUS_POP_MS], [BONUS_HEIGHT] rows over the line, and rises [BONUS_RISE] rows. */
private const val BONUS_POP = 1.5f
private const val BONUS_POP_MS = 140f
private const val BONUS_HEIGHT = 0.75f
private const val BONUS_RISE = 0.5f
