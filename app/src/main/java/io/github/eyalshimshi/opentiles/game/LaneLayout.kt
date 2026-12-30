package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.random.Random

/** The most lanes a board can have (Six lanes). */
const val MAX_LANES = 6

/**
 * Makes a level as [modifiers] want it (round 11): long tiles, slides or doubles turned into plain
 * tiles, and the lanes laid out again for two (One hand), five or six lanes, or mixed (Random).
 *
 * Lanes are laid out bar by bar so the tune's ups and downs stay: on six lanes, each bar puts the
 * two halves of the four lanes on two of three pairs of lanes; on five, the four lanes sit on the
 * left or the right four; one hand keeps each tile's side within its half. Slides stay where the
 * long tile and its slide tile still sit side by side in a pair of lanes (0-1, 2-3, 4-5), and
 * become tap tiles elsewhere. No tile ever overlaps another in its lane, and back-to-back tiles
 * keep different lanes where they had them (but on two lanes, where repeats are natural).
 *
 * [seed] makes the layout the same in every game of the song; Random uses a new [playSeed] each game.
 */
object LaneLayout {

    fun arrange(level: Level, modifiers: Modifiers, beatsPerBar: Int, downbeat: Int, seed: Long, playSeed: Long): Level {
        val lanes = modifiers.lanes
        val noLong = Modifier.NO_LONG in modifiers
        val noSlides = Modifier.NO_SLIDES in modifiers
        val noDoubles = Modifier.NO_DOUBLES in modifiers || lanes == 2
        val random = Modifier.RANDOM in modifiers
        if (!noLong && !noSlides && !noDoubles && !random && lanes == LANES) return level

        var tiles = level.tiles.map { tile ->
            Tile(tile.beat, tile.lane.coerceIn(0, LANES - 1), if (noLong) 0.0 else tile.hold, tile.slide && !noSlides)
        }
        if (noDoubles) tiles = singles(tiles)
        val bars = max(1, beatsPerBar)
        fun barOf(beat: Double): Int = floor((beat - downbeat) / bars).toInt()
        val layout = Random(if (random) playSeed else seed)
        val mixes = HashMap<Int, IntArray>()
        val places = HashMap<Int, IntArray>()
        fun mix(bar: Int): IntArray = mixes.getOrPut(bar) { pairPermutation(layout) }
        fun place(bar: Int): IntArray = places.getOrPut(bar) { placement(lanes, layout) }

        val arranged = ArrayList<Tile>(tiles.size)
        val busyUntil = DoubleArray(MAX_LANES) { Double.NEGATIVE_INFINITY }
        var previousRow = IntArray(0)
        var previousOriginal = IntArray(0)
        var row = 0
        while (row < tiles.size) {
            var end = row
            while (end + 1 < tiles.size && tiles[end + 1].beat - tiles[row].beat < SAME_BEAT) end++
            val bar = barOf(tiles[row].beat)
            val rowLanes = IntArray(end - row + 1)
            val originals = IntArray(end - row + 1)
            for (k in row..end) {
                val tile = tiles[k]
                originals[k - row] = tile.lane
                val mixed = if (random) mix(bar)[tile.lane] else tile.lane
                var lane = place(bar)[mixed]
                // Back to back in the same lane only where it was so (or on two lanes).
                if (lanes > 2 && lane in previousRow && tile.lane !in previousOriginal) lane = nearbyFree(lane, lanes, rowLanes, k - row, previousRow)
                // Never on top of a tile still in its lane (a long tile, or one just placed).
                if (tile.beat < busyUntil[lane] - SAME_BEAT || lane in rowLanes.copyOf(k - row)) {
                    lane = (0 until lanes).firstOrNull { tile.beat >= busyUntil[it] - SAME_BEAT && it !in rowLanes.copyOf(k - row) } ?: -1
                }
                rowLanes[k - row] = lane
                if (lane < 0) continue
                busyUntil[lane] = tile.beat + max(level.tileBeats, tile.hold)
                arranged.add(Tile(tile.beat, lane, tile.hold, tile.slide))
            }
            previousRow = rowLanes.filter { it >= 0 }.toIntArray()
            previousOriginal = originals
            row = end + 1
        }
        return Level(level.tileBeats, keepSlides(arranged, lanes), level.speeds)
    }

    /** One tile per row: a long tile if the row has one, else its first. */
    private fun singles(tiles: List<Tile>): List<Tile> {
        val kept = ArrayList<Tile>(tiles.size)
        var row = 0
        while (row < tiles.size) {
            var end = row
            while (end + 1 < tiles.size && tiles[end + 1].beat - tiles[row].beat < SAME_BEAT) end++
            kept.add((row..end).map { tiles[it] }.firstOrNull { it.isHold } ?: tiles[row])
            row = end + 1
        }
        return kept
    }

    /** A mix of the four lanes that keeps the pairs 0-1 and 2-3 together (so slides stay slides). */
    private fun pairPermutation(random: Random): IntArray {
        val swap = random.nextBoolean()
        val flips = booleanArrayOf(random.nextBoolean(), random.nextBoolean())
        return IntArray(LANES) { lane ->
            val pair = lane / 2
            val side = lane % 2
            val newPair = if (swap) 1 - pair else pair
            2 * newPair + (if (flips[pair]) 1 - side else side)
        }
    }

    /** Where each of the four lanes goes on a board of [lanes] lanes, in one bar. */
    private fun placement(lanes: Int, random: Random): IntArray = when (lanes) {
        2 -> IntArray(LANES) { it % 2 }
        5 -> {
            val shift = random.nextInt(2)
            IntArray(LANES) { it + shift }
        }
        6 -> {
            val pairs = SIX_LANE_PAIRS[random.nextInt(SIX_LANE_PAIRS.size)]
            IntArray(LANES) { 2 * pairs[it / 2] + it % 2 }
        }
        else -> IntArray(LANES) { it }
    }

    /** The lane nearest [lane] that is neither in the previous row nor taken in this one. */
    private fun nearbyFree(lane: Int, lanes: Int, row: IntArray, placed: Int, previous: IntArray): Int {
        val taken = row.copyOf(placed)
        for (distance in 1 until lanes) {
            for (candidate in intArrayOf(lane xor 1, lane - distance, lane + distance)) {
                if (candidate in 0 until lanes && candidate !in previous && candidate !in taken) return candidate
            }
        }
        return lane
    }

    /** Slide tiles stay slides only where a long tile ends where they start, in the lane beside them in its pair. */
    private fun keepSlides(tiles: List<Tile>, lanes: Int): List<Tile> = tiles.map { tile ->
        if (!tile.slide) return@map tile
        val partner = tile.lane xor 1
        val joined = partner < lanes && tiles.any { it.isHold && it.lane == partner && abs(it.endBeat - tile.beat) < SAME_BEAT }
        if (joined) tile else tile.copy(slide = false)
    }

    /** Pairs of lanes (0-1, 2-3, 4-5) the two halves of the four lanes can go to on six lanes, in order. */
    private val SIX_LANE_PAIRS = arrayOf(intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(1, 2))

    private const val SAME_BEAT = 1e-6
}
