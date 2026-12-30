package io.github.eyalshimshi.opentiles.game

import kotlinx.serialization.Serializable
import kotlin.math.floor

/** Lanes on the board. */
const val LANES = 4

/** How hard a level is: how many of the song's notes become tiles, and how fine its rows are. */
enum class Difficulty { EASY, NORMAL, HARD, HARDEST }

/**
 * One tile. [beat] is where it sits on the song's beat grid, counted from the first beat (12.5 is
 * halfway between beats 12 and 13), so it lands on the music however the tempo moves. [hold] is
 * how many beats a long tile lasts; 0 for a tap tile.
 *
 * A [slide] tile (chart version 8) is reached by sliding the finger from the long tile that ends
 * where it starts, in the lane next to it: lanes 0 and 1, or 2 and 3, never across the middle. It
 * can also be tapped.
 */
@Serializable
data class Tile(val beat: Double, val lane: Int, val hold: Double = 0.0, val slide: Boolean = false) {
    val isHold: Boolean get() = hold > 0.0
    val endBeat: Double get() = beat + hold
}

/**
 * The tiles of one difficulty, in beat order. Every tap tile is [tileBeats] tall and no two tiles
 * are closer than that, so they stack like the rows of a piano-tiles board.
 *
 * [speeds] (chart version 9) is how fast the board scrolls through the song, as a factor on the
 * level's own speed: from each point's beat on it changes evenly to the next point's factor;
 * before the first and after the last it stays. Empty: one speed all through.
 */
@Serializable
data class Level(val tileBeats: Double, val tiles: List<Tile>, val speeds: List<SpeedPoint> = emptyList())

/** At [beat], the board scrolls [factor] times the level's speed. */
@Serializable
data class SpeedPoint(val beat: Double, val factor: Double)

/** A song's beat grid and its tiles for each difficulty. */
@Serializable
data class Chart(
    val version: Int,
    val durationMs: Int,
    val bpm: Double,
    /** Beat times in ms from the start of the song, increasing, covering all of it. */
    val beats: List<Int>,
    /** Index of a beat that starts a bar. */
    val downbeat: Int,
    val easy: Level,
    val normal: Level,
    val hard: Level,
    val beatsPerBar: Int = 4,
    /** Absent from charts made before Hardest existed (version 5 and older), which are made again. */
    val hardest: Level = Level(0.25, emptyList()),
    /**
     * Where the part of the song worth playing starts, in ms from the start of the song (chart
     * version 11): shortly before the music really starts, after any leading silence and any
     * leading sound that isn't the music (a spoken intro, crowd noise, a logo jingle). The game
     * starts playback here (or a lead-in before the first tile). No tile starts before it.
     * 0 in older charts: from the start.
     */
    val playFromMs: Int = 0,
    /**
     * Where the part of the song worth playing ends, in ms from the start of the song (chart
     * version 11): once the music's last sound has died away (at most a couple of seconds after
     * its last note), before trailing silence, a fade-out below hearing, applause or a spoken
     * outro. The game finishes here. No tile reaches past it. 0 in older charts: [durationMs].
     */
    val playToMs: Int = 0,
) {
    fun level(difficulty: Difficulty): Level = when (difficulty) {
        Difficulty.EASY -> easy
        Difficulty.NORMAL -> normal
        Difficulty.HARD -> hard
        Difficulty.HARDEST -> hardest
    }
}

/**
 * Converts between song time (ms) and position on the beat grid. Between two beats, time and beat
 * position move together evenly; before the first and after the last beat, the nearest beat's
 * length continues. With fewer than two beats, it is a steady 120 BPM grid from 0.
 */
class BeatClock(beatsMs: List<Int>) {

    private val times: DoubleArray = run {
        val increasing = ArrayList<Double>(beatsMs.size)
        for (beat in beatsMs) {
            if (increasing.isEmpty() || beat > increasing.last()) increasing.add(beat.toDouble())
        }
        if (increasing.size >= 2) increasing.toDoubleArray() else doubleArrayOf(0.0, DEFAULT_BEAT_MS)
    }

    /** The typical beat length in ms. */
    val medianBeatMs: Double = run {
        val lengths = DoubleArray(times.size - 1) { times[it + 1] - times[it] }
        lengths.sort()
        lengths[lengths.size / 2]
    }

    /** Beat position at [timeMs]. */
    fun beatAt(timeMs: Double): Double {
        val last = times.size - 1
        if (timeMs <= times[0]) return (timeMs - times[0]) / (times[1] - times[0])
        if (timeMs >= times[last]) return last + (timeMs - times[last]) / (times[last] - times[last - 1])
        var low = 0
        var high = last
        while (high - low > 1) {
            val middle = (low + high) ushr 1
            if (times[middle] <= timeMs) low = middle else high = middle
        }
        return low + (timeMs - times[low]) / (times[low + 1] - times[low])
    }

    /** Song time in ms at beat position [beat]. */
    fun timeOf(beat: Double): Double {
        val last = times.size - 1
        if (beat <= 0.0) return times[0] + beat * (times[1] - times[0])
        if (beat >= last) return times[last] + (beat - last) * (times[last] - times[last - 1])
        val index = floor(beat).toInt()
        return times[index] + (beat - index) * (times[index + 1] - times[index])
    }

    private companion object {
        const val DEFAULT_BEAT_MS = 500.0
    }
}
