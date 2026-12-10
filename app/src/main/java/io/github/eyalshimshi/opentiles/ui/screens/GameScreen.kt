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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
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
        Hud(controller, hud, colors, phase == Phase.PLAYING && !controller.demo, settings.xray, onXray) { frameNanos }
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
    val burst = Stroke(2.5f * density)
    val holdLine = 3f * density
}

/** The lanes, the line and the tiles, redrawn every frame; touches go to the lanes. */
@Composable
private fun Board(controller: GameController, frameNanos: () -> Long, colors: BoardColors, effects: Boolean, xray: Boolean, modifier: Modifier) {
    val density = LocalDensity.current.density
    val ink = remember(density) { Ink(density) }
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
                                controller.press(lane, neighbor, change.id.value, change.uptimeMillis, touchBeat)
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
        drawBoard(controller, frameNanos(), colors, effects, ink)
        val heard = controller.xray
        if (xray && heard != null) drawXray(controller, heard, ink)
    }
}

private fun DrawScope.drawBoard(controller: GameController, frameNanos: Long, colors: BoardColors, effects: Boolean, ink: Ink) {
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
                tile.isHold -> drawHold(controller, index, left, top, bottom, tileWidth, lineY, yOf(tile.beat + tileBeats), colors, ink, shine, nowMs)
                judgement == null -> drawTile(left, top, tileWidth, bottom - top, colors, ink, shine)
                else -> drawHitTile(left, top, tileWidth, bottom - top, nowMs - session.judgedAt(index), index, colors, effects, ink)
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
 * A tile that was hit: a white flash, then a faint ghost that scrolls away, with a burst of
 * light and sparks when effects are on.
 */
private fun DrawScope.drawHitTile(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    ageMs: Double,
    index: Int,
    colors: BoardColors,
    effects: Boolean,
    ink: Ink,
) {
    val age = ageMs.toFloat().coerceAtLeast(0f)
    drawRect(colors.tileHit, Offset(left, top), Size(width, height))
    if (age < FLASH_MS) drawRect(Color.White, Offset(left, top), Size(width, height), alpha = 0.85f * (1f - age / FLASH_MS))
    if (!effects) return
    val centerX = left + width / 2
    val centerY = top + height / 2
    if (age < BURST_MS) {
        val progress = age / BURST_MS
        val grow = 1f + 0.35f * progress
        drawRect(
            colors.flash,
            topLeft = Offset(centerX - width * grow / 2, centerY - height * grow / 2),
            size = Size(width * grow, height * grow),
            alpha = 1f - progress,
            style = ink.burst,
        )
    }
    if (age < SPARK_MS) {
        val progress = age / SPARK_MS
        for (spark in 0 until SPARKS) {
            val angle = ((index * 47 + spark * (360 / SPARKS) + 11) % 360) * PI / 180.0
            val reach = (0.35f + 0.65f * ((index * 31 + spark * 17) % 10) / 10f) * width * 0.9f * progress
            val x = centerX + (cos(angle) * reach).toFloat()
            val y = centerY + (sin(angle) * reach).toFloat()
            val side = ink.particle * (1f - progress * 0.5f)
            drawRect(if (spark % 2 == 0) colors.flash else Color.White, Offset(x - side / 2, y - side / 2), Size(side, side), alpha = 1f - progress)
        }
    }
}

/**
 * A long tile: a translucent body with a bright center line and a solid head one row tall. While
 * held, the part past the line is used up and the rest lights up.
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
) {
    val session = controller.session
    val judged = session.judgementOf(index) != null
    val holding = session.isHolding(index)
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
    } else if (holding) {
        val shimmer = (0.6f + 0.4f * sin(nowMs / 70.0).toFloat())
        drawRect(Color.White, Offset(left, lineY - ink.edge * 2), Size(width, ink.edge * 2), alpha = shimmer)
    }
}

private const val FLASH_MS = 120f
private const val BURST_MS = 320f
private const val SPARK_MS = 420f
private const val SPARKS = 6
private const val PULSE_BEATS = 0.3
private const val FAIL_BLINK_MS = 1000.0
private const val BLINK_STEP_MS = 125.0
private const val MILESTONE_FLASH_MS = 450f
private const val MISTAKE_FLASH_MS = 600.0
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

