package io.github.eyalshimshi.opentiles.game

import kotlin.math.max
import kotlin.math.min

/**
 * How hard a level plays, the same way for every song (SPEC-04 §7.7): the tile maker normalizes
 * each level to it, and the song dialog and X-ray show it.
 *
 * Effort counts a row as 1, a double as [DOUBLE_EFFORT] (two fingers at once), a long tile and a
 * slide as 1 (holding is easy, the press counts). [notesPerSecond] is effort per second over the
 * playing time: from the first tile to the last, less any wait of more than [PAUSE_SECONDS]
 * without tiles. [peakPerSecond] is the effort of the busiest [PEAK_SECONDS] seconds.
 */
class LevelRating(
    val notesPerSecond: Double,
    val peakPerSecond: Double,
    /** 0 to 5, in halves: from [notesPerSecond] and, a little, [peakPerSecond]. */
    val stars: Double,
    /** Rows with a tile (a double counts once). */
    val rows: Int,
)

/** The rating of [level], on the song's [beats] (ms). */
fun rate(level: Level, beats: List<Int>): LevelRating {
    if (level.tiles.isEmpty()) return LevelRating(0.0, 0.0, 0.0, 0)
    val clock = BeatClock(beats)
    val times = ArrayList<Double>()
    val efforts = ArrayList<Double>()
    var i = 0
    val tiles = level.tiles
    while (i < tiles.size) {
        var j = i
        while (j + 1 < tiles.size && tiles[j + 1].beat - tiles[i].beat < 1e-6) j++
        times.add(clock.timeOf(tiles[i].beat) / 1000.0)
        efforts.add(if (j > i) DOUBLE_EFFORT else 1.0)
        i = j + 1
    }
    var playing = 0.0
    for (k in 1 until times.size) {
        val gap = times[k] - times[k - 1]
        playing += if (gap > PAUSE_SECONDS) min(gap, PAUSE_COUNTED) else gap
    }
    playing = max(playing, 1.0)
    val total = efforts.sum()
    val mean = total / playing
    var peak = 0.0
    var start = 0
    var inWindow = 0.0
    for (k in times.indices) {
        inWindow += efforts[k]
        while (times[k] - times[start] >= PEAK_SECONDS) {
            inWindow -= efforts[start]
            start++
        }
        peak = max(peak, inWindow)
    }
    val peakPerSecond = if (times.last() - times.first() < PEAK_SECONDS) total / max(1.0, times.last() - times.first()) else peak / PEAK_SECONDS
    return LevelRating(mean, peakPerSecond, stars(mean, peakPerSecond), times.size)
}

/** Stars from effort per second: 1 at 0.8, 2 at 1.5, 3 at 2.3, 4 at 3.2, 5 at 4.2 (and a busy peak adds up to half a star). */
internal fun stars(mean: Double, peak: Double): Double {
    val steps = doubleArrayOf(0.0, 0.8, 1.5, 2.3, 3.2, 4.2)
    var value = 5.0
    for (s in 1 until steps.size) {
        if (mean < steps[s]) {
            value = (s - 1) + (mean - steps[s - 1]) / (steps[s] - steps[s - 1])
            break
        }
    }
    val burst = ((peak / max(mean, 0.1)) - 1.6).coerceIn(0.0, 1.0) * 0.5
    return (roundHalfUp((value + burst).coerceIn(0.0, 5.0) * 2) / 2.0)
}

/** A double takes two fingers: it counts as this many rows. */
const val DOUBLE_EFFORT = 1.5

/** The busiest stretch [LevelRating.peakPerSecond] looks at. */
const val PEAK_SECONDS = 4.0

/** A wait longer than this between tiles counts as a pause, of which [PAUSE_COUNTED] seconds count as playing. */
private const val PAUSE_SECONDS = 4.0
private const val PAUSE_COUNTED = 1.0

/** What a level holds, for the song panel's difficulty tabs (round 11, as in Beat Saber). */
class LevelFacts(
    /** Tiles (a double counts two). */
    val tiles: Int,
    /** Tiles a second while playing ([LevelRating.notesPerSecond]). */
    val perSecond: Double,
    val holds: Int,
    val slides: Int,
    /** Rows of two tiles. */
    val doubles: Int,
)

/** The facts of [level], on the song's [beats] (ms). */
fun factsOf(level: Level, beats: List<Int>): LevelFacts {
    val tiles = level.tiles
    var doubles = 0
    var i = 0
    while (i < tiles.size) {
        var j = i
        while (j + 1 < tiles.size && tiles[j + 1].beat - tiles[i].beat < 1e-6) j++
        if (j > i) doubles++
        i = j + 1
    }
    return LevelFacts(tiles.size, rate(level, beats).notesPerSecond, tiles.count { it.isHold }, tiles.count { it.slide }, doubles)
}
