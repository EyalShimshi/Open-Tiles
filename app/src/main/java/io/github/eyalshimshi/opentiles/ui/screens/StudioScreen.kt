package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Take
import io.github.eyalshimshi.opentiles.game.lowerBound
import io.github.eyalshimshi.opentiles.play.StudioController
import io.github.eyalshimshi.opentiles.play.StudioController.Phase
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonProgress
import io.github.eyalshimshi.opentiles.ui.components.NeonSwitch
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.artworkPalette
import io.github.eyalshimshi.opentiles.ui.theme.boardColors
import kotlin.math.ceil
import kotlin.math.max

/**
 * Tap Studio: a blank board while the song plays. Every tap leaves a tile at the line that slides
 * down as the song goes on, so the sheet writes itself; a finger kept down makes a long tile.
 */
@Composable
fun StudioScreen(
    controller: StudioController,
    settings: AppSettings,
    onPlaySheet: (Take) -> Unit,
    onRecordAgain: () -> Unit,
    onShare: () -> Unit,
    onExit: () -> Unit,
) {
    val phase by controller.phase.collectAsStateWithLifecycle()
    val taps by controller.taps.collectAsStateWithLifecycle()
    val beatLines by controller.beatLines.collectAsStateWithLifecycle()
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
    val countdown by remember(controller) {
        derivedStateOf {
            val drawn = if (frameNanos == 0L) 0.0 else controller.drawnMs
            if (phase == Phase.RECORDING && drawn < 0.0) ceil(-drawn / 1000.0).toInt() else 0
        }
    }
    ImmersiveWhilePlaying()
    BackHandler {
        when (phase) {
            Phase.RECORDING -> controller.pause()
            // Leaving a paused recording keeps what was tapped.
            Phase.PAUSED -> if (!controller.stopAndSave()) onExit()
            else -> onExit()
        }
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
            StudioBoard(controller, { frameNanos }, colors, beatLines, Modifier.fillMaxSize())
        }
        StudioHud(controller, taps, colors, phase == Phase.RECORDING) { frameNanos }
        if (countdown > 0) {
            GlowText(
                text = countdown.toString(),
                style = MaterialTheme.typography.displayLarge,
                color = colors.text,
                glow = colors.flash,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        when (phase) {
            Phase.LOADING, Phase.READY -> Overlay(stringResource(R.string.studio_title), stringResource(R.string.studio_intro)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Neon.Text,
                    maxLines = 2,
                )
                BeatLinesRow(beatLines, controller::setBeatLines)
                NeonButton(
                    text = stringResource(R.string.game_start),
                    onClick = controller::start,
                    modifier = Modifier.fillMaxWidth(),
                    icon = AppIcons.Record,
                    color = Neon.Danger,
                    enabled = phase == Phase.READY,
                )
                NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.TextMuted)
            }
            Phase.PAUSED -> Overlay(stringResource(R.string.game_paused), stringResource(R.string.studio_taps, taps)) {
                NeonButton(stringResource(R.string.action_resume), controller::resume, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow)
                NeonButton(stringResource(R.string.action_save_stop), { if (!controller.stopAndSave()) onExit() }, Modifier.fillMaxWidth(), filled = false)
                NeonButton(stringResource(R.string.action_start_over), onRecordAgain, Modifier.fillMaxWidth(), icon = AppIcons.Refresh, filled = false)
                NeonButton(stringResource(R.string.action_discard), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.Danger)
            }
            Phase.SAVED -> {
                val take = controller.saved
                val held = take?.taps?.count { it.holdMs >= HELD_MS } ?: 0
                Overlay(stringResource(R.string.studio_saved), stringResource(R.string.studio_saved_body, take?.taps?.size ?: 0, held)) {
                    if (take != null) {
                        NeonButton(stringResource(R.string.action_play_mine), { onPlaySheet(take) }, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow)
                    }
                    NeonButton(stringResource(R.string.action_record_again), onRecordAgain, Modifier.fillMaxWidth(), icon = AppIcons.Record, filled = false)
                    NeonButton(stringResource(R.string.action_share_taps), onShare, Modifier.fillMaxWidth(), icon = AppIcons.Share, filled = false)
                    NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.TextMuted)
                }
            }
            Phase.ERROR -> Overlay(stringResource(R.string.game_error_title), stringResource(R.string.game_error_body), color = Neon.Danger) {
                NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth())
            }
            Phase.RECORDING -> Unit
        }
    }
}

@Composable
private fun BeatLinesRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.studio_beat_lines), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
            Text(stringResource(R.string.studio_beat_lines_summary), style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted)
        }
        Spacer(Modifier.width(12.dp))
        NeonSwitch(on)
    }
}

/** Pause button, the recording light, the song's progress and the number of taps. */
@Composable
private fun StudioHud(controller: StudioController, taps: Int, colors: BoardColors, recording: Boolean, frame: () -> Long) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(top = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            NeonIconButton(AppIcons.Pause, stringResource(R.string.action_pause), controller::pause, color = colors.text, enabled = recording)
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.studio_rec),
                style = MaterialTheme.typography.labelLarge,
                color = if (recording) Neon.Danger else colors.textMuted,
                modifier = Modifier
                    .border(1.dp, if (recording) Neon.Danger else colors.textMuted)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(12.dp))
            NeonProgress(
                progress = {
                    frame()
                    (controller.drawnMs / controller.songLengthMs).toFloat()
                },
                color = Neon.Danger,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.studio_taps, taps),
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = DisplayFont),
            color = colors.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** The lanes, the line and what was tapped, redrawn every frame; touches go to the lanes. */
@Composable
private fun StudioBoard(controller: StudioController, frameNanos: () -> Long, colors: BoardColors, beatLines: Boolean, modifier: Modifier) {
    val density = LocalDensity.current.density
    val ink = remember(density) { Ink(density) }
    val description = stringResource(R.string.studio_board_description)
    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            if (change.changedToDown()) {
                                val lane = (change.position.x / (size.width.toFloat() / LANES)).toInt().coerceIn(0, LANES - 1)
                                controller.press(lane, change.id.value, change.uptimeMillis)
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
        frameNanos()
        drawStudio(controller, colors, ink, beatLines)
    }
}

private fun DrawScope.drawStudio(controller: StudioController, colors: BoardColors, ink: Ink, beatLines: Boolean) {
    val width = size.width
    val height = size.height
    val laneWidth = width / LANES
    val lineY = height * StudioController.LINE_POSITION
    val pxPerMs = (height - lineY) / StudioController.PAST_SHOWN_MS
    val now = controller.drawnMs
    // The past slides down below the line; the top of the board shows the moment ahead.
    fun yOf(ms: Double): Float = (lineY + (now - ms) * pxPerMs).toFloat()
    val oldestShown = now - (height - lineY) / pxPerMs
    val newestShown = now + lineY / pxPerMs

    for (lane in 0 until LANES) {
        if (controller.lanePressed[lane]) drawRect(colors.pressed, topLeft = Offset(lane * laneWidth, 0f), size = Size(laneWidth, height))
    }
    if (beatLines) {
        val times = controller.beatTimes
        var index = lowerBound(times, oldestShown)
        while (index < times.size && times[index] <= newestShown) {
            val y = yOf(times[index])
            val bar = Math.floorMod(index - controller.downbeat, controller.beatsPerBar) == 0
            drawLine(if (bar) colors.barLine else colors.beatLine, Offset(0f, y), Offset(width, y), strokeWidth = ink.thin)
            index++
        }
    }
    for (lane in 1 until LANES) {
        drawLine(colors.laneLine, Offset(lane * laneWidth, 0f), Offset(lane * laneWidth, height), strokeWidth = ink.thin)
    }

    val rowPx = (StudioController.MIN_MARK_MS * pxPerMs).toFloat()
    val shine = Brush.verticalGradient(
        0f to colors.tileTop.copy(alpha = 0.8f),
        0.85f to colors.tileTop.copy(alpha = 0f),
        startY = 0f,
        endY = rowPx,
    )
    val marks = controller.marks
    // Marks are in the order they were tapped: walk back from the newest to those that slid off.
    var first = marks.size
    while (first > 0 && marks[first - 1].startMs >= oldestShown - LOOK_BACK_MS) first--
    for (index in first until marks.size) {
        val mark = marks[index]
        val end = max(mark.endMs, mark.startMs + StudioController.MIN_MARK_MS)
        val bottom = yOf(mark.startMs) - ink.gap
        val top = yOf(end) + ink.gap
        if (bottom <= 0f || top >= height || bottom <= top) continue
        drawTile(mark.lane * laneWidth + ink.gap, top, laneWidth - 2 * ink.gap, bottom - top, colors, ink, shine)
    }

    if (colors.glow.alpha > 0f) {
        drawLine(colors.line.copy(alpha = 0.12f), Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line * 6)
        drawLine(colors.line.copy(alpha = 0.25f), Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line * 2.5f)
    }
    drawLine(colors.line, Offset(0f, lineY), Offset(width, lineY), strokeWidth = ink.line)
}

/** A tap held at least this long counts as held down in the summary. */
private const val HELD_MS = 300

/** How far back to look for long tiles that started before the bottom of the board, in ms. */
private const val LOOK_BACK_MS = 20_000.0
