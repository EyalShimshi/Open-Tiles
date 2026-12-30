package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A game's rank, from its accuracy (round 11, after Beat Saber's letters, stricter: tiles are
 * easier to hit well than a saber cut).
 */
enum class Rank(val label: String, val from: Double) {
    SSS("SSS", 0.999),
    SS("SS", 0.98),
    S("S", 0.95),
    A("A", 0.85),
    B("B", 0.75),
    C("C", 0.60),
    D("D", 0.40),
    E("E", 0.0),
    ;

    companion object {
        /** The rank of [accuracy] (0 to 1). */
        fun of(accuracy: Double): Rank = entries.first { accuracy >= it.from }
    }
}

/**
 * Keeps a game's score the Beat Saber way (round 11): each tile hit gives up to [MAX_HIT] points
 * by how close to its time it was, a long tile held to its end [HOLD_ROW_POINTS] per row, and each
 * is multiplied by the combo multiplier: x1, then x2 after [STEPS] hits in a row, x4 after
 * twice as many more, x8 after four times as many; a miss or a mistake halves it. Accuracy is the
 * score against a perfect game's ([maxSoFar] for the tiles judged so far, [maxScore] in all).
 *
 * The health bar starts half full: a hit fills it a little, a tile that gets away takes
 * [MISS_HEALTH], a mistake [MISTAKE_HEALTH]. Empty, the game is lost (unless the bar isn't used).
 */
class ScoreKeeper(levelTiles: List<Tile>, private val holdRows: (Int) -> Int) {

    /** A perfect game's score. */
    val maxScore: Int

    init {
        var total = 0L
        var perfect = Multiplier()
        for (index in levelTiles.indices) {
            total += MAX_HIT * perfect.value
            if (levelTiles[index].isHold) total += holdRows(index).toLong() * HOLD_ROW_POINTS * perfect.value
            perfect = perfect.up()
        }
        maxScore = total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    var score = 0
        private set

    /** A perfect game's score up to the tiles judged so far. */
    var maxSoFar = 0
        private set

    private var actual = Multiplier()
    private var perfect = Multiplier()

    /** The combo multiplier now: 1, 2, 4 or 8. */
    val multiplier: Int get() = actual.value

    /** How far toward the next multiplier, 0 to 1 (1 at x8). */
    val multiplierProgress: Float get() = actual.progress

    /** The health bar, 0 to 1. */
    var health = START_HEALTH
        private set

    // A long tile's bonus counts at the multiplier when it ends, which in [maxScore] it may not have
    // reached yet early on: accuracy stops at 1.

    /** Accuracy so far, 0 to 1 (1 before any tile). */
    val accuracySoFar: Double get() = if (maxSoFar == 0) 1.0 else min(1.0, score.toDouble() / maxSoFar)

    /** Accuracy over the whole level. */
    val accuracy: Double get() = if (maxScore == 0) 1.0 else min(1.0, score.toDouble() / maxScore)

    /** A tile hit [offsetMs] from its time, where [windowMs] is the farthest it can be hit; returns the points it gave. */
    fun hit(offsetMs: Double, windowMs: Double): Int {
        val points = pointsFor(offsetMs, windowMs) * actual.value
        score += points
        maxSoFar += MAX_HIT * perfect.value
        actual = actual.up()
        perfect = perfect.up()
        health = min(1.0, health + HIT_HEALTH)
        return points
    }

    /** A tile that got away. */
    fun miss() {
        maxSoFar += MAX_HIT * perfect.value
        perfect = perfect.up()
        actual = actual.down()
        health -= MISS_HEALTH
    }

    /** A tap on the empty board, or a long tile let go of too early where that is a mistake. */
    fun mistake() {
        actual = actual.down()
        health -= MISTAKE_HEALTH
    }

    /** A long tile of [rows] rows held to its end; returns the points it gave. */
    fun holdDone(rows: Int): Int {
        val points = rows * HOLD_ROW_POINTS * actual.value
        score += points
        maxSoFar += rows * HOLD_ROW_POINTS * perfect.value
        health = min(1.0, health + HIT_HEALTH)
        return points
    }

    /** A long tile of [rows] rows let go of before its end: its bonus is lost. */
    fun holdBroken(rows: Int) {
        maxSoFar += rows * HOLD_ROW_POINTS * perfect.value
    }

    /** The health bar back to empty after the game was lost but plays on (No Fail). */
    fun keepHealthAboveEmpty() {
        health = max(health, 0.0)
    }

    /** The combo multiplier: [value] and the hits made toward the next one. */
    private class Multiplier(val value: Int = 1, val hits: Int = 0) {
        val progress: Float get() = if (value >= MAX_MULTIPLIER) 1f else hits.toFloat() / needed(value)

        fun up(): Multiplier {
            if (value >= MAX_MULTIPLIER) return this
            val next = hits + 1
            return if (next >= needed(value)) Multiplier(value * 2, 0) else Multiplier(value, next)
        }

        fun down(): Multiplier = Multiplier(max(1, value / 2), 0)

        private fun needed(value: Int): Int = STEPS * value
    }

    companion object {
        /** The most points a tile gives, at a perfect hit; at the edge of its window, [MIN_HIT]. */
        const val MAX_HIT = 115
        const val MIN_HIT = 70

        /** Points for each row a long tile is held through. */
        const val HOLD_ROW_POINTS = 20

        /** Hits in a row from x1 to x2 (x2 to x4 takes twice as many, x4 to x8 four times). */
        const val STEPS = 2
        const val MAX_MULTIPLIER = 8

        const val START_HEALTH = 0.5
        const val HIT_HEALTH = 0.01
        const val MISS_HEALTH = 0.15
        const val MISTAKE_HEALTH = 0.10

        /** Points for a hit [offsetMs] from its time: [MAX_HIT] up to [Timing.PERFECT] ms, then less, down to [MIN_HIT] at the window's edge. */
        fun pointsFor(offsetMs: Double, windowMs: Double): Int {
            val off = abs(offsetMs)
            if (off <= Timing.PERFECT) return MAX_HIT
            val edge = max(windowMs, Timing.PERFECT + 1.0)
            val share = ((off - Timing.PERFECT) / (edge - Timing.PERFECT)).coerceIn(0.0, 1.0)
            return (MAX_HIT - (MAX_HIT - MIN_HIT) * share).roundToInt()
        }
    }
}
