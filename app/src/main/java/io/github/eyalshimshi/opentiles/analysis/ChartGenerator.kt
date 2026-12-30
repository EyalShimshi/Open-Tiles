package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.DOUBLE_EFFORT
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.PEAK_SECONDS
import io.github.eyalshimshi.opentiles.game.SpeedPoint
import io.github.eyalshimshi.opentiles.game.Tile
import io.github.eyalshimshi.opentiles.game.rate
import io.github.eyalshimshi.opentiles.game.roundHalfUp
import kotlin.math.abs
import kotlin.math.exp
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
 * level's unit, about an eighth note), so rows line up with the music's pulse, and the board
 * scrolls at one speed for the whole song.
 *
 * Version 7 was built on the owner's own Tap Studio sheets (SPEC-04 §13); version 8 (round 5)
 * makes every song's levels equally hard (§7.7), shapes them by the song's parts (§7.8) and adds
 * slides.
 *
 * - **Where tiles may go:** only on the beat grid: beats, half beats and quarter beats (or the
 *   triplet thirds of swung songs), and only where the music is (version 11): from its first
 *   attack to its last, as [PlaySpanFinder] finds them, leaving out silence, sound fading below
 *   hearing, and talk, crowds and jingles at the song's edges. The chart's play span
 *   ([Chart.playFromMs] to [Chart.playToMs]) holds every tile, long tiles' ends too.
 * - **Which positions get one:** each grid position scores the attacks on it (weighted by how long
 *   their sound lasts, so clicks count little) and melody notes starting there; downbeats and beats
 *   weigh more than off-beats, and bars that sound alike share their scores. A position's strength
 *   is judged mostly against the whole song, so quiet passages stay sparse and loud ones fill up.
 * - **How many:** each bar's intensity and its part of the song (calmer intros and breaks, rising
 *   build-ups, fuller drops and climax) set how many of its rows may get a tile, and every bar
 *   with sound gets at least one. Then every level is brought to the same effort on every song
 *   (tiles per second, doubles counting extra), within a margin, and no stretch gets too busy for
 *   the level: at most so many tiles in any four seconds, and runs of back-to-back tiles no longer
 *   than the scroll speed allows.
 * - **Long tiles** where a note rings on; in ringing songs a note may swallow the weaker tiles under
 *   it. Some taps right at a long tile's end become **slides** into the lane beside it (Normal and
 *   harder); the rest go to the other hand's lanes. **Doubles** on the strongest accents,
 *   the first beat of a drop or the climax, and the downbeats of sparse bars.
 * - **Lanes** make a route: a bar whose rhythm and tune repeat an earlier one's gets its lanes again
 *   (shifted every other time, never three bars running); otherwise lanes go up and down with the
 *   melody, or climb and turn back through quick runs, mostly a lane at a time. Back-to-back rows
 *   never share a lane and switch between odd and even lanes, so both thumbs share the work.
 *
 * The same input, seed and [ChartTuning]s always give the same charts.
 */
object ChartGenerator {

    /** Raise when the charts change, so that stored charts are made again. */
    const val VERSION = 11

    /** The four levels, each made with its own tuning from [tunings]. */
    fun generate(features: Features, grid: BeatGrid, onsets: List<Onset>, seed: Long, tunings: LevelTunings = LevelTunings()): Chart =
        make(features, grid, onsets, seed, tunings).chart

    /** The four levels, all made with [tuning]. */
    fun generate(features: Features, grid: BeatGrid, onsets: List<Onset>, seed: Long, tuning: ChartTuning): Chart =
        generate(features, grid, onsets, seed, LevelTunings.all(tuning))

    /** What the tile maker made of the song (for X-ray), from the same input as [generate]; the bars and parts as [difficulty]'s tuning hears them. */
    fun insight(
        features: Features,
        grid: BeatGrid,
        onsets: List<Onset>,
        seed: Long,
        tunings: LevelTunings = LevelTunings(),
        difficulty: Difficulty = Difficulty.HARD,
    ): SongInsight {
        val made = make(features, grid, onsets, seed, tunings)
        return made.maps.getValue(difficulty).insight(made.reasons)
    }

    /** [insight] for [difficulty] alone (X-ray in Watch demo): a quarter of the work, so the demo's X-ray is ready sooner. */
    fun levelInsight(features: Features, grid: BeatGrid, onsets: List<Onset>, seed: Long, tunings: LevelTunings, difficulty: Difficulty): SongInsight {
        val map = SongMap(features, grid, onsets, tunings[difficulty].limited(), PlaySpanFinder.find(features, grid, onsets))
        val reasons = map.level(difficulty, Random(seed + difficulty.ordinal)).second
        return map.insight(mapOf(difficulty to reasons))
    }

    private class Made(val chart: Chart, val maps: Map<Difficulty, SongMap>, val reasons: Map<Difficulty, List<TileReason>>)

    /** Every level from the song map of its own tuning (one map for levels that share a tuning). */
    private fun make(features: Features, grid: BeatGrid, onsets: List<Onset>, seed: Long, tunings: LevelTunings): Made {
        val span = PlaySpanFinder.find(features, grid, onsets)
        val byTuning = HashMap<ChartTuning, SongMap>()
        val maps = Difficulty.entries.associateWith { difficulty ->
            val tuning = tunings[difficulty].limited()
            byTuning.getOrPut(tuning) { SongMap(features, grid, onsets, tuning, span) }
        }
        val levels = Difficulty.entries.associateWith { difficulty ->
            maps.getValue(difficulty).level(difficulty, Random(seed + difficulty.ordinal))
        }
        val chart = Chart(
            version = VERSION,
            durationMs = (features.durationSeconds * 1000).roundToInt(),
            bpm = (grid.bpm * 10).roundToInt() / 10.0,
            beats = grid.beats.map { (it * 1000).roundToInt() },
            downbeat = grid.downbeat,
            beatsPerBar = grid.beatsPerBar,
            easy = levels.getValue(Difficulty.EASY).first,
            normal = levels.getValue(Difficulty.NORMAL).first,
            hard = levels.getValue(Difficulty.HARD).first,
            hardest = levels.getValue(Difficulty.HARDEST).first,
            playFromMs = (span.from * 1000).roundToInt(),
            playToMs = (span.to * 1000).roundToInt(),
        )
        return Made(chart, maps, levels.mapValues { it.value.second })
    }
}

/** What each difficulty keeps. */
private class Rules(
    /** The row length (ms) the level aims for, and the shortest and longest it accepts: the scroll speed. */
    val targetRowMs: Double,
    val minRowMs: Double,
    val maxRowMs: Double,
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
    /** The effort per second ([rate]) the level is brought to on every song. */
    val effort: Double,
    /** The most effort in any [PEAK_SECONDS] seconds, per second. */
    val peakEffort: Double,
    /** The longest run of back-to-back rows at rows of [REFERENCE_ROW_MS]; shorter at faster rows. */
    val runRows: Double,
    /** Long tiles followed right away by a tap become slides. */
    val slides: Boolean,
    /** Tile Lab's max speed: at most this many tiles a second in any stretch (0: no cap beyond [peakEffort]). */
    val maxSpeed: Double = 0.0,
)

// Round 6: the scale moved up (owner: "Hardest should be normal/hard, and there should be two more
// difficult versions"). Normal now plays about like the old Hard and Hardest together; Hard and
// Hardest go beyond, with rows down to sixteenth notes.
private fun rulesFor(difficulty: Difficulty): Rules = when (difficulty) {
    Difficulty.EASY -> Rules(420.0, 330.0, 750.0, 0.10, 0.85, doubleArrayOf(0.14, 0.20, 9.0, 9.0), true, 0.22, 0.0, 99.0, 0.0, 0.5, 1.05, 2.0, 3.0, false)
    Difficulty.NORMAL -> Rules(215.0, 190.0, 380.0, 0.09, 0.90, doubleArrayOf(0.14, 0.17, 0.42, 0.77), false, 0.15, 0.07, 2.0, 0.0, 0.7, 2.6, 4.2, 6.0, true)
    Difficulty.HARD -> Rules(180.0, 150.0, 320.0, 0.25, 1.0, doubleArrayOf(0.07, 0.085, 0.21, 0.35), false, 0.12, 0.10, 1.0, 2.5, 0.55, 3.4, 5.4, 12.0, true)
    Difficulty.HARDEST -> Rules(150.0, 115.0, 260.0, 0.40, 1.0, doubleArrayOf(0.05, 0.06, 0.14, 0.22), false, 0.10, 0.14, 1.0, 3.5, 0.4, 4.3, 6.8, 28.0, true)
}

/** These rules with Tile Lab's [tuning] applied. */
private fun Rules.tuned(tuning: ChartTuning): Rules {
    val middle = (calmFill + busyFill) / 2
    fun fill(value: Double) = (middle + (value - middle) * tuning.contrast).coerceIn(0.03, 1.0)
    return Rules(
        targetRowMs = targetRowMs * tuning.rowLength,
        minRowMs = minRowMs * tuning.rowLength,
        maxRowMs = maxRowMs * tuning.rowLength,
        calmFill = fill(calmFill),
        busyFill = fill(busyFill),
        minStrength = DoubleArray(minStrength.size) { level ->
            minStrength[level] / tuning.sensitivity / (if (level >= 2) tuning.offBeats else 1.0)
        },
        pulse = pulse && tuning.pulse,
        holdShare = (holdShare * tuning.holds).coerceAtMost(0.6),
        doubleShare = (doubleShare * tuning.doubles).coerceAtMost(0.5),
        doubleGapBeats = doubleGapBeats,
        minPerSecond = capped(minPerSecond * tuning.density, tuning.maxSpeed * UNDER_MAX_SPEED),
        legato = (legato * tuning.holds).coerceIn(0.0, 1.0),
        effort = capped(effort * tuning.density, tuning.maxSpeed * UNDER_MAX_SPEED),
        peakEffort = capped(peakEffort * tuning.density, tuning.maxSpeed),
        runRows = runRows * tuning.density,
        slides = slides && tuning.slides,
        maxSpeed = tuning.maxSpeed,
    )
}

/** A level's effort aims this far under Tile Lab's max speed. */
private const val UNDER_MAX_SPEED = 0.75

/** [value], at most [cap] when there is one (above 0). */
private fun capped(value: Double, cap: Double): Double = if (cap > 0) min(value, cap) else value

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

/** One level before its lanes: the tiles' places, why each is there, how long each is held, doubles and slides. */
private class Draft(
    val points: List<Point>,
    val reasons: List<TileReason>,
    val holds: DoubleArray,
    val doubles: BooleanArray,
    val slides: BooleanArray,
)

private class SongMap(
    private val features: Features,
    private val grid: BeatGrid,
    private val onsets: List<Onset>,
    private val tuning: ChartTuning,
    /** Where the music is: no tile before its first note or after its last, no long tile past its end. */
    private val span: PlaySpan,
) {

    private val duration = features.durationSeconds
    private val beatsPerBar = grid.beatsPerBar
    private val beatsMs: List<Int> = grid.beats.map { (it * 1000).roundToInt() }
    private val onsetTimes = DoubleArray(onsets.size) { onsets[it].time }
    private val frameDb = FloatArray(features.frameCount) { (20 * log10(features.energy[it] + 1e-9)).toFloat() }
    private val loudDb: Double = percentile(frameDb.filter { it > -60f }.map { it.toDouble() }.toDoubleArray(), 0.95)
    private val melodyReference: Double =
        max(percentile(features.newPitchStrength.filter { it > 0f }.map { it.toDouble() }.toDoubleArray(), 0.95), 1e-6)

    /** Steps per beat: 4 for straight songs, 3 for swung ones. */
    val steps: Int = detectSwing()

    /** The first and last times (seconds) a tile may go: the music's first and last notes, give or take the snap to the grid. */
    private val tilesFrom = max(START_MARGIN, span.firstNote - NOTE_REACH_SECONDS)
    private val tilesTo = min(duration - END_MARGIN, span.lastNote + NOTE_REACH_SECONDS)

    /** Bars are counted from the one the music starts in. */
    private val firstBar = (max(0, floor(grid.positionAt(tilesFrom)).toInt()) - grid.downbeat).floorDiv(beatsPerBar)
    private val points: List<Point> = buildPoints()
    private val barCount = (points.maxOfOrNull { it.bar } ?: 0) + 1
    private val byBar: List<List<Point>> = run {
        val lists = List(barCount) { ArrayList<Point>() }
        for (point in points) lists[point.bar].add(point)
        lists
    }
    private val loudness = DoubleArray(barCount) { barLoudness(it) }

    /** Where long tiles must end by: the end of the play span. */
    private val lastPosition = grid.positionAt(min(duration - END_MARGIN, span.to - END_SLACK_SECONDS))

    /** 0 to 1: how much the song drives on every eighth note, as a steady rock beat does. */
    private val drive: Double

    /** 0 to 1: how little its sound fades within a beat, as a ballad's ringing chords. */
    private val sustain: Double

    /** Per bar: 0 (calm) to 1 (as intense as the song gets); -1 for near-silence. */
    private val intensity: DoubleArray

    /** Per bar: how much it sounds of attacks, against the song's busier bars (0 to 1). */
    private val activity: DoubleArray

    /** The song's parts (§7.8). */
    private val sections: List<SectionFinder.Span>

    /** Per bar: its part's role, where it is in a build-up (0 to 1; -1 outside one), and a factor on its tiles. */
    private val roleOfBar: Array<Section.Role>
    private val buildProgress: DoubleArray
    private val shape: DoubleArray

    /** The first bar of a drop or of the climax: its downbeat is an accent. */
    private val partStart: BooleanArray

    init {
        scorePoints()
        drive = measureDrive()
        sustain = measureSustain()
        activity = barActivity()
        intensity = barIntensity()
        sections = SectionFinder.find(barVectors(), intensity)
        roleOfBar = Array(barCount) { Section.Role.CALM }
        buildProgress = DoubleArray(barCount) { -1.0 }
        partStart = BooleanArray(barCount)
        for ((index, span) in sections.withIndex()) {
            for (bar in span.from until min(span.to, barCount)) {
                roleOfBar[bar] = span.role
                if (span.role == Section.Role.BUILD_UP) buildProgress[bar] = (bar - span.from + 1).toDouble() / span.length
            }
            val previous = sections.getOrNull(index - 1)?.role
            if ((span.role == Section.Role.DROP || span.role == Section.Role.CLIMAX) && previous != span.role && span.from < barCount) {
                partStart[span.from] = true
            }
        }
        shape = DoubleArray(barCount) { bar ->
            val factor = if (buildProgress[bar] >= 0) BUILD_FROM + (BUILD_TO - BUILD_FROM) * buildProgress[bar] else roleFactor(roleOfBar[bar])
            (1 + (factor - 1) * tuning.songShape).coerceAtLeast(0.2)
        }
    }

    /** The song as this map hears it, with [reasons] for each level's tiles (for X-ray). */
    fun insight(reasons: Map<Difficulty, List<TileReason>>): SongInsight {
        val sectionOfBar = IntArray(barCount) { -1 }
        for ((index, span) in sections.withIndex()) for (bar in span.from until min(span.to, barCount)) sectionOfBar[bar] = index
        val bars = (0 until barCount).map { bar ->
            val start = barStart(bar)
            BarInsight(start, start + beatsPerBar, intensity[bar].toFloat(), loudness[bar].toFloat(), sectionOfBar[bar])
        }
        val parts = sections.map { Section(barStart(it.from), barStart(it.to), it.role, it.energy.toFloat()) }
        return SongInsight(bars, parts, drive.toFloat(), sustain.toFloat(), reasons)
    }

    /** Beat position where bar [bar] starts. */
    private fun barStart(bar: Int): Double = ((bar + firstBar) * beatsPerBar + grid.downbeat).toDouble()

    /** One level with this map's tuning, and why each of its rows is there. */
    fun level(difficulty: Difficulty, random: Random): Pair<Level, List<TileReason>> {
        val rules = rulesFor(difficulty).tuned(tuning)
        val unit = rowBeats(rules)
        val seed = random.nextLong()
        // Even levels bring the draft to the level's effort (which Tiles scales); otherwise Tiles scales the draft itself.
        var best = draft(rules, unit, if (tuning.evenLevels) 1.0 else tuning.density, seed)
        if (tuning.evenLevels && best.points.isNotEmpty()) {
            val natural = effort(best, unit)
            val low = rules.effort * (1 - EFFORT_MARGIN)
            val high = rules.effort * (1 + EFFORT_MARGIN)
            if (natural < low || natural > high) {
                // Busier with a larger scale: halve the range toward the margin's nearest edge.
                val aim = natural.coerceIn(low, high)
                var bestError = abs(natural - aim)
                var from = ln(MIN_SCALE)
                var to = ln(MAX_SCALE)
                repeat(SCALE_STEPS) {
                    val middle = (from + to) / 2
                    val candidate = draft(rules, unit, exp(middle), seed)
                    val made = effort(candidate, unit)
                    if (abs(made - aim) < bestError) {
                        best = candidate
                        bestError = abs(made - aim)
                    }
                    if (made < aim) from = middle else to = middle
                }
            }
        }
        val tiles = route(best, unit, Random(seed))
        return Pair(Level(unit, tiles, speedProfile()), best.reasons)
    }

    /** The level's places, holds, doubles and slides with every bar's share of tiles times [scale]. */
    private fun draft(rules: Rules, unit: Double, scale: Double, seed: Long): Draft {
        val reasons = HashMap<Double, TileReason>()
        val chosen = select(rules, unit, scale, reasons)
        limit(chosen, rules, unit)
        val selected = chosen.values.toList()
        val (kept, holds) = legato(selected, holds(selected, rules, unit), rules, unit, Random(seed))
        finalNote(kept, holds, unit)
        val doubles = doubles(kept, holds, rules)
        val slides = slides(kept, holds, doubles, rules, unit, Random(seed + 1))
        return Draft(kept, kept.map { reasons[it.position] ?: TileReason.ATTACK }, holds, doubles, slides)
    }

    /** Effort per second of [draft], as [rate] counts it. */
    private fun effort(draft: Draft, unit: Double): Double {
        val tiles = ArrayList<Tile>(draft.points.size + draft.points.size / 4)
        for ((i, point) in draft.points.withIndex()) {
            tiles.add(Tile(point.position, 0))
            if (draft.doubles[i]) tiles.add(Tile(point.position, 2))
        }
        return rate(Level(unit, tiles), beatsMs).notesPerSecond
    }

    private fun barOf(beat: Int): Int = (beat - grid.downbeat).floorDiv(beatsPerBar) - firstBar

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
            val inBar = (beat - grid.downbeat).mod(beatsPerBar)
            for (step in 0 until steps) {
                val position = beat + step.toDouble() / steps
                val time = grid.timeOf(position)
                if (time < tilesFrom || time > tilesTo) continue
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
            val point = index[key(roundHalfUp(position * steps).toDouble() / steps)] ?: continue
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
        val beatScores = SortedDoubleMap<Double>()
        for (point in points) if (point.level <= 1) beatScores[point.time] = point.score
        val whole = if (beatScores.isEmpty()) FLOOR else max(FLOOR, percentile(beatScores.values.toDoubleArray(), 0.8))
        for (point in points) {
            val around = beatScores.valuesBetween(point.time - REFERENCE_SECONDS, point.time + REFERENCE_SECONDS)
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

    /** The bars' attacks (by grid level), against the 80th percentile of the song's bars. */
    private fun barActivity(): DoubleArray {
        val sums = DoubleArray(barCount)
        for (point in points) sums[point.bar] += point.onset * LEVEL_WEIGHT[point.level]
        val busy = sums.filter { it > 0 }.toDoubleArray()
        val reference = if (busy.isEmpty()) 1.0 else max(percentile(busy, 0.8), 1e-6)
        return DoubleArray(barCount) { min(1.0, sums[it] / reference) }
    }

    /** Loudness and activity, smoothed over the bars around. */
    private fun barIntensity(): DoubleArray {
        val raw = DoubleArray(barCount) { bar ->
            if (loudness[bar] < 0) -1.0 else LOUDNESS_SHARE * loudness[bar] + (1 - LOUDNESS_SHARE) * activity[bar]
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

    /**
     * What each bar sounds like, for finding the song's parts: loudness, attacks, bass and treble in
     * the attacks, how many strong attacks, melody, and the levels of the bass, middle and treble.
     */
    private fun barVectors(): Array<DoubleArray> = Array(barCount) { bar ->
        val inBar = byBar[bar]
        if (inBar.isEmpty()) {
            DoubleArray(9)
        } else {
            val from = features.frameAt(inBar.first().time)
            val to = max(from + 1, min(features.frameCount, features.frameAt(inBar.last().time + grid.beatSeconds / steps)))
            fun mean(values: FloatArray): Double {
                var sum = 0.0
                for (frame in from until to) sum += values[frame]
                return sum / max(1, to - from)
            }
            doubleArrayOf(
                max(0.0, loudness[bar]),
                activity[bar],
                inBar.sumOf { it.low * it.onset } / max(1e-6, inBar.sumOf { it.onset }),
                inBar.sumOf { it.high * it.onset } / max(1e-6, inBar.sumOf { it.onset }),
                inBar.count { it.onset >= STYLE_ONSET }.toDouble() / inBar.size,
                inBar.sumOf { it.melody } / inBar.size,
                mean(features.lowLevel),
                mean(features.midLevel),
                mean(features.highLevel),
            )
        }
    }

    /** The row length in beats: the grid step closest to the level's target row length within its accepted range. */
    private fun rowBeats(rules: Rules): Double {
        val candidates = if (steps == 3) doubleArrayOf(2.0, 1.0, 0.5, 1.0 / 3) else doubleArrayOf(2.0, 1.0, 0.5, 0.25)
        val beatMs = grid.beatSeconds * 1000
        return candidates.minByOrNull { candidate ->
            val ms = candidate * beatMs
            val outside = if (ms < rules.minRowMs) ln(rules.minRowMs / ms) else if (ms > rules.maxRowMs) ln(ms / rules.maxRowMs) else 0.0
            OUTSIDE_PENALTY * outside + abs(ln(ms / rules.targetRowMs))
        } ?: 0.5
    }

    /** Whether a tile may sit on [point] with rows of [unit] beats. */
    private fun allowed(point: Point, unit: Double): Boolean = when {
        unit >= 2 - EPSILON -> point.step == 0 && (point.beat - grid.downbeat).mod(2) == 0
        unit >= 1 - EPSILON -> point.step == 0
        unit >= 0.5 - EPSILON -> point.step == 0 || point.step == 2
        else -> true
    }

    /** Why a tile chosen for its sound is there. */
    private fun soundReason(point: Point): TileReason = if (tuning.melody * point.melody > point.onset) TileReason.MELODY else TileReason.ATTACK

    private fun select(rules: Rules, unit: Double, scale: Double, reasons: HashMap<Double, TileReason>): SortedDoubleMap<Point> {
        val chosen = SortedDoubleMap<Point>()
        val rows = beatsPerBar / unit
        // Hardest stays busy however sparse the song: at least this many tiles in a bar.
        val least = min(rows, rules.minPerSecond * beatsPerBar * grid.beatSeconds).roundToInt()
        // Songs that drive on every eighth note fill their eighths; a larger scale takes quieter notes too.
        val easier = 1 / sqrt(scale)
        val minStrength = DoubleArray(rules.minStrength.size) { rules.minStrength[it] * easier }
        minStrength[2] *= 1 - DRIVE_OFFBEATS * drive
        val busyFill = min(1.0, rules.busyFill + DRIVE_FILL * drive)
        val rhythms = HashMap<Int, IntArray>()
        val copies = IntArray(barCount)
        for (bar in 0 until barCount) {
            val level = intensity[bar]
            val inBar = byBar[bar]
            if (level < 0 || inBar.isEmpty()) continue
            val places = inBar.filter { allowed(it, unit) }
            // A bar that sounds just like a recent one gets the same rhythm, as a player taps it
            // (not more than [MAX_COPIES] copies in a chain, so it doesn't get boring).
            val like = rhythmLike(bar, rhythms, copies)
            if (like != null) {
                val rhythm = rhythms.getValue(like)
                val copied = rhythm.toList().mapNotNull { step -> places.firstOrNull { it.barStep == step } }
                if (copied.size == rhythm.size && copied.all { fits(chosen, it, unit) }) {
                    for (point in copied) {
                        chosen[point.position] = point
                        reasons[point.position] = TileReason.REPEAT
                    }
                    rhythms[bar] = rhythm
                    copies[bar] = copies[like] + 1
                    continue
                }
            }
            val build = buildProgress[bar]
            val thresholds = minStrength.copyOf()
            if (build >= 0) {
                thresholds[2] *= 1 - BUILD_OFFBEATS * build
                thresholds[3] *= 1 - BUILD_FINER * build
            }
            val share = rules.calmFill + (busyFill - rules.calmFill) * level.pow(INTENSITY_POWER)
            val budget = min(rows, rows * share * shape[bar] * scale).roundToInt()
            val candidates = places.filter { point ->
                point.strength >= thresholds[point.level] || (rules.pulse && point.level <= 1 && loudness[bar] > PULSE_LOUDNESS)
            }
            // Real attacks first, strongest first; a bare pulse on the beat only fills what's left.
            val ordered = candidates.sortedByDescending { point ->
                if (point.strength >= thresholds[point.level]) point.strength else -1.0 + 0.1 * (2 - point.level)
            }
            var placed = 0
            for (point in ordered) {
                if (placed >= budget) break
                if (!fits(chosen, point, unit)) continue
                chosen[point.position] = point
                reasons[point.position] = if (build >= 0 && point.strength < minStrength[point.level]) TileReason.BUILD else soundReason(point)
                placed++
            }
            // Every bar with something in it gets a tile: its strongest beat.
            if (placed == 0) {
                val anchor = places.filter { it.onset > 0 || it.melody > 0 }
                    .maxByOrNull { if (it.level <= 1) it.strength else 0.5 * it.strength }
                if (anchor != null && fits(chosen, anchor, unit)) {
                    chosen[anchor.position] = anchor
                    reasons[anchor.position] = TileReason.ANCHOR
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
                    reasons[point.position] = TileReason.FILL
                    placed++
                }
            }
            rhythms[bar] = places.filter { chosen.containsKey(it.position) }.map { it.barStep }.toIntArray()
        }
        return chosen
    }

    /**
     * The bar among the last [REPEAT_LOOKBACK_BARS] that sounds most like [bar], if one sounds just
     * like it (its scores [REPEAT_SIMILARITY] alike), is about as intense, in the same kind of part,
     * and isn't already the end of a chain of [MAX_COPIES] copies.
     */
    private fun rhythmLike(bar: Int, rhythms: Map<Int, IntArray>, copies: IntArray): Int? {
        if (tuning.repeatBars <= 0.0) return null
        var best: Int? = null
        var bestSimilarity = 0.0
        for (other in bar - 1 downTo max(0, bar - REPEAT_LOOKBACK_BARS)) {
            if (rhythms[other] == null || copies[other] >= MAX_COPIES) continue
            if (intensity[other] < 0 || abs(intensity[other] - intensity[bar]) > REPEAT_INTENSITY) continue
            if ((buildProgress[other] >= 0) != (buildProgress[bar] >= 0)) continue
            val similarity = similarity(byBar[bar], byBar[other]) ?: continue
            if (similarity < REPEAT_SIMILARITY) continue
            if (best == null || similarity > bestSimilarity) {
                best = other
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
    private fun fits(chosen: SortedDoubleMap<Point>, point: Point, unit: Double): Boolean {
        val before = chosen.floorValue(point.position)
        val after = chosen.ceilingValue(point.position)
        if (before != null && point.position - before.position < unit - EPSILON) return false
        if (after != null && after.position - point.position < unit - EPSILON) return false
        return true
    }

    /** How much a tile is worth keeping when a stretch is too busy: strong ones and beats most. */
    private fun keepWeight(point: Point): Double = point.strength * KEEP_BY_LEVEL[point.level]

    /**
     * Keeps every stretch playable at the level's speed (§7.7): runs of back-to-back rows at most as
     * long as the row length allows (shorter rows, shorter runs), at most the level's peak effort in
     * any [PEAK_SECONDS] seconds, and, with Tile Lab's max speed, at most that many tiles a second in
     * any [SPEED_WINDOW_SECONDS] seconds too. The weakest tiles go first.
     */
    private fun limit(chosen: SortedDoubleMap<Point>, rules: Rules, unit: Double) {
        val rowMs = unit * grid.beatSeconds * 1000
        val longest = (rules.runRows * (rowMs / REFERENCE_ROW_MS).pow(2)).roundToInt().coerceIn(MIN_RUN, MAX_RUN)
        while (true) {
            val list = chosen.values.toList()
            var start = 0
            var cut: Point? = null
            for (k in 1..list.size) {
                if (k < list.size && list[k].position - list[k - 1].position <= unit + EPSILON) continue
                if (k - start > longest) {
                    // Cut in the second half of the run's allowed length, so the piece before stays
                    // long enough: cutting near its start (where tiles are alike) would thin it out.
                    cut = (start + max(1, longest / 2)..min(start + longest, k - 2)).map { list[it] }.minByOrNull { keepWeight(it) }
                    break
                }
                start = k
            }
            if (cut == null) break
            chosen.remove(cut.position)
        }
        val expectedDoubles = rules.doubleShare * (1 + DRIVE_DOUBLES * drive)
        fun thin(window: Double, perSecond: Double) {
            val most = max(1, floor(perSecond * window / (1 + (DOUBLE_EFFORT - 1) * expectedDoubles)).toInt())
            while (true) {
                val list = chosen.values.toList()
                var start = 0
                var cut: Point? = null
                for (k in list.indices) {
                    while (list[k].time - list[start].time >= window) start++
                    if (k - start + 1 > most) {
                        cut = (start..k).map { list[it] }.minByOrNull { keepWeight(it) }
                        break
                    }
                }
                if (cut == null) break
                chosen.remove(cut.position)
            }
        }
        thin(PEAK_SECONDS, rules.peakEffort)
        // Tile Lab's max speed (GitHub #8) also holds over shorter stretches.
        if (rules.maxSpeed > 0) thin(SPEED_WINDOW_SECONDS, rules.maxSpeed)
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
     * only for attacks that ring themselves (not a drum hit over a held pad) and outside the song's
     * most intense bars.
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
            if (hold == 0.0 && point.level <= 1 && rings && roll < chance) {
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

    /** The song's last tile rings on to the end, as Magic Tiles 3's charts end, when its sound lasts. */
    private fun finalNote(chosen: List<Point>, holds: DoubleArray, unit: Double) {
        val last = chosen.lastIndex
        if (last < 0 || holds[last] > 0.0 || tuning.holds <= 0.0) return
        val point = chosen[last]
        val room = min(lastPosition - point.position, MAX_HOLD_BEATS)
        val least = max(1.0, 2 * unit)
        if (room < least - EPSILON) return
        val beats = floor(soundsFor(point, room) / unit + EPSILON) * unit
        if (beats >= least - EPSILON) holds[last] = beats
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
     * drive; the first beat of a drop or of the climax first of all, then downbeats of sparse bars,
     * of bars that jump in intensity and of the climax counting extra; spread out.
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
                if (partStart[bar]) accent *= PART_ACCENT
            }
            if (roleOfBar[bar] == Section.Role.CLIMAX) accent *= 1.3
            Pair(i, accent)
        }.sortedByDescending { it.second }
        val taken = SortedDoubleSet()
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
     * Which tiles are slides: some taps right where a long tile ends (on levels with slides) are
     * reached by sliding the finger into the lane beside it, always when the tune steps there (a
     * semitone or two) and otherwise about [SLIDE_SHARE] of the time, less right after another
     * slide. The rest go to the other hand's lanes ([route]). Without slides, a long tile that would
     * end right at the next tile ends a row earlier, if it stays two rows long, so the hand gets a
     * moment ([holds] changes).
     */
    private fun slides(chosen: List<Point>, holds: DoubleArray, doubles: BooleanArray, rules: Rules, unit: Double, random: Random): BooleanArray {
        val slides = BooleanArray(chosen.size)
        for (i in 0 until chosen.size - 1) {
            if (holds[i] <= 0.0) continue
            val next = i + 1
            val gap = chosen[next].position - (chosen[i].position + holds[i])
            if (gap >= 0.5 * unit) continue
            val eligible = rules.slides && !doubles[next] && !doubles[i]
            var slid = false
            if (eligible) {
                val held = chosen[i].pitch
                val pitch = chosen[next].pitch
                val step = if (held.isNaN() || pitch.isNaN()) Float.NaN else abs(foldOctave(pitch, held) - held)
                val glide = !step.isNaN() && step in SLIDE_STEP_SEMITONES
                val share = if (slides[i]) SLIDE_SHARE / 2 else SLIDE_SHARE
                slid = glide || random.nextDouble() < share
            }
            if (slid) {
                slides[next] = true
            } else if ((!rules.slides || doubles[next]) && holds[i] - unit >= 2 * unit - EPSILON) {
                holds[i] -= unit
            }
        }
        return slides
    }

    /**
     * Lanes, as a route a player can read. A bar whose rhythm, doubles, long tiles, slides and tune
     * repeat an earlier bar's gets that bar's lanes again, every other time shifted a lane (or, with
     * no tune, mirrored), and never three bars running (§7.9). Otherwise each tile steps from the
     * last: up and down with the melody when it has one, within the range the tune spans; else on in
     * the same direction or back, climbing and turning through quick runs, mostly one lane at a time
     * and now and then two. A slide goes to the lane paired with its long tile's (0 and 1, 2 and 3);
     * any other tile right at a long tile's end goes to the other hand's lanes.
     * Back-to-back rows never share a lane and (with [ChartTuning.alternate]) switch between odd and
     * even lanes; after a pause a lane may come again. Doubles are two lanes apart.
     */
    private fun route(draft: Draft, unit: Double, random: Random): List<Tile> {
        val chosen = draft.points
        val holds = draft.holds
        val doubles = draft.doubles
        val slides = draft.slides
        val lanes = arrayOfNulls<IntArray>(chosen.size)
        val patterns = HashMap<List<Int>, List<IntArray>>()
        val seenAt = HashMap<List<Int>, Int>()
        var lastSignature: List<Int>? = null
        var running = 0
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
            val signature = signature(chosen, holds, doubles, slides, unit, start, end)
            running = if (signature == lastSignature) running + 1 else 1
            lastSignature = signature
            val known = if (end - start >= 2 && tuning.repeatBars > 0.0 && running < MAX_SAME_LANES) patterns[signature] else null
            val touchingStart = chosen[start].position - previousEnd < 0.5 * unit
            val tuneless = (start until end).all { chosen[it].pitch.isNaN() }
            val sliding = (start until end).any { slides[it] }
            // Magic Tiles 3 repeats a bar's lanes one or two bars later and mirrors them further away
            // (round 5's video study): so does the route.
            var reuse = known?.let { pattern ->
                val distance = chosen[start].bar - (seenAt[signature] ?: chosen[start].bar)
                val other = if (tuneless) mirrored(pattern) else if (!sliding) shifted(pattern) else null
                val variants = if (other != null && distance >= MIRROR_AFTER_BARS) listOf(other, pattern) else listOf(pattern)
                variants.firstOrNull { variant -> !touchingStart || follows(variant[0], previous) }
            }
            var previousHeld = start > 0 && holds[start - 1] > 0.0
            for (k in start until end) {
                val point = chosen[k]
                val touching = point.position - previousEnd < 0.5 * unit
                val pitch = point.pitch
                if (!pitch.isNaN()) melody.addLast(Pair(point.time, pitch))
                while (melody.isNotEmpty() && melody.first().first < point.time - MELODY_WINDOW_SECONDS) melody.removeFirst()
                val reused = reuse?.get(k - start)
                val slideLane = if (slides[k] && previous.size == 1) previous[0] xor 1 else -1
                // A pattern that no longer fits (after a slide or a long tile) gives way to the route.
                if (reused != null && ((touching && !(if (previousHeld) afterHold(reused, previous) else follows(reused, previous))) || (slideLane >= 0 && (reused.size != 1 || reused[0] != slideLane)))) reuse = null
                val laneSet: IntArray = when {
                    slideLane >= 0 -> intArrayOf(slideLane)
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
                            // Build-ups climb: quick runs keep their direction there.
                            val keeps = if (touching) (if (buildProgress[point.bar] >= 0) BUILD_KEEPS_DIRECTION else RUN_KEEPS_DIRECTION) else WALK_KEEPS_DIRECTION
                            wanted = if (random.nextDouble() < keeps) direction else -direction
                            if (!touching && random.nextDouble() < WALK_JUMP_CHANCE * tuning.jumps) step = 2
                        }
                        // After a long tile the hand moves on: one, two or three lanes about equally often.
                        if (previousHeld) step = 1 + random.nextInt(LANES - 1)
                        val target = if (tuning.laneMelody > 0) melodyTarget(melody, pitch) else -1
                        var best = -1
                        var bestScore = Double.NEGATIVE_INFINITY
                        for (lane in 0 until LANES) {
                            if (touching && (if (previousHeld) !afterHold(intArrayOf(lane), previous) else !follows(intArrayOf(lane), previous))) continue
                            if (!touching && lane in previous && random.nextDouble() >= SAME_LANE_CHANCE) continue
                            val delta = lane - last
                            var score = when {
                                wanted != 0 -> if (delta * wanted > 0) 2.0 else if (delta == 0) -0.5 else -2.0
                                else -> if (abs(delta) == 1) 1.0 else if (delta == 0) 0.3 else 0.0
                            }
                            score -= 0.6 * abs(abs(delta) - step)
                            if (abs(delta) == LANES - 1 && step < LANES - 1) score -= 1.0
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
                previousHeld = holds[k] > 0.0
                if (!pitch.isNaN()) {
                    previousPitch = pitch
                    previousPitchTime = point.time
                }
            }
            if (end - start >= 2) {
                val route = (start until end).map { lanes[it]!! }
                if (signature !in patterns) patterns[signature] = route
            }
            seenAt[signature] = chosen[start].bar
            start = end
        }
        val tiles = ArrayList<Tile>(chosen.size + chosen.size / 8)
        for (k in chosen.indices) {
            val laneSet = lanes[k] ?: continue
            for (lane in laneSet) {
                tiles.add(
                    Tile(
                        beat = round6(chosen[k].position),
                        lane = lane,
                        hold = if (laneSet.size == 1) round6(holds[k]) else 0.0,
                        slide = slides[k] && laneSet.size == 1,
                    ),
                )
            }
        }
        tiles.sortWith(compareBy<Tile> { it.beat }.thenBy { it.lane })
        return tiles
    }

    /** A bar's rhythm for [route]: each tile's place in the bar, double, slide, how many rows it is held, and its note against the bar's first. */
    private fun signature(chosen: List<Point>, holds: DoubleArray, doubles: BooleanArray, slides: BooleanArray, unit: Double, start: Int, end: Int): List<Int> {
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
            out.add((if (doubles[k]) 1 else 0) + (if (slides[k]) 2 else 0) + 4 * (holds[k] / unit).roundToInt())
            val pitch = point.pitch
            out.add(if (pitch.isNaN() || first.isNaN()) NO_PITCH else (foldOctave(pitch, first) - first).roundToInt())
        }
        return out
    }

    /** Whether a row of [lanes] may come right after (touching) a row of [previous]. */
    private fun follows(lanes: IntArray, previous: IntArray): Boolean =
        lanes.none { it in previous } && (!tuning.alternate || lanes.all { lane -> previous.all { (it + lane) % 2 == 1 } })

    /** Whether a row of [lanes] that isn't a slide may come right at the end of a long tile in [previous]: the other hand plays it. */
    private fun afterHold(lanes: IntArray, previous: IntArray): Boolean =
        lanes.none { lane -> previous.any { it == lane || it == lane xor 1 } }

    private fun mirrored(pattern: List<IntArray>): List<IntArray> =
        pattern.map { row -> IntArray(row.size) { LANES - 1 - row[row.size - 1 - it] } }

    /** [pattern] a lane to the right (or left, when that doesn't fit); null when neither fits. */
    private fun shifted(pattern: List<IntArray>): List<IntArray>? {
        val lowest = pattern.minOf { row -> row.min() }
        val highest = pattern.maxOf { row -> row.max() }
        val by = when {
            pattern.any { it.size > 1 } -> return null
            highest < LANES - 1 -> 1
            lowest > 0 -> -1
            else -> return null
        }
        return pattern.map { row -> IntArray(row.size) { row[it] + by } }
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

    /**
     * How fast the board scrolls through the song (§7.11): each part gets an excitement from how
     * intense it is among the song's parts and how far into the song it is; the first part is calm,
     * later parts may dip only a little below the most exciting so far (a quiet outro may go back
     * down), and build-ups ramp into what follows. Excitement 0 to 1 maps to the level's speed ×
     * (1 ± [SPEED_RANGE] × [ChartTuning.speedChanges]). A change takes the first bar of the new
     * part; the points are where each bar ends.
     */
    private fun speedProfile(): List<SpeedPoint> {
        val range = (SPEED_RANGE * tuning.speedChanges).coerceIn(0.0, MAX_SPEED_RANGE)
        val sounding = sections.filter { it.energy >= 0 }
        if (range <= 0.0 || sounding.size < 2 || barCount < 2) return emptyList()
        val low = sounding.minOf { it.energy }
        val spread = sounding.maxOf { it.energy } - low
        val excitement = DoubleArray(sections.size)
        var previous = 0.0
        var highest = 0.0
        for ((index, span) in sections.withIndex()) {
            val progress = (span.from + span.to) / 2.0 / barCount
            var value = when {
                span.energy < 0 -> previous
                spread < MIN_ENERGY_SPREAD -> SPEED_ENERGY * 0.5 + (1 - SPEED_ENERGY) * progress
                else -> SPEED_ENERGY * (span.energy - low) / spread + (1 - SPEED_ENERGY) * progress
            }
            if (index == 0) value = min(value, START_EXCITEMENT)
            val quietEnd = index == sections.lastIndex && (span.role == Section.Role.OUTRO || span.energy < 0)
            if (index > 0 && !quietEnd) value = max(value, max(highest - MAX_SPEED_DIP, excitement[0]))
            excitement[index] = value.coerceIn(0.0, 1.0)
            previous = excitement[index]
            highest = max(highest, excitement[index])
        }
        val perBar = DoubleArray(barCount)
        for ((index, span) in sections.withIndex()) {
            val from = excitement[index]
            val to = if (span.role == Section.Role.BUILD_UP && index + 1 < sections.size) excitement[index + 1] else from
            for (bar in span.from until min(span.to, barCount)) {
                val share = if (span.length > 0) (bar - span.from + 1).toDouble() / span.length else 1.0
                perBar[bar] = from + (to - from) * share
            }
        }
        val points = ArrayList<SpeedPoint>()
        fun add(beat: Double, value: Double) {
            val factor = roundHalfUp((1 + range * (2 * value - 1)) * 1000.0) / 1000.0
            // A point between two of the same factor says nothing.
            if (points.size >= 2 && points[points.size - 1].factor == factor && points[points.size - 2].factor == factor) points.removeAt(points.size - 1)
            points.add(SpeedPoint(round6(beat), factor))
        }
        add(barStart(0), perBar[0])
        for (bar in 0 until barCount) add(barStart(bar) + beatsPerBar, perBar[bar])
        return points
    }

    private fun roleFactor(role: Section.Role): Double = when (role) {
        Section.Role.INTRO -> 0.85
        Section.Role.CALM -> 0.9
        Section.Role.GROOVE -> 1.0
        Section.Role.BUILD_UP -> 1.0
        Section.Role.DROP -> 1.15
        Section.Role.CLIMAX -> 1.25
        Section.Role.BREAK -> 0.8
        Section.Role.OUTRO -> 0.85
    }

    private companion object {
        val STRAIGHT = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0)
        val SWUNG = doubleArrayOf(0.0, 1.0 / 3, 2.0 / 3, 1.0)
        val LEVEL_WEIGHT = doubleArrayOf(1.25, 1.0, 0.9, 0.7)
        val KEEP_BY_LEVEL = doubleArrayOf(1.6, 1.3, 1.0, 0.8)
        val NEIGHBOUR_BARS = intArrayOf(-4, -2, -1, 1, 2, 4)
        val DOUBLE_PAIRS = listOf(intArrayOf(0, 2), intArrayOf(1, 3))
        const val START_MARGIN = 0.15
        const val END_MARGIN = 0.3

        /** Long tiles end this much before the play span does. */
        const val END_SLACK_SECONDS = 0.01
        const val MAX_SNAP_SECONDS = 0.05

        /** Tiles go at most this far before the music's first note and after its last: an attack snaps to a grid place up to [MAX_SNAP_SECONDS] away. */
        const val NOTE_REACH_SECONDS = 0.06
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

        /** Bars this alike (cosine of their scores), at most this far back and this different in intensity, share a rhythm; at most this many copies in a chain. */
        const val REPEAT_SIMILARITY = 0.985
        const val REPEAT_LOOKBACK_BARS = 16
        const val REPEAT_INTENSITY = 0.2
        const val MAX_COPIES = 2

        /** The same lanes for at most this many bars running. */
        const val MAX_SAME_LANES = 3

        /** A repeated bar this many bars or more after the last one gets its lanes mirrored (or shifted). */
        const val MIRROR_AFTER_BARS = 4

        /** Share of the taps right at a long tile's end that are slides, besides those where the tune steps this many semitones. */
        const val SLIDE_SHARE = 0.4
        val SLIDE_STEP_SEMITONES = 0.5f..2.5f

        /** A build-up's bars go from this share of tiles to this one, and their off-beats and finer notes get easier toward the drop. */
        const val BUILD_FROM = 0.85
        const val BUILD_TO = 1.35
        const val BUILD_OFFBEATS = 0.5
        const val BUILD_FINER = 0.6

        /** How much the first beat of a drop or of the climax wants to be a double. */
        const val PART_ACCENT = 3.0

        /** Every level's effort is brought within this share of its target, scaling each bar's share of tiles by at most these. */
        const val EFFORT_MARGIN = 0.06
        const val MIN_SCALE = 0.3
        const val MAX_SCALE = 3.0
        const val SCALE_STEPS = 10

        /** Runs of back-to-back rows: as long as the level allows at this row length, at least and at most these many. */
        const val REFERENCE_ROW_MS = 215.0
        const val MIN_RUN = 2
        const val MAX_RUN = 32

        /** Tile Lab's max speed also holds over stretches this short. */
        const val SPEED_WINDOW_SECONDS = 2.0

        /**
         * The board's speed (§7.11): ± this share of the level's speed at the default speed changes
         * (and at most [MAX_SPEED_RANGE]); a part's excitement is this much its intensity among the
         * song's parts, the rest how far into the song it is; the first part's at most
         * [START_EXCITEMENT]; later parts dip at most [MAX_SPEED_DIP] below the highest so far;
         * parts this close in intensity count as alike.
         */
        const val SPEED_RANGE = 0.2
        const val MAX_SPEED_RANGE = 0.35
        const val SPEED_ENERGY = 0.65
        const val START_EXCITEMENT = 0.25
        const val MAX_SPEED_DIP = 0.3
        const val MIN_ENERGY_SPREAD = 0.1

        /** Rows outside the level's accepted lengths count this much against them when choosing. */
        const val OUTSIDE_PENALTY = 6.0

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
        const val BUILD_KEEPS_DIRECTION = 0.9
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

private fun round6(value: Double): Double = roundHalfUp(value * 1_000_000.0) / 1_000_000.0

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
