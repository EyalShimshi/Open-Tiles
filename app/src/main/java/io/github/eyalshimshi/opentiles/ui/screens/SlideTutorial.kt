package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import io.github.eyalshimshi.opentiles.ui.board.LongTileState
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import kotlin.math.max

/**
 * How slides are played (round 7), before the first game with slides and from the menu before the
 * start: a short loop on two lanes, drawn with the game's own board and the player's [look]. A
 * finger presses a long tile, keeps it while its light rises to the slide tile's bottom edge, and
 * slides over into the slide tile without lifting.
 */
@Composable
internal fun SlideTutorial(skin: BoardSkin, look: SlideLook, onDone: () -> Unit) {
    Overlay(stringResource(R.string.tutorial_slide_title), stringResource(R.string.tutorial_slide_body)) {
        SlidePreview(skin, look, Modifier.fillMaxWidth().height(280.dp))
        NeonButton(stringResource(R.string.tutorial_got_it), onDone, Modifier.fillMaxWidth())
    }
}

/** The tutorial's loop on its own: how a slide plays. */
@Composable
internal fun SlidePreview(skin: BoardSkin, look: SlideLook, modifier: Modifier) {
    val density = LocalDensity.current.density
    val painter = remember(skin, density) { BoardPainter(skin, density) }
    val clock = rememberLoopClock()
    Canvas(modifier.border(1.dp, skin.colors.laneLine)) {
        clipRect { drawTutorial(painter, (clock.longValue % LOOP_MS).toDouble(), look) }
    }
}

/**
 * The ten slide looks (round 10, Settings → Look → Slides look), on a page of their own so the
 * settings stay still: each plays the tutorial's loop, numbered so the player can say which is
 * best; tap one to use it. Only the ones in sight play.
 */
@Composable
internal fun SlideLookScreen(selected: SlideLook, onSelect: (SlideLook) -> Unit, onClose: () -> Unit) {
    val design = LocalDesign.current
    val skin = remember(design) { design.board.forSong(null, design.neon) }
    val density = LocalDensity.current.density
    val painter = remember(skin, density) { BoardPainter(skin, density) }
    val clock = rememberLoopClock()
    val accent = LocalNeon.current.accent
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.settings_slide_look), onClose)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            item(key = "intro", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.slide_look_intro), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
            }
            itemsIndexed(SlideLook.entries, key = { _, look -> look.name }) { index, look ->
                val chosen = look == selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(look) }),
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(PREVIEW_HEIGHT.dp)
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) accent else skin.colors.laneLine),
                    ) {
                        clipRect { drawTutorial(painter, (clock.longValue % LOOP_MS).toDouble(), look) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.slide_look_number, index + 1, stringResource(slideLookName(look))),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (chosen) accent else Neon.Text,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** The name of a slide look. */
internal fun slideLookName(look: SlideLook): Int = when (look) {
    SlideLook.RAMP -> R.string.slide_look_ramp
    SlideLook.HOOK -> R.string.slide_look_hook
    SlideLook.PIPE -> R.string.slide_look_pipe
    SlideLook.STRAP -> R.string.slide_look_strap
    SlideLook.ARROW -> R.string.slide_look_arrow
    SlideLook.CHEVRONS -> R.string.slide_look_chevrons
    SlideLook.SHADOW -> R.string.slide_look_shadow
    SlideLook.DOTS -> R.string.slide_look_dots
    SlideLook.WAVE -> R.string.slide_look_wave
    SlideLook.ZAP -> R.string.slide_look_zap
    SlideLook.ELBOW -> R.string.slide_look_elbow
    SlideLook.BAND -> R.string.slide_look_band
    SlideLook.TWIN -> R.string.slide_look_twin
    SlideLook.TRAIL -> R.string.slide_look_trail
    SlideLook.FINGER -> R.string.slide_look_finger
    SlideLook.BEND -> R.string.slide_look_bend
}

/** Milliseconds since it was first shown, counted on the frame clock; read it while drawing, so only drawing follows it. */
@Composable
private fun rememberLoopClock(): MutableLongState {
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { clock.longValue = (it - start) / 1_000_000 }
    }
    return clock
}

/** One moment of the loop at [nowMs] (0 to [LOOP_MS]) on two lanes: the long tile in the left one, its slide tile in the right one. */
private fun DrawScope.drawTutorial(painter: BoardPainter, nowMs: Double, look: SlideLook) = with(painter) {
    val laneWidth = size.width / 2
    val rowHeight = size.height / ROWS
    val lineY = size.height * LINE
    val pxPerMs = rowHeight / ROW_MS
    fun yAt(timeMs: Double): Float = lineY - ((timeMs - nowMs) * pxPerMs).toFloat()
    val lead = rowHeight * 0.5f
    drawBackground(nowMs, (nowMs * pxPerMs).toFloat(), lineY, rowHeight)
    val width = laneWidth - 2 * gap
    val longBottom = yAt(HOLD_AT) - gap
    val slideBottom = yAt(SLIDE_AT) - gap
    val slideTop = yAt(SLIDE_AT + ROW_MS) + gap
    // The long tile ends where the look wants it (round 10: at its slide tile's bottom edge with the ten).
    val longTop = slideColumnTop(look, yAt(SLIDE_AT) + gap - lead, slideTop, slideBottom, laneWidth, yAt(HOLD_AT + ROW_MS))
    val slid = ((nowMs - SLIDE_AT) / SLIDE_MS).coerceIn(0.0, 1.0).toFloat()
    val fingerDown = nowMs in (HOLD_AT - 30.0)..LIFT_AT
    if (fingerDown) drawPressedLane(if (slid < 0.5f) 0 else 1, laneWidth)
    drawLaneLines(laneWidth)
    drawHitLine(lineY, 0f)
    // The long tile, its light rising from the finger once pressed, and its slide tile.
    val holdState = when {
        nowMs < HOLD_AT -> LongTileState.WAITING
        nowMs < SLIDE_AT -> LongTileState.HOLDING
        else -> LongTileState.DONE
    }
    val rise = if (holdState == LongTileState.HOLDING) lead * ((nowMs - HOLD_AT) / RISE_MS).coerceIn(0.0, 1.0).toFloat() else lead
    drawLongTile(0, gap, longTop, longBottom, width, yAt(HOLD_AT + ROW_MS), lineY, rowHeight, holdState, true, 0, rise, rounded = false, closeIn = look.reachesSlide)
    if (nowMs < SLIDE_AT) {
        drawTile(1, laneWidth + gap, slideTop, width, slideBottom - slideTop, 1)
        drawSlideMark(look, laneWidth + gap, slideTop, width, slideBottom - slideTop, 1f, 1)
        val held = holdState == LongTileState.HOLDING
        drawSlideLink(
            look,
            0,
            1,
            slideTop,
            slideBottom,
            laneWidth,
            held,
            longTop,
            if (held) lineY - rise else Float.NaN,
            if (held) lineY else Float.POSITIVE_INFINITY,
        )
    } else {
        drawHitTile(1, laneWidth + gap, slideTop, width, slideBottom - slideTop, (nowMs - SLIDE_AT).toFloat(), true, 1)
    }
    if (nowMs in SLIDE_AT..(SLIDE_AT + 320.0)) {
        drawHoldFlash(gap, longTop, width, max(0f, longBottom - longTop), 0.85f * (1f - ((nowMs - SLIDE_AT) / 320.0).toFloat()), rounded = false)
    }
    // The finger: down on the long tile, then sliding over into the slide tile, then up.
    if (fingerDown) {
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

/** The slide looks' previews are this tall, in dp (three a row, so most of the ten show at once). */
private const val PREVIEW_HEIGHT = 150