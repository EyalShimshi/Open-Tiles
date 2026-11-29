package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A song's beat grid: one time per beat (seconds, increasing) covering the whole song, the beat
 * that starts a bar, and whether the song keeps one tempo (then the grid is perfectly even).
 */
class BeatGrid(
    val beats: DoubleArray,
    val downbeat: Int,
    val beatsPerBar: Int,
    val steady: Boolean,
) {
    init {
        require(beats.size >= 2)
    }

    /** The typical beat length in seconds. */
    val beatSeconds: Double = run {
        val lengths = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }
        lengths.sort()
        lengths[lengths.size / 2]
    }

    val bpm: Double get() = 60.0 / beatSeconds

    fun isDownbeat(index: Int): Boolean = Math.floorMod(index - downbeat, beatsPerBar) == 0

    /** Time of beat position [position] (fractional beats), continuing the edge beats' length outside the grid. */
    fun timeOf(position: Double): Double {
        val last = beats.size - 1
        if (position <= 0.0) return beats[0] + position * (beats[1] - beats[0])
        if (position >= last) return beats[last] + (position - last) * (beats[last] - beats[last - 1])
        val index = floor(position).toInt()
        return beats[index] + (position - index) * (beats[index + 1] - beats[index])
    }

    /** Beat position at [time] seconds. */
    fun positionAt(time: Double): Double {
        val last = beats.size - 1
        if (time <= beats[0]) return (time - beats[0]) / (beats[1] - beats[0])
        if (time >= beats[last]) return last + (time - beats[last]) / (beats[last] - beats[last - 1])
        var low = 0
        var high = last
        while (high - low > 1) {
            val middle = (low + high) ushr 1
            if (beats[middle] <= time) low = middle else high = middle
        }
        return low + (time - beats[low]) / (beats[low + 1] - beats[low])
    }

    /** Length in seconds of the beat that starts at index [index]. */
    fun beatLength(index: Int): Double {
        val i = index.coerceIn(0, beats.size - 2)
        return beats[i + 1] - beats[i]
    }
}

/**
 * Turns detected beats into a clean [BeatGrid]: fills beats the tracker skipped and drops doubled
 * ones, and fits straight lines through the beat times. A song that keeps one tempo (most
 * produced music) gets one perfectly even grid, so tiny detection errors average out; a song
 * whose tempo moves (a live band, a ritardando) is smoothed beat by beat.
 *
 * Beat This! is trained with a loss that forgives predictions up to 3 frames (60 ms) off, so its
 * beats can sit a steady 10-20 ms beside the attacks (CI measured 14-19 ms on synthetic songs).
 * The whole grid is therefore moved by the median distance from its beats to the strong attacks
 * near them, less the onset detector's own small lag, when enough attacks agree. Then the grid is
 * extended to cover the song.
 */
object BeatGridBuilder {

    /** Below this many beats there is no usable grid. */
    const val MIN_BEATS = 8
    private const val STEADY_RMS = 0.020
    private const val STEADY_SHARE = 0.85

    /** How late the onset detector finds a sharp attack (AnalysisTest measures 5.3 ms on click tracks). */
    private const val DETECTOR_LAG = 0.005
    private const val ALIGN_REACH = 0.06
    private const val ALIGN_MIN_ATTACKS = 16
    private const val ALIGN_MIN_STRENGTH = 0.3f
    private const val ALIGN_MAX_SPREAD = 0.025

    /**
     * The grid from [rawBeats] and [downbeats] (seconds) of a song [duration] seconds long, moved
     * onto the song's [onsets]; without downbeats, bars start where the bass in [features] hits
     * hardest.
     */
    fun build(
        rawBeats: DoubleArray,
        downbeats: DoubleArray,
        duration: Double,
        features: Features?,
        onsets: List<Onset> = emptyList(),
    ): BeatGrid? {
        var beats = clean(rawBeats.sorted().toDoubleArray())
        if (beats.size < MIN_BEATS) return null
        beats = fillGaps(beats)
        val steadyFit = steadyFit(beats)
        beats = if (steadyFit != null) {
            DoubleArray(beats.size) { steadyFit.first + steadyFit.second * it }
        } else {
            smoothed(beats)
        }
        beats = shiftToAttacks(beats, onsets)
        val extended = extend(beats, duration)
        val first = extended.second
        val grid = extended.first
        val (beatsPerBar, phase) = barPhase(grid, downbeats, features, first)
        return BeatGrid(grid, phase, beatsPerBar, steady = steadyFit != null)
    }

    /** Drops a beat closer than 40% of the typical beat length to the one before it. */
    private fun clean(beats: DoubleArray): DoubleArray {
        if (beats.size < 3) return beats
        val typical = median(DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] })
        val kept = ArrayList<Double>(beats.size)
        for (beat in beats) {
            if (kept.isEmpty() || beat - kept.last() >= 0.4 * typical) kept.add(beat)
        }
        return kept.toDoubleArray()
    }

    /** Adds the beats the tracker skipped, where a gap is about a whole number of local beat lengths. */
    private fun fillGaps(beats: DoubleArray): DoubleArray {
        val gaps = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }
        val out = ArrayList<Double>(beats.size + 16)
        out.add(beats[0])
        for (i in gaps.indices) {
            val local = median(gaps.copyOfRange(max(0, i - 6), min(gaps.size, i + 7)))
            val count = (gaps[i] / local).roundToInt()
            if (count >= 2 && gaps[i] > 1.6 * local) {
                for (k in 1 until count) out.add(beats[i] + gaps[i] * k / count)
            }
            out.add(beats[i + 1])
        }
        return out.toDoubleArray()
    }

    /**
     * (first beat, beat length) when one tempo explains the beats: a robust straight-line fit of
     * beat time against beat number, with most beats within a few ms of it. Null otherwise.
     */
    internal fun steadyFit(beats: DoubleArray): Pair<Double, Double>? {
        var fit = fitLine(beats, 0, beats.size - 1, null)
        var inliers = BooleanArray(beats.size) { true }
        repeat(3) {
            val residuals = DoubleArray(beats.size) { abs(beats[it] - (fit.first + fit.second * it)) }
            val spread = 1.4826 * median(residuals)
            val limit = max(0.035, 3 * spread)
            inliers = BooleanArray(beats.size) { residuals[it] <= limit }
            fit = fitLine(beats, 0, beats.size - 1, inliers)
        }
        var squares = 0.0
        var count = 0
        for (i in beats.indices) {
            if (!inliers[i]) continue
            val residual = beats[i] - (fit.first + fit.second * i)
            squares += residual * residual
            count++
        }
        val rms = sqrt(squares / max(1, count))
        val share = count.toDouble() / beats.size
        return if (share >= STEADY_SHARE && rms <= STEADY_RMS) fit else null
    }

    /**
     * For a song whose tempo moves: each beat from a straight fit through it and its three
     * neighbours on each side, which follows tempo curves within a few ms and averages out jitter.
     */
    private fun smoothed(beats: DoubleArray): DoubleArray {
        val out = DoubleArray(beats.size) { localFit(beats, it) }
        for (i in 1 until out.size) {
            if (out[i] <= out[i - 1] + 0.05) out[i] = out[i - 1] + max(0.05, beats[i] - beats[i - 1])
        }
        return out
    }
    /**
     * [beats] moved by the strength-weighted median distance from each strong attack to its nearest
     * beat (within 60 ms, or a fifth of a beat), less [DETECTOR_LAG]; unchanged when fewer than
     * [ALIGN_MIN_ATTACKS] attacks are near beats or they disagree (median spread over 25 ms).
     */
    internal fun shiftToAttacks(beats: DoubleArray, onsets: List<Onset>): DoubleArray {
        if (beats.size < 2 || onsets.isEmpty()) return beats
        val reach = min(ALIGN_REACH, 0.2 * median(DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }))
        val offsets = ArrayList<Double>()
        val weights = ArrayList<Double>()
        for (onset in onsets) {
            if (onset.strength < ALIGN_MIN_STRENGTH) continue
            val delta = onset.time - beats[nearestIndex(beats, onset.time)]
            if (abs(delta) > reach) continue
            offsets.add(delta)
            weights.add(onset.strength.toDouble())
        }
        if (offsets.size < ALIGN_MIN_ATTACKS) return beats
        val order = offsets.indices.sortedBy { offsets[it] }
        val half = weights.sum() / 2
        var running = 0.0
        var center = offsets[order.last()]
        for (i in order) {
            running += weights[i]
            if (running >= half) {
                center = offsets[i]
                break
            }
        }
        val spread = median(DoubleArray(offsets.size) { abs(offsets[it] - center) })
        if (spread > ALIGN_MAX_SPREAD) return beats
        val shift = (center - DETECTOR_LAG).coerceIn(-reach, reach)
        return DoubleArray(beats.size) { beats[it] + shift }
    }

    /** The grid extended with the edge beats' length to cover 0 to [duration]; also the index of the first original beat. */
    private fun extend(beats: DoubleArray, duration: Double): Pair<DoubleArray, Int> {
        val n = beats.size
        val headStep = (beats[min(4, n - 1)] - beats[0]) / min(4, n - 1)
        val tailStep = (beats[n - 1] - beats[max(0, n - 5)]) / min(4, n - 1)
        val head = ArrayList<Double>()
        var t = beats[0] - headStep
        while (t >= -1e-6 && headStep > 0.1) {
            head.add(max(0.0, t))
            t -= headStep
        }
        head.reverse()
        val tail = ArrayList<Double>()
        t = beats[n - 1] + tailStep
        while (t < duration + tailStep && tailStep > 0.1) {
            tail.add(t)
            t += tailStep
        }
        val all = DoubleArray(head.size + n + tail.size)
        for (i in head.indices) all[i] = head[i]
        for (i in 0 until n) all[head.size + i] = beats[i]
        for (i in tail.indices) all[head.size + n + i] = tail[i]
        return Pair(all, head.size)
    }

    /**
     * Beats per bar (3 or 4) and the index of a bar's first beat: from the model's downbeats when
     * there are enough, else from where the bass hits hardest (4/4).
     */
    private fun barPhase(grid: DoubleArray, downbeats: DoubleArray, features: Features?, first: Int): Pair<Int, Int> {
        if (downbeats.size >= 4) {
            val indices = downbeats.map { time -> nearestIndex(grid, time) }.distinct().sorted()
            val spacings = indices.zipWithNext { a, b -> b - a }.filter { it in 2..8 }
            val perBar = if (spacings.isNotEmpty() && median(spacings.map { it.toDouble() }.toDoubleArray()) <= 3.0) 3 else 4
            val counts = IntArray(perBar)
            for (index in indices) counts[Math.floorMod(index, perBar)]++
            val phase = counts.indices.maxByOrNull { counts[it] } ?: 0
            return Pair(perBar, phase)
        }
        if (features == null) return Pair(4, Math.floorMod(first, 4))
        val low = onsetStrength(features.lowFlux, features.frameRate)
        val radius = max(1, (0.03 * features.frameRate).roundToInt())
        val scores = DoubleArray(4)
        for (i in grid.indices) scores[i % 4] += peakNear(low, features, grid[i], radius)
        return Pair(4, scores.indices.maxByOrNull { scores[it] } ?: 0)
    }

    /** Index of the value in the sorted [values] nearest to [time]. */
    private fun nearestIndex(values: DoubleArray, time: Double): Int {
        var low = 0
        var high = values.size - 1
        while (high - low > 1) {
            val middle = (low + high) ushr 1
            if (values[middle] <= time) low = middle else high = middle
        }
        return if (abs(values[high] - time) < abs(values[low] - time)) high else low
    }

    /** Least-squares line (value at [from], slope per index) through [values] from..to, optionally only [use]d ones. */
    private fun fitLine(values: DoubleArray, from: Int, to: Int, use: BooleanArray?): Pair<Double, Double> {
        var count = 0
        var sx = 0.0
        var sy = 0.0
        var sxx = 0.0
        var sxy = 0.0
        for (i in from..to) {
            if (use != null && !use[i]) continue
            val x = (i - from).toDouble()
            count++
            sx += x
            sy += values[i]
            sxx += x * x
            sxy += x * values[i]
        }
        if (count < 2) return Pair(values[from], if (to > from) (values[to] - values[from]) / (to - from) else 0.5)
        val denominator = count * sxx - sx * sx
        val slope = if (abs(denominator) < 1e-12) 0.0 else (count * sxy - sx * sy) / denominator
        return Pair((sy - slope * sx) / count, slope)
    }


    private fun localFit(values: DoubleArray, i: Int): Double {
        val from = max(0, i - 3)
        val to = min(values.size - 1, i + 3)
        if (to - from < 2) return values[i]
        val fit = fitLine(values, from, to, null)
        return fit.first + fit.second * (i - from)
    }
}

internal fun median(values: DoubleArray): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sortedArray()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}
