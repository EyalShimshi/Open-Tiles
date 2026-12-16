package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.SlideStyle
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import io.github.eyalshimshi.opentiles.ui.board.LongTileState
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import kotlin.math.max

/**
 * How slides are played (round 7), before the first game with slides and from the menu before the
 * start: a short loop on two lanes, drawn with the game's own board and the chosen slide look. A
 * finger presses a long tile, keeps it while its light rises to its end, and slides into the lane
 * beside it without lifting.
 */
@Composable
internal fun SlideTutorial(skin: BoardSkin, style: SlideStyle, onDone: () -> Unit) {
    Overlay(stringResource(R.string.tutorial_slide_title), stringResource(R.string.tutorial_slide_body)) {
        SlidePreview(skin, style, Modifier.fillMaxWidth().height(280.dp))
        NeonButton(stringResource(R.string.tutorial_got_it), onDone, Modifier.fillMaxWidth())
    }
}

/** The tutorial's loop on its own: how a slide plays in [style] (also Settings → Slides look). */
@Composable
internal fun SlidePreview(skin: BoardSkin, style: SlideStyle, modifier: Modifier) {
    val density = LocalDensity.current.density
    val painter = remember(skin, density) { BoardPainter(skin, density) }
    var clock by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock = (it - start) / 1_000_000 }
    }
    Canvas(modifier.border(1.dp, skin.colors.laneLine)) {
        clipRect { drawTutorial(painter, (clock % LOOP_MS).toDouble(), style) }
    }
}

/** One moment of the loop at [nowMs] (0 to [LOOP_MS]) on two lanes: the long tile in the left one, its slide tile in the right one. */
private fun DrawScope.drawTutorial(painter: BoardPainter, nowMs: Double, style: SlideStyle) = with(painter) {
    val laneWidth = size.width / 2
    val rowHeight = size.height / ROWS
    val lineY = size.height * LINE
    val pxPerMs = rowHeight / ROW_MS
    fun yAt(timeMs: Double): Float = lineY - ((timeMs - nowMs) * pxPerMs).toFloat()
    val lead = rowHeight * 0.5f
    drawBackground(nowMs, (nowMs * pxPerMs).toFloat(), lineY, rowHeight)
    val fingerDown = nowMs in (HOLD_AT - 30.0)..LIFT_AT
    val fingerLane = if (nowMs < SLIDE_AT) 0 else 1
    if (fingerDown) drawPressedLane(fingerLane, laneWidth)
    drawLaneLines(laneWidth)
    val width = laneWidth - 2 * gap
    // The long tile, its light rising from the finger once pressed, and its slide tile.
    val holdState = when {
        nowMs < HOLD_AT -> LongTileState.WAITING
        nowMs < SLIDE_AT -> LongTileState.HOLDING
        else -> LongTileState.DONE
    }
    val longBottom = yAt(HOLD_AT) - gap
    val longTop = yAt(SLIDE_AT) + gap - lead
    val rise = if (holdState == LongTileState.HOLDING) lead * ((nowMs - HOLD_AT) / RISE_MS).coerceIn(0.0, 1.0).toFloat() else lead
    drawLongTile(0, gap, longTop, longBottom, width, yAt(HOLD_AT + ROW_MS), lineY, rowHeight, holdState, true, 0, rise)
    val slideBottom = yAt(SLIDE_AT) - gap
    val slideTop = yAt(SLIDE_AT + ROW_MS) + gap
    if (nowMs < SLIDE_AT) {
        drawTile(1, laneWidth + gap, slideTop, width, slideBottom - slideTop, 1)
        drawSlideMark(laneWidth + gap, slideTop, width, slideBottom - slideTop, 1f, style, 1)
        drawSlideLink(0, 1, yAt(SLIDE_AT), rowHeight, laneWidth, style, nowMs)
    } else {
        drawHitTile(1, laneWidth + gap, slideTop, width, slideBottom - slideTop, (nowMs - SLIDE_AT).toFloat(), true, 1)
    }
    drawHitLine(lineY, 0f)
    if (nowMs in SLIDE_AT..(SLIDE_AT + 320.0)) {
        drawHoldFlash(gap, longTop, width, max(0f, longBottom - longTop), 0.85f * (1f - ((nowMs - SLIDE_AT) / 320.0).toFloat()))
    }
    // The finger: down on the long tile, then sliding over into the slide tile, then up.
    if (fingerDown) {
        val slid = ((nowMs - SLIDE_AT) / SLIDE_MS).coerceIn(0.0, 1.0).toFloat()
        val x = laneWidth * (0.5f + slid)
        val radius = laneWidth * 0.2f
        drawCircle(Color.White, radius, Offset(x, lineY), alpha = 0.35f)
        drawCircle(Color.White, radius, Offset(x, lineY), alpha = 0.8f, style = painter.frame)
    }
}

/** The loop: the long tile reaches the line and is pressed at [HOLD_AT], ends at [SLIDE_AT], where the finger slides over in [SLIDE_MS], and lifts at [LIFT_AT]. */
private const val LOOP_MS = 4200L
private const val ROW_MS = 420.0
private const val HOLD_AT = 1400.0
private const val SLIDE_AT = 2800.0
private const val SLIDE_MS = 140.0
private const val LIFT_AT = 3300.0
private const val RISE_MS = 90.0
private const val ROWS = 4.25f
private const val LINE = 0.75f
