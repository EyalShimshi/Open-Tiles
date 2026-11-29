package io.github.eyalshimshi.opentiles.game

import kotlinx.serialization.Serializable

/** Number of lanes on the board. */
const val LANES = 4

/** How hard a chart is: which notes it keeps (see ChartGenerator) and how fast tiles fall. */
enum class Difficulty(
    /** Time a tile takes from the top of the board to the line, at normal speed. */
    val fallMillis: Int,
) {
    EASY(1900),
    NORMAL(1550),
    HARD(1250),
}

/**
 * One tile: the song time (ms) when its bottom edge reaches the line, its lane (0 to 3, from the
 * low notes on the start side to the high notes on the end side), and how long it's held (0 for a tap).
 */
@Serializable
data class Note(val t: Int, val lane: Int, val d: Int = 0) {
    val isHold: Boolean get() = d > 0
    val end: Int get() = t + d
}

/** The tiles made from one song. Charts are regenerated when [version] is older than the generator's. */
@Serializable
data class Chart(
    val version: Int,
    val durationMs: Int,
    val bpm: Double,
    val easy: List<Note>,
    val normal: List<Note>,
    val hard: List<Note>,
) {
    fun notes(difficulty: Difficulty): List<Note> = when (difficulty) {
        Difficulty.EASY -> easy
        Difficulty.NORMAL -> normal
        Difficulty.HARD -> hard
    }
}
