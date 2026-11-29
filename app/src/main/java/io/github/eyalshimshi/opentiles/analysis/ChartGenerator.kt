package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Note
import java.util.TreeSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Turns a song's [Features] into tile charts, one per difficulty:
 * - **When:** tiles sit on a beat grid (beats, bars, and straight or triplet subdivisions per bar)
 *   where the music has onsets, nudged to the onset itself so they land exactly on the sound.
 *   Stronger onsets and downbeats come first; harder levels keep weaker and faster notes, and every
 *   level has more tiles in loud parts than in quiet ones.
 * - **Where:** lanes work like a piano keyboard: bass hits on the start side, melody notes spread by
 *   pitch (ranked within the surrounding seconds, so every lane is used), keeping the melody's
 *   direction; unpitched hits (snares, hi-hats) alternate hands.
 * - **How:** sustained notes over long gaps become holds, the strongest accents two-hand doubles,
 *   and no lane is reused faster than the level allows.
 *
 * The same features and seed always give the same charts.
 */
object ChartGenerator {

    /** Raise when the charts change, so that stored charts are made again. */
    const val VERSION = 1

    fun generate(features: Features, seed: Long): Chart {
        val durationMs = (features.durationSeconds * 1000).roundToInt()
        if (features.frameCount < MIN_FRAMES) {
            return Chart(VERSION, durationMs, TempoEstimator.DEFAULT_BPM, emptyList(), emptyList(), emptyList())
        }
        val onset = onsetStrength(features.flux, features.frameRate)
        val bpm = TempoEstimator.estimate(onset, features.frameRate)
        val beats = BeatTracker.track(onset, features.frameRate, bpm).map { features.timeOf(it) }
        val map = SongMap(features, onset, beats, bpm)
        return Chart(
            version = VERSION,
            durationMs = durationMs,
            bpm = (bpm * 10).roundToInt() / 10.0,
            easy = map.notes(Difficulty.EASY, Random(seed)),
            normal = map.notes(Difficulty.NORMAL, Random(seed + 1)),
            hard = map.notes(Difficulty.HARD, Random(seed + 2)),
        )
    }

    private const val MIN_FRAMES = 200
}

/** A place on the beat grid: [level] 0 is a beat, 1 an eighth note or triplet, 2 a sixteenth note. */
private class GridPoint(val time: Double, val level: Int, val beat: Int, val downbeat: Boolean) {
    /** Song time in ms, moved onto the onset when there is a clear one nearby. */
    var ms: Int = (time * 1000).roundToInt()
}

/** What each difficulty keeps. */
private class Rules(
    val maxLevel: Int,
    /** Minimum strength, relative to a typical beat nearby, for each grid level. */
    val thresholds: DoubleArray,
    val minGapMs: Int,
    val sameLaneGapMs: Int,
    /** Tiles per second in the quietest and the loudest parts of the song. */
    val quietPerSecond: Double,
    val loudPerSecond: Double,
    /** Gaps at least this many beats long, over a sustained note, may become holds. */
    val holdBeats: Double,
    val holdShare: Double,
    val doubleShare: Double,
)

private fun rulesFor(difficulty: Difficulty): Rules = when (difficulty) {
    Difficulty.EASY -> Rules(0, doubleArrayOf(0.2, 9.0, 9.0), 300, 500, 1.0, 2.0, 2.0, 0.25, 0.0)
    Difficulty.NORMAL -> Rules(1, doubleArrayOf(0.15, 0.5, 9.0), 180, 350, 1.8, 3.4, 2.0, 0.2, 0.03)
    Difficulty.HARD -> Rules(2, doubleArrayOf(0.1, 0.35, 0.65), 110, 220, 2.8, 5.5, 1.5, 0.15, 0.06)
}

private class SongMap(
    private val features: Features,
    private val onset: FloatArray,
    beats: List<Double>,
    bpm: Double,
) {
    private val period: Double
    private val grid: List<GridPoint>
    private val relative: DoubleArray
    private val pitchOf: FloatArray
    private val lowShare: FloatArray
    private val loudness: DoubleArray
    private val smoothEnergy: FloatArray
    private val quietLevel: Double

    init {
        val gaps = beats.zipWithNext { a, b -> b - a }
        period = if (gaps.isEmpty()) 60.0 / bpm else gaps.sorted()[gaps.size / 2]
        val anchors = beatAnchors(beats, features.durationSeconds, period)
        val radius = max(1, (SALIENCE_SECONDS * features.frameRate).roundToInt())

        // A typical beat's strength around each beat: the yardstick for every onset nearby.
        val beatStrength = DoubleArray(anchors.size) { peakNear(onset, features, anchors[it], radius) }
        val floor = max(percentile(beatStrength, 0.75) * 0.1, 1e-6)
        val reference = DoubleArray(anchors.size)
        var low = 0
        var high = 0
        for (i in anchors.indices) {
            while (anchors[i] - anchors[low] > REFERENCE_SECONDS) low++
            while (high + 1 < anchors.size && anchors[high + 1] - anchors[i] <= REFERENCE_SECONDS) high++
            reference[i] = max(percentile(beatStrength.copyOfRange(low, high + 1), 0.75), floor)
        }

        // Bars: the beat phase where kicks and strong onsets fall most is the downbeat.
        val lowOnset = onsetStrength(features.lowFlux, features.frameRate)
        val phase = (0 until BEATS_PER_BAR).maxByOrNull { p ->
            anchors.indices.filter { it % BEATS_PER_BAR == p }.sumOf {
                peakNear(lowOnset, features, anchors[it], radius) + 0.5 * beatStrength[it]
            }
        } ?: 0

        // Swing: bars whose off-beat onsets sit on triplet positions get a triplet grid.
        val straight = HashMap<Int, Double>()
        val triplets = HashMap<Int, Double>()
        for (i in 0 until anchors.size - 1) {
            val length = anchors[i + 1] - anchors[i]
            val bar = (i - phase).floorDiv(BEATS_PER_BAR)
            val half = peakNear(onset, features, anchors[i] + length / 2, radius) / reference[i]
            val third = max(
                peakNear(onset, features, anchors[i] + length / 3, radius),
                peakNear(onset, features, anchors[i] + 2 * length / 3, radius),
            ) / reference[i]
            straight[bar] = (straight[bar] ?: 0.0) + half
            triplets[bar] = (triplets[bar] ?: 0.0) + third
        }
        val tripletBars = straight.keys.filter { bar ->
            val t = triplets[bar] ?: 0.0
            t > TRIPLET_RATIO * (straight[bar] ?: 0.0) && t > TRIPLET_MIN
        }.toSet()

        val points = ArrayList<GridPoint>(anchors.size * 4)
        for (i in anchors.indices) {
            val start = anchors[i]
            points.add(GridPoint(start, 0, i, (i - phase).mod(BEATS_PER_BAR) == 0))
            if (i + 1 < anchors.size) {
                val length = anchors[i + 1] - start
                // No subdivisions across a jump in the beat tracking.
                if (length < period * 1.6) {
                    if ((i - phase).floorDiv(BEATS_PER_BAR) in tripletBars) {
                        points.add(GridPoint(start + length / 3, 1, i, false))
                        points.add(GridPoint(start + 2 * length / 3, 1, i, false))
                    } else {
                        points.add(GridPoint(start + length * 0.25, 2, i, false))
                        points.add(GridPoint(start + length * 0.5, 1, i, false))
                        points.add(GridPoint(start + length * 0.75, 2, i, false))
                    }
                }
            }
        }
        grid = points
        relative = DoubleArray(grid.size) { peakNear(onset, features, grid[it].time, radius) / reference[grid[it].beat] }

        // Land on the sound: move each point to a clear onset peak close by.
        val refineRadius = max(1, (REFINE_SECONDS * features.frameRate).roundToInt())
        for (point in grid) {
            val center = features.frameAt(point.time)
            var bestFrame = -1
            var bestValue = 0f
            for (frame in max(1, center - refineRadius)..min(onset.size - 2, center + refineRadius)) {
                if (onset[frame] > bestValue) {
                    bestValue = onset[frame]
                    bestFrame = frame
                }
            }
            if (bestFrame > 0 && bestValue >= REFINE_MIN_RELATIVE * reference[point.beat]) {
                val before = onset[bestFrame - 1].toDouble()
                val at = bestValue.toDouble()
                val after = onset[bestFrame + 1].toDouble()
                val curvature = before - 2 * at + after
                val offset = if (curvature < 0) 0.5 * (before - after) / curvature else 0.0
                point.ms = ((features.timeOf(bestFrame) + offset / features.frameRate) * 1000).roundToInt()
            }
        }

        pitchOf = FloatArray(grid.size) { features.newNoteAt(grid[it].ms / 1000.0) }
        lowShare = FloatArray(grid.size) { index ->
            val frame = features.frameAt(grid[index].ms / 1000.0)
            var lowSum = 0f
            var sum = 0f
            for (f in max(0, frame - 1)..min(features.frameCount - 1, frame + 1)) {
                lowSum += features.lowFlux[f]
                sum += features.flux[f]
            }
            if (sum > 0f) lowSum / sum else 0f
        }

        smoothEnergy = movingAverage(features.energy, max(1, (ENERGY_SMOOTHING_SECONDS * features.frameRate).roundToInt()))
        quietLevel = QUIET_FRACTION * percentile(DoubleArray(features.energy.size) { features.energy[it].toDouble() }, 0.95)
        val sections = movingAverage(features.energy, max(1, (SECTION_SECONDS * features.frameRate).roundToInt()))
        val activeSections = sections.indices.filter { smoothEnergy[it] >= quietLevel }.map { sections[it] }.sorted().toFloatArray()
        loudness = DoubleArray(grid.size) { index ->
            if (activeSections.isEmpty()) {
                0.5
            } else {
                val found = java.util.Arrays.binarySearch(activeSections, sections[features.frameAt(grid[index].time)])
                val position = if (found >= 0) found else -found - 1
                position.toDouble() / activeSections.size
            }
        }
    }

    fun notes(difficulty: Difficulty, random: Random): List<Note> {
        val rules = rulesFor(difficulty)
        val chosen = TreeSet<Int>()
        val pointAt = HashMap<Int, Int>()

        fun tryAdd(index: Int): Boolean {
            val ms = grid[index].ms
            if (chosen.contains(ms)) return false
            val below = chosen.floor(ms)
            val above = chosen.ceiling(ms)
            if (below != null && ms - below < rules.minGapMs) return false
            if (above != null && above - ms < rules.minGapMs) return false
            val perSecond = rules.quietPerSecond + (rules.loudPerSecond - rules.quietPerSecond) * loudness[index]
            val limit = max(1, (perSecond * DENSITY_WINDOW_MS * 2 / 1000).roundToInt())
            if (chosen.subSet(ms - DENSITY_WINDOW_MS, false, ms + DENSITY_WINDOW_MS, false).size + 1 > limit) return false
            chosen.add(ms)
            pointAt[ms] = index
            return true
        }

        grid.indices
            .filter { i ->
                val point = grid[i]
                point.level <= rules.maxLevel && relative[i] >= rules.thresholds[point.level] && isActive(point.time)
            }
            .sortedWith(
                compareByDescending<Int> {
                    relative[it] + LEVEL_BONUS[grid[it].level] + if (grid[it].downbeat) DOWNBEAT_BONUS else 0.0
                }.thenBy { it },
            )
            .forEach { tryAdd(it) }

        // Long gaps over a sustained, pitched note become holds (the longest ones, up to the level's
        // share); other long gaps get beats, so the music never plays on without tiles.
        val periodMs = period * 1000
        val release = max(HOLD_RELEASE_MS, (periodMs * 0.5).roundToInt())
        val snapshot = chosen.toIntArray()
        val candidates = ArrayList<Pair<Int, Int>>()
        for (k in 0 until snapshot.size - 1) {
            val start = snapshot[k]
            val gap = snapshot[k + 1] - start
            val pitched = !pitchOf[pointAt.getValue(start)].isNaN()
            if (pitched && gap >= rules.holdBeats * periodMs && gap - release >= MIN_HOLD_MS && isSustained(start, snapshot[k + 1])) {
                candidates.add(start to gap - release)
            }
        }
        val holds = HashMap<Int, Int>()
        candidates.sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
            .take((snapshot.size * rules.holdShare).toInt())
            .forEach { holds[it.first] = it.second }
        for (k in 0 until snapshot.size - 1) {
            val start = snapshot[k]
            val end = snapshot[k + 1]
            if (holds.containsKey(start) || end - start < FILL_BEATS * periodMs) continue
            for (i in grid.indices) {
                val point = grid[i]
                if (point.ms > start && point.ms < end && point.level == 0 && isActive(point.time)) tryAdd(i)
            }
        }

        // Doubles: the strongest accents, preferably kicks on downbeats, never crowded.
        val doubles = HashSet<Int>()
        val wanted = (chosen.size * rules.doubleShare).roundToInt()
        if (wanted > 0) {
            val ranked = chosen
                .filter { ms ->
                    val index = pointAt.getValue(ms)
                    grid[index].level == 0 && !holds.containsKey(ms) && relative[index] >= DOUBLE_MIN_RELATIVE
                }
                .sortedWith(
                    compareByDescending<Int> {
                        val index = pointAt.getValue(it)
                        relative[index] + lowShare[index] * 0.5 + if (grid[index].downbeat) 0.3 else 0.0
                    }.thenBy { it },
                )
            for (ms in ranked) {
                if (doubles.size >= wanted) break
                val next = chosen.higher(ms)
                val previous = chosen.lower(ms)
                if (next != null && next - ms < DOUBLE_CLEARANCE_MS) continue
                if (previous != null && (ms - previous < DOUBLE_CLEARANCE_MS || holds.containsKey(previous))) continue
                if (doubles.any { abs(it - ms) < DOUBLE_SPACING_MS }) continue
                doubles.add(ms)
            }
        }

        return assignLanes(chosen.toIntArray(), pointAt, holds, doubles, rules, random)
    }

    private fun assignLanes(
        times: IntArray,
        pointAt: Map<Int, Int>,
        holds: Map<Int, Int>,
        doubles: Set<Int>,
        rules: Rules,
        random: Random,
    ): List<Note> {
        // What each tile is: a bass hit, a melody note (with its pitch) or an unpitched hit.
        val kinds = IntArray(times.size)
        val pitches = FloatArray(times.size) { Float.NaN }
        val melodicTimes = ArrayList<Int>()
        val melodicPitches = ArrayList<Float>()
        var previousMelodic = Float.NaN
        var previousMelodicTime = Int.MIN_VALUE / 2
        for ((n, t) in times.withIndex()) {
            val index = pointAt.getValue(t)
            val raw = pitchOf[index]
            val bass = lowShare[index] >= BASS_SHARE && (raw.isNaN() || raw < BASS_PITCH)
            kinds[n] = when {
                bass -> BASS
                raw.isNaN() -> UNPITCHED
                else -> MELODIC
            }
            if (kinds[n] == MELODIC) {
                val near = t - previousMelodicTime < CONTOUR_MS
                val pitch = if (near) foldOctave(raw, previousMelodic) else raw
                pitches[n] = pitch
                melodicTimes.add(t)
                melodicPitches.add(pitch)
                previousMelodic = pitch
                previousMelodicTime = t
            } else {
                pitches[n] = raw
            }
        }

        val notes = ArrayList<Note>(times.size + doubles.size)
        val freeFrom = IntArray(LANES) { Int.MIN_VALUE / 2 }
        var lastLane = -1
        var lastMelodicLane = -1
        var lastMelodicPitch = Float.NaN
        var lastMelodicTime = Int.MIN_VALUE / 2
        var lastBassLane = -1
        var lastBassPitch = Float.NaN
        var windowStart = 0
        var windowEnd = 0
        for ((n, t) in times.withIndex()) {
            val pitch = pitches[n]
            var direction = 0
            val wanted = when (kinds[n]) {
                MELODIC -> {
                    while (melodicTimes[windowStart] < t - LANE_WINDOW_MS) windowStart++
                    while (windowEnd + 1 < melodicTimes.size && melodicTimes[windowEnd + 1] <= t + LANE_WINDOW_MS) windowEnd++
                    var below = 0
                    var equal = 0
                    for (m in windowStart..windowEnd) {
                        val other = melodicPitches[m]
                        if (other < pitch) below++ else if (other == pitch) equal++
                    }
                    val rank = (below + 0.5 * equal) / (windowEnd - windowStart + 1)
                    var lane = (rank * LANES).toInt().coerceIn(0, LANES - 1)
                    if (lastMelodicLane >= 0 && t - lastMelodicTime < CONTOUR_MS) {
                        direction = when {
                            pitch > lastMelodicPitch -> 1
                            pitch < lastMelodicPitch -> -1
                            else -> 0
                        }
                        lane = when {
                            direction > 0 && lane <= lastMelodicLane -> min(LANES - 1, lastMelodicLane + 1)
                            direction < 0 && lane >= lastMelodicLane -> max(0, lastMelodicLane - 1)
                            direction == 0 -> lastMelodicLane
                            else -> lane
                        }
                    }
                    lane
                }
                BASS -> when {
                    lastBassLane >= 0 && !pitch.isNaN() && !lastBassPitch.isNaN() && pitch > lastBassPitch -> 1
                    lastBassLane >= 0 && !pitch.isNaN() && !lastBassPitch.isNaN() && pitch < lastBassPitch -> 0
                    lastBassLane >= 0 && !pitch.isNaN() && pitch == lastBassPitch -> lastBassLane
                    lastLane == 0 -> 1
                    lastLane == 1 -> 0
                    else -> random.nextInt(2)
                }
                else -> {
                    // Unpitched hits alternate hands, usually on the inner lane.
                    val otherSide = if (lastLane in 0 until LANES / 2) LANES / 2 else 0
                    val inner = if (otherSide == 0) LANES / 2 - 1 else LANES / 2
                    val outer = if (otherSide == 0) 0 else LANES - 1
                    if (random.nextFloat() < INNER_CHANCE) inner else outer
                }
            }
            val lane = playableLane(wanted, t, direction, freeFrom, rules)
            val duration = holds[t] ?: 0
            notes.add(Note(t, lane, duration))
            freeFrom[lane] = t + duration
            if (t in doubles) {
                val second = secondLane(lane, t, freeFrom, rules)
                if (second >= 0) {
                    notes.add(Note(t, second, 0))
                    freeFrom[second] = t
                }
            }
            when (kinds[n]) {
                MELODIC -> {
                    lastMelodicLane = lane
                    lastMelodicPitch = pitch
                    lastMelodicTime = t
                }
                BASS -> {
                    lastBassLane = lane
                    if (!pitch.isNaN()) lastBassPitch = pitch
                }
            }
            lastLane = lane
        }
        return notes.sortedWith(compareBy<Note>({ it.t }, { it.lane }))
    }

    /**
     * [wanted], unless that lane was used too recently (or is still held): then the nearest lane
     * that is free, toward the melody's [direction] first; failing that, the lane free the longest.
     */
    private fun playableLane(wanted: Int, t: Int, direction: Int, freeFrom: IntArray, rules: Rules): Int {
        fun free(lane: Int) = t - freeFrom[lane] >= rules.sameLaneGapMs
        if (free(wanted)) return wanted
        val toward = if (direction == 0) 1 else direction
        for (distance in 1 until LANES) {
            for (lane in intArrayOf(wanted + toward * distance, wanted - toward * distance)) {
                if (lane in 0 until LANES && free(lane)) return lane
            }
        }
        return (0 until LANES).minByOrNull { freeFrom[it] } ?: wanted
    }

    /** The second tile of a double: on the other hand's side, in the lane free the longest. */
    private fun secondLane(lane: Int, t: Int, freeFrom: IntArray, rules: Rules): Int {
        val side = if (lane < LANES / 2) LANES / 2 until LANES else 0 until LANES / 2
        return side
            .filter { t - freeFrom[it] >= rules.sameLaneGapMs }
            .minByOrNull { freeFrom[it] } ?: -1
    }

    private fun isActive(time: Double): Boolean =
        smoothEnergy.isNotEmpty() && smoothEnergy[features.frameAt(time)] >= quietLevel

    /** Whether the sound carries on between two tiles, without strong new onsets. */
    private fun isSustained(startMs: Int, endMs: Int): Boolean {
        val from = features.frameAt(startMs / 1000.0 + 0.1)
        val to = features.frameAt(endMs / 1000.0 - 0.1)
        if (to <= from) return false
        val startLevel = smoothEnergy[features.frameAt(startMs / 1000.0 + 0.05)]
        var sum = 0.0
        for (frame in from..to) sum += smoothEnergy[frame]
        val mean = sum / (to - from + 1)
        if (mean < SUSTAIN_FRACTION * startLevel || mean < quietLevel) return false
        return grid.indices.none { i ->
            val point = grid[i]
            point.ms > startMs + 60 && point.ms < endMs - 60 && relative[i] >= STRONG_ONSET
        }
    }

    private companion object {
        const val BEATS_PER_BAR = 4
        const val SALIENCE_SECONDS = 0.035
        const val REFINE_SECONDS = 0.03
        const val REFINE_MIN_RELATIVE = 0.3
        const val REFERENCE_SECONDS = 4.0
        const val TRIPLET_RATIO = 1.3
        const val TRIPLET_MIN = 0.8
        const val ENERGY_SMOOTHING_SECONDS = 0.15
        const val SECTION_SECONDS = 2.0
        const val QUIET_FRACTION = 0.08
        const val DENSITY_WINDOW_MS = 1000
        val LEVEL_BONUS = doubleArrayOf(0.35, 0.1, 0.0)
        const val DOWNBEAT_BONUS = 0.1
        const val FILL_BEATS = 2.5
        const val HOLD_RELEASE_MS = 200
        const val MIN_HOLD_MS = 350
        const val SUSTAIN_FRACTION = 0.5
        const val STRONG_ONSET = 0.6
        const val DOUBLE_MIN_RELATIVE = 1.2
        const val DOUBLE_CLEARANCE_MS = 250
        const val DOUBLE_SPACING_MS = 1500
        const val BASS_SHARE = 0.55f
        const val BASS_PITCH = 52f
        const val LANE_WINDOW_MS = 6000
        const val CONTOUR_MS = 1000
        const val INNER_CHANCE = 0.65f
        const val MELODIC = 0
        const val BASS = 1
        const val UNPITCHED = 2
    }
}

/** Beats over the whole song: the tracked ones, extended at the median period to its edges. */
private fun beatAnchors(beats: List<Double>, duration: Double, period: Double): List<Double> {
    val anchors = ArrayList<Double>()
    if (beats.size < 2) {
        var t = period
        while (t < duration - EDGE_SECONDS) {
            anchors.add(t)
            t += period
        }
        return anchors
    }
    val before = ArrayList<Double>()
    var t = beats.first() - period
    while (t >= EDGE_SECONDS) {
        before.add(t)
        t -= period
    }
    anchors.addAll(before.asReversed())
    anchors.addAll(beats.filter { it >= EDGE_SECONDS && it < duration - EDGE_SECONDS })
    t = beats.last() + period
    while (t < duration - EDGE_SECONDS) {
        anchors.add(t)
        t += period
    }
    return anchors
}

private const val EDGE_SECONDS = 0.2

/** The largest value of [values] within [radius] frames of [time]. */
private fun peakNear(values: FloatArray, features: Features, time: Double, radius: Int): Double {
    if (values.isEmpty()) return 0.0
    val center = features.frameAt(time)
    var best = 0f
    for (frame in max(0, center - radius)..min(values.size - 1, center + radius)) best = max(best, values[frame])
    return best.toDouble()
}

/** Mean of [values] over a window of ±[radius] frames. */
private fun movingAverage(values: FloatArray, radius: Int): FloatArray {
    val prefix = DoubleArray(values.size + 1)
    for (i in values.indices) prefix[i + 1] = prefix[i] + values[i]
    return FloatArray(values.size) { i ->
        val from = max(0, i - radius)
        val to = min(values.size, i + radius + 1)
        ((prefix[to] - prefix[from]) / (to - from)).toFloat()
    }
}

/** Moves [pitch] by octaves to within half an octave of [reference], so octave errors don't jump lanes. */
internal fun foldOctave(pitch: Float, reference: Float): Float {
    if (pitch.isNaN() || reference.isNaN()) return pitch
    var folded = pitch
    while (folded - reference > 6f) folded -= 12f
    while (reference - folded > 6f) folded += 12f
    return folded
}

internal fun percentile(values: DoubleArray, fraction: Double): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sortedArray()
    return sorted[((sorted.size - 1) * fraction).roundToInt()]
}
