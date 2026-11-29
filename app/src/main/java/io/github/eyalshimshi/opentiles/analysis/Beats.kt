package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Onset strength: spectral flux minus its local average, so steady loudness doesn't count. */
fun onsetStrength(flux: FloatArray, frameRate: Double): FloatArray {
    val n = flux.size
    val radius = max(1, (LOCAL_AVERAGE_SECONDS * frameRate / 2).roundToInt())
    val prefix = DoubleArray(n + 1)
    for (i in 0 until n) prefix[i + 1] = prefix[i] + flux[i]
    return FloatArray(n) { i ->
        val from = max(0, i - radius)
        val to = min(n, i + radius + 1)
        val mean = (prefix[to] - prefix[from]) / (to - from)
        max(0.0, flux[i] - mean).toFloat()
    }
}

private const val LOCAL_AVERAGE_SECONDS = 0.5

/**
 * The song's tempo from the autocorrelation of its onset strength, weighted toward 120 BPM so that
 * the beat rather than the bar or the eighth note wins (as in librosa).
 */
object TempoEstimator {

    const val DEFAULT_BPM = 120.0
    private const val MIN_BPM = 50.0
    private const val MAX_BPM = 220.0
    private const val PRIOR_OCTAVES = 1.0

    fun estimate(onset: FloatArray, frameRate: Double): Double {
        val minLag = max(1, floor(60.0 * frameRate / MAX_BPM).toInt())
        val maxLag = ceil(60.0 * frameRate / MIN_BPM).toInt()
        if (onset.size < maxLag * 4) return DEFAULT_BPM
        val mean = onset.average()
        val centered = DoubleArray(onset.size) { onset[it] - mean }
        val scores = DoubleArray(maxLag + 2)
        for (lag in minLag..maxLag + 1) {
            var sum = 0.0
            for (t in 0 until centered.size - lag) sum += centered[t] * centered[t + lag]
            val octaves = log2(60.0 * frameRate / lag / DEFAULT_BPM)
            val prior = exp(-0.5 * (octaves / PRIOR_OCTAVES).pow(2))
            scores[lag] = sum / (centered.size - lag) * prior
        }
        var best = minLag
        for (lag in minLag..maxLag) if (scores[lag] > scores[best]) best = lag
        if (scores[best] <= 0.0) return DEFAULT_BPM
        var refined = best.toDouble()
        if (best > minLag) {
            val before = scores[best - 1]
            val at = scores[best]
            val after = scores[best + 1]
            val curvature = before - 2 * at + after
            if (curvature < 0) refined = best + 0.5 * (before - after) / curvature
        }
        return 60.0 * frameRate / refined
    }
}

/**
 * Finds beats with Ellis's dynamic programming ("Beat tracking by dynamic programming", 2007), the
 * method librosa uses: beats fall on strong onsets, about one tempo period apart.
 */
object BeatTracker {

    private const val TIGHTNESS = 100.0
    private const val FIRST_BEAT_FRACTION = 0.01

    /** The frames of the beats in [onset], for a tempo of [bpm]. */
    fun track(onset: FloatArray, frameRate: Double, bpm: Double): IntArray {
        val n = onset.size
        if (n < 2) return IntArray(0)
        val period = 60.0 * frameRate / bpm
        val deviation = standardDeviation(onset)
        if (deviation <= 0.0) return IntArray(0)
        val local = localScore(onset, period, deviation)
        val minGap = max(1, (period / 2).roundToInt())
        val maxGap = max(minGap, (period * 2).roundToInt())
        val penalty = DoubleArray(maxGap + 1) { gap ->
            if (gap < minGap) {
                0.0
            } else {
                val ratio = ln(gap / period)
                -TIGHTNESS * ratio * ratio
            }
        }
        val cumulative = DoubleArray(n)
        val backlink = IntArray(n) { -1 }
        val localMax = local.max()
        var firstBeat = true
        for (t in 0 until n) {
            var best = Double.NEGATIVE_INFINITY
            var bestPrevious = -1
            for (gap in minGap..maxGap) {
                val previous = t - gap
                val score = penalty[gap] + if (previous >= 0) cumulative[previous] else 0.0
                if (score > best) {
                    best = score
                    bestPrevious = previous
                }
            }
            cumulative[t] = local[t] + best
            if (firstBeat && local[t] < FIRST_BEAT_FRACTION * localMax) {
                backlink[t] = -1
            } else {
                // A negative link means this beat starts the chain.
                backlink[t] = bestPrevious
                firstBeat = false
            }
        }
        val beats = ArrayList<Int>()
        var current = lastBeat(cumulative)
        while (current >= 0) {
            beats.add(current)
            current = backlink[current]
        }
        beats.reverse()
        return trim(local, beats.toIntArray())
    }

    /** Onset strength smoothed by a narrow Gaussian, in units of its standard deviation. */
    private fun localScore(onset: FloatArray, period: Double, deviation: Double): DoubleArray {
        val radius = max(1, period.roundToInt())
        val kernel = DoubleArray(2 * radius + 1) {
            val x = (it - radius) * 32.0 / period
            exp(-0.5 * x * x)
        }
        val n = onset.size
        return DoubleArray(n) { t ->
            var sum = 0.0
            for (k in kernel.indices) {
                val j = t + k - radius
                if (j in 0 until n) sum += kernel[k] * onset[j]
            }
            sum / deviation
        }
    }

    /** The last local maximum of the cumulative score that is still at least half the median one. */
    private fun lastBeat(cumulative: DoubleArray): Int {
        val n = cumulative.size
        val maxima = ArrayList<Int>()
        for (i in 0 until n) {
            val left = if (i > 0) cumulative[i - 1] else Double.NEGATIVE_INFINITY
            val right = if (i < n - 1) cumulative[i + 1] else Double.NEGATIVE_INFINITY
            if (cumulative[i] > left && cumulative[i] >= right) maxima.add(i)
        }
        if (maxima.isEmpty()) return n - 1
        val median = maxima.map { cumulative[it] }.sorted()[maxima.size / 2]
        return maxima.lastOrNull { 2 * cumulative[it] > median } ?: maxima.last()
    }

    /** Drops weak beats at the start and the end (silence, fade-outs). */
    private fun trim(local: DoubleArray, beats: IntArray): IntArray {
        if (beats.size < 3) return beats
        val hann = doubleArrayOf(0.0, 0.5, 1.0, 0.5, 0.0)
        val smooth = DoubleArray(beats.size) { i ->
            var sum = 0.0
            for (k in -2..2) {
                val j = i + k
                if (j in beats.indices) sum += hann[k + 2] * local[beats[j]]
            }
            sum
        }
        val threshold = 0.5 * sqrt(smooth.sumOf { it * it } / smooth.size)
        val first = smooth.indexOfFirst { it > threshold }
        val last = smooth.indexOfLast { it > threshold }
        if (first < 0 || last < first) return beats
        return beats.copyOfRange(first, last + 1)
    }

    private fun standardDeviation(values: FloatArray): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        var sum = 0.0
        for (value in values) {
            val difference = value - mean
            sum += difference * difference
        }
        return sqrt(sum / (values.size - 1))
    }
}
