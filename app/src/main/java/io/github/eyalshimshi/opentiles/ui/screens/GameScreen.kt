package io.github.eyalshimshi.opentiles.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.lowerBound
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.GameController.Phase
import io.github.eyalshimshi.opentiles.play.GameController.Strike
import io.github.eyalshimshi.opentiles.play.Xray
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.NeonProgress
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.artworkPalette
import io.github.eyalshimshi.opentiles.ui.theme.boardColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val JUDGEMENT_SHOW_MS = 550.0
private const val MIN_COMBO_SHOWN = 5
/** A finger this close to the edge of its lane (share of the lane's width) may also hit the next lane's tile. */
private const val LANE_EDGE = 0.22f
private const val FAIL_PANEL_DELAY_MS = 1100L

@Composable
fun GameScreen(controller: GameController, settings: AppSettings, onRestart: () -> Unit, onExit: () -> Unit, onXray: (Boolean) -> Unit) {
    val phase by controller.phase.collectAsStateWithLifecycle()
    val hud by controller.hud.collectAsStateWithLifecycle()
    val app = LocalNeon.current
    val song = controller.song
    val colors = remember(settings.boardStyle, app, song.seedColor) {
        boardColors(settings.boardStyle, app, artworkPalette(song.seedColor, app))
    }
    var frameNanos by remember(controller) { mutableLongStateOf(0L) }
    LaunchedEffect(controller) {
        while (true) {
            withFrameNanos { nanos ->
                controller.onFrame(nanos)
                frameNanos = nanos
            }
        }
    }
    var showFailure by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(phase) {
        if (phase == Phase.FAILED) {
            // First the board shows what went wrong, as in Piano Tiles.
            delay(FAIL_PANEL_DELAY_MS)
            showFailure = true
        }
    }
    ImmersiveWhilePlaying()
    BackHandler {
        if (phase == Phase.PLAYING && !controller.demo) controller.pause() else onExit()
    }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(colors.board),
    ) {
        val boardWidth = if (maxWidth < maxHeight * 0.62f) maxWidth else maxHeight * 0.62f
        Box(
            Modifier
                .width(boardWidth)
                .fillMaxHeight(),
        ) {
            Board(controller, { frameNanos }, colors, settings.effects, controller.demo && settings.xray, Modifier.fillMaxSize())
            JudgementText(hud, { controller.drawnMs }, colors, settings.effects)
            if (!controller.demo && (phase == Phase.LOADING || phase == Phase.READY)) {
                StartTile(controller, phase == Phase.READY, colors)
            }
        }
        Hud(controller, hud, colors, phase == Phase.PLAYING && !controller.demo, settings.xray, onXray, settings.effects) { frameNanos }
        when (phase) {
            Phase.LOADING, Phase.READY -> ReadyHint(song.title, stringResource(sheetName(controller.sheet)), controller.demo, colors)
            Phase.PAUSED -> Overlay(stringResource(R.string.game_paused), null) {
                NeonButton(stringResource(R.string.action_resume), controller::resume, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow)
                NeonButton(stringResource(R.string.action_restart), onRestart, Modifier.fillMaxWidth(), icon = AppIcons.Refresh, filled = false)
                NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.TextMuted)
            }
            Phase.FAILED -> if (showFailure) {
                Overlay(
                    title = stringResource(
                        if (controller.failure is Failure.WrongTap) R.string.game_failed_wrong_tile else R.string.game_failed_missed,
                    ),
                    body = stringResource(if (controller.lives > 1) R.string.game_failed_lives else R.string.game_failed_score, hud.score),
                    color = Neon.Danger,
                ) {
                    NeonButton(stringResource(R.string.action_try_again), onRestart, Modifier.fillMaxWidth(), icon = AppIcons.Refresh)
                    NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.TextMuted)
                }
            }
            Phase.ERROR -> Overlay(stringResource(R.string.game_error_title), stringResource(R.string.game_error_body), color = Neon.Danger) {
                NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth())
            }
            else -> Unit
        }
    }
}

/** Sizes in pixels, worked out once per density (also for Tap Studio's board). */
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

/** The lanes, the line and the tiles, redrawn every frame; touches go to the lanes. */
@Composable
private fun Board(controller: GameController, frameNanos: () -> Long, colors: BoardColors, effects: Boolean, xray: Boolean, modifier: Modifier) {
    val density = LocalDensity.current.density
    val ink = remember(density) { Ink(density) }
    val fx = remember(colors, density) { TouchFx(colors, density) }
    val description = stringResource(R.string.game_board_description)
    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.changedToDown()) {
                                val position = change.position.x / (size.width.toFloat() / LANES)
                                val lane = position.toInt().coerceIn(0, LANES - 1)
                                val within = position - lane
                                val neighbor = when {
                                    within < LANE_EDGE && lane > 0 -> lane - 1
                                    within > 1 - LANE_EDGE && lane < LANES - 1 -> lane + 1
                                    else -> -1
                                }
                                val pxPerBeat = size.height / controller.beatsOnBoard
                                val touchBeat = controller.drawnBeat + (size.height * GameController.LINE_POSITION - change.position.y) / pxPerBeat
                                controller.press(
                                    lane = lane,
                                    neighbor = neighbor,
                                    pointer = change.id.value,
                                    eventUptimeMs = change.uptimeMillis,
                                    touchBeat = touchBeat,
                                    x = change.position.x / size.width,
                                    y = change.position.y / size.height,
                                )
                                change.consume()
                            } else if (change.changedToUp()) {
                                controller.release(change.id.value, change.uptimeMillis)
                                change.consume()
                            }
                        }
                    }
                }
            },
    ) {
        val frame = frameNanos()
        val mistakeNanos = controller.mistakeNanos
        val shake = if (effects && mistakeNanos != 0L) ink.shake * shakeOffset(frame - mistakeNanos) else 0f
        clipRect {
            translate(left = shake) {
                drawBoard(controller, frame, colors, effects, ink, fx)
                val heard = controller.xray
                if (xray && heard != null) drawXray(controller, heard, ink)
            }
        }
    }
}

private fun DrawScope.drawBoard(controller: GameController, frameNanos: Long, colors: BoardColors, effects: Boolean, ink: Ink, fx: TouchFx) {
    val width = size.width
    val height = size.height
    val laneWidth = width / LANES
    val lineY = height * GameController.LINE_POSITION
    val pxPerBeat = (height / controller.beatsOnBoard).toFloat()
    val nowBeat = controller.drawnBeat
    val nowMs = controller.drawnMs
    val tileBeats = controller.tileBeats
    val beatsAbove = lineY / pxPerBeat
    val beatsBelow = (height - lineY) / pxPerBeat
    fun yOf(beat: Double): Float = lineY - ((beat - nowBeat) * pxPerBeat).toFloat()
    // Every tap tile is one row tall, so one gradient (from a tile's top) serves them all.
    val shine = Brush.verticalGradient(
        0f to colors.tileTop.copy(alpha = 0.8f),
        0.85f to colors.tileTop.copy(alpha = 0f),
        startY = 0f,
        endY = (tileBeats * pxPerBeat).toFloat(),
    )

    if (colors.haze.alpha > 0f) drawRect(Brush.verticalGradient(listOf(colors.haze, Color.Transparent), startY = 0f, endY = lineY))
    for (lane in 0 until LANES) {
        if (controller.lanePressed[lane]) {
            drawRect(colors.pressed, topLeft = Offset(lane * laneWidth, 0f), size = Size(laneWidth, height))
        }
    }
    // A hit sends a short column of light up its lane, behind the tiles.
    if (effects) drawBeams(controller, frameNanos, laneWidth, ink, fx)
    // The beat grid scrolls with the tiles; bar lines are brighter.
    var beat = ceil(nowBeat - beatsBelow).toInt()
    while (beat <= floor(nowBeat + beatsAbove)) {
        val y = yOf(beat.toDouble())
        val bar = Math.floorMod(beat - controller.downbeat, controller.beatsPerBar) == 0
        drawLine(if (bar) colors.barLine else colors.beatLine, Offset(0f, y), Offset(width, y), strokeWidth = ink.thin)
        beat++
    }
    for (lane in 1 until LANES) {
        drawLine(colors.laneLine, Offset(lane * laneWidth, 0f), Offset(lane * laneWidth, height), strokeWidth = ink.thin)
    }

    val failure = controller.session.failure
    val failedMs = controller.msSinceFailure(frameNanos)
    val blinkOn = failure == null || failedMs > FAIL_BLINK_MS || ((failedMs / BLINK_STEP_MS).toInt() % 2 == 0)
    val tiles = controller.tiles
    val session = controller.session
    var index = controller.firstVisible(nowBeat - beatsBelow)
    while (index < tiles.size) {
        val tile = tiles[index]
        if (tile.beat > nowBeat + beatsAbove + 0.01) break
        val left = tile.lane * laneWidth + ink.gap
        val tileWidth = laneWidth - 2 * ink.gap
        val bottom = yOf(tile.beat) - ink.gap
        val top = yOf(tile.beat + max(tileBeats, tile.hold)) + ink.gap
        if (bottom > top) {
            val judgement = session.judgementOf(index)
            when {
                judgement == Judgement.MISS -> {
                    if (blinkOn) drawRect(colors.miss, Offset(left, top), Size(tileWidth, bottom - top))
                }
                tile.isHold -> drawHold(controller, index, left, top, bottom, tileWidth, lineY, yOf(tile.beat + tileBeats), colors, ink, shine, nowMs, effects)
                judgement == null -> drawTile(left, top, tileWidth, bottom - top, colors, ink, shine)
                else -> drawHitTile(left, top, tileWidth, bottom - top, nowMs - session.judgedAt(index), colors, effects)
            }
        }
        index++
    }

    // The line glows, and pulses on every beat (harder on the first beat of a bar).
    val sinceBeat = nowBeat - floor(nowBeat)
    val bar = Math.floorMod(floor(nowBeat).toInt() - controller.downbeat, controller.beatsPerBar) == 0
    val pulse = if (effects && failure == null && nowMs > 0) (1.0 - sinceBeat / PULSE_BEATS).coerceAtLeast(0.0).toFloat() * (if (bar) 1f else 0.6f) else 0f
    if (colors.glow.alpha > 0f) {
        drawLine(colors.line.copy(alpha = 0.12f + 0.25f * pulse), Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line * 6)
        drawLine(colors.line.copy(alpha = 0.25f + 0.35f * pulse), Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line * 2.5f)
    }
    drawLine(colors.line, Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line * (1f + 0.5f * pulse))

    // A tap on the empty board in Classic mode: that cell blinks red.
    if (failure is Failure.WrongTap && blinkOn) {
        val cellBottom = yOf(failure.beat - tileBeats / 2)
        val cellTop = yOf(failure.beat + tileBeats / 2)
        drawRect(colors.miss.copy(alpha = 0.85f), Offset(failure.lane * laneWidth + ink.gap, cellTop), Size(laneWidth - 2 * ink.gap, cellBottom - cellTop))
    }
    // A mistake that cost a life: its cell flashes red and fades.
    val mistake = session.lastMistake
    if (mistake != null && failure == null && nowMs - mistake.timeMs in 0.0..MISTAKE_FLASH_MS) {
        val fade = (1 - (nowMs - mistake.timeMs) / MISTAKE_FLASH_MS).toFloat()
        val cellBottom = yOf(mistake.beat - tileBeats / 2)
        val cellTop = yOf(mistake.beat + tileBeats / 2)
        drawRect(colors.miss, Offset(mistake.lane * laneWidth + ink.gap, cellTop), Size(laneWidth - 2 * ink.gap, cellBottom - cellTop), alpha = 0.8f * fade)
    }
    // Where fingers struck: tiles breaking, shockwaves, and long tiles held on the line.
    if (effects) drawStrikes(controller, frameNanos, colors, ink, fx, laneWidth, lineY)
    // Streak milestones flash the board.
    val sinceMilestone = (nowMs - controller.hud.value.milestoneAt).toFloat()
    if (effects && sinceMilestone in 0f..MILESTONE_FLASH_MS) {
        drawRect(colors.flash.copy(alpha = 0.18f * (1f - sinceMilestone / MILESTONE_FLASH_MS)))
    }
}

/**
 * X-ray: what the analysis heard, scrolling with the tiles. Attacks are bars from the left edge,
 * as long as they are strong (orange for kick drums and bass, yellow for snares, voices and most
 * instruments, lime for hi-hats and cymbals); melody notes are white squares across the board by
 * pitch (low on the left, high on the right), joined into the tune's contour.
 */
private fun DrawScope.drawXray(controller: GameController, xray: Xray, ink: Ink) {
    val width = size.width
    val height = size.height
    val lineY = height * GameController.LINE_POSITION
    val pxPerBeat = (height / controller.beatsOnBoard).toFloat()
    val nowBeat = controller.drawnBeat
    val clock = controller.clock
    fun yOf(timeMs: Double): Float = lineY - ((clock.beatAt(timeMs) - nowBeat) * pxPerBeat).toFloat()
    val fromMs = clock.timeOf(nowBeat - (height - lineY) / pxPerBeat)
    val toMs = clock.timeOf(nowBeat + lineY / pxPerBeat)

    var attack = lowerBound(xray.attackMs, fromMs)
    while (attack < xray.attackMs.size && xray.attackMs[attack] <= toMs) {
        val color = when (xray.attackBand[attack]) {
            Xray.LOW -> XRAY_LOW
            Xray.HIGH -> XRAY_HIGH
            else -> XRAY_MID
        }
        val y = yOf(xray.attackMs[attack])
        val length = width * XRAY_ATTACK_WIDTH * (0.25f + 0.75f * xray.attackStrength[attack])
        drawRect(color, Offset(0f, y - ink.edge), Size(length, ink.edge * 2), alpha = 0.9f)
        attack++
    }

    var note = lowerBound(xray.noteMs, fromMs)
    var lastX = Float.NaN
    var lastY = 0f
    var lastMs = 0.0
    while (note < xray.noteMs.size && xray.noteMs[note] <= toMs) {
        val place = ((xray.notePitch[note] - XRAY_LOW_PITCH) / (XRAY_HIGH_PITCH - XRAY_LOW_PITCH)).coerceIn(0f, 1f)
        val x = width * (0.08f + 0.84f * place)
        val y = yOf(xray.noteMs[note])
        if (!lastX.isNaN() && xray.noteMs[note] - lastMs < XRAY_JOIN_MS) {
            drawLine(XRAY_MELODY.copy(alpha = 0.45f), Offset(lastX, lastY), Offset(x, y), strokeWidth = ink.thin * 1.5f)
        }
        val side = ink.particle * (0.8f + 0.8f * xray.noteStrength[note].coerceAtMost(1f))
        drawRect(XRAY_MELODY, Offset(x - side / 2, y - side / 2), Size(side, side))
        lastX = x
        lastY = y
        lastMs = xray.noteMs[note]
        note++
    }
}

/** A waiting tile: solid neon fading from a lighter top, with a bright lower edge, glowing. */
internal fun DrawScope.drawTile(left: Float, top: Float, width: Float, height: Float, colors: BoardColors, ink: Ink, shine: Brush) {
    val topLeft = Offset(left, top)
    val size = Size(width, height)
    if (colors.glow.alpha > 0f) {
        drawRect(colors.glow, topLeft, size, alpha = 0.10f, style = ink.glowWide)
        drawRect(colors.glow, topLeft, size, alpha = 0.25f, style = ink.glowNarrow)
    }
    drawRect(colors.tile, topLeft, size)
    translate(left, top) { drawRect(shine, size = size) }
    drawRect(Color.White, Offset(left, top + height - ink.edge), Size(width, ink.edge), alpha = 0.45f)
}

/**
 * A tile that was hit, as a faint ghost that scrolls away. Without effects it flashes white first;
 * with them, [drawStrikes] shows the tile itself breaking where the finger struck it.
 */
private fun DrawScope.drawHitTile(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    ageMs: Double,
    colors: BoardColors,
    effects: Boolean,
) {
    drawRect(colors.tileHit, Offset(left, top), Size(width, height))
    if (effects) return
    val age = ageMs.toFloat().coerceAtLeast(0f)
    if (age < FLASH_MS) drawRect(Color.White, Offset(left, top), Size(width, height), alpha = 0.85f * (1f - age / FLASH_MS))
}

/**
 * A long tile: a translucent body with a bright center line and a solid head one row tall. While
 * held, the part past the line is used up and the rest lights up; with effects on, the part
 * already played stays below the line instead, glowing in neon while held and a ghost after.
 */
private fun DrawScope.drawHold(
    controller: GameController,
    index: Int,
    left: Float,
    top: Float,
    bottom: Float,
    width: Float,
    lineY: Float,
    headTop: Float,
    colors: BoardColors,
    ink: Ink,
    shine: Brush,
    nowMs: Double,
    effects: Boolean,
) {
    val session = controller.session
    val judged = session.judgementOf(index) != null
    val holding = session.isHolding(index)
    if (effects && judged && bottom > lineY) {
        val playedTop = max(top, lineY)
        val played = Size(width, bottom - playedTop)
        if (holding) {
            if (colors.glow.alpha > 0f) drawRect(colors.glow, Offset(left, playedTop), played, alpha = 0.45f, style = ink.glowNarrow)
            drawRect(colors.flash, Offset(left, playedTop), played, alpha = 0.85f)
            val middle = left + width / 2
            if (bottom - playedTop > ink.gap * 6) {
                drawLine(Color.White, Offset(middle, playedTop), Offset(middle, bottom - ink.gap * 3), strokeWidth = ink.holdLine, alpha = 0.9f)
            }
        } else {
            drawRect(colors.tileHit, Offset(left, playedTop), played, alpha = if (session.isBroken(index)) 0.35f else 1f)
        }
    }
    val visibleBottom = if (judged) min(bottom, lineY) else bottom
    if (visibleBottom - top <= 0f) return
    val body = Size(width, visibleBottom - top)
    val bodyAlpha = when {
        holding -> 1f
        judged -> 0.35f
        else -> 0.75f
    }
    if (colors.glow.alpha > 0f && (!judged || holding)) {
        drawRect(colors.glow, Offset(left, top), body, alpha = 0.12f, style = ink.glowWide)
        drawRect(colors.glow, Offset(left, top), body, alpha = if (holding) 0.45f else 0.25f, style = ink.glowNarrow)
    }
    drawRect(if (judged && !holding) colors.tileHit else colors.holdBody, Offset(left, top), body, alpha = bodyAlpha)
    drawRect(colors.tile, Offset(left, top), body, alpha = if (holding) 0.9f else 0.6f, style = ink.outline)
    val center = left + width / 2
    drawLine(colors.holdLine, Offset(center, top + ink.gap * 3), Offset(center, visibleBottom - ink.gap * 3), strokeWidth = ink.holdLine, alpha = if (judged && !holding) 0.3f else 0.85f)
    if (!judged) {
        // The head: hit it like a tap tile, then keep the finger down.
        val head = Size(width, bottom - headTop)
        drawRect(colors.tile, Offset(left, headTop), head)
        translate(left, headTop) { drawRect(shine, size = head) }
        drawRect(Color.White, Offset(left, bottom - ink.edge), Size(width, ink.edge), alpha = 0.45f)
    } else if (holding && !effects) {
        val shimmer = (0.6f + 0.4f * sin(nowMs / 70.0).toFloat())
        drawRect(Color.White, Offset(left, lineY - ink.edge * 2), Size(width, ink.edge * 2), alpha = shimmer)
    }
}

/**
 * A short column of light up the hit lane from the fingertip, behind the tiles, fading as it
 * narrows (effects on).
 */
private fun DrawScope.drawBeams(controller: GameController, frameNanos: Long, laneWidth: Float, ink: Ink, fx: TouchFx) {
    for (strike in controller.strikes) {
        if (strike.index < 0 || strike.kind == Strike.Kind.END) continue
        val age = max(0f, (frameNanos - strike.nanos) / 1_000_000f)
        if (age >= BEAM_MS) continue
        val progress = age / BEAM_MS
        val fade = (1f - progress) * (1f - progress)
        val beamWidth = (laneWidth - 2 * ink.gap) * (1f - BEAM_NARROW * progress)
        val left = strike.lane * laneWidth + (laneWidth - beamWidth) / 2
        val bottom = strike.y * size.height
        val length = laneWidth * BEAM_LENGTH * (0.7f + 0.3f * progress)
        // The gradient runs from 0 to 1; stretched to the column's length.
        withTransform({
            translate(left, bottom - length)
            scale(scaleX = 1f, scaleY = length, pivot = Offset.Zero)
        }) {
            drawRect(fx.beam(strike.judgement), size = Size(beamWidth, 1f), alpha = fade * strength(strike.judgement))
        }
    }
}

/**
 * Where fingers struck, on the frame clock (effects on). A tile that is hit lights up and gives
 * under the finger for a moment, then breaks into shards that crack out from the fingertip, spin,
 * fall and fade, while a diamond shockwave spreads from the fingertip. A long tile being held has
 * a glowing contact on the line that throbs on the beat and throws sparks, and shatters there when
 * held to its end.
 */
private fun DrawScope.drawStrikes(
    controller: GameController,
    frameNanos: Long,
    colors: BoardColors,
    ink: Ink,
    fx: TouchFx,
    laneWidth: Float,
    lineY: Float,
) {
    val strikes = controller.strikes
    val newest = controller.newestStrike
    var shards = MAX_SHARDS
    if (newest >= 0) {
        for (back in strikes.indices) {
            // Newest first, so the latest hits get the shards when there are many.
            val strike = strikes[(newest - back + strikes.size) % strikes.size]
            if (strike.index < 0) break
            val age = max(0f, (frameNanos - strike.nanos) / 1_000_000f)
            if (age >= STRIKE_MS) continue
            val fingerX = strike.x * size.width
            val fingerY = strike.y * size.height
            when (strike.kind) {
                Strike.Kind.TAP -> {
                    val left = strike.lane * laneWidth + ink.gap
                    val right = (strike.lane + 1) * laneWidth - ink.gap
                    val top = strike.top * size.height + ink.gap
                    val bottom = strike.bottom * size.height - ink.gap
                    if (right > left && bottom > top) {
                        // The fingertip, or the nearest point well inside the tile when it was hit by its timing.
                        val impactX = fingerX.coerceIn(left + (right - left) * IMPACT_INSET, right - (right - left) * IMPACT_INSET)
                        val impactY = fingerY.coerceIn(top + (bottom - top) * IMPACT_INSET, bottom - (bottom - top) * IMPACT_INSET)
                        // Pressed in: squashed toward the fingertip.
                        val pressedLeft = impactX + (left - impactX) * PRESS_WIDTH
                        val pressedTop = impactY + (top - impactY) * PRESS_HEIGHT
                        val pressedRight = impactX + (right - impactX) * PRESS_WIDTH
                        val pressedBottom = impactY + (bottom - impactY) * PRESS_HEIGHT
                        if (age < PRESS_MS) {
                            drawPressed(pressedLeft, pressedTop, pressedRight, pressedBottom, colors, ink, fx)
                        } else if (shards >= SHARDS) {
                            val progress = (age - PRESS_MS) / SHATTER_MS
                            drawShards(pressedLeft, pressedTop, pressedRight, pressedBottom, impactX, impactY, progress, strike.index, laneWidth, colors, fx)
                            shards -= SHARDS
                        }
                    }
                    drawShockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(strike.judgement), age / WAVE_MS, fx.color(strike.judgement), strength(strike.judgement), fx)
                }
                Strike.Kind.HOLD -> {
                    drawShockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * waveReach(strike.judgement), age / WAVE_MS, fx.color(strike.judgement), strength(strike.judgement), fx)
                }
                Strike.Kind.END -> {
                    // Held to its end: the contact on the line breaks, smaller.
                    val half = laneWidth * CONTACT / 2
                    if (age < END_SHATTER_MS && shards >= SHARDS) {
                        drawShards(fingerX - half, fingerY - half, fingerX + half, fingerY + half, fingerX, fingerY, age / END_SHATTER_MS, strike.index, laneWidth * END_REACH, colors, fx)
                        shards -= SHARDS
                    }
                    drawShockwave(fingerX, fingerY, laneWidth * WAVE_FROM, laneWidth * END_WAVE_REACH, age / END_WAVE_MS, fx.color(Judgement.PERFECT), 1f, fx)
                }
            }
        }
    }
    if (controller.failure != null) return
    // A long tile touched before it reached the line: its contact rides its bottom edge down to the line.
    val pxPerBeat = (size.height / controller.beatsOnBoard).toFloat()
    val held = controller.heldTiles
    for (slot in held.indices) {
        val index = held[slot]
        if (index < 0 || !controller.session.isHolding(index)) continue
        val tile = controller.tiles[index]
        val centerX = (tile.lane + 0.5f) * laneWidth
        val contactY = min(lineY, lineY - ((tile.beat - controller.drawnBeat) * pxPerBeat).toFloat())
        drawHoldSparks(controller, index, centerX, contactY, laneWidth, colors, ink, fx)
        drawContact(centerX, contactY, laneWidth, controller.drawnBeat, colors, ink, fx)
    }
}

/** A struck tile in the moment it is pressed in: lit up, with a white edge. */
private fun DrawScope.drawPressed(left: Float, top: Float, right: Float, bottom: Float, colors: BoardColors, ink: Ink, fx: TouchFx) {
    val topLeft = Offset(left, top)
    val size = Size(right - left, bottom - top)
    if (fx.neon) {
        drawRect(colors.glow, topLeft, size, alpha = 0.3f, style = ink.glowWide)
        drawRect(colors.glow, topLeft, size, alpha = 0.6f, style = ink.glowNarrow)
    }
    drawRect(fx.lit, topLeft, size)
    drawRect(Color.White, topLeft, size, alpha = 0.9f, style = ink.outline)
}

/**
 * Breaks a rectangle into [SHARDS] triangles that meet at the impact point, like glass struck
 * there, and throws them out from it: they spin, shrink, fall and fade as [progress] goes from 0
 * to 1. [seed] varies the cracks from tile to tile; [reach] (about a lane's width) sets how far
 * the shards fly.
 */
private fun DrawScope.drawShards(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    impactX: Float,
    impactY: Float,
    progress: Float,
    seed: Int,
    reach: Float,
    colors: BoardColors,
    fx: TouchFx,
) {
    val width = right - left
    val height = bottom - top
    // The rim, clockwise from the top left: each corner, and where a crack meets each side.
    val xs = fx.rimX
    val ys = fx.rimY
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
    val path = fx.path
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
        drawPath(path, if (shard % 3 == 0) fx.lit else colors.flash, alpha = alpha)
    }
}

/**
 * A sharp diamond outline around ([x], [y]), spreading from [from] to [to] across as [progress]
 * goes from 0 to 1, thinning and fading.
 */
private fun DrawScope.drawShockwave(x: Float, y: Float, from: Float, to: Float, progress: Float, color: Color, strength: Float, fx: TouchFx) {
    if (progress >= 1f) return
    val spread = 1f - (1f - progress) * (1f - progress) * (1f - progress)
    val radius = (from + (to - from) * spread) / 2
    val alpha = (1f - progress) * strength
    val path = fx.path
    path.reset()
    path.moveTo(x, y - radius)
    path.lineTo(x + radius, y)
    path.lineTo(x, y + radius)
    path.lineTo(x - radius, y)
    path.close()
    if (fx.neon) drawPath(path, color, alpha = 0.3f * alpha, style = fx.waveGlow)
    drawPath(path, color, alpha = alpha, style = fx.waves[min((progress * fx.waves.size).toInt(), fx.waves.size - 1)])
}

/** Where a held long tile meets the line: a glowing square that throbs on every beat. */
private fun DrawScope.drawContact(centerX: Float, centerY: Float, laneWidth: Float, nowBeat: Double, colors: BoardColors, ink: Ink, fx: TouchFx) {
    val sinceBeat = (nowBeat - floor(nowBeat)).toFloat()
    val throb = (1f - sinceBeat) * (1f - sinceBeat)
    val side = laneWidth * (CONTACT + CONTACT_THROB * throb)
    val topLeft = Offset(centerX - side / 2, centerY - side / 2)
    val square = Size(side, side)
    if (fx.neon) {
        drawRect(colors.glow, topLeft, square, alpha = 0.2f + 0.2f * throb, style = ink.glowWide)
        drawRect(colors.glow, topLeft, square, alpha = 0.5f + 0.3f * throb, style = ink.glowNarrow)
    }
    drawRect(fx.lit, topLeft, square)
    val core = side * 0.45f
    drawRect(Color.White, Offset(centerX - core / 2, centerY - core / 2), Size(core, core), alpha = 0.55f + 0.45f * throb)
}

/** Sparks rising from a held long tile's contact at ([centerX], [baseY]), a few times a beat. */
private fun DrawScope.drawHoldSparks(
    controller: GameController,
    index: Int,
    centerX: Float,
    baseY: Float,
    laneWidth: Float,
    colors: BoardColors,
    ink: Ink,
    fx: TouchFx,
) {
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
            val side = ink.particle * (1f - 0.5f * progress)
            for (spark in 0 until SPARKS_EACH) {
                val seed = index * 7919 + emission * SPARKS_EACH + spark
                val x = centerX + (noise(seed) - 0.5f) * laneWidth * SPARK_SPREAD * (0.3f + 0.7f * progress)
                val y = baseY - laneWidth * SPARK_RISE * (0.5f + noise(seed + 101)) * rise
                drawRect(if (spark % 2 == 0) fx.lit else colors.flash, Offset(x - side / 2, y - side / 2), Size(side, side), alpha = 1f - progress)
            }
        }
        emission--
        steps++
    }
}

/** The board's sideways jolt [nanosSince] a mistake, as a share of its widest swing: quick swings that die down. */
private fun shakeOffset(nanosSince: Long): Float {
    val progress = (nanosSince / 1_000_000f / SHAKE_MS).coerceAtLeast(0f)
    if (progress >= 1f) return 0f
    return (1f - progress) * (1f - progress) * sin(progress * SHAKE_SWINGS * 2f * PI.toFloat())
}

/** How bright a judgement's touch effects are: Perfect the brightest. */
private fun strength(judgement: Judgement): Float = when (judgement) {
    Judgement.PERFECT -> 1f
    Judgement.GREAT -> 0.8f
    Judgement.GOOD, Judgement.MISS -> 0.6f
}

/** How far a judgement's shockwave spreads, in lane widths: Perfect the farthest. */
private fun waveReach(judgement: Judgement): Float = when (judgement) {
    Judgement.PERFECT -> 1.6f
    Judgement.GREAT -> 1.45f
    Judgement.GOOD, Judgement.MISS -> 1.3f
}

/** A steady pseudo-random number from 0 to 1 for [seed]: the same tile always breaks the same way. */
private fun noise(seed: Int): Float {
    var hash = seed * -0x61c88647
    hash = hash xor (hash ushr 16)
    hash *= 0x45d9f3b
    hash = hash xor (hash ushr 16)
    return (hash ushr 8) / 16_777_216f
}

/** Where a crack meets [side] of a broken tile, as a share of that side: within its middle half. */
private fun crack(seed: Int, side: Int): Float = 0.25f + 0.5f * noise(seed * 4 + side + 1)

/** What the touch effects reuse from frame to frame, so that drawing them allocates nothing. */
private class TouchFx(colors: BoardColors, density: Float) {
    /** A neon board glows; the Classic board is flat. */
    val neon = colors.glow.alpha > 0f

    /** A struck tile lit up: near white on a neon board, the neon color on the Classic one. */
    val lit = if (neon) lerp(colors.flash, Color.White, 0.6f) else colors.flash

    val path = Path()

    /** The rim of a tile being broken: its corners and where the cracks meet its sides. */
    val rimX = FloatArray(SHARDS)
    val rimY = FloatArray(SHARDS)

    /** A shockwave's outline, from wide to thin as it spreads. */
    val waves = Array(WAVE_STROKES) { step -> Stroke(width = density * (WAVE_WIDE - (WAVE_WIDE - WAVE_THIN) * step / (WAVE_STROKES - 1))) }
    val waveGlow = Stroke(width = density * WAVE_GLOW)

    private val perfect = colors.perfect
    private val great = colors.great
    private val good = colors.good

    /** Light columns from clear (0, the top) to bright (1), stretched when drawn; all neon on the Classic board. */
    private val beams = arrayOf(
        column(if (neon) perfect else colors.flash),
        column(if (neon) great else colors.flash),
        column(if (neon) good else colors.flash),
    )

    fun color(judgement: Judgement): Color = when (judgement) {
        Judgement.PERFECT -> perfect
        Judgement.GREAT -> great
        Judgement.GOOD, Judgement.MISS -> good
    }

    fun beam(judgement: Judgement): Brush = beams[min(judgement.ordinal, beams.size - 1)]

    private fun column(color: Color): Brush = Brush.verticalGradient(
        0f to color.copy(alpha = 0f),
        0.65f to color.copy(alpha = 0.3f),
        1f to color.copy(alpha = 0.75f),
        startY = 0f,
        endY = 1f,
    )
}

private const val FLASH_MS = 120f
private const val PULSE_BEATS = 0.3
private const val FAIL_BLINK_MS = 1000.0
private const val BLINK_STEP_MS = 125.0
private const val MILESTONE_FLASH_MS = 450f
private const val MISTAKE_FLASH_MS = 600.0

/** A struck tile is pressed in for [PRESS_MS], then shatters over [SHATTER_MS] (frame clock). */
private const val PRESS_MS = 70f
private const val SHATTER_MS = 380f
private const val STRIKE_MS = PRESS_MS + SHATTER_MS

/** How much a pressed tile gives: its width and height, squashed toward the fingertip. */
private const val PRESS_WIDTH = 0.92f
private const val PRESS_HEIGHT = 0.85f

/** A tile hit by its timing breaks from a point this far inside it (a share of its size). */
private const val IMPACT_INSET = 0.12f
private const val SHARDS = 8

/** The most shards flying at once. */
private const val MAX_SHARDS = 48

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

/** The shockwave spreads from [WAVE_FROM] lane widths across in [WAVE_MS]; its outline thins from [WAVE_WIDE] to [WAVE_THIN] dp. */
private const val WAVE_MS = 260f
private const val WAVE_FROM = 0.3f
private const val WAVE_STROKES = 6
private const val WAVE_WIDE = 4f
private const val WAVE_THIN = 1f
private const val WAVE_GLOW = 8f

/** The light up a hit lane: how long it shows, how many lane widths tall it is, and how much it narrows. */
private const val BEAM_MS = 180f
private const val BEAM_LENGTH = 2.2f
private const val BEAM_NARROW = 0.35f

/** A held long tile's contact on the line, in lane widths, and how much bigger it throbs on the beat. */
private const val CONTACT = 0.42f
private const val CONTACT_THROB = 0.1f

/** Sparks from a held long tile: [SPARKS_EACH] at a time, [SPARKS_PER_BEAT] times a beat, each living [HOLD_SPARK_MS]. */
private const val SPARKS_PER_BEAT = 3
private const val SPARKS_EACH = 2
private const val HOLD_SPARK_MS = 420f
private const val SPARK_SPREAD = 0.6f
private const val SPARK_RISE = 0.9f
private const val MAX_SPARK_STEPS = 8

/** A long tile held to its end: a smaller shatter and shockwave on the line. */
private const val END_SHATTER_MS = 320f
private const val END_REACH = 0.6f
private const val END_WAVE_MS = 220f
private const val END_WAVE_REACH = 1.1f

/** A mistake jolts the board for [SHAKE_MS], swinging [SHAKE_SWINGS] times. */
private const val SHAKE_MS = 280f
private const val SHAKE_SWINGS = 3.5f

/** Each point pops the score up by [SCORE_BUMP]; it settles in [SCORE_BUMP_MS]. */
private const val SCORE_BUMP = 0.12f
private const val SCORE_BUMP_MS = 180f

private const val HEART = "♥"
private val XRAY_LOW = Color(0xFFFF8A1F)
private val XRAY_MID = Color(0xFFFFE14D)
private val XRAY_HIGH = Color(0xFFB6FF1A)
private val XRAY_MELODY = Color.White
/** The longest attack bar, as a share of the board's width. */
private const val XRAY_ATTACK_WIDTH = 0.22f
/** Melody notes from A2 (left) to C6 (right). */
private const val XRAY_LOW_PITCH = 45f
private const val XRAY_HIGH_PITCH = 84f
/** Notes closer than this are joined into a contour. */
private const val XRAY_JOIN_MS = 600.0

/** The tile that starts the song, on the line in the first tile's lane. */
@Composable
private fun StartTile(controller: GameController, ready: Boolean, colors: BoardColors) {
    val label = stringResource(R.string.game_start)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val laneWidth = maxWidth / LANES
        val tileHeight = maxHeight * (controller.tileBeats / controller.beatsOnBoard).toFloat()
        val lineY = maxHeight * GameController.LINE_POSITION
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(x = laneWidth * controller.startLane, y = lineY - tileHeight)
                .width(laneWidth)
                .height(tileHeight)
                .padding(2.dp)
                .background(colors.tile)
                .border(2.dp, Color.White.copy(alpha = 0.6f))
                .clickable(enabled = ready, onClickLabel = label, role = Role.Button, onClick = controller::start),
        ) {
            val content = if (colors.board == Neon.Background) Neon.Background else Color.White
            if (ready) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(AppIcons.PlayArrow, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
                    Text(label.uppercase(), color = content, style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Text("…", color = content, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun ReadyHint(title: String, difficulty: String, demo: Boolean, colors: BoardColors) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 150.dp, start = 32.dp, end = 32.dp),
    ) {
        GlowText(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.text,
            glow = colors.flash,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Spacer(Modifier.height(6.dp))
        Text(difficulty.uppercase(), style = MaterialTheme.typography.labelLarge, color = colors.flash)
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(if (demo) R.string.game_demo_hint else R.string.game_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** Pause button, the song's progress, the score and the combo. */
@Composable
private fun Hud(
    controller: GameController,
    hud: GameController.Hud,
    colors: BoardColors,
    canPause: Boolean,
    xrayOn: Boolean,
    onXray: (Boolean) -> Unit,
    effects: Boolean,
    frame: () -> Long,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(top = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            if (controller.demo) {
                Text(
                    text = stringResource(R.string.game_demo).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.flash,
                    modifier = Modifier
                        .border(1.dp, colors.flash)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(8.dp))
                val xrayLabel = stringResource(R.string.game_xray)
                Text(
                    text = xrayLabel.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (xrayOn) colors.board else colors.textMuted,
                    modifier = Modifier
                        .background(if (xrayOn) colors.flash else Color.Transparent)
                        .border(1.dp, if (xrayOn) colors.flash else colors.textMuted)
                        .toggleable(value = xrayOn, role = Role.Switch, onValueChange = onXray)
                        .semantics { contentDescription = xrayLabel }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            } else {
                NeonIconButton(AppIcons.Pause, stringResource(R.string.action_pause), controller::pause, color = colors.text, enabled = canPause)
            }
            Spacer(Modifier.width(12.dp))
            NeonProgress(
                progress = {
                    frame()
                    (controller.drawnMs / controller.songLengthMs).toFloat()
                },
                color = colors.flash,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
        }
        GlowText(
            text = hud.score.toString(),
            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.text,
            glow = colors.flash,
            modifier = Modifier.graphicsLayer {
                // Each point pops the score up a little, and it settles at once (redrawn, not recomposed).
                val now = frame()
                val scored = controller.scoredNanos
                if (effects && scored != 0L) {
                    val rest = 1f - ((now - scored) / 1_000_000f / SCORE_BUMP_MS).coerceIn(0f, 1f)
                    val bump = 1f + SCORE_BUMP * rest * rest
                    scaleX = bump
                    scaleY = bump
                }
            },
        )
        if (hud.combo >= MIN_COMBO_SHOWN) {
            Text(
                text = stringResource(R.string.game_combo, hud.combo),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = DisplayFont),
                color = colors.textMuted,
            )
        }
        if (controller.lives > 1) {
            val description = stringResource(R.string.game_lives, hud.lives)
            Row(Modifier.semantics { contentDescription = description }) {
                for (life in 0 until controller.lives) {
                    Text(
                        text = HEART,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (life < hud.lives) Neon.Danger else colors.textMuted.copy(alpha = 0.35f),
                    )
                }
            }
        }
        if (controller.demo && xrayOn && controller.xray != null) XrayLegend(colors)
    }
}

/** What X-ray's colors mean. */
@Composable
private fun XrayLegend(colors: BoardColors) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 6.dp),
    ) {
        LegendItem(XRAY_MELODY, stringResource(R.string.xray_melody), colors)
        LegendItem(XRAY_LOW, stringResource(R.string.xray_low), colors)
        LegendItem(XRAY_MID, stringResource(R.string.xray_mid), colors)
        LegendItem(XRAY_HIGH, stringResource(R.string.xray_high), colors)
    }
}

@Composable
private fun LegendItem(color: Color, label: String, colors: BoardColors) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
    }
}

/** "Perfect", "Great"… just above the line, popping in and fading out. */
@Composable
private fun JudgementText(hud: GameController.Hud, time: () -> Double, colors: BoardColors, effects: Boolean) {
    val judgement = hud.judgement ?: return
    val text = stringResource(
        when (judgement) {
            Judgement.PERFECT -> R.string.judgement_perfect
            Judgement.GREAT -> R.string.judgement_great
            Judgement.GOOD -> R.string.judgement_good
            Judgement.MISS -> R.string.judgement_miss
        },
    ).uppercase()
    val color = when (judgement) {
        Judgement.PERFECT -> colors.perfect
        Judgement.GREAT -> colors.great
        Judgement.GOOD -> colors.good
        Judgement.MISS -> colors.miss
    }
    val judgedAt = hud.judgedAt
    BoxWithConstraints(Modifier.fillMaxSize()) {
        GlowText(
            text = text,
            color = color,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = maxHeight * GameController.LINE_POSITION - 96.dp)
                .graphicsLayer {
                    val age = (time() - judgedAt).toFloat()
                    alpha = (1f - age / JUDGEMENT_SHOW_MS.toFloat()).coerceIn(0f, 1f)
                    val pop = if (effects) 1.25f - 0.25f * (age / 110f).coerceIn(0f, 1f) else 1f
                    scaleX = pop
                    scaleY = pop
                },
        )
    }
}

@Composable
internal fun Overlay(title: String, body: String?, color: Color = LocalNeon.current.accent, actions: @Composable ColumnScope.() -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f)),
    ) {
        NeonPanel(
            color = color,
            glow = true,
            padding = 24.dp,
            modifier = Modifier
                .widthIn(max = 380.dp)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            GlowText(title.uppercase(), style = MaterialTheme.typography.headlineSmall, color = color)
            if (body != null) {
                Spacer(Modifier.height(10.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
            }
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = actions)
        }
    }
}

/** Hides the system bars and keeps the screen on while the game screen is shown. */
@Composable
internal fun ImmersiveWhilePlaying() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        val window = (view.context as? Activity)?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

