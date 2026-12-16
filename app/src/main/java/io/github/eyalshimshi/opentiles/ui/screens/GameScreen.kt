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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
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
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.GameController.Phase
import io.github.eyalshimshi.opentiles.play.Xray
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.NeonProgress
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.BoardSkin
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import io.github.eyalshimshi.opentiles.ui.theme.BoardColors
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonTones
import kotlin.math.max
import kotlin.math.roundToInt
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
            phase == Phase.PLAYING && !controller.demo -> controller.pause()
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
            phase == Phase.PLAYING -> controller::pause
            waiting -> { { menu = true } }
            else -> null
        }
        Hud(controller, hud, colors, onPause, settings.xray, onXray, settings.effects) { frameNanos }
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
                            val position = change.position.x / (size.width.toFloat() / LANES)
                            val lane = position.toInt().coerceIn(0, LANES - 1)
                            val x = change.position.x / size.width
                            val y = change.position.y / size.height
                            if (change.changedToDown()) {
                                val within = position - lane
                                val neighbor = when {
                                    within < controller.session.laneEdge && lane > 0 -> lane - 1
                                    within > 1 - controller.session.laneEdge && lane < LANES - 1 -> lane + 1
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

/** The tile that starts the song, on the line in the first tile's lane. */
@Composable
private fun StartTile(controller: GameController, ready: Boolean, colors: BoardColors) {
    val label = stringResource(R.string.game_start)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val laneWidth = maxWidth / LANES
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
                NeonIconButton(AppIcons.Pause, stringResource(R.string.action_pause), { onPause?.invoke() }, color = colors.text, enabled = onPause != null)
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
        stringResource(R.string.xray_rating, oneDecimal(rating.stars), oneDecimal(rating.notesPerSecond), oneDecimal(rating.peakPerSecond)),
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

/** "Perfect", "Great"… under the score, popping in and fading out; its place is kept, so nothing below moves. */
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
    Box(contentAlignment = Alignment.Center, modifier = Modifier.height(JUDGEMENT_HEIGHT)) {
        GlowText(
            text = text,
            color = color,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            modifier = Modifier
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
            .background(Color.Black.copy(alpha = 0.6f))
            // Touches on the dimmed board stop here (no tile, and no Start tile, underneath gets them).
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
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

