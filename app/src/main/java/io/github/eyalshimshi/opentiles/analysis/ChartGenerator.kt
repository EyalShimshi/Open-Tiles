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
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Turns a song's beat grid and sounds into tile charts, one per difficulty, played like Piano
 * Tiles and Magic Tiles: every tile is one row tall, a row being a fixed share of a beat (the
 * level's unit, about an eighth note), so rows line up with the music's pulse.
 *
 * Version 7 is built on the owner's own Tap Studio sheets (SPEC-04 §13): what a person drums along
 * to a song. Hard is his natural tapping; Hardest is a notch harder.
 *
 * - **Where tiles may go:** only on the beat grid: beats, half beats and quarter beats (or the
 *   triplet thirds of swung songs).
 * - **Which positions get one:** each grid position scores the attacks on it (weighted by how long
 *   their sound lasts, so clicks count little) and melody notes starting there; downbeats and beats
 *   weigh more than off-beats, and bars that sound alike share their scores. A position's strength
 *   is judged mostly against the whole song, so quiet passages stay sparse and loud ones fill up.
 * - **How many:** each bar's intensity (its loudness and how much is going on in it) sets how many
 *   of its rows may get a tile, and every bar with sound gets at least one. A bar that sounds just
 *   like a recent one gets the same rhythm. Songs that drive on every eighth note fill their
 *   eighths; Hardest keeps a least number of tiles per second however sparse the song.
 * - **Long tiles** where a note rings on; in songs whose sound rings (a ballad's chords), a ringing
 *   note may swallow the weaker tiles under it. **Doubles** (two lanes apart, as in Piano Tiles) on
 *   the strongest accents and on the downbeats of sparse bars.
 * - **Lanes** make a route: a bar whose rhythm and tune repeat an earlier one's gets its lanes again;
 *   otherwise lanes go up and down with the melody, or climb and turn back through quick runs,
 *   mostly a lane at a time. Back-to-back rows never share a lane and switch between odd and even
 *   lanes, so both thumbs share the work.
 *
 * The same input, seed and [ChartTuning] always give the same charts.
 */
object ChartGenerator {

    /** Raise when the charts change, so that stored charts are made again. */
    const val VERSION = 7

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
    /** Share of rows that may get a tile in the calmest and in the most intense bars. */
    val calmFill: Double,
    val busyFill: Double,
    /** Least strength for a tile, by grid level: downbeat, beat, half beat, finer. */
    val minStrength: DoubleArray,
    /** A steady pulse on beats of loud bars, even where no attack stands out. */
    val pulse: Boolean,
    val holdShare: Double,
    val doubleShare: Double,
    /** Least beats between two doubles. */
    val doubleGapBeats: Double,
    /** Least tiles per second in every bar that isn't near-silent, however sparse the song. */
    val minPerSecond: Double,
    /** How readily, in songs whose sound rings on, a ringing note swallows the weaker tiles under it (0 to 1). */
    val legato: Double,
)

private fun rulesFor(difficulty: Difficulty): Rules = when (difficulty) {
    Difficulty.EASY -> Rules(420.0, 0.10, 0.85, doubleArrayOf(0.14, 0.20, 9.0, 9.0), true, 0.22, 0.0, 99.0, 0.0, 0.5)
    Difficulty.NORMAL -> Rules(280.0, 0.08, 0.70, doubleArrayOf(0.14, 0.17, 0.60, 1.1), true, 0.16, 0.03, 4.0, 0.0, 0.6)
    Difficulty.HARD -> Rules(215.0, 0.09, 0.90, doubleArrayOf(0.14, 0.17, 0.42, 0.77), false, 0.15, 0.07, 2.0, 0.0, 0.7)
    Difficulty.HARDEST -> Rules(190.0, 0.25, 1.0, doubleArrayOf(0.07, 0.085, 0.21, 0.35), false, 0.10, 0.10, 1.0, 3.0, 0.4)
}

/** These rules with Tile Lab's [tuning] applied. */
private fun Rules.tuned(tuning: ChartTuning): Rules {
    val middle = (calmFill + busyFill) / 2
    fun fill(value: Double) = ((middle + (value - middle) * tuning.contrast) * tuning.density).coerceIn(0.03, 1.0)
    val stricter = sqrt(tuning.density)
    return Rules(
        targetRowMs = targetRowMs * tuning.rowLength,
        calmFill = fill(calmFill),
        busyFill = fill(busyFill),
        minStrength = DoubleArray(minStrength.size) { level ->
            minStrength[level] / tuning.sensitivity / stricter / (if (level >= 2) tuning.offBeats else 1.0)
        },
        pulse = pulse && tuning.pulse,
        holdShare = (holdShare * tuning.holds).coerceAtMost(0.6),
        doubleShare = (doubleShare * tuning.doubles).coerceAtMost(0.5),
        doubleGapBeats = doubleGapBeats,
        minPerSecond = minPerSecond * tuning.density,
        legato = (legato * tuning.holds).coerceIn(0.0, 1.0),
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

    /** How much of the strongest attack here is still sounding 40 to 80 ms later (0 to 1). */
    var persistence = 0.0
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
    private val byBar: List<List<Point>> = run {
        val lists = List(barCount) { ArrayList<Point>() }
        for (point in points) lists[point.bar].add(point)
        lists
    }
    private val loudness = DoubleArray(barCount) { barLoudness(it) }
    private val lastPosition = grid.positionAt(duration - END_MARGIN)

    /** 0 to 1: how much the song drives on every eighth note, as a steady rock beat does. */
    private val drive: Double

    /** 0 to 1: how little its sound fades within a beat, as a ballad's ringing chords. */
    private val sustain: Double

    /** Per bar: 0 (calm) to 1 (as intense as the song gets); -1 for near-silence. */
    private val intensity: DoubleArray

    init {
        scorePoints()
        drive = measureDrive()
        sustain = measureSustain()
        intensity = barIntensity()
    }

    fun level(difficulty: Difficulty, random: Random): Level {
        val rules = rulesFor(difficulty).tuned(tuning)
        val unit = rowBeats(rules)
        val selected = select(rules, unit)
        val (chosen, held) = legato(selected, holds(selected, rules, unit), rules, unit, random)
        val doubled = doubles(chosen, held, rules)
        return Level(unit, route(chosen, held, doubled, unit, random))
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
        val inBar = byBar[bar]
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
            if (onset.strength > point.onset) point.persistence = onset.persistence.toDouble()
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
        // Strength is judged mostly against the typical beat of the whole song (quiet passages stay
        // sparse, as a player taps them), a little against the seconds around it.
        val dynamics = (DYNAMICS * tuning.contrast).coerceIn(0.0, 1.0)
        val beatScores = TreeMap<Double, Double>()
        for (point in points) if (point.level <= 1) beatScores[point.time] = point.score
        val whole = if (beatScores.isEmpty()) FLOOR else max(FLOOR, percentile(beatScores.values.toDoubleArray(), 0.8))
        for (point in points) {
            val around = beatScores.subMap(point.time - REFERENCE_SECONDS, true, point.time + REFERENCE_SECONDS, true).values
            val local = if (around.isEmpty()) FLOOR else max(FLOOR, percentile(around.toDoubleArray(), 0.8))
            point.strength = point.score / max(FLOOR, local.pow(1 - dynamics) * whole.pow(dynamics))
        }
    }

    /** Blends each position's score with the same position in neighbouring bars of similar loudness. */
    private fun smoothAcrossBars() {
        val byStep = HashMap<Long, Double>()
        for (point in points) byStep[point.bar.toLong() * 1000 + point.barStep] = point.score
        val smoothed = DoubleArray(points.size)
        for ((i, point) in points.withIndex()) {
            var sum = 0.0
            var count = 0
            for (offset in NEIGHBOUR_BARS) {
                val bar = point.bar + offset
                if (bar < 0 || bar >= barCount || abs(loudness[bar] - loudness[point.bar]) > 0.25) continue
                val score = byStep[bar.toLong() * 1000 + point.barStep] ?: continue
                sum += score
                count++
            }
            smoothed[i] = if (count > 0) (1 - tuning.repeatBars) * point.score + tuning.repeatBars * sum / count else point.score
        }
        for ((i, point) in points.withIndex()) point.score = smoothed[i]
    }

    /** Bars at least half as loud as the song gets (all sounding bars if none is). */
    private fun loudBars(): BooleanArray {
        val loud = BooleanArray(barCount) { loudness[it] > 0.5 }
        if (loud.none { it }) for (bar in 0 until barCount) loud[bar] = loudness[bar] >= 0
        return loud
    }

    /** From the share of the loud bars' eighth notes that have a strong attack: half or less is 0, three quarters or more is 1. */
    private fun measureDrive(): Double {
        val loud = loudBars()
        var eighths = 0
        var struck = 0
        for (point in points) {
            if (point.level > 2 || !loud[point.bar]) continue
            eighths++
            if (point.onset >= STYLE_ONSET) struck++
        }
        if (eighths == 0) return 0.0
        return ((struck.toDouble() / eighths - DRIVE_FROM) / DRIVE_RANGE).coerceIn(0.0, 1.0)
    }

    /** From how much the sound fades in the beat after a strong beat (median): 0.5 dB or less is 1, 2.5 dB or more is 0. */
    private fun measureSustain(): Double {
        val loud = loudBars()
        val beat = grid.beatSeconds
        val drops = ArrayList<Double>()
        for (point in points) {
            if (point.step != 0 || !loud[point.bar] || point.onset < STYLE_ONSET || point.time + beat > duration) continue
            drops.add(averageDb(point.time + 0.03, point.time + 0.12) - averageDb(point.time + beat - 0.05, point.time + beat - 0.01))
        }
        if (drops.isEmpty()) return 0.0
        return ((SUSTAIN_DB - percentile(drops.toDoubleArray(), 0.5)) / SUSTAIN_RANGE_DB).coerceIn(0.0, 1.0)
    }

    /** Loudness and how much is going on (its attacks against the song's busier bars), smoothed over the bars around. */
    private fun barIntensity(): DoubleArray {
        val activity = DoubleArray(barCount)
        for (point in points) activity[point.bar] += point.onset * LEVEL_WEIGHT[point.level]
        val busy = activity.filter { it > 0 }.toDoubleArray()
        val reference = if (busy.isEmpty()) 1.0 else max(percentile(busy, 0.8), 1e-6)
        val raw = DoubleArray(barCount) { bar ->
            if (loudness[bar] < 0) -1.0 else LOUDNESS_SHARE * loudness[bar] + (1 - LOUDNESS_SHARE) * min(1.0, activity[bar] / reference)
        }
        return DoubleArray(barCount) { bar ->
            if (raw[bar] < 0) {
                -1.0
            } else {
                var sum = 0.0
                var weight = 0.0
                for (offset in -1..1) {
                    val other = bar + offset
                    if (other < 0 || other >= barCount || raw[other] < 0) continue
                    val w = if (offset == 0) 0.5 else 0.25
                    sum += w * raw[other]
                    weight += w
                }
                min(1.0, sum / weight + DRIVE_LIFT * drive)
            }
        }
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
        // Hardest stays busy however sparse the song: at least this many tiles in a bar.
        val least = min(rows, rules.minPerSecond * beatsPerBar * grid.beatSeconds).roundToInt()
        // Songs that drive on every eighth note fill their eighths.
        val minStrength = rules.minStrength.copyOf()
        minStrength[2] *= 1 - DRIVE_OFFBEATS * drive
        val busyFill = min(1.0, rules.busyFill + DRIVE_FILL * drive)
        val rhythms = HashMap<Int, IntArray>()
        for (bar in 0 until barCount) {
            val level = intensity[bar]
            val inBar = byBar[bar]
            if (level < 0 || inBar.isEmpty()) continue
            val places = inBar.filter { allowed(it, unit) }
            // A bar that sounds just like a recent one gets the same rhythm, as a player taps it.
            val rhythm = rhythmLike(bar, rhythms)
            if (rhythm != null) {
                val copied = rhythm.toList().mapNotNull { step -> places.firstOrNull { it.barStep == step } }
                if (copied.size == rhythm.size && copied.all { fits(chosen, it, unit) }) {
                    for (point in copied) chosen[point.position] = point
                    rhythms[bar] = rhythm
                    continue
                }
            }
            val budget = (rows * (rules.calmFill + (busyFill - rules.calmFill) * level.pow(INTENSITY_POWER))).roundToInt()
            val candidates = places.filter { point ->
                point.strength >= minStrength[point.level] || (rules.pulse && point.level <= 1 && loudness[bar] > PULSE_LOUDNESS)
            }
            // Real attacks first, strongest first; a bare pulse on the beat only fills what's left.
            val ordered = candidates.sortedByDescending { point ->
                if (point.strength >= minStrength[point.level]) point.strength else -1.0 + 0.1 * (2 - point.level)
            }
            var placed = 0
            for (point in ordered) {
                if (placed >= budget) break
                if (!fits(chosen, point, unit)) continue
                chosen[point.position] = point
                placed++
            }
            // Every bar with something in it gets a tile: its strongest beat.
            if (placed == 0) {
                val anchor = places.filter { it.onset > 0 || it.melody > 0 }
                    .maxByOrNull { if (it.level <= 1) it.strength else 0.5 * it.strength }
                if (anchor != null && fits(chosen, anchor, unit)) {
                    chosen[anchor.position] = anchor
                    placed++
                }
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
            rhythms[bar] = places.filter { chosen.containsKey(it.position) }.map { it.barStep }.toIntArray()
        }
        return chosen.values.toList()
    }

    /**
     * The rhythm of the bar among the last [REPEAT_LOOKBACK_BARS] that sounds most like [bar], if
     * one sounds just like it (its scores [REPEAT_SIMILARITY] alike) and is about as intense.
     */
    private fun rhythmLike(bar: Int, rhythms: Map<Int, IntArray>): IntArray? {
        if (tuning.repeatBars <= 0.0) return null
        var best: IntArray? = null
        var bestSimilarity = 0.0
        for (other in bar - 1 downTo max(0, bar - REPEAT_LOOKBACK_BARS)) {
            val rhythm = rhythms[other] ?: continue
            if (intensity[other] < 0 || abs(intensity[other] - intensity[bar]) > REPEAT_INTENSITY) continue
            val similarity = similarity(byBar[bar], byBar[other]) ?: continue
            if (similarity < REPEAT_SIMILARITY) continue
            if (best == null || similarity > bestSimilarity) {
                best = rhythm
                bestSimilarity = similarity
            }
        }
        return best
    }

    /** Cosine similarity of two bars' position scores; null when they can't be compared. */
    private fun similarity(a: List<Point>, b: List<Point>): Double? {
        if (a.size != b.size) return null
        var dot = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            if (a[i].barStep != b[i].barStep) return null
            dot += a[i].score * b[i].score
            aa += a[i].score * a[i].score
            bb += b[i].score * b[i].score
        }
        if (aa <= 0.0 || bb <= 0.0) return null
        return dot / sqrt(aa * bb)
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
     * rows and a beat, before the next tile. In intense bars only notes with two beats of room ring
     * on. A hold may end where the next tile starts, as long tiles do in Piano Tiles.
     */
    private fun holds(chosen: List<Point>, rules: Rules, unit: Double): DoubleArray {
        val holds = DoubleArray(chosen.size)
        for (i in chosen.indices) {
            val point = chosen[i]
            if (point.melody < HOLD_MIN_MELODY && point.onset < HOLD_MIN_ONSET) continue
            val next = if (i + 1 < chosen.size) chosen[i + 1].position else lastPosition
            val room = min(next - point.position, MAX_HOLD_BEATS)
            if (room < max(HOLD_ROOM_BEATS, 2 * unit) - EPSILON) continue
            if (intensity[point.bar] > HOLD_CALM && room < 2.0 - EPSILON) continue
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

    /**
     * In a song whose sound rings on, a tile whose note keeps sounding for a beat or more may swallow
     * the weaker tiles under it (up to the next one at least [SWALLOW] as strong) and become a long
     * tile, as players hold a ballad's notes. How often: the level's legato times the song's sustain;
     * only for attacks that ring themselves (not a drum over a held pad) and outside the song's most
     * intense bars.
     */
    private fun legato(chosen: List<Point>, holds: DoubleArray, rules: Rules, unit: Double, random: Random): Pair<List<Point>, DoubleArray> {
        val chance = rules.legato * sustain
        if (chance <= 0.0 || chosen.isEmpty()) return Pair(chosen, holds)
        val keptPoints = ArrayList<Point>(chosen.size)
        val keptHolds = ArrayList<Double>(chosen.size)
        val least = max(1.0, 2 * unit)
        var i = 0
        while (i < chosen.size) {
            val point = chosen[i]
            var hold = holds[i]
            var next = i + 1
            // Drawn for every tile, so one tile's choice doesn't change the others'.
            val roll = random.nextDouble()
            // Only notes that ring themselves, and not at the song's most intense, where the groove counts.
            val rings = point.persistence >= LEGATO_PERSISTENCE && intensity[point.bar] <= LEGATO_INTENSITY
            if (hold == 0.0 && point.level <= 2 && rings && roll < chance) {
                var k = i + 1
                while (k < chosen.size && chosen[k].position - point.position < MAX_HOLD_BEATS && chosen[k].strength < SWALLOW * point.strength) k++
                val end = if (k < chosen.size) chosen[k].position else lastPosition
                val room = min(end - point.position, MAX_HOLD_BEATS)
                if (room >= least - EPSILON) {
                    val beats = floor(soundsFor(point, room) / unit + EPSILON) * unit
                    if (beats >= least - EPSILON) {
                        hold = beats
                        next = k
                    }
                }
            }
            keptPoints.add(point)
            keptHolds.add(hold)
            i = next
        }
        return Pair(keptPoints, keptHolds.toDoubleArray())
    }

    /** How many beats (up to [limit]) the sound at [point] stays within [ChartTuning.holdFade] of its attack. */
    private fun soundsFor(point: Point, limit: Double): Double {
        val attackDb = averageDb(point.time + 0.03, point.time + 0.12)
        val stepBeats = 1.0 / steps
        var beats = 0.0
        while (beats + stepBeats <= limit + EPSILON) {
            val time = grid.timeOf(point.position + beats + stepBeats)
            if (averageDb(time - 0.02, time + 0.02) < attackDb - tuning.holdFade) break
            beats += stepBeats
        }
        return beats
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

    /**
     * Which chosen tiles become doubles: the strongest accents on beats, more of them in songs that
     * drive, the downbeat of a sparse bar and of a bar that jumps in intensity counting extra; spread out.
     */
    private fun doubles(chosen: List<Point>, holds: DoubleArray, rules: Rules): BooleanArray {
        val doubles = BooleanArray(chosen.size)
        val target = (chosen.size * rules.doubleShare * (1 + DRIVE_DOUBLES * drive)).roundToInt()
        if (target <= 0) return doubles
        val perBar = IntArray(barCount)
        for (point in chosen) perBar[point.bar]++
        val accents = chosen.indices.filter { holds[it] == 0.0 && chosen[it].level <= 1 && chosen[it].onset > 0 }.map { i ->
            val point = chosen[i]
            var accent = point.onset * (1 + 0.5 * point.low) * (1 + 0.5 * point.high)
            val bar = point.bar
            if (point.level == 0) {
                accent *= 1.15
                if (bar > 0 && intensity[bar] - intensity[bar - 1] >= 0.2) accent *= 1.5
                if (perBar[bar] <= 2) accent *= 1.3
            }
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

    /**
     * Lanes, as a route a player can read. A bar whose rhythm, doubles, long tiles and tune repeat
     * an earlier bar's gets that bar's lanes again (a bar without a tune may get them mirrored).
     * Otherwise each tile steps from the last: up and down with the melody when it has one, within
     * the range the tune spans; else on in the same direction or back, climbing and turning
     * through quick runs, mostly one lane at a time and now and then two. Back-to-back rows never
     * share a lane and (with [ChartTuning.alternate]) switch between odd and even lanes; after a
     * pause a lane may come again. Doubles are two lanes apart.
     */
    private fun route(chosen: List<Point>, holds: DoubleArray, doubles: BooleanArray, unit: Double, random: Random): List<Tile> {
        val lanes = arrayOfNulls<IntArray>(chosen.size)
        val patterns = HashMap<List<Int>, List<IntArray>>()
        var previous = intArrayOf(random.nextInt(LANES))
        var previousEnd = Double.NEGATIVE_INFINITY
        var direction = if (random.nextBoolean()) 1 else -1
        var previousPitch = Float.NaN
        var previousPitchTime = Double.NEGATIVE_INFINITY
        val recent = ArrayDeque<Int>()
        val melody = ArrayDeque<Pair<Double, Float>>()
        var start = 0
        while (start < chosen.size) {
            var end = start
            while (end < chosen.size && chosen[end].bar == chosen[start].bar) end++
            val signature = signature(chosen, holds, doubles, unit, start, end)
            val known = if (end - start >= 2 && tuning.repeatBars > 0.0) patterns[signature] else null
            val touchingStart = chosen[start].position - previousEnd < 0.5 * unit
            val tuneless = (start until end).all { chosen[it].pitch.isNaN() }
            val reuse = known?.let { pattern ->
                val variants = if (tuneless) listOf(pattern, mirrored(pattern)) else listOf(pattern)
                variants.firstOrNull { variant -> !touchingStart || follows(variant[0], previous) }
            }
            for (k in start until end) {
                val point = chosen[k]
                val touching = point.position - previousEnd < 0.5 * unit
                val pitch = point.pitch
                if (!pitch.isNaN()) melody.addLast(Pair(point.time, pitch))
                while (melody.isNotEmpty() && melody.first().first < point.time - MELODY_WINDOW_SECONDS) melody.removeFirst()
                val laneSet: IntArray = when {
                    reuse != null -> reuse[k - start]
                    doubles[k] -> {
                        val free = DOUBLE_PAIRS.filter { pair -> pair.none { it in previous } }
                        val options = free.ifEmpty { DOUBLE_PAIRS }
                        options[random.nextInt(options.size)]
                    }
                    else -> {
                        val last = previous[if (previous.size == 1) 0 else random.nextInt(previous.size)]
                        val wanted: Int
                        var step = 1
                        if (tuning.laneMelody > 0 && !pitch.isNaN() && !previousPitch.isNaN() && point.time - previousPitchTime < PITCH_MEMORY_SECONDS) {
                            val change = foldOctave(pitch, previousPitch) - previousPitch
                            wanted = if (change > 0.5f) 1 else if (change < -0.5f) -1 else 0
                            if (abs(change) >= JUMP_SEMITONES / max(tuning.jumps, 0.1)) step = 2
                        } else {
                            val keeps = if (touching) RUN_KEEPS_DIRECTION else WALK_KEEPS_DIRECTION
                            wanted = if (random.nextDouble() < keeps) direction else -direction
                            if (!touching && random.nextDouble() < WALK_JUMP_CHANCE * tuning.jumps) step = 2
                        }
                        val target = if (tuning.laneMelody > 0) melodyTarget(melody, pitch) else -1
                        var best = -1
                        var bestScore = Double.NEGATIVE_INFINITY
                        for (lane in 0 until LANES) {
                            if (touching && !follows(intArrayOf(lane), previous)) continue
                            if (!touching && lane in previous && random.nextDouble() >= SAME_LANE_CHANCE) continue
                            val delta = lane - last
                            var score = when {
                                wanted != 0 -> if (delta * wanted > 0) 2.0 else if (delta == 0) -0.5 else -2.0
                                else -> if (abs(delta) == 1) 1.0 else if (delta == 0) 0.3 else 0.0
                            }
                            score -= 0.6 * abs(abs(delta) - step)
                            if (abs(delta) == LANES - 1) score -= 1.0
                            if (target >= 0) score -= 0.6 * tuning.laneMelody * abs(lane - target)
                            score -= tuning.variety * recent.count { it == lane }
                            score += random.nextDouble() * 0.3
                            if (score > bestScore) {
                                bestScore = score
                                best = lane
                            }
                        }
                        if (best < 0) best = (0 until LANES).first { it !in previous }
                        intArrayOf(best)
                    }
                }
                if (laneSet.size == 1 && previous.size == 1 && laneSet[0] != previous[0]) direction = if (laneSet[0] > previous[0]) 1 else -1
                if (laneSet.size == 1 && laneSet[0] == 0) direction = 1
                if (laneSet.size == 1 && laneSet[0] == LANES - 1) direction = -1
                lanes[k] = laneSet
                for (lane in laneSet) recent.addLast(lane)
                while (recent.size > RECENT_LANES) recent.removeFirst()
                previous = laneSet
                previousEnd = point.position + max(unit, holds[k])
                if (!pitch.isNaN()) {
                    previousPitch = pitch
                    previousPitchTime = point.time
                }
            }
            if (reuse == null && end - start >= 2) patterns.putIfAbsent(signature, (start until end).map { lanes[it]!! })
            start = end
        }
        val tiles = ArrayList<Tile>(chosen.size + chosen.size / 8)
        for (k in chosen.indices) {
            val laneSet = lanes[k] ?: continue
            for (lane in laneSet) {
                tiles.add(Tile(beat = round6(chosen[k].position), lane = lane, hold = if (laneSet.size == 1) round6(holds[k]) else 0.0))
            }
        }
        tiles.sortWith(compareBy<Tile> { it.beat }.thenBy { it.lane })
        return tiles
    }

    /** A bar's rhythm for [route]: each tile's place in the bar, whether it is a double, how many rows it is held, and its note against the bar's first. */
    private fun signature(chosen: List<Point>, holds: DoubleArray, doubles: BooleanArray, unit: Double, start: Int, end: Int): List<Int> {
        var first = Float.NaN
        for (k in start until end) {
            if (!chosen[k].pitch.isNaN()) {
                first = chosen[k].pitch
                break
            }
        }
        val out = ArrayList<Int>((end - start) * 3)
        for (k in start until end) {
            val point = chosen[k]
            out.add(point.barStep)
            out.add((if (doubles[k]) 1 else 0) + 2 * (holds[k] / unit).roundToInt())
            val pitch = point.pitch
            out.add(if (pitch.isNaN() || first.isNaN()) NO_PITCH else (foldOctave(pitch, first) - first).roundToInt())
        }
        return out
    }

    /** Whether a row of [lanes] may come right after (touching) a row of [previous]. */
    private fun follows(lanes: IntArray, previous: IntArray): Boolean =
        lanes.none { it in previous } && (!tuning.alternate || lanes.all { lane -> previous.all { (it + lane) % 2 == 1 } })

    private fun mirrored(pattern: List<IntArray>): List<IntArray> =
        pattern.map { row -> IntArray(row.size) { LANES - 1 - row[row.size - 1 - it] } }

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
        val LEVEL_WEIGHT = doubleArrayOf(1.25, 1.0, 0.9, 0.7)
        val NEIGHBOUR_BARS = intArrayOf(-4, -2, -1, 1, 2, 4)
        val DOUBLE_PAIRS = listOf(intArrayOf(0, 2), intArrayOf(1, 3))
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

        /** How much a position's strength is judged against the whole song rather than the 12 s around it (at contrast 1). */
        const val DYNAMICS = 0.75

        /** A bar's intensity: this much loudness, the rest how much is going on. */
        const val LOUDNESS_SHARE = 0.5

        /** Calm bars keep fewer of their rows than intensity alone says (the owner's quiet intros). */
        const val INTENSITY_POWER = 1.15

        /** An attack this strong counts toward a song's drive and sustain. */
        const val STYLE_ONSET = 0.3
        const val DRIVE_FROM = 0.5
        const val DRIVE_RANGE = 0.25

        /** A driving song's bars count this much more intense, fill this much more of their rows, and have off-beats this much easier. */
        const val DRIVE_LIFT = 0.15
        const val DRIVE_FILL = 0.1
        const val DRIVE_OFFBEATS = 0.6

        /** A driving song gets up to twice the doubles. */
        const val DRIVE_DOUBLES = 1.0
        const val SUSTAIN_DB = 2.5
        const val SUSTAIN_RANGE_DB = 2.0

        /** Bars this alike (cosine of their scores), at most this far back and this different in intensity, share a rhythm. */
        const val REPEAT_SIMILARITY = 0.98
        const val REPEAT_LOOKBACK_BARS = 16
        const val REPEAT_INTENSITY = 0.2

        const val MAX_HOLD_BEATS = 4.0

        /** Least room (beats) before the next tile for a long tile, and the intensity above which it needs two beats. */
        const val HOLD_ROOM_BEATS = 1.0
        const val HOLD_CALM = 0.6
        const val HOLD_MIN_MELODY = 0.25
        const val HOLD_MIN_ONSET = 0.3

        /** A ringing note swallows the tiles under it that are less than this share of its strength. */
        const val SWALLOW = 0.7

        /** Least persistence of a note that swallows, and the most intense bars where one may. */
        const val LEGATO_PERSISTENCE = 0.5
        const val LEGATO_INTENSITY = 0.85
        const val HOLD_BREAKING_ONSET = 0.35f
        const val STEP_SLACK_SECONDS = 0.07
        const val OWN_ATTACK_SECONDS = 0.08
        const val OWN_NOTE_SECONDS = 0.2
        const val MELODY_WINDOW_SECONDS = 6.0
        const val PITCH_MEMORY_SECONDS = 2.5

        /** A melody leap of this many semitones (at the default jumps) skips a lane. */
        const val JUMP_SEMITONES = 5.0

        /** Without a tune: how often the route keeps its direction in a quick run and elsewhere, and jumps a lane. */
        const val RUN_KEEPS_DIRECTION = 0.7
        const val WALK_KEEPS_DIRECTION = 0.6
        const val WALK_JUMP_CHANCE = 0.3

        /** After a pause, how often a lane may come again. */
        const val SAME_LANE_CHANCE = 0.45
        const val RECENT_LANES = 4
        const val NO_PITCH = 99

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
