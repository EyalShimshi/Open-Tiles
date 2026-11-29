package io.github.eyalshimshi.opentiles.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.GameController.Phase
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.boardColors
import io.github.eyalshimshi.opentiles.ui.theme.songColorScheme
import io.github.eyalshimshi.opentiles.ui.theme.songSeed
import kotlin.math.max
import kotlin.math.min as minOf2

/** Where the line is, as a share of the board's height from the top. */
private const val HIT_LINE = 0.8f
private const val HIT_FADE_MS = 160.0
private const val JUDGEMENT_SHOW_MS = 600f
private const val MIN_COMBO_SHOWN = 5

@Composable
fun GameScreen(
    controller: GameController,
    settings: AppSettings,
    dark: Boolean,
    onRestart: () -> Unit,
    onExit: () -> Unit,
) {
    val phase by controller.phase.collectAsStateWithLifecycle()
    val hud by controller.hud.collectAsStateWithLifecycle()
    val neon = settings.boardStyle == BoardStyle.NEON
    val song = controller.song
    val scheme = remember(song.seedColor, song.title, dark, settings.pureBlack, neon) {
        songColorScheme(songSeed(song.seedColor, song.title), dark || neon, settings.pureBlack && !neon)
    }
    val colors = remember(scheme, settings.boardStyle) { boardColors(settings.boardStyle, scheme) }
    var time by remember(controller) { mutableDoubleStateOf(-GameController.LEAD_IN_MS.toDouble()) }
    LaunchedEffect(controller) {
        while (true) {
            withFrameNanos { time = controller.onFrame(it) }
        }
    }
    ImmersiveWhilePlaying()
    BackHandler {
        if (phase == Phase.PLAYING) controller.pause() else onExit()
    }

    MaterialTheme(colorScheme = scheme) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.board),
            contentAlignment = Alignment.TopCenter,
        ) {
            val boardWidth = min(maxWidth, maxHeight * 0.62f)
            Box(
                modifier = Modifier
                    .width(boardWidth)
                    .fillMaxHeight(),
            ) {
                Board(controller, { time }, colors, Modifier.fillMaxSize())
                JudgementText(hud, { time }, colors, settings.animations)
                if (phase == Phase.LOADING || phase == Phase.READY) {
                    StartTile(controller.startLane, phase == Phase.READY, colors, controller::start)
                }
            }
            Hud(controller, hud, { time }, colors, phase == Phase.PLAYING, controller::pause)
            when (phase) {
                Phase.READY -> ReadyHint(song.title, stringResource(difficultyName(controller.difficulty)), colors)
                Phase.PAUSED -> Overlay(stringResource(R.string.game_paused), null) {
                    Button(onClick = controller::resume, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_resume))
                    }
                    FilledTonalButton(onClick = onRestart, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_restart))
                    }
                    TextButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_back_to_songs))
                    }
                }
                Phase.FAILED -> Overlay(
                    title = stringResource(
                        if (controller.failure is Failure.WrongTap) R.string.game_failed_wrong_tile else R.string.game_failed_missed,
                    ),
                    body = stringResource(R.string.game_failed_score, hud.score),
                ) {
                    Button(onClick = onRestart, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_try_again))
                    }
                    TextButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_back_to_songs))
                    }
                }
                Phase.ERROR -> Overlay(stringResource(R.string.game_error_title), stringResource(R.string.game_error_body)) {
                    Button(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_back_to_songs))
                    }
                }
                else -> Unit
            }
        }
    }
}

/** The lanes, the line and the falling tiles, redrawn every frame; touches go to the lanes. */
@Composable
private fun Board(controller: GameController, time: () -> Double, colors: BoardColors, modifier: Modifier) {
    val density = LocalDensity.current
    val inset = with(density) { 2.dp.toPx() }
    val corner = with(density) { 10.dp.toPx() }
    val thin = with(density) { 1.dp.toPx() }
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
        drawBoard(controller, time(), colors, inset, corner, thin)
    }
}

private fun DrawScope.drawBoard(
    controller: GameController,
    now: Double,
    colors: BoardColors,
    inset: Float,
    corner: Float,
    thin: Float,
) {
    val width = size.width
    val height = size.height
    val laneWidth = width / LANES
    val lineY = height * HIT_LINE
    val pxPerMs = lineY / controller.fallMs
    if (colors.boardTop != colors.board) {
        drawRect(Brush.verticalGradient(listOf(colors.boardTop, colors.board), startY = 0f, endY = height * 0.7f))
    }
    for (lane in 0 until LANES) {
        if (controller.lanePressed[lane]) {
            drawRect(colors.pressed, topLeft = Offset(lane * laneWidth, 0f), size = Size(laneWidth, height))
        }
    }
    for (lane in 1 until LANES) {
        drawLine(colors.divider, Offset(lane * laneWidth, 0f), Offset(lane * laneWidth, height), strokeWidth = thin)
    }

    val notes = controller.notes
    val session = controller.session
    val tileWidth = laneWidth - 2 * inset
    var index = controller.firstVisible(now, ((height - lineY) / pxPerMs).toDouble())
    while (index < notes.size) {
        val note = notes[index]
        if (note.t > now + controller.fallMs + 100) break
        val bottom = lineY - ((note.t - now) * pxPerMs).toFloat()
        val top = bottom - controller.lengths[index] * pxPerMs + inset
        val left = note.lane * laneWidth + inset
        val judgement = session.judgementOf(index)
        when {
            judgement == Judgement.MISS -> drawRoundRect(
                colors.miss,
                topLeft = Offset(left, top),
                size = Size(tileWidth, bottom - top),
                cornerRadius = CornerRadius(corner),
            )
            note.isHold -> drawHold(note.lane, left, top, bottom, tileWidth, lineY, judgement != null, session.isHolding(index), colors, corner, laneWidth)
            judgement == null -> drawTile(left, top, tileWidth, bottom - top, colors, corner)
            else -> {
                val alpha = (1.0 - (now - session.judgedAt(index)) / HIT_FADE_MS).toFloat().coerceIn(0f, 1f)
                if (alpha > 0f) {
                    drawRoundRect(colors.tileHit, Offset(left, top), Size(tileWidth, bottom - top), CornerRadius(corner), alpha = alpha)
                }
            }
        }
        index++
    }
    drawLine(colors.line, Offset(0f, lineY), Offset(width, lineY), strokeWidth = thin * 2)
}

private fun DrawScope.drawTile(left: Float, top: Float, width: Float, height: Float, colors: BoardColors, corner: Float) {
    if (height <= 0f) return
    if (colors.glow.alpha > 0f) {
        val spread = corner * 0.4f
        drawRoundRect(
            colors.glow,
            topLeft = Offset(left - spread, top - spread),
            size = Size(width + 2 * spread, height + 2 * spread),
            cornerRadius = CornerRadius(corner + spread),
        )
    }
    if (colors.tileTop == colors.tile) {
        drawRoundRect(colors.tile, Offset(left, top), Size(width, height), CornerRadius(corner))
    } else {
        drawRoundRect(
            Brush.verticalGradient(listOf(colors.tileTop, colors.tile), startY = top, endY = top + height),
            Offset(left, top),
            Size(width, height),
            CornerRadius(corner),
        )
    }
}

/**
 * A hold tile: a body with a stripe and a dot at its head. While held, the part that has passed
 * the line is used up and the rest lights up; once let go, what's left dims.
 */
private fun DrawScope.drawHold(
    lane: Int,
    left: Float,
    top: Float,
    bottom: Float,
    width: Float,
    lineY: Float,
    hit: Boolean,
    holding: Boolean,
    colors: BoardColors,
    corner: Float,
    laneWidth: Float,
) {
    val visibleBottom = if (hit) minOf2(bottom, lineY) else bottom
    if (visibleBottom - top <= 0f) return
    val body = when {
        holding -> colors.holdFill
        hit -> colors.tileHit
        else -> colors.hold
    }
    drawRoundRect(body, Offset(left, top), Size(width, visibleBottom - top), CornerRadius(corner))
    val center = lane * laneWidth + laneWidth / 2
    val stripe = max(2f, width * 0.06f)
    if (visibleBottom - top > corner * 2) {
        drawLine(colors.holdStripe, Offset(center, top + corner), Offset(center, visibleBottom - corner), strokeWidth = stripe)
    }
    if (!hit) {
        drawCircle(colors.holdStripe, radius = width * 0.14f, center = Offset(center, bottom - width * 0.3f))
    }
}

/** The tile that starts the song, at the line in the first tile's lane. */
@Composable
private fun StartTile(lane: Int, ready: Boolean, colors: BoardColors, onStart: () -> Unit) {
    val label = stringResource(R.string.game_start)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val laneWidth = maxWidth / LANES
        val tileHeight = min(120.dp, maxHeight * 0.18f)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(x = laneWidth * lane, y = maxHeight * HIT_LINE - tileHeight)
                .width(laneWidth)
                .height(tileHeight)
                .padding(2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.holdFill)
                .clickable(enabled = ready, onClickLabel = label, role = Role.Button, onClick = onStart),
        ) {
            if (ready) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(AppIcons.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                    Text(label, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
                }
            } else {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun ReadyHint(title: String, difficulty: String, colors: BoardColors) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 160.dp, start = 32.dp, end = 32.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.text,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(difficulty, style = MaterialTheme.typography.titleMedium, color = colors.textMuted)
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.game_hint),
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
    time: () -> Double,
    colors: BoardColors,
    playing: Boolean,
    onPause: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onPause, enabled = playing) {
                Icon(AppIcons.Pause, contentDescription = stringResource(R.string.action_pause), tint = colors.text)
            }
            LinearProgressIndicator(
                progress = { (time() / controller.songLengthMs).toFloat().coerceIn(0f, 1f) },
                color = colors.score,
                trackColor = colors.divider,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
            )
        }
        Text(
            text = hud.score.toString(),
            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = colors.score,
        )
        if (hud.combo >= MIN_COMBO_SHOWN) {
            Text(
                text = stringResource(R.string.game_combo, hud.combo),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textMuted,
            )
        }
    }
}

/** "Perfect", "Great"… just above the line, fading out (and rising, with animations on). */
@Composable
private fun JudgementText(hud: GameController.Hud, time: () -> Double, colors: BoardColors, animations: Boolean) {
    val judgement = hud.judgement ?: return
    val text = stringResource(
        when (judgement) {
            Judgement.PERFECT -> R.string.judgement_perfect
            Judgement.GREAT -> R.string.judgement_great
            Judgement.GOOD -> R.string.judgement_good
            Judgement.MISS -> R.string.judgement_miss
        },
    )
    val color = when (judgement) {
        Judgement.PERFECT -> colors.score
        Judgement.GREAT -> colors.text
        Judgement.GOOD -> colors.textMuted
        Judgement.MISS -> colors.miss
    }
    val judgedAt = hud.judgedAt
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = maxHeight * HIT_LINE - 72.dp)
                .graphicsLayer {
                    val age = (time() - judgedAt).toFloat()
                    alpha = (1f - age / JUDGEMENT_SHOW_MS).coerceIn(0f, 1f)
                    translationY = if (animations) -age.coerceIn(0f, JUDGEMENT_SHOW_MS) * 0.05f * density else 0f
                },
        )
    }
}

@Composable
private fun Overlay(title: String, body: String?, actions: @Composable ColumnScope.() -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f)),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(24.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (body != null) {
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                actions()
            }
        }
    }
}

/** Hides the system bars and keeps the screen on while the game screen is shown. */
@Composable
private fun ImmersiveWhilePlaying() {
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
