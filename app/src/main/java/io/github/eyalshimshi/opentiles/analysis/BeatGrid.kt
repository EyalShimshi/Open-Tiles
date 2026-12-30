package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.roundHalfUp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A song's beat grid: one time per beat (seconds, increasing) covering the whole song, the beat
 * that starts a bar, and whether the song keeps one tempo (then the grid is perfectly even).
 * [tracked] is what the beat model heard, where the grid came from it; null otherwise.
 */
class BeatGrid(
    val beats: DoubleArray,
    val downbeat: Int,
    val beatsPerBar: Int,
    val steady: Boolean,
    val tracked: TrackedBeats? = null,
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

    fun isDownbeat(index: Int): Boolean = (index - downbeat).mod(beatsPerBar) == 0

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
 * The beat model's own beats ([times], seconds, increasing) and how sure it was of each ([logits],
 * the model's logit at the beat, above 0): where in the song it hears a beat, and how clearly
 * (chart version 11 tells music from talk and noise at a song's edges with them).
 */
class TrackedBeats(val times: DoubleArray, val logits: FloatArray) {
    init {
        require(times.size == logits.size)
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

    /** Beat lengths considered for the song's tempo, those preferred, and how much others count. */
    private const val MIN_PERIOD = 0.25
    private const val MAX_PERIOD = 1.5
    private val PREFERRED_BPM = 80.0..175.0
    private const val OUTSIDE_BPM_WEIGHT = 0.75

    /** A gap within this share of the beat length is one beat; a beat within this share of a beat from the grid gets a number. */
    private const val PERIOD_TOLERANCE = 0.08
    private const val INDEX_TOLERANCE = 0.25

    /** How late the onset detector finds a sharp attack (AnalysisTest measures 5.3 ms on click tracks). */
    private const val DETECTOR_LAG = 0.005
    private const val ALIGN_REACH = 0.06
    private const val ALIGN_MIN_ATTACKS = 16
    private const val ALIGN_MIN_STRENGTH = 0.3f
    private const val ALIGN_MAX_SPREAD = 0.025

    /**
     * The grid from [rawBeats] and [downbeats] (seconds) of a song [duration] seconds long, moved
     * onto the song's [onsets]; without downbeats, bars start where the bass in [features] hits
     * hardest. [logits], one per raw beat, are the model's certainty of each, kept in the grid as
     * [BeatGrid.tracked] (when given).
     */
    fun build(
        rawBeats: DoubleArray,
        downbeats: DoubleArray,
        duration: Double,
        features: Features?,
        onsets: List<Onset> = emptyList(),
        logits: FloatArray? = null,
    ): BeatGrid? {
        var beats = clean(rawBeats.sorted().toDoubleArray())
        if (beats.size < MIN_BEATS) return null
        beats = fillGaps(beats)
        // The tracker may follow half or double the tempo for a while (an intro, a half-time
        // verse): every beat is placed on the one tempo most of the song agrees on (§5).
        val period = dominantPeriod(beats)
        val indexed = indexBeats(beats, period)
        val steadyFit = steadyFit(indexed.first, indexed.second)
        beats = if (steadyFit != null) {
            val first = indexed.second.first()
            val last = indexed.second.last()
            DoubleArray(last - first + 1) { steadyFit.first + steadyFit.second * (first + it) }
        } else {
            smoothed(onTempo(indexed.first, indexed.second))
        }
        beats = shiftToAttacks(beats, onsets)
        val extended = extend(beats, duration)
        val first = extended.second
        val grid = extended.first
        val (beatsPerBar, phase) = barPhase(grid, downbeats, features, first)
        return BeatGrid(grid, phase, beatsPerBar, steady = steadyFit != null, tracked = tracked(rawBeats, logits))
    }

    /** The raw beats in time order with their [logits], when there is one for each. */
    private fun tracked(rawBeats: DoubleArray, logits: FloatArray?): TrackedBeats? {
        if (logits == null || logits.size != rawBeats.size) return null
        val order = rawBeats.indices.sortedBy { rawBeats[it] }
        return TrackedBeats(DoubleArray(order.size) { rawBeats[order[it]] }, FloatArray(order.size) { logits[order[it]] })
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
     * The beat length most of the song agrees on: the gap length that the most time is spent at,
     * counting gaps of twice it too (half-time parts) and preferring 80 to 175 BPM.
     */
    internal fun dominantPeriod(beats: DoubleArray): Double {
        val gaps = DoubleArray(beats.size - 1) { beats[it + 1] - beats[it] }
        var best = median(gaps)
        var bestScore = -1.0
        for (candidate in gaps) {
            if (candidate < MIN_PERIOD || candidate > MAX_PERIOD) continue
            var covered = 0.0
            for (gap in gaps) {
                val ratio = gap / candidate
                if (abs(ratio - 1) < PERIOD_TOLERANCE || abs(ratio - 2) < 2 * PERIOD_TOLERANCE) covered += gap
            }
            val bpm = 60 / candidate
            val score = covered * (if (bpm in PREFERRED_BPM) 1.0 else OUTSIDE_BPM_WEIGHT)
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        val close = gaps.filter { abs(it / best - 1) < PERIOD_TOLERANCE }.toDoubleArray()
        return if (close.isEmpty()) best else median(close)
    }

    /**
     * Each beat's number on a grid of [period]: walking out both ways from the longest run of beats
     * a period apart, a beat about a whole number of periods after the last one counted gets that
     * number; one in between (a tracker following double the tempo) is left out. Returns the beats
     * kept and their numbers (increasing).
     */
    internal fun indexBeats(beats: DoubleArray, period: Double): Pair<DoubleArray, IntArray> {
        val n = beats.size
        var bestStart = 0
        var bestLength = 0
        var runStart = 0
        for (i in 1 until n) {
            if (abs((beats[i] - beats[i - 1]) / period - 1) >= PERIOD_TOLERANCE) runStart = i
            if (i - runStart > bestLength) {
                bestLength = i - runStart
                bestStart = runStart
            }
        }
        val numbers = arrayOfNulls<Int>(n)
        numbers[bestStart] = 0
        var anchor = bestStart
        for (i in bestStart + 1 until n) {
            val steps = (beats[i] - beats[anchor]) / period
            val whole = roundHalfUp(steps).toInt()
            if (whole >= 1 && abs(steps - whole) < INDEX_TOLERANCE) {
                numbers[i] = numbers[anchor]!! + whole
                anchor = i
            }
        }
        anchor = bestStart
        for (i in bestStart - 1 downTo 0) {
            val steps = (beats[anchor] - beats[i]) / period
            val whole = roundHalfUp(steps).toInt()
            if (whole >= 1 && abs(steps - whole) < INDEX_TOLERANCE) {
                numbers[i] = numbers[anchor]!! - whole
                anchor = i
            }
        }
        val kept = (0 until n).filter { numbers[it] != null }
        val base = numbers[kept.first()]!!
        return Pair(DoubleArray(kept.size) { beats[kept[it]] }, IntArray(kept.size) { numbers[kept[it]]!! - base })
    }

    /** The [beats] numbered [numbers] with the numbers that are missing filled in between their neighbours. */
    private fun onTempo(beats: DoubleArray, numbers: IntArray): DoubleArray {
        val out = ArrayList<Double>(numbers.last() + 1)
        for (i in beats.indices) {
            if (i > 0) {
                val missing = numbers[i] - numbers[i - 1]
                for (k in 1 until missing) out.add(beats[i - 1] + (beats[i] - beats[i - 1]) * k / missing)
            }
            out.add(beats[i])
        }
        return out.toDoubleArray()
    }

    /**
     * (time of beat number 0, beat length) when one tempo explains the beats: a robust straight-line
     * fit of beat time against beat [numbers] (consecutive when not given), with most beats within a
     * few ms of it. Null otherwise.
     */
    internal fun steadyFit(beats: DoubleArray, numbers: IntArray = IntArray(beats.size) { it }): Pair<Double, Double>? {
        var fit = fitNumbered(beats, numbers, null)
        var inliers = BooleanArray(beats.size) { true }
        repeat(3) {
            val residuals = DoubleArray(beats.size) { abs(beats[it] - (fit.first + fit.second * numbers[it])) }
            val spread = 1.4826 * median(residuals)
            val limit = max(0.035, 3 * spread)
            inliers = BooleanArray(beats.size) { residuals[it] <= limit }
            fit = fitNumbered(beats, numbers, inliers)
        }
        var squares = 0.0
        var count = 0
        for (i in beats.indices) {
            if (!inliers[i]) continue
            val residual = beats[i] - (fit.first + fit.second * numbers[i])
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
            for (index in indices) counts[index.mod(perBar)]++
            val phase = counts.indices.maxByOrNull { counts[it] } ?: 0
            return Pair(perBar, phase)
        }
        if (features == null) return Pair(4, first.mod(4))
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

    /** Least-squares line (value at number 0, slope per number) through [values] against their [numbers], optionally only [use]d ones. */
    private fun fitNumbered(values: DoubleArray, numbers: IntArray, use: BooleanArray?): Pair<Double, Double> {
        var count = 0
        var sx = 0.0
        var sy = 0.0
        var sxx = 0.0
        var sxy = 0.0
        for (i in values.indices) {
            if (use != null && !use[i]) continue
            val x = numbers[i].toDouble()
            count++
            sx += x
            sy += values[i]
            sxx += x * x
            sxy += x * values[i]
        }
        if (count < 2) return Pair(values[0] - 0.5 * numbers[0], 0.5)
        val denominator = count * sxx - sx * sx
        val slope = if (abs(denominator) < 1e-12) 0.5 else (count * sxy - sx * sy) / denominator
        return Pair((sy - slope * sx) / count, slope)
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
