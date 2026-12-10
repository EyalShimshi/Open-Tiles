package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Tile
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Turns a song's beat grid and sounds into tile charts, one per difficulty, played like Piano
 * Tiles: every tile is one row tall, a row being a fixed share of a beat (the level's unit, about
 * an eighth note), so rows line up with the music's pulse.
 *
 * - **Where tiles may go:** only on the beat grid: beats, half beats and quarter beats (or the
 *   triplet thirds of swung songs). The grid is the guide of right and wrong: a sound between grid
 *   positions never gets a tile of its own.
 * - **Which positions get one:** each grid position scores the attacks on it (weighted by how long
 *   their sound lasts, so clicks count little) and melody notes starting there, judged against the
 *   typical beat around it, so quiet songs get tiles too. Downbeats and beats weigh more than
 *   off-beats. Bars that repeat get similar scores, so a repeated pattern gives a repeated rhythm.
 * - **How many:** louder bars fill more rows; near-silence gets none. Easy keeps beats, harder
 *   levels add off-beats and finer notes; two tiles are never closer than a row. Hard and Hardest
 *   keep a least number of tiles per second however sparse the song, filled on the grid.
 * - **Long tiles** where a note rings on without new attacks; **doubles** (two lanes apart, as in
 *   Piano Tiles) on the strongest accents.
 * - **Lanes** follow the melody (higher notes to the right) when there is one, never repeat the
 *   previous lane, and alternate odd and even lanes between neighbouring rows, as Magic Tiles 3 does.
 *
 * The same input, seed and [ChartTuning] always give the same charts.
 */
object ChartGenerator {

    /** Raise when the charts change, so that stored charts are made again. */
    const val VERSION = 6

    fun generate(features: Features, grid: BeatGrid, onsets: List<Onset>, seed: Long, tuning: ChartTuning = ChartTuning()): Chart {
        val map = SongMap(features, grid, onsets, tuning.limited())
        return Chart(
            version = VERSION,
            durationMs = (features.durationSeconds * 1000).roundToInt(),
            bpm = (grid.bpm * 10).roundToInt() / 10.0,
            beats = grid.beats.map { (it * 1000).roundToInt() },
            downbeat = grid.downbeat,
            beatsPerBar = grid.beatsPerBar,
            easy = map.level(Difficulty.EASY, Random(seed)),
            normal = map.level(Difficulty.NORMAL, Random(seed + 1)),
            hard = map.level(Difficulty.HARD, Random(seed + 2)),
            hardest = map.level(Difficulty.HARDEST, Random(seed + 3)),
        )
    }
}

/** What each difficulty keeps. */
private class Rules(
    /** The row length (ms) the level aims for: about Magic Tiles 3's tile time. */
    val targetRowMs: Double,
    /** Share of rows with a tile in the quietest and the loudest bars. */
    val quietFill: Double,
    val loudFill: Double,
    /** Least relative strength for a tile, by grid level: downbeat, beat, half beat, finer. */
    val minStrength: DoubleArray,
    /** A steady pulse on beats of loud bars, even where no attack stands out. */
    val pulse: Boolean,
    val holdShare: Double,
    val doubleShare: Double,
    /** Least beats between two doubles. */
    val doubleGapBeats: Double,
    /** Least tiles per second in every bar that isn't near-silent, however sparse the song. */
    val minPerSecond: Double,
)

private fun rulesFor(difficulty: Difficulty): Rules = when (difficulty) {
    Difficulty.EASY -> Rules(420.0, 0.4, 0.85, doubleArrayOf(0.10, 0.12, 0.45, 9.0), true, 0.22, 0.0, 99.0, 0.0)
    Difficulty.NORMAL -> Rules(280.0, 0.35, 0.75, doubleArrayOf(0.08, 0.10, 0.28, 0.6), true, 0.16, 0.03, 4.0, 0.0)
    Difficulty.HARD -> Rules(215.0, 0.5, 0.92, doubleArrayOf(0.06, 0.08, 0.18, 0.35), false, 0.12, 0.07, 2.0, 2.5)
    Difficulty.HARDEST -> Rules(165.0, 0.65, 1.0, doubleArrayOf(0.04, 0.05, 0.12, 0.22), false, 0.10, 0.10, 1.0, 4.0)
}

/** These rules with Tile Lab's [tuning] applied. */
private fun Rules.tuned(tuning: ChartTuning): Rules {
    val middle = (quietFill + loudFill) / 2
    fun fill(value: Double) = ((middle + (value - middle) * tuning.contrast) * tuning.density).coerceIn(0.05, 1.0)
    return Rules(
        targetRowMs = targetRowMs * tuning.rowLength,
        quietFill = fill(quietFill),
        loudFill = fill(loudFill),
        minStrength = DoubleArray(minStrength.size) { level ->
            minStrength[level] / tuning.sensitivity / (if (level >= 2) tuning.offBeats else 1.0)
        },
        pulse = pulse && tuning.pulse,
        holdShare = (holdShare * tuning.holds).coerceAtMost(0.6),
        doubleShare = (doubleShare * tuning.doubles).coerceAtMost(0.5),
        doubleGapBeats = doubleGapBeats,
        minPerSecond = minPerSecond * tuning.density,
    )
}

/** A position on the beat grid where a tile may go. */
private class Point(
    /** Beat position (beat index plus the step's share of the beat). */
    val position: Double,
    val time: Double,
    val beat: Int,
    /** Which subdivision of its beat: 0 is the beat itself. */
    val step: Int,
    /** 0 downbeat, 1 beat, 2 half beat (or the swung eighth), 3 finer. */
    val level: Int,
    val bar: Int,
    /** Position inside the bar, in subdivisions. */
    val barStep: Int,
) {
    var onset = 0.0
    var low = 0.0
    var high = 0.0
    var melody = 0.0
    var pitch = Float.NaN
    var score = 0.0
    var strength = 0.0
}

private class SongMap(
    private val features: Features,
    private val grid: BeatGrid,
    private val onsets: List<Onset>,
    private val tuning: ChartTuning,
) {

    private val duration = features.durationSeconds
    private val beatsPerBar = grid.beatsPerBar
    private val onsetTimes = DoubleArray(onsets.size) { onsets[it].time }
    private val frameDb = FloatArray(features.frameCount) { (20 * log10(features.energy[it] + 1e-9)).toFloat() }
    private val loudDb: Double = percentile(frameDb.filter { it > -60f }.map { it.toDouble() }.toDoubleArray(), 0.95)
    private val melodyReference: Double =
        max(percentile(features.newPitchStrength.filter { it > 0f }.map { it.toDouble() }.toDoubleArray(), 0.95), 1e-6)

    /** Steps per beat: 4 for straight songs, 3 for swung ones. */
    val steps: Int = detectSwing()
    private val firstBar = Math.floorDiv(-grid.downbeat, beatsPerBar)
    private val points: List<Point> = buildPoints()
    private val barCount = (points.maxOfOrNull { it.bar } ?: 0) + 1
    private val loudness = DoubleArray(barCount) { barLoudness(it) }

    init {
        scorePoints()
    }

    fun level(difficulty: Difficulty, random: Random): Level {
        val rules = rulesFor(difficulty).tuned(tuning)
        val unit = rowBeats(rules)
        val chosen = select(rules, unit)
        val holds = holds(chosen, rules, unit)
        val doubles = doubles(chosen, holds, rules)
        return Level(unit, lanes(chosen, holds, doubles, unit, random))
    }

    private fun barOf(beat: Int): Int = Math.floorDiv(beat - grid.downbeat, beatsPerBar) - firstBar

    /** Swung songs put their off-beat notes on the triplet thirds rather than the halves. */
    private fun detectSwing(): Int {
        var straightError = 0.0
        var swungError = 0.0
        var count = 0
        for (onset in onsets) {
            if (onset.strength < 0.2f) continue
            val position = grid.positionAt(onset.time)
            if (position < 0 || position >= grid.beats.size - 1) continue
            val phase = position - floor(position)
            if (min(phase, 1 - phase) < 0.12) continue
            straightError += onset.strength * STRAIGHT.minOf { abs(phase - it) }
            swungError += onset.strength * SWUNG.minOf { abs(phase - it) }
            count++
        }
        return if (count >= 24 && swungError < 0.7 * straightError) 3 else 4
    }

    private fun buildPoints(): List<Point> {
        val out = ArrayList<Point>(grid.beats.size * steps)
        for (beat in 0 until grid.beats.size - 1) {
            val inBar = Math.floorMod(beat - grid.downbeat, beatsPerBar)
            for (step in 0 until steps) {
                val position = beat + step.toDouble() / steps
                val time = grid.timeOf(position)
                if (time < START_MARGIN || time > duration - END_MARGIN) continue
                val level = when {
                    step == 0 -> if (grid.isDownbeat(beat)) 0 else 1
                    step == 2 -> 2
                    else -> 3
                }
                out.add(Point(position, time, beat, step, level, barOf(beat), inBar * steps + step))
            }
        }
        return out
    }

    /** 0 (quiet) to 1 (as loud as the song gets), from the bar's average level; -1 for near-silence. */
    private fun barLoudness(bar: Int): Double {
        val inBar = points.filter { it.bar == bar }
        if (inBar.isEmpty()) return -1.0
        val from = features.frameAt(inBar.first().time)
        val to = max(from + 1, features.frameAt(inBar.last().time + grid.beatSeconds / steps))
        var sum = 0.0
        for (frame in from until min(to, frameDb.size)) sum += frameDb[frame]
        val db = sum / max(1, min(to, frameDb.size) - from)
        if (db < loudDb - SILENCE_BELOW_DB) return -1.0
        return (1 + (db - loudDb) / LOUDNESS_RANGE_DB).coerceIn(0.0, 1.0)
    }

    private fun scorePoints() {
        if (points.isEmpty()) return
        val index = HashMap<Long, Point>(points.size * 2)
        for (point in points) index[key(point.position)] = point
        // Each attack counts for the grid position nearest to it, if it is close enough.
        for (onset in onsets) {
            val position = grid.positionAt(onset.time)
            val point = index[key(Math.round(position * steps).toDouble() / steps)] ?: continue
            val tolerance = min(MAX_SNAP_SECONDS, SNAP_SHARE * grid.beatLength(point.beat) / steps)
            if (abs(onset.time - point.time) > tolerance) continue
            point.onset = max(point.onset, onset.strength.toDouble())
            point.low = max(point.low, onset.low.toDouble())
            point.high = max(point.high, onset.high.toDouble())
        }
        for (point in points) {
            point.melody = melodyAt(point.time)
            point.pitch = features.newNoteAt(point.time)
            val melody = tuning.melody * point.melody
            point.score = (max(point.onset, melody) + 0.25 * min(point.onset, melody)) * LEVEL_WEIGHT[point.level]
        }
        smoothAcrossBars()
        // Strength is relative to the typical beat nearby: quiet passages get their tiles too.
        val beatScores = TreeMap<Double, Double>()
        for (point in points) if (point.level <= 1) beatScores[point.time] = point.score
        for (point in points) {
            val around = beatScores.subMap(point.time - REFERENCE_SECONDS, true, point.time + REFERENCE_SECONDS, true).values
            val reference = if (around.isEmpty()) FLOOR else max(FLOOR, percentile(around.toDoubleArray(), 0.8))
            point.strength = point.score / reference
        }
    }

    /** Blends each position's score with the same position in neighbouring bars of similar loudness. */
    private fun smoothAcrossBars() {
        val byBar = HashMap<Long, Double>()
        for (point in points) byBar[point.bar.toLong() * 1000 + point.barStep] = point.score
        val loud = loudness
        val smoothed = DoubleArray(points.size)
        for ((i, point) in points.withIndex()) {
            var sum = 0.0
            var count = 0
            for (offset in NEIGHBOUR_BARS) {
                val bar = point.bar + offset
                if (bar < 0 || bar >= barCount || abs(loud[bar] - loud[point.bar]) > 0.25) continue
                val score = byBar[bar.toLong() * 1000 + point.barStep] ?: continue
                sum += score
                count++
            }
            smoothed[i] = if (count > 0) (1 - tuning.repeatBars) * point.score + tuning.repeatBars * sum / count else point.score
        }
        for ((i, point) in points.withIndex()) point.score = smoothed[i]
    }


    /** The row length in beats: the grid step closest to the level's target row length. */
    private fun rowBeats(rules: Rules): Double {
        val candidates = if (steps == 3) doubleArrayOf(2.0, 1.0, 0.5, 1.0 / 3) else doubleArrayOf(2.0, 1.0, 0.5, 0.25)
        val beatMs = grid.beatSeconds * 1000
        return candidates.minByOrNull { abs(ln(it * beatMs / rules.targetRowMs)) } ?: 0.5
    }

    /** Whether a tile may sit on [point] with rows of [unit] beats. */
    private fun allowed(point: Point, unit: Double): Boolean = when {
        unit >= 2 - EPSILON -> point.step == 0 && Math.floorMod(point.beat - grid.downbeat, 2) == 0
        unit >= 1 - EPSILON -> point.step == 0
        unit >= 0.5 - EPSILON -> point.step == 0 || point.step == 2
        else -> true
    }

    private fun select(rules: Rules, unit: Double): List<Point> {
        val chosen = TreeMap<Double, Point>()
        val rows = beatsPerBar / unit
        // Busy levels stay busy however sparse the song: at least this many tiles in a bar.
        val least = min(rows, rules.minPerSecond * beatsPerBar * grid.beatSeconds).roundToInt()
        for ((bar, inBar) in points.groupBy { it.bar }.toSortedMap()) {
            val loud = loudness[bar]
            if (loud < 0) continue
            var budget = (rows * (rules.quietFill + (rules.loudFill - rules.quietFill) * loud.pow(0.8))).roundToInt()
            val places = inBar.filter { allowed(it, unit) }
            val candidates = places.filter { point ->
                point.strength >= rules.minStrength[point.level] || (rules.pulse && point.level <= 1 && loud > PULSE_LOUDNESS)
            }
            // Real attacks first, strongest first; a bare pulse on the beat only fills what's left.
            val ordered = candidates.sortedByDescending { point ->
                if (point.strength >= rules.minStrength[point.level]) point.strength else -1.0 + 0.1 * (2 - point.level)
            }
            var placed = 0
            for (point in ordered) {
                if (budget <= 0) break
                if (!fits(chosen, point, unit)) continue
                chosen[point.position] = point
                budget--
                placed++
            }
            if (placed < least) {
                // Places with some sound first, then beats before off-beats.
                val extra = places.filter { it.position !in chosen }.sortedWith(
                    compareBy<Point>({ if (it.strength >= FILL_MIN_STRENGTH) 0 else 1 }, { it.level }, { -it.strength }),
                )
                for (point in extra) {
                    if (placed >= least) break
                    if (!fits(chosen, point, unit)) continue
                    chosen[point.position] = point
                    placed++
                }
            }
        }
        return chosen.values.toList()
    }

    /** Whether [point] is at least a row away from every tile in [chosen]. */
    private fun fits(chosen: TreeMap<Double, Point>, point: Point, unit: Double): Boolean {
        val before = chosen.floorEntry(point.position)?.value
        val after = chosen.ceilingEntry(point.position)?.value
        if (before != null && point.position - before.position < unit - EPSILON) return false
        if (after != null && after.position - point.position < unit - EPSILON) return false
        return true
    }

    /**
     * Beats each chosen tile is held for (0 for a tap): where the sound rings on for at least two
     * rows. A hold may end where the next tile starts, as long tiles do in Piano Tiles.
     */
    private fun holds(chosen: List<Point>, rules: Rules, unit: Double): DoubleArray {
        val holds = DoubleArray(chosen.size)
        val lastPosition = grid.positionAt(duration - END_MARGIN)
        for (i in chosen.indices) {
            val point = chosen[i]
            if (point.melody < HOLD_MIN_MELODY && point.onset < HOLD_MIN_ONSET) continue
            val next = if (i + 1 < chosen.size) chosen[i + 1].position else lastPosition
            val room = min(next - point.position, MAX_HOLD_BEATS)
            if (room < 2 * unit - EPSILON) continue
            val rings = ringsFor(point, room)
            val beats = floor(rings / unit + EPSILON) * unit
            if (beats >= 2 * unit - EPSILON) holds[i] = beats
        }
        // Long tiles stay special: only the longest survive when there would be too many.
        val count = holds.count { it > 0 }
        val allowed = (chosen.size * rules.holdShare).roundToInt()
        if (count > allowed) {
            val keep = holds.indices.filter { holds[it] > 0 }.sortedByDescending { holds[it] }.take(allowed).toSet()
            for (i in holds.indices) if (i !in keep) holds[i] = 0.0
        }
        return holds
    }

    /** How clearly a new pitched note starts at [time], against the song's clear ones (0 to 1.2). */
    private fun melodyAt(time: Double): Double = (features.newNoteStrength(time) / melodyReference).coerceIn(0.0, 1.2)

    /**
     * How many beats (up to [limit]) the sound at [point] rings on: until it fades or something new
     * starts. Under a melody note, new means another clear note: a different pitch, or the same one
     * struck again. Drums may go on under it, as in Magic Tiles. Under any other sound, every
     * strong attack is new.
     */
    private fun ringsFor(point: Point, limit: Double): Double {
        val attackDb = averageDb(point.time + 0.03, point.time + 0.12)
        val pitched = point.melody >= HOLD_MIN_MELODY && !point.pitch.isNaN()
        val stepBeats = 1.0 / steps
        val after = point.time + OWN_ATTACK_SECONDS
        var beats = 0.0
        while (beats + stepBeats <= limit + EPSILON) {
            val reached = beats + stepBeats
            val time = grid.timeOf(point.position + reached)
            val from = max(after, time - STEP_SLACK_SECONDS)
            val to = time + STEP_SLACK_SECONDS
            // Something new at this step: the sound lasted until here.
            val newHere = if (pitched) anotherNoteAt(point, time, from, to) else strongOnsetBetween(from, to)
            if (newHere) return reached
            // It faded, or something new started between the steps.
            if (averageDb(time - 0.02, time + 0.02) < attackDb - tuning.holdFade) break
            if (!pitched && strongOnsetBetween(after, from)) break
            beats = reached
        }
        return beats
    }

    /**
     * Whether another clear note starts at [time]: a different pitch from [held]'s, or the same
     * one struck again (an attack from [from] to [to]). For a moment after it starts, a note still
     * reads as new itself, so a repeat only counts after that.
     */
    private fun anotherNoteAt(held: Point, time: Double, from: Double, to: Double): Boolean {
        if (melodyAt(time) < HOLD_MIN_MELODY) return false
        val pitch = features.newNoteAt(time)
        if (pitch.isNaN()) return false
        if (abs(foldOctave(pitch, held.pitch) - held.pitch) >= 1f) return true
        return time - held.time >= OWN_NOTE_SECONDS && strongOnsetBetween(from, to)
    }

    private fun strongOnsetBetween(from: Double, to: Double): Boolean {
        var index = lowerBound(onsetTimes, from)
        while (index < onsets.size && onsetTimes[index] < to) {
            if (onsets[index].strength >= HOLD_BREAKING_ONSET) return true
            index++
        }
        return false
    }

    private fun averageDb(from: Double, to: Double): Double {
        val first = features.frameAt(from)
        val last = max(first, features.frameAt(to))
        var sum = 0.0
        for (frame in first..last) sum += frameDb[frame]
        return sum / (last - first + 1)
    }

    /** Which chosen tiles become doubles: the strongest accents on beats, spread out. */
    private fun doubles(chosen: List<Point>, holds: DoubleArray, rules: Rules): BooleanArray {
        val doubles = BooleanArray(chosen.size)
        val target = (chosen.size * rules.doubleShare).roundToInt()
        if (target <= 0) return doubles
        val accents = chosen.indices.filter { holds[it] == 0.0 && chosen[it].level <= 1 && chosen[it].onset > 0 }.map { i ->
            val point = chosen[i]
            var accent = point.onset * (1 + 0.5 * point.low) * (1 + 0.5 * point.high)
            val bar = point.bar
            if (point.step == 0 && point.level == 0 && bar > 0 && loudness[bar] - loudness[bar - 1] >= 0.2) accent *= 1.5
            if (point.level == 0) accent *= 1.15
            Pair(i, accent)
        }.sortedByDescending { it.second }
        val taken = java.util.TreeSet<Double>()
        var made = 0
        for ((i, _) in accents) {
            if (made >= target) break
            val position = chosen[i].position
            val before = taken.floor(position)
            val after = taken.ceiling(position)
            if (before != null && position - before < rules.doubleGapBeats) continue
            if (after != null && after - position < rules.doubleGapBeats) continue
            doubles[i] = true
            taken.add(position)
            made++
        }
        return doubles
    }

    private fun lanes(chosen: List<Point>, holds: DoubleArray, doubles: BooleanArray, unit: Double, random: Random): List<Tile> {
        val tiles = ArrayList<Tile>(chosen.size + chosen.size / 10)
        var previous = intArrayOf(random.nextInt(LANES))
        var previousRowEnd = Double.NEGATIVE_INFINITY
        var direction = if (random.nextBoolean()) 1 else -1
        var previousPitch = Float.NaN
        var previousPitchTime = Double.NEGATIVE_INFINITY
        val recent = ArrayDeque<Int>()
        val melody = ArrayDeque<Pair<Double, Float>>()
        for (i in chosen.indices) {
            val point = chosen[i]
            val adjacent = point.position - previousRowEnd < 0.5 * unit
            val pitch = point.pitch
            if (!pitch.isNaN()) melody.addLast(Pair(point.time, pitch))
            while (melody.isNotEmpty() && melody.first().first < point.time - MELODY_WINDOW_SECONDS) melody.removeFirst()
            val lanes: IntArray = if (doubles[i]) {
                val pairs = listOf(intArrayOf(0, 2), intArrayOf(1, 3)).filter { pair -> pair.none { it in previous } }
                if (pairs.isEmpty()) intArrayOf(if (previous[0] % 2 == 0) 1 else 0, if (previous[0] % 2 == 0) 3 else 2) else pairs[random.nextInt(pairs.size)]
            } else {
                val last = previous[0]
                var step = 1
                var wanted: Int
                if (tuning.laneMelody > 0 && !pitch.isNaN() && !previousPitch.isNaN() && point.time - previousPitchTime < PITCH_MEMORY_SECONDS) {
                    val change = foldOctave(pitch, previousPitch) - previousPitch
                    wanted = if (change > 0.5f) 1 else if (change < -0.5f) -1 else 0
                    if (abs(change) >= JUMP_SEMITONES / max(tuning.jumps, 0.1)) step = 2
                } else if (adjacent) {
                    wanted = if (random.nextDouble() < 0.75) direction else -direction
                } else {
                    wanted = random.nextInt(3) - 1
                    if (random.nextDouble() < 0.3 * tuning.jumps) step = 2
                }
                if (wanted > 0 && last == LANES - 1) wanted = -1
                if (wanted < 0 && last == 0) wanted = 1
                val target = if (tuning.laneMelody > 0) melodyTarget(melody, pitch) else -1
                var options = (0 until LANES).filter { lane ->
                    lane !in previous && (!adjacent || !tuning.alternate || previous.all { (it + lane) % 2 == 1 })
                }
                if (options.isEmpty()) options = (0 until LANES).filter { it !in previous }
                val lane = options.maxByOrNull { lane ->
                    val delta = lane - last
                    var score = when {
                        wanted > 0 -> if (delta > 0) 2.0 else -2.0
                        wanted < 0 -> if (delta < 0) 2.0 else -2.0
                        else -> if (abs(delta) == 1) 1.0 else 0.0
                    }
                    score -= 0.5 * abs(abs(delta) - step)
                    if (target >= 0) score -= 0.6 * tuning.laneMelody * abs(lane - target)
                    score -= tuning.variety * recent.count { it == lane }
                    score + random.nextDouble() * 0.3
                } ?: ((last + 1) % LANES)
                if (lane != last) direction = if (lane > last) 1 else -1
                intArrayOf(lane)
            }
            for (lane in lanes) {
                tiles.add(Tile(beat = round6(point.position), lane = lane, hold = if (lanes.size == 1) round6(holds[i]) else 0.0))
                recent.addLast(lane)
            }
            while (recent.size > 3) recent.removeFirst()
            previous = lanes
            // Back-to-back means quick taps; after a hold, the next tile is free to follow the
            // melody (it still avoids the hold's lane).
            previousRowEnd = point.position + unit
            if (!pitch.isNaN()) {
                previousPitch = pitch
                previousPitchTime = point.time
            }
        }
        tiles.sortWith(compareBy<Tile> { it.beat }.thenBy { it.lane })
        return tiles
    }

    /** The lane the melody's pitch points to, within the range it spans over the last seconds; -1 without one. */
    private fun melodyTarget(melody: ArrayDeque<Pair<Double, Float>>, pitch: Float): Int {
        if (pitch.isNaN() || melody.size < 3) return -1
        var low = melody.minOf { it.second }
        var high = melody.maxOf { it.second }
        if (high - low < 5f) {
            val middle = (high + low) / 2
            low = middle - 2.5f
            high = middle + 2.5f
        }
        return (((pitch - low) / (high - low)) * (LANES - 1)).roundToInt().coerceIn(0, LANES - 1)
    }

    private fun key(position: Double): Long = (position * steps).roundToLong()

    private companion object {
        val STRAIGHT = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)
        val SWUNG = doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3, 1.0)
        val LEVEL_WEIGHT = doubleArrayOf(1.25, 1.0, 0.75, 0.55)
        val NEIGHBOUR_BARS = intArrayOf(-4, -2, -1, 1, 2, 4)
        const val START_MARGIN = 0.15
        const val END_MARGIN = 0.3
        const val MAX_SNAP_SECONDS = 0.05
        const val SNAP_SHARE = 0.42
        const val REFERENCE_SECONDS = 6.0
        const val FLOOR = 0.05
        const val SILENCE_BELOW_DB = 40.0
        const val LOUDNESS_RANGE_DB = 24.0
        const val PULSE_LOUDNESS = 0.3
        const val EPSILON = 1e-6
        const val MAX_HOLD_BEATS = 4.0
        const val HOLD_MIN_MELODY = 0.25
        const val HOLD_MIN_ONSET = 0.3

        const val HOLD_BREAKING_ONSET = 0.35f
        const val STEP_SLACK_SECONDS = 0.07
        const val OWN_ATTACK_SECONDS = 0.08
        const val OWN_NOTE_SECONDS = 0.2
        const val MELODY_WINDOW_SECONDS = 6.0
        const val PITCH_MEMORY_SECONDS = 2.5
        /** A melody leap of this many semitones (at the default jumps) skips a lane. */
        const val JUMP_SEMITONES = 5.0
        /** Least strength for a place to count as sounding when filling a busy level. */
        const val FILL_MIN_STRENGTH = 0.03
    }
}

private fun round6(value: Double): Double = Math.round(value * 1_000_000.0) / 1_000_000.0

/** Index of the first value in the sorted [values] that is at least [key]. */
private fun lowerBound(values: DoubleArray, key: Double): Int {
    var low = 0
    var high = values.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (values[middle] < key) low = middle + 1 else high = middle
    }
    return low
}
