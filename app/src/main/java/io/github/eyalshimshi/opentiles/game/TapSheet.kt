package io.github.eyalshimshi.opentiles.game

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One tap recorded in Tap Studio: when the finger went down (song time in ms, with the timing
 * offset already taken off), in which lane, and how long it stayed down.
 */
@Serializable
data class Tap(val ms: Int, val lane: Int, val holdMs: Int = 0)

/** One recording of a song in Tap Studio, kept exactly as it was tapped. */
@Serializable
data class Take(
    val id: String,
    /** When it was recorded, in ms since 1970. */
    val recordedAt: Long,
    /** The timing offset that was taken off every tap, in ms. */
    val offsetMs: Int,
    /** Song time when the recording stopped, in ms. */
    val endMs: Int,
    /** The recording went on to the end of the song. */
    val complete: Boolean,
    val taps: List<Tap>,
)

/**
 * Turns Tap Studio taps into a level on the song's beat grid that plays like the app's own:
 * - **Rows:** the longest of 1, ½ or ¼ beat that fits the quick passages (all gaps between taps
 *   but the shortest 5%).
 * - **Snapping:** taps move to the nearest 16th of a beat, or third of a beat when they follow
 *   triplets, after taking off how early or late the player tapped overall.
 * - **Doubles:** taps that land together (two thumbs) share a row, at most two tiles to a row.
 * - **Long tiles:** a finger kept down for 1.5 rows or more (and 300 ms) makes a long tile, whole
 *   rows long, cut short where the next tile in its lane starts.
 * - A tap less than a row after the one before joins it as a double when it is nearly together
 *   with it and in another lane; otherwise it is left out, so every tile stays one row tall.
 */
object SheetMaker {

    fun level(taps: List<Tap>, clock: BeatClock): Level {
        val usable = taps
            .filter { it.lane in 0 until LANES && it.ms >= 0 }
            .sortedWith(compareBy<Tap> { it.ms }.thenBy { it.lane })
        if (usable.isEmpty()) return Level(DEFAULT_ROW, emptyList())

        // Taps that land together (two thumbs at once) count as one onset.
        val onsets = ArrayList<Onset>()
        for (tap in usable) {
            val position = clock.beatAt(tap.ms.toDouble())
            val last = onsets.lastOrNull()
            if (last != null && position - last.position <= TOGETHER_BEATS) last.taps.add(tap) else onsets.add(Onset(position, mutableListOf(tap)))
        }
        val positions = DoubleArray(onsets.size) { onsets[it].position }
        val row = rowFor(positions)
        val grid = gridFor(positions)

        // Onsets that snap to the same place share a row.
        val rows = ArrayList<Row>()
        for (onset in onsets) {
            val snapped = round6(roundHalfUp((onset.position - grid.shift) / grid.step) * grid.step)
            val last = rows.lastOrNull()
            val target = if (last != null && abs(last.position - snapped) < EPSILON) last else Row(snapped).also { rows.add(it) }
            for (tap in onset.taps) {
                if (target.taps.size < MAX_PER_ROW && target.taps.none { it.lane == tap.lane }) target.taps.add(tap)
            }
        }

        // Every tile stays one row tall: a tap closer than that to the row before joins it or goes.
        val kept = ArrayList<Row>()
        for (current in rows) {
            val previous = kept.lastOrNull()
            if (previous == null || current.position - previous.position >= row - EPSILON) {
                kept.add(current)
                continue
            }
            val tap = current.taps.first()
            val together = current.position - previous.position <= row / 2 + EPSILON
            if (together && previous.taps.size < MAX_PER_ROW && previous.taps.none { it.lane == tap.lane }) previous.taps.add(tap)
        }

        val tiles = ArrayList<Tile>()
        for ((index, current) in kept.withIndex()) {
            for (tap in current.taps) {
                val hold = if (current.taps.size == 1) holdFor(tap, current, index, kept, row, grid.shift, clock) else 0.0
                tiles.add(Tile(beat = current.position, lane = tap.lane, hold = hold))
            }
        }
        tiles.sortWith(compareBy<Tile> { it.beat }.thenBy { it.lane })
        return Level(row, tiles)
    }

    /** How many beats [tap] is held for: whole rows, at least two, until its lane's next tile. */
    private fun holdFor(tap: Tap, current: Row, index: Int, rows: List<Row>, row: Double, shift: Double, clock: BeatClock): Double {
        if (tap.holdMs < HOLD_MIN_MS) return 0.0
        val end = clock.beatAt((tap.ms + tap.holdMs).toDouble()) - shift
        val held = end - current.position
        if (held < HOLD_MIN_ROWS * row) return 0.0
        var hold = max(2 * row, (held / row).roundToInt() * row)
        for (later in index + 1 until rows.size) {
            if (rows[later].taps.any { it.lane == tap.lane }) {
                val room = rows[later].position - current.position
                hold = min(hold, floor(room / row + EPSILON) * row)
                break
            }
        }
        return if (hold >= 2 * row - EPSILON) round6(hold) else 0.0
    }

    /** The longest row that the quick passages fit in. */
    private fun rowFor(positions: DoubleArray): Double {
        if (positions.size < 2) return DEFAULT_ROW
        val gaps = DoubleArray(positions.size - 1) { positions[it + 1] - positions[it] }
        gaps.sort()
        val quick = gaps[((gaps.size - 1) * QUICK_SHARE).roundToInt()]
        return ROWS.firstOrNull { it <= quick * ROW_SLACK } ?: ROWS.last()
    }

    /**
     * The grid taps snap to, and how far off it the player tapped overall: 16ths, unless thirds
     * of a beat fit clearly better (triplets, swing).
     */
    private fun gridFor(positions: DoubleArray): Grid {
        val straight = fit(positions, QUARTER)
        val triplets = fit(positions, THIRD)
        return if (positions.size >= MIN_TRIPLET_TAPS && triplets.error < TRIPLET_PREFERENCE * straight.error) triplets else straight
    }

    private fun fit(positions: DoubleArray, step: Double): Grid {
        val residuals = DoubleArray(positions.size) { positions[it] - roundHalfUp(positions[it] / step) * step }
        residuals.sort()
        val shift = residuals[residuals.size / 2]
        var error = 0.0
        for (position in positions) {
            val shifted = position - shift
            val off = shifted - roundHalfUp(shifted / step) * step
            error += off * off
        }
        return Grid(step, shift, error)
    }

    private class Onset(val position: Double, val taps: MutableList<Tap>)

    private class Row(val position: Double) {
        val taps = ArrayList<Tap>(MAX_PER_ROW)
    }

    private class Grid(val step: Double, val shift: Double, val error: Double)

    private fun round6(value: Double): Double = roundHalfUp(value * 1_000_000.0) / 1_000_000.0

    /** Row lengths to choose from, in beats, longest first. */
    private val ROWS = doubleArrayOf(1.0, 0.5, 0.25)
    private const val DEFAULT_ROW = 0.5
    /** Share of the gaps between taps that may be shorter than a row. */
    private const val QUICK_SHARE = 0.05
    private const val ROW_SLACK = 1.15
    /** Taps this close (in beats) were meant together. */
    private const val TOGETHER_BEATS = 0.12
    private const val MAX_PER_ROW = 2
    private const val QUARTER = 0.25
    private const val THIRD = 1.0 / 3.0
    private const val MIN_TRIPLET_TAPS = 16
    private const val TRIPLET_PREFERENCE = 0.6
    private const val HOLD_MIN_MS = 300
    private const val HOLD_MIN_ROWS = 1.5
    private const val EPSILON = 1e-6
}
