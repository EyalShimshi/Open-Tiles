package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import io.github.eyalshimshi.opentiles.analysis.Section
import io.github.eyalshimshi.opentiles.analysis.TileReason
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.lowerBound
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.Xray
import kotlin.math.ceil
import kotlin.math.floor

// X-ray's colors are its own (a legend explains them), the same on every board.
internal val XRAY_LOW = Color(0xFFFF8A1F)
internal val XRAY_MID = Color(0xFFFFE14D)
internal val XRAY_HIGH = Color(0xFFB6FF1A)
internal val XRAY_MELODY = Color.White
private val XRAY_BEAT = Color.White.copy(alpha = 0.12f)
private val XRAY_BAR = Color.White.copy(alpha = 0.4f)
private val XRAY_METER = Color.White

/** The letter that marks a tile placed for [reason]. */
internal fun reasonLetter(reason: TileReason): String = when (reason) {
    TileReason.ATTACK -> "A"
    TileReason.MELODY -> "M"
    TileReason.REPEAT -> "R"
    TileReason.ANCHOR -> "N"
    TileReason.FILL -> "F"
    TileReason.BUILD -> "B"
}

internal fun reasonColor(reason: TileReason): Color = when (reason) {
    TileReason.ATTACK -> Color(0xFFFF8A1F)
    TileReason.MELODY -> Color.White
    TileReason.REPEAT -> Color(0xFF00F0FF)
    TileReason.ANCHOR -> Color(0xFFA36BFF)
    TileReason.FILL -> Color(0xFF8A8AA0)
    TileReason.BUILD -> Color(0xFFB6FF1A)
}

internal fun sectionColor(role: Section.Role): Color = when (role) {
    Section.Role.INTRO -> Color(0xFF6F86A8)
    Section.Role.CALM -> Color(0xFF2EC4B6)
    Section.Role.GROOVE -> Color(0xFF3D8BFF)
    Section.Role.BUILD_UP -> Color(0xFFFFB31F)
    Section.Role.DROP -> Color(0xFFFF2E63)
    Section.Role.CLIMAX -> Color(0xFFFFE14D)
    Section.Role.BREAK -> Color(0xFFA36BFF)
    Section.Role.OUTRO -> Color(0xFF8A8AA0)
}

/** X-ray's words, measured once: the parts' names (by [Section.Role] ordinal) and the reasons' letters. */
internal class XrayText(val measurer: TextMeasurer, sectionNames: List<String>, val small: TextStyle, letter: TextStyle) {
    val sections: Array<TextLayoutResult> = Array(Section.Role.entries.size) { role ->
        measurer.measure(sectionNames[role].uppercase(), style = small.copy(color = sectionColor(Section.Role.entries[role])))
    }
    val letters: Array<TextLayoutResult> = Array(TileReason.entries.size) { reason ->
        measurer.measure(reasonLetter(TileReason.entries[reason]), style = letter)
    }
}

/**
 * X-ray: what the analysis heard and what the tile maker made of it, scrolling with the tiles.
 * - Beat lines, and brighter bar lines with every fourth bar numbered on the left.
 * - Attacks: bars from the left edge, as long as they are strong (orange for kick drums and bass,
 *   yellow for snares, voices and most instruments, lime for hi-hats and cymbals).
 * - Melody notes: white squares across the board by pitch (low on the left, high on the right),
 *   joined into the tune's contour.
 * - The song's parts: a band on the right edge in each part's color, named where it starts;
 *   beside it, a meter of how intense each bar is.
 * - Why each tile is there: a letter in its corner (A attack, M melody, R repeat, N anchor,
 *   F fill, B build-up).
 */
internal fun DrawScope.drawXray(controller: GameController, xray: Xray, ink: Ink, text: XrayText) {
    val width = size.width
    val height = size.height
    val lineY = height * GameController.LINE_POSITION
    val pxPerMs = (height / controller.msOnBoard).toFloat()
    val clock = controller.clock
    val scroll = controller.scroll
    val boardPosition = controller.boardPosition
    fun yAt(timeMs: Double): Float = lineY - ((scroll.position(timeMs) - boardPosition) * pxPerMs).toFloat()
    val fromMs = controller.bottomMs
    val toMs = controller.topMs
    val fromBeat = clock.beatAt(fromMs)
    val toBeat = clock.beatAt(toMs)

    var beat = ceil(fromBeat).toInt()
    val lastBeat = floor(toBeat).toInt()
    while (beat <= lastBeat) {
        val y = yAt(clock.timeOf(beat.toDouble()))
        val sinceDownbeat = beat - controller.downbeat
        if (Math.floorMod(sinceDownbeat, controller.beatsPerBar) == 0) {
            drawLine(XRAY_BAR, Offset(0f, y), Offset(width, y), strokeWidth = ink.thin * 1.5f)
            val bar = Math.floorDiv(sinceDownbeat, controller.beatsPerBar) + 1
            if (bar >= 1 && (bar - 1) % BAR_NUMBER_EVERY == 0) {
                val number = text.measurer.measure(bar.toString(), style = text.small)
                drawText(number, topLeft = Offset(ink.edge * 2, y - number.size.height - ink.thin))
            }
        } else {
            drawLine(XRAY_BEAT, Offset(0f, y), Offset(width, y), strokeWidth = ink.thin)
        }
        beat++
    }

    val insight = xray.insight
    if (insight != null) {
        val band = ink.edge * SECTION_BAND
        val sections = insight.sections
        for (index in sections.indices) {
            val section = sections[index]
            if (section.endBeat < fromBeat || section.startBeat > toBeat) continue
            val top = yAt(clock.timeOf(section.endBeat))
            val bottom = yAt(clock.timeOf(section.startBeat))
            val color = sectionColor(section.role)
            drawRect(color, Offset(width - band, top), Size(band, bottom - top), alpha = 0.85f)
            if (section.startBeat >= fromBeat) {
                // Where the part starts: a mark at the edge, and its name.
                drawLine(color, Offset(width - band * 4, bottom), Offset(width, bottom), strokeWidth = ink.edge)
                val name = text.sections[section.role.ordinal]
                drawText(name, topLeft = Offset(width - band * 1.5f - name.size.width, bottom - name.size.height - ink.edge))
            }
        }
        val meter = ink.edge * INTENSITY_WIDTH
        val bars = insight.bars
        for (index in bars.indices) {
            val bar = bars[index]
            if (bar.intensity < 0f || bar.endBeat < fromBeat || bar.startBeat > toBeat) continue
            val top = yAt(clock.timeOf(bar.endBeat)) + ink.gap
            val bottom = yAt(clock.timeOf(bar.startBeat)) - ink.gap
            val length = meter * bar.intensity.coerceIn(0f, 1f)
            val color = if (bar.section in sections.indices) sectionColor(sections[bar.section].role) else XRAY_METER
            if (bottom > top) drawRect(color, Offset(width - band - ink.edge - length, top), Size(length, bottom - top), alpha = 0.55f)
        }
    }

    var attack = lowerBound(xray.attackMs, fromMs)
    while (attack < xray.attackMs.size && xray.attackMs[attack] <= toMs) {
        val color = when (xray.attackBand[attack]) {
            Xray.LOW -> XRAY_LOW
            Xray.HIGH -> XRAY_HIGH
            else -> XRAY_MID
        }
        val y = yAt(xray.attackMs[attack])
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
        val y = yAt(xray.noteMs[note])
        if (!lastX.isNaN() && xray.noteMs[note] - lastMs < XRAY_JOIN_MS) {
            drawLine(XRAY_MELODY, Offset(lastX, lastY), Offset(x, y), strokeWidth = ink.thin * 1.5f, alpha = 0.45f)
        }
        val side = ink.particle * (0.8f + 0.8f * xray.noteStrength[note].coerceAtMost(1f))
        drawRect(XRAY_MELODY, Offset(x - side / 2, y - side / 2), Size(side, side))
        lastX = x
        lastY = y
        lastMs = xray.noteMs[note]
        note++
    }

    // Why each tile still to come is there: a letter in its lower corner.
    val session = controller.session
    val tiles = controller.tiles
    val laneWidth = width / LANES
    val side = ink.edge * BADGE
    var index = controller.firstVisible(fromMs)
    while (index < tiles.size && session.times[index] <= toMs) {
        val reason = xray.tileReason[index].toInt()
        if (reason >= 0 && session.judgementOf(index) == null) {
            val x = tiles[index].lane * laneWidth + ink.gap * 2
            val y = yAt(session.times[index]) - ink.gap * 3 - side
            drawRect(reasonColor(TileReason.entries[reason]), Offset(x, y), Size(side, side))
            val letter = text.letters[reason]
            drawText(letter, topLeft = Offset(x + (side - letter.size.width) / 2, y + (side - letter.size.height) / 2))
        }
        index++
    }
}

/** The longest attack bar, as a share of the board's width. */
private const val XRAY_ATTACK_WIDTH = 0.22f
/** Melody notes from A2 (left) to C6 (right). */
private const val XRAY_LOW_PITCH = 45f
private const val XRAY_HIGH_PITCH = 84f
/** Notes closer than this are joined into a contour. */
private const val XRAY_JOIN_MS = 600.0
/** Every this many bars is numbered. */
private const val BAR_NUMBER_EVERY = 4
/** The parts' band, the intensity meter and the reason badges, in [Ink.edge]s (2 dp). */
private const val SECTION_BAND = 3f
private const val INTENSITY_WIDTH = 7f
private const val BADGE = 7f
