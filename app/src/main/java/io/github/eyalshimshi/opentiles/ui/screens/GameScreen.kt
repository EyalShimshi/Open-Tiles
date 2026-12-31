package io.github.eyalshimshi.opentiles.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.analysis.TileReason
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.GameController.Phase
import io.github.eyalshimshi.opentiles.play.Xray
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.NeonProgress
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonTones
import kotlin.math.max
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val JUDGEMENT_SHOW_MS = 550.0
private const val MIN_COMBO_SHOWN = 5
/** The judgement's place under the score. */
private val JUDGEMENT_HEIGHT = 40.dp
/** A finger this close to the edge of its lane (share of the lane's width) may also hit the next lane's tile. */
private const val FAIL_PANEL_DELAY_MS = 1100L

@Composable
fun GameScreen(
    controller: GameController,
    settings: AppSettings,
    onRestart: () -> Unit,
    onExit: () -> Unit,
    onXray: (Boolean) -> Unit,
    onSlideTutorialSeen: () -> Unit = {},
) {
    val phase by controller.phase.collectAsStateWithLifecycle()
    val hud by controller.hud.collectAsStateWithLifecycle()
    val design = LocalDesign.current
    val song = controller.song
    // The design's board, in the song's artwork colors where the design takes them (Album art).
    val skin = remember(design, song.seedColor) { design.board.forSong(song.seedColor, design.neon) }
    val colors = skin.colors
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
    // Before the song starts, the pause button opens a menu, to leave without playing.
    var menu by remember(controller) { mutableStateOf(false) }
    val waiting = phase == Phase.LOADING || phase == Phase.READY
    val showMenu = menu && waiting
    // Before the first game with slides, how they are played (and again from the menu).
    var tutorial by remember(controller) { mutableStateOf(controller.hasSlides && !controller.demo && !settings.slideTutorialSeen) }
    val showTutorial = tutorial && waiting
    ImmersiveWhilePlaying()
    BackHandler {
        when {
            showTutorial -> {
                tutorial = false
                onSlideTutorialSeen()
            }
            showMenu -> menu = false
            (phase == Phase.PLAYING || phase == Phase.COUNTDOWN) && !controller.demo -> controller.pause()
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
            Board(controller, { frameNanos }, skin, settings.effects, controller.demo && settings.xray, settings.slideLook, Modifier.fillMaxSize())
            if (!controller.demo && waiting) {
                StartTile(controller, phase == Phase.READY, colors)
            }
        }
        val onPause: (() -> Unit)? = when {
            controller.demo -> null
            phase == Phase.PLAYING || phase == Phase.COUNTDOWN -> controller::pause
            waiting -> { { menu = true } }
            else -> null
        }
        Hud(controller, hud, colors, onPause, settings.xray, onXray, settings.effects, settings.pauseAtBottom && !controller.demo) { frameNanos }
        // Within reach at the bottom, when the player wants it there (GitHub #13).
        if (settings.pauseAtBottom && !controller.demo) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(12.dp),
            ) {
                NeonIconButton(AppIcons.Pause, stringResource(R.string.action_pause), { onPause?.invoke() }, color = colors.text, enabled = onPause != null)
            }
        }
        if (phase == Phase.COUNTDOWN) Countdown(controller, colors) { frameNanos }
        when (phase) {
            Phase.LOADING, Phase.READY -> if (showTutorial) {
                SlideTutorial(skin, settings.slideLook) {
                    tutorial = false
                    onSlideTutorialSeen()
                }
            } else if (showMenu) {
                Overlay(stringResource(R.string.game_paused), null) {
                    NeonButton(
                        text = stringResource(R.string.game_start),
                        onClick = {
                            menu = false
                            controller.start()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = AppIcons.PlayArrow,
                        enabled = phase == Phase.READY,
                    )
                    if (controller.hasSlides) {
                        NeonButton(
                            stringResource(R.string.tutorial_slide_open),
                            {
                                menu = false
                                tutorial = true
                            },
                            Modifier.fillMaxWidth(),
                            filled = false,
                        )
                    }
                    NeonButton(stringResource(R.string.action_close), { menu = false }, Modifier.fillMaxWidth(), filled = false)
                    NeonButton(stringResource(R.string.action_back_to_songs), onExit, Modifier.fillMaxWidth(), filled = false, color = Neon.TextMuted)
                }
            } else {
                ReadyHint(song.title, stringResource(sheetName(controller.sheet)), controller.demo, colors)
            }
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
                    body = stringResource(
                        when {
                            controller.lives > 1 -> R.string.game_failed_lives
                            controller.lives == 1 -> R.string.game_failed_score
                            else -> R.string.game_failed_health
                        },
                        hud.score,
                    ),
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

/** The lanes, the line and the tiles, redrawn every frame; touches go to the lanes, and a finger may slide between them. */
@Composable
private fun Board(controller: GameController, frameNanos: () -> Long, skin: BoardSkin, effects: Boolean, xray: Boolean, slideLook: SlideLook, modifier: Modifier) {
    val density = LocalDensity.current.density
    val ink = remember(density) { Ink(density) }
    val painter = remember(skin, density) { BoardPainter(skin, density) }
    val colors = skin.colors
    val measurer = rememberTextMeasurer()
    val displayFont = DisplayFont
    // X-ray's badges are bright whatever the design, so their letters stay dark.
    val dark = NeonTones.Background
    val bonusStyle = remember(colors, displayFont) {
        TextStyle(color = colors.perfect, fontFamily = displayFont, fontSize = 30.sp, shadow = Shadow(colors.flash, Offset.Zero, 18f))
    }
    val sectionNames = listOf(
        stringResource(R.string.xray_section_intro),
        stringResource(R.string.xray_section_calm),
        stringResource(R.string.xray_section_groove),
        stringResource(R.string.xray_section_build_up),
        stringResource(R.string.xray_section_drop),
        stringResource(R.string.xray_section_climax),
        stringResource(R.string.xray_section_break),
        stringResource(R.string.xray_section_outro),
    )
    val xrayText = remember(measurer, sectionNames, displayFont, dark) {
        XrayText(
            measurer = measurer,
            sectionNames = sectionNames,
            small = TextStyle(color = Color.White.copy(alpha = 0.75f), fontFamily = displayFont, fontSize = 10.sp),
            letter = TextStyle(color = dark, fontFamily = displayFont, fontSize = 9.sp),
        )
    }
    val description = stringResource(R.string.game_board_description)
    Canvas(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        for (change in event.changes) {
                            val lanes = controller.lanes
                            val position = change.position.x / (size.width.toFloat() / lanes)
                            val lane = position.toInt().coerceIn(0, lanes - 1)
                            val x = change.position.x / size.width
                            val y = change.position.y / size.height
                            if (change.changedToDown()) {
                                val within = position - lane
                                val neighbor = when {
                                    within < controller.session.laneEdge && lane > 0 -> lane - 1
                                    within > 1 - controller.session.laneEdge && lane < lanes - 1 -> lane + 1
                                    else -> -1
                                }
                                controller.press(lane, neighbor, change.id.value, change.uptimeMillis, x, y)
                                change.consume()
                            } else if (change.changedToUp()) {
                                controller.release(change.id.value, change.uptimeMillis)
                                change.consume()
                            } else if (change.pressed && change.positionChanged()) {
                                controller.move(change.id.value, lane, change.uptimeMillis, x, y)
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
                drawBoard(controller, frame, painter, effects, measurer, bonusStyle, slideLook)
                val heard = controller.xray
                if (xray && heard != null) drawXray(controller, heard, ink, xrayText)
            }
        }
    }
}

/** Each point pops the score up by [SCORE_BUMP]; it settles in [SCORE_BUMP_MS]. */
private const val SCORE_BUMP = 0.12f
private const val SCORE_BUMP_MS = 180f

private const val HEART = "♥"

/** Lanes narrower than this (five or six on a phone) get the Start tile's label smaller. */
private val NARROW_LANE = 72.dp
private const val NARROW_TEXT = 0.72f

/** The tile that starts the song, on the line in the first tile's lane. */
@Composable
private fun StartTile(controller: GameController, ready: Boolean, colors: BoardColors) {
    val label = stringResource(R.string.game_start)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val laneWidth = maxWidth / controller.lanes
        val firstMs = controller.session.times.firstOrNull() ?: 0.0
        val tileHeight = maxHeight * (controller.startTileMs * controller.scroll.factorAt(firstMs) / controller.msOnBoard).toFloat()
        val lineY = maxHeight * controller.lineShare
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
            val content = colors.onTile
            if (ready) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(AppIcons.PlayArrow, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
                    // On five or six lanes the tile is narrow: smaller, never broken in two.
                    val style = MaterialTheme.typography.labelLarge.let { if (laneWidth < NARROW_LANE) it.copy(fontSize = it.fontSize * NARROW_TEXT) else it }
                    Text(label.uppercase(), color = content, style = style, maxLines = 1, softWrap = false)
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

/** Pause button (also before the start, to leave), the song's progress, the score and the combo. */
@Composable
private fun Hud(
    controller: GameController,
    hud: GameController.Hud,
    colors: BoardColors,
    onPause: (() -> Unit)?,
    xrayOn: Boolean,
    onXray: (Boolean) -> Unit,
    effects: Boolean,
    pauseAtBottom: Boolean,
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
            } else if (!pauseAtBottom) {
                NeonIconButton(AppIcons.Pause, stringResource(R.string.action_pause), { onPause?.invoke() }, color = colors.text, enabled = onPause != null)
            }
            Spacer(Modifier.width(12.dp))
            NeonProgress(
                progress = {
                    frame()
                    controller.progressAt(controller.drawnMs)
                },
                color = colors.flash,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
        }
        if (controller.usesHealth) HealthBar(hud.health, colors)
        if (!controller.zen) {
            // As in Beat Saber: the combo multiplier, the score, and the rank the game is on its way to (round 11).
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (!controller.demo) MultiplierRing(hud.multiplier, hud.multiplierProgress, colors)
                GlowText(
                    text = hud.score.toString(),
                    style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                    color = colors.text,
                    glow = colors.flash,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .graphicsLayer {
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
                if (!controller.demo) LiveRank(hud.rank, hud.accuracy, colors)
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }
        // "Perfect", "Great"… right under the score, as in Magic Tiles (round 6: it was over the line).
        JudgementText(hud, { frame(); controller.drawnMs }, colors, effects)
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
        val heard = controller.xray
        if (controller.demo && xrayOn && heard != null) {
            XrayHeader(controller, heard, colors)
            XrayLegend(colors)
        }
    }
}

/** X-ray's summary of the song and level: tempo, style and how hard the level is. */
@Composable
private fun XrayHeader(controller: GameController, xray: Xray, colors: BoardColors) {
    val insight = xray.insight
    val rating = xray.rating
    val words = listOfNotNull(
        stringResource(R.string.xray_bpm, controller.bpm.roundToInt()),
        stringResource(R.string.xray_drives).takeIf { insight != null && insight.drive >= STYLE_WORD },
        stringResource(R.string.xray_rings).takeIf { insight != null && insight.sustain >= STYLE_WORD },
        stringResource(R.string.xray_rating, oneDecimal(rating.notesPerSecond), oneDecimal(rating.peakPerSecond)),
    )
    Text(
        text = words.joinToString(" · ").uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = colors.text,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp),
    )
}

private fun oneDecimal(value: Double): String = "%.1f".format(value)

/** X-ray's style words show when the song's drive or sustain is at least this (0 to 1). */
private const val STYLE_WORD = 0.5f

/** What X-ray's colors and letters mean. */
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
    val reasons = listOf(
        TileReason.ATTACK to R.string.xray_reason_attack,
        TileReason.MELODY to R.string.xray_reason_melody,
        TileReason.REPEAT to R.string.xray_reason_repeat,
        TileReason.ANCHOR to R.string.xray_reason_anchor,
        TileReason.FILL to R.string.xray_reason_fill,
        TileReason.BUILD to R.string.xray_reason_build,
    )
    for (half in reasons.chunked(3)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 4.dp),
        ) {
            for ((reason, label) in half) ReasonItem(reason, stringResource(label), colors)
        }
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

/** A tile's reason mark as it shows on the board (its letter on its color), and what it means. */
@Composable
private fun ReasonItem(reason: TileReason, label: String, colors: BoardColors) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(14.dp)
                .background(reasonColor(reason)),
        ) {
            Text(reasonLetter(reason), style = MaterialTheme.typography.labelSmall.copy(fontFamily = DisplayFont), color = NeonTones.Background)
        }
        Spacer(Modifier.width(4.dp))
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
    }
}

/**
 * "Perfect", "Great"… under the score, as flashy as Magic Tiles' (round 11): bold letters filled
 * with a gradient, a bright shine sweeping across a Perfect, a dark outline and a glow; it pops in
 * big, settles with a little bounce, floats up and fades. A miss shakes. Its place is kept, so
 * nothing below moves.
 */
@Composable
private fun JudgementText(hud: GameController.Hud, time: () -> Double, colors: BoardColors, effects: Boolean) {
    val judgement = hud.judgement
    if (judgement == null) {
        Spacer(Modifier.height(JUDGEMENT_HEIGHT))
        return
    }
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
    val partner = LocalNeon.current.partner
    val base = MaterialTheme.typography.headlineMedium.copy(fontFamily = DisplayFont, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.height(JUDGEMENT_HEIGHT)) {
        val layer = Modifier.graphicsLayer {
            val age = (time() - judgedAt).toFloat()
            alpha = (1f - ((age - JUDGEMENT_HOLD_MS) / (JUDGEMENT_SHOW_MS.toFloat() - JUDGEMENT_HOLD_MS)).coerceIn(0f, 1f))
            if (effects) {
                // Pops in at 1.6 times its size and settles with a little bounce, then floats up.
                val settle = (age / JUDGEMENT_POP_MS).coerceIn(0f, 1f)
                val pop = 1f + 0.6f * (1f - settle) * (1f - settle) - 0.08f * sin(settle * PI.toFloat())
                scaleX = pop
                scaleY = pop
                translationY = -density * 10f * (age / JUDGEMENT_SHOW_MS.toFloat()).coerceIn(0f, 1f)
                rotationZ = when (judgement) {
                    Judgement.PERFECT -> -4f * (1f - settle)
                    Judgement.MISS -> 6f * sin(age / 22f) * (1f - (age / 260f).coerceIn(0f, 1f))
                    else -> 0f
                }
            }
        }
        // The outline, under the letters.
        Text(
            text = text,
            style = base.copy(color = Color.Black.copy(alpha = 0.55f), drawStyle = Stroke(width = 8f, join = StrokeJoin.Round)),
            maxLines = 1,
            modifier = layer,
        )
        Text(
            text = text,
            maxLines = 1,
            style = base.copy(
                brush = Brush.verticalGradient(listOf(lerp(color, Color.White, 0.65f), color, lerp(color, partner, 0.45f))),
                shadow = Shadow(color.copy(alpha = 0.9f), Offset.Zero, 24f),
            ),
            modifier = layer.then(
                if (effects && judgement == Judgement.PERFECT) {
                    Modifier.drawWithContent {
                        drawContent()
                        // A shine sweeps across a Perfect.
                        val age = (time() - judgedAt).toFloat()
                        val sweep = (age / JUDGEMENT_SHINE_MS).coerceIn(0f, 1f)
                        if (sweep < 1f) {
                            val x = -size.width * 0.3f + sweep * size.width * 1.6f
                            drawRect(
                                Brush.linearGradient(
                                    0f to Color.Transparent,
                                    0.5f to Color.White.copy(alpha = 0.85f),
                                    1f to Color.Transparent,
                                    start = Offset(x - size.height, 0f),
                                    end = Offset(x + size.height, size.height),
                                ),
                                blendMode = BlendMode.SrcAtop,
                            )
                        }
                    }
                } else {
                    Modifier
                },
            ),
        )
    }
}

/** The combo multiplier in a ring that fills toward the next one (round 11, as in Beat Saber). */
@Composable
private fun MultiplierRing(multiplier: Int, progress: Float, colors: BoardColors) {
    val description = stringResource(R.string.game_multiplier, multiplier)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(46.dp)
            .semantics { contentDescription = description }
            .drawBehind {
                val stroke = 3.dp.toPx()
                val inset = stroke / 2
                drawArc(colors.textMuted.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
                drawArc(colors.flash, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Butt))
            },
    ) {
        Text("×$multiplier", style = MaterialTheme.typography.titleMedium.copy(fontFamily = DisplayFont), color = colors.text)
    }
}

/** The rank the game is on its way to, and the accuracy so far (round 11, as in Beat Saber). */
@Composable
private fun LiveRank(rank: Rank?, accuracy: Double, colors: BoardColors) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 64.dp)) {
        Text(
            text = rank?.label ?: "",
            softWrap = false,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = DisplayFont, fontWeight = FontWeight.Black, shadow = Shadow(rankColor(rank, colors), Offset.Zero, 14f)),
            color = rankColor(rank, colors),
            maxLines = 1,
        )
        Text(
            text = stringResource(R.string.percent_one_decimal, accuracy * 100),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = colors.textMuted,
            maxLines = 1,
        )
    }
}

/** A rank's color: gold at the top, the board's colors in the middle, red at the bottom. */
internal fun rankColor(rank: Rank?, colors: BoardColors): Color = when (rank) {
    Rank.SSS, Rank.SS -> Color(0xFFFFD84D)
    Rank.S -> colors.perfect
    Rank.A -> colors.great
    Rank.B, Rank.C -> colors.good
    Rank.D, Rank.E -> colors.miss
    null -> colors.textMuted
}

/** The health bar (round 11, as in Beat Saber): half full at the start, red when nearly empty. */
@Composable
private fun HealthBar(health: Float, colors: BoardColors) {
    val description = stringResource(R.string.game_health, (health * 100).roundToInt())
    Canvas(
        Modifier
            .fillMaxWidth(0.6f)
            .height(5.dp)
            .semantics { contentDescription = description },
    ) {
        drawRect(colors.textMuted.copy(alpha = 0.25f))
        drawRect(if (health < LOW_HEALTH) colors.miss else colors.text, size = Size(size.width * health.coerceIn(0f, 1f), size.height))
    }
}

/** "3, 2, 1" while the game comes back after a pause (GitHub #13). */
@Composable
private fun Countdown(controller: GameController, colors: BoardColors, frame: () -> Long) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        val left = run { frame(); controller.countdownLeft() }
        if (left > 0) {
            GlowText(
                text = left.toString(),
                style = MaterialTheme.typography.displayLarge.copy(fontFamily = DisplayFont),
                color = colors.text,
                glow = colors.flash,
            )
        }
    }
}

private const val JUDGEMENT_POP_MS = 160f
private const val JUDGEMENT_HOLD_MS = 260f
private const val JUDGEMENT_SHINE_MS = 380f
private const val LOW_HEALTH = 0.25f
@Composable
internal fun Overlay(title: String, body: String?, color: Color = LocalNeon.current.accent, actions: @Composable ColumnScope.() -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            // Touches on the dimmed board stop here (no tile, and no Start tile, underneath gets them).
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        NeonPanel(
            color = color,
            glow = true,
            padding = 24.dp,
            raised = true,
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

