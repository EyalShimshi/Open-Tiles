package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.DesignIds
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.board.LongTileState
import io.github.eyalshimshi.opentiles.ui.board.StrikeKind
import io.github.eyalshimshi.opentiles.ui.components.ChoiceRow
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChip
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SectionTitle
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.Design
import io.github.eyalshimshi.opentiles.ui.theme.DesignFamily
import io.github.eyalshimshi.opentiles.ui.theme.DesignTheme
import io.github.eyalshimshi.opentiles.ui.theme.Designs
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.LocalEffects
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Settings → Design: every design as a card with a live preview (a small board playing itself, the
 * design's title font, a button and a chip in its shapes), grouped by family. A tap applies it at
 * once; the current one is marked, with its options above.
 */
@Composable
fun DesignScreen(settings: AppSettings, onBack: () -> Unit, onDesign: (String) -> Unit, onNeonColor: (NeonColor) -> Unit) {
    BackHandler(onBack = onBack)
    val designs = remember(settings.neonColor) { Designs.all(settings.neonColor) }
    val current = LocalDesign.current
    val effects = LocalEffects.current
    // One clock for every preview: each board redraws from it, nothing recomposes.
    val clock = remember { mutableLongStateOf(STILL_MS) }
    LaunchedEffect(effects) {
        if (!effects) {
            clock.longValue = STILL_MS
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { nanos -> clock.longValue = (nanos - start) / 1_000_000 }
        }
    }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.design_title), onBack)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "current", span = { GridItemSpan(maxLineSpan) }) {
                CurrentDesign(current, settings.neonColor, onDesign, onNeonColor)
            }
            for (family in DesignFamily.entries) {
                val members = designs.filter { it.family == family }
                if (members.isEmpty()) continue
                item(key = "family-${family.name}", span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle(stringResource(family.label))
                }
                items(members, key = { it.id }) { design ->
                    DesignCard(design, design.id == current.id, { clock.longValue }) { onDesign(design.id) }
                }
            }
            item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

/** The design in use: its name and line, and its options (the neon color, and the board for Neon's three). */
@Composable
private fun CurrentDesign(design: Design, neonColor: NeonColor, onDesign: (String) -> Unit, onNeonColor: (NeonColor) -> Unit) {
    Column {
        Text(
            text = stringResource(R.string.design_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = Neon.TextMuted,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        NeonPanel(Modifier.fillMaxWidth(), padding = 0.dp) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.design_now, stringResource(design.name)).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalDesign.current.palette.accent,
                )
                Spacer(Modifier.height(4.dp))
                Text(stringResource(design.summary), style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
            }
            if (design.neonColors) {
                RowDivider()
                ColorRow(neonColor, onNeonColor)
                RowDivider()
                ChoiceRow(
                    title = stringResource(R.string.settings_board),
                    summary = null,
                    options = listOf(
                        stringResource(R.string.board_neon),
                        stringResource(R.string.board_classic),
                        stringResource(R.string.board_song),
                    ),
                    selected = DesignIds.BOARDS.indexOf(design.id).coerceAtLeast(0),
                    onSelect = { onDesign(DesignIds.BOARDS[it]) },
                )
            }
        }
    }
}

/** The neon color swatches: sharp squares, the chosen one glowing. */
@Composable
private fun ColorRow(selected: NeonColor, onSelect: (NeonColor) -> Unit) {
    Column(Modifier.padding(vertical = 16.dp)) {
        Text(
            text = stringResource(R.string.settings_neon_color),
            style = MaterialTheme.typography.bodyLarge,
            color = Neon.Text,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            NeonColor.entries.forEachIndexed { index, color ->
                val tint = Color(color.argb)
                val chosen = color == selected
                val label = stringResource(R.string.color_option, index + 1)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .neonGlow(if (chosen) tint else Color.Transparent)
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) Neon.Text else tint.copy(alpha = 0.6f))
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(color) })
                        .semantics { contentDescription = label }
                        .padding(if (chosen) 6.dp else 4.dp)
                        .background(tint),
                )
            }
        }
    }
}

/** One design, drawn in itself: a playing board, its name in its title font, a button and a chip. */
@Composable
private fun DesignCard(design: Design, selected: Boolean, clock: () -> Long, onClick: () -> Unit) {
    val name = stringResource(design.name)
    val description = stringResource(R.string.design_card, name, stringResource(design.family.label))
    DesignTheme(design) {
        val palette = design.palette
        val shape = NeonShapes.Panel
        Column(
            Modifier
                .fillMaxWidth()
                .neonGlow(if (selected) palette.accent else Color.Transparent, shape, 0.8f)
                .clip(shape)
                .background(palette.background)
                .border(if (selected) 3.dp else 1.dp, if (selected) palette.accent else palette.textMuted.copy(alpha = 0.4f), shape)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = description },
        ) {
            Box(Modifier.clearAndSetSemantics {}) {
                PreviewBoard(
                    design,
                    clock,
                    Modifier
                        .fillMaxWidth()
                        .height(136.dp),
                )
                if (selected) {
                    NeonChip(
                        text = stringResource(R.string.design_in_use),
                        selected = true,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                }
            }
            Column(
                Modifier
                    .clearAndSetSemantics {}
                    .background(palette.surface)
                    .padding(10.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NeonButton(
                        text = stringResource(R.string.action_play),
                        onClick = onClick,
                        compact = true,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    NeonChip(stringResource(R.string.difficulty_hard), selected = false, color = palette.partner)
                }
            }
        }
    }
}

/** A small board of [design] playing itself on [clock]: tiles falling, hits, a long tile held. */
@Composable
private fun PreviewBoard(design: Design, clock: () -> Long, modifier: Modifier) {
    val density = LocalDensity.current.density
    val effects = LocalEffects.current
    val skin = remember(design) { design.board.forSong(PREVIEW_ARTWORK, design.neon) }
    val painter = remember(skin, density) { BoardPainter(skin, density) }
    Canvas(modifier) {
        clipRect { previewBoard(painter, clock(), effects) }
    }
}

private fun DrawScope.previewBoard(painter: BoardPainter, timeMs: Long, effects: Boolean) {
    val laneWidth = size.width / LANES
    val rowPx = size.height / PREVIEW_ROWS
    val lineY = size.height * LINE
    val looped = timeMs % LOOP_MS
    val position = looped / ROW_MS.toDouble()
    val gap = painter.gap
    fun yOf(row: Double): Float = lineY - ((row - position) * rowPx).toFloat()
    with(painter) {
        drawBackground(timeMs.toDouble(), (position * rowPx).toFloat(), lineY, rowPx)
        val firstRow = floor(position - (size.height - lineY) / rowPx).toInt() - 2
        val lastRow = ceil(position + lineY / rowPx).toInt()
        if (effects) {
            for (row in firstRow..lastRow) {
                val age = ((position - row) * ROW_MS).toFloat()
                if (age >= 0f && age < 200f) drawBeam(laneOf(row), laneWidth, lineY - rowPx * 0.4f, age, judgementOf(row))
            }
        }
        for (row in firstRow..lastRow) drawBeatLine(yOf(row.toDouble()), Math.floorMod(row, 4) == 0)
        drawLaneLines(laneWidth)
        // The line, faint and behind the tiles, as in the game.
        val since = (position - floor(position)).toFloat()
        drawHitLine(lineY, if (effects) (1f - since / 0.3f).coerceAtLeast(0f) * (if (Math.floorMod(floor(position).toInt(), 4) == 0) 1f else 0.6f) else 0f)
        for (row in firstRow..lastRow) {
            val lane = laneOf(row)
            val length = lengthOf(row)
            if (length == 0) continue
            val left = lane * laneWidth + gap
            val width = laneWidth - 2 * gap
            val bottom = yOf(row.toDouble()) - gap
            // A long tile shows half a row longer, so the lit front meets its end as it ends (as in the game).
            val top = yOf((row + length).toDouble()) + gap - (if (length > 1) rowPx * 0.5f else 0f)
            val hit = position >= row
            if (length > 1) {
                val state = when {
                    !hit -> LongTileState.WAITING
                    position < row + length -> LongTileState.HOLDING
                    else -> LongTileState.DONE
                }
                drawLongTile(lane, left, top, bottom, width, yOf(row + 1.0), lineY, rowPx, state, effects, row)
            } else if (hit) {
                drawHitTile(lane, left, top, width, bottom - top, ((position - row) * ROW_MS).toFloat(), effects, row)
            } else {
                drawTile(lane, left, top, width, bottom - top, row)
            }
        }
        if (effects) previewStrikes(painter, position, firstRow, lastRow, laneWidth, rowPx, lineY)
        drawOverlay()
    }
}

/** The preview's touch effects: hits, held long tiles and their ends. */
private fun DrawScope.previewStrikes(painter: BoardPainter, position: Double, firstRow: Int, lastRow: Int, laneWidth: Float, rowPx: Float, lineY: Float) {
    val gap = painter.gap
    with(painter) {
        var particles = BoardPainter.MAX_PARTICLES
        for (row in lastRow downTo firstRow) {
            val length = lengthOf(row)
            if (length == 0) continue
            val lane = laneOf(row)
            val centerX = (lane + 0.5f) * laneWidth
            val age = ((position - row) * ROW_MS).toFloat()
            if (age >= 0f && age < strikeLife(if (length > 1) StrikeKind.HOLD else StrikeKind.TAP)) {
                val used = drawStrike(
                    kind = if (length > 1) StrikeKind.HOLD else StrikeKind.TAP,
                    judgement = judgementOf(row),
                    ageMs = age,
                    lane = lane,
                    left = lane * laneWidth + gap,
                    top = lineY - rowPx + gap,
                    right = (lane + 1) * laneWidth - gap,
                    bottom = lineY - gap,
                    fingerX = centerX + laneWidth * 0.12f,
                    fingerY = lineY - rowPx * 0.4f,
                    laneWidth = laneWidth,
                    seed = row,
                    particles = particles >= strikeParticles,
                )
                particles -= used
            }
            if (length > 1) {
                val held = position - row
                if (held >= 0 && held < length) {
                    for (spark in 0 until 3) {
                        val progress = ((held * 3 + spark / 3.0) % 1.0).toFloat()
                        val x = centerX + (spark - 1) * laneWidth * 0.18f * (0.3f + 0.7f * progress)
                        drawHoldSpark(x, lineY - laneWidth * 0.8f * progress, gap * 2.5f * (1f - 0.5f * progress), 1f - progress, spark)
                    }
                    drawHoldContact(centerX, lineY, laneWidth, (held - floor(held)).toFloat())
                }
                val endAge = ((position - row - length) * ROW_MS).toFloat()
                if (endAge >= 0f && endAge < strikeLife(StrikeKind.END)) {
                    particles -= drawStrike(
                        kind = StrikeKind.END,
                        judgement = Judgement.PERFECT,
                        ageMs = endAge,
                        lane = lane,
                        left = 0f,
                        top = 0f,
                        right = 0f,
                        bottom = 0f,
                        fingerX = centerX,
                        fingerY = lineY,
                        laneWidth = laneWidth,
                        seed = row + 1000,
                        particles = particles >= strikeParticles,
                    )
                }
            }
        }
    }
}

/** The preview's tune: a lane for each row, every eighth tile a long one two rows tall (0: the row it covers). */
private fun laneOf(row: Int): Int = PATTERN[Math.floorMod(row, PATTERN.size)]

private fun lengthOf(row: Int): Int = when {
    Math.floorMod(row, 8) == 5 -> 2
    Math.floorMod(row, 8) == 6 && laneOf(row) == laneOf(row - 1) -> 0
    else -> 1
}

private fun judgementOf(row: Int): Judgement = if (Math.floorMod(row, 3) == 2) Judgement.GREAT else Judgement.PERFECT

private val PATTERN = intArrayOf(0, 2, 1, 3, 2, 0, 3, 1, 0, 3, 1, 2, 3, 0, 2, 1)
private const val ROW_MS = 520L
private const val LOOP_MS = ROW_MS * 16
private const val PREVIEW_ROWS = 3.2f
private const val LINE = 0.75f

/** With effects off, the previews stand still at this moment. */
private const val STILL_MS = 1300L

/** The artwork color the Album art preview shows. */
private const val PREVIEW_ARTWORK = 0xFFFF7A1A.toInt()
