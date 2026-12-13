package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How far the board has scrolled at each song time when its speed changes through the song (a
 * level's [Level.speeds], chart version 9). [position] is the integral of the speed factor over
 * time, in ms at the level's own speed: a tile reaches the line exactly at its time, and in faster
 * parts tiles are a little taller and fall a little faster. Factors are limited to [maxFactor].
 */
class ScrollMap(speeds: List<SpeedPoint>, clock: BeatClock, maxFactor: Double) {

    private val times: DoubleArray
    private val factors: DoubleArray

    /** [position] at each of [times]. */
    private val positions: DoubleArray

    init {
        val pointTimes = ArrayList<Double>(speeds.size)
        val pointFactors = ArrayList<Double>(speeds.size)
        for (point in speeds) {
            val time = clock.timeOf(point.beat)
            if (pointTimes.isNotEmpty() && time <= pointTimes.last()) continue
            pointTimes.add(time)
            pointFactors.add(point.factor.coerceIn(MIN_FACTOR, max(MIN_FACTOR, maxFactor)))
        }
        if (pointTimes.isEmpty()) {
            pointTimes.add(0.0)
            pointFactors.add(1.0)
        }
        times = pointTimes.toDoubleArray()
        factors = pointFactors.toDoubleArray()
        positions = DoubleArray(times.size)
        positions[0] = times[0] * factors[0]
        for (index in 1 until times.size) {
            positions[index] = positions[index - 1] + (times[index] - times[index - 1]) * (factors[index - 1] + factors[index]) / 2
        }
    }

    /** The speed factor at [timeMs]. */
    fun factorAt(timeMs: Double): Double {
        val last = times.size - 1
        if (timeMs <= times[0]) return factors[0]
        if (timeMs >= times[last]) return factors[last]
        val index = segment(timeMs)
        val share = (timeMs - times[index]) / (times[index + 1] - times[index])
        return factors[index] + (factors[index + 1] - factors[index]) * share
    }

    /** How far the board has scrolled at [timeMs]. */
    fun position(timeMs: Double): Double {
        val last = times.size - 1
        if (timeMs <= times[0]) return positions[0] - (times[0] - timeMs) * factors[0]
        if (timeMs >= times[last]) return positions[last] + (timeMs - times[last]) * factors[last]
        val index = segment(timeMs)
        return positions[index] + (timeMs - times[index]) * (factors[index] + factorAt(timeMs)) / 2
    }

    /** The song time at which the board has scrolled to [position] (the inverse of [position]). */
    fun timeAt(position: Double): Double {
        val last = times.size - 1
        if (position <= positions[0]) return times[0] - (positions[0] - position) / factors[0]
        if (position >= positions[last]) return times[last] + (position - positions[last]) / factors[last]
        var low = 0
        var high = last
        while (high - low > 1) {
            val middle = (low + high) ushr 1
            if (positions[middle] <= position) low = middle else high = middle
        }
        // Within the segment the factor changes evenly: position grows as a quadratic in time.
        val span = times[low + 1] - times[low]
        val slope = (factors[low + 1] - factors[low]) / span
        val distance = position - positions[low]
        val elapsed = if (abs(slope) < 1e-12) {
            distance / factors[low]
        } else {
            (-factors[low] + sqrt(max(0.0, factors[low] * factors[low] + 2 * slope * distance))) / slope
        }
        return times[low] + min(max(elapsed, 0.0), span)
    }

    /** Index of the segment [times][i]..[times][i + 1] that holds [timeMs] (inside the points). */
    private fun segment(timeMs: Double): Int {
        var low = 0
        var high = times.size - 1
        while (high - low > 1) {
            val middle = (low + high) ushr 1
            if (times[middle] <= timeMs) low = middle else high = middle
        }
        return low
    }

    private companion object {
        const val MIN_FACTOR = 0.5
    }
}
