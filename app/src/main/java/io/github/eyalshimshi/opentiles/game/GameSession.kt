package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** How well a tile was hit, by its timing (the points come from [ScoreKeeper]). */
enum class Judgement { PERFECT, GREAT, GOOD, MISS }

/** Timing, in ms between a tap and the moment its tile reaches the line. */
object Timing {
    const val PERFECT = 60
    const val GREAT = 120
    /** How far from its time a tile can be hit without touching it, in rows... */
    const val WINDOW_ROWS = 0.8
    /** ...but at least and at most this many ms. */
    const val MIN_WINDOW = 160.0
    const val MAX_WINDOW = 400.0
    /** Letting go of a hold this close to its end counts as holding it to the end. */
    const val HOLD_GRACE = 150
    /** A tap that hits nothing this many windows before a tile in its lane is early, not a mistake (forgiving mode). */
    const val EARLY_GRACE = 1.5
    /** A finger this close to its lane's edge (a share of the lane's width) may hit a tile in the next lane. */
    const val LANE_EDGE = 0.22
    /** At full accuracy (GitHub #7): the window in rows, at least and at most this many ms. */
    const val STRICT_WINDOW_ROWS = 0.3
    const val STRICT_MIN_WINDOW = 80.0
    const val STRICT_MAX_WINDOW = 160.0
    const val MAX_ACCURACY = 100
    /** From this accuracy on, the floor is lava (round 6): every tap that hits no tile is a mistake. */
    const val LAVA_ACCURACY = 50
    /** From this accuracy on, letting go of a long tile before its end is a mistake too (round 8; it was 50). */
    const val LET_GO_ACCURACY = 90
    /** The most bonus points a long tile gives (one per row it spans). */
    const val MAX_HOLD_BONUS = 10
}

/** A tile was hit or missed: what the board shows as feedback. */
data class TileEvent(val index: Int, val judgement: Judgement, val timeMs: Double)

/** Why a game was lost: a tile got away, or a tap on the empty board, with the last life or the health bar empty. */
sealed interface Failure {
    data class Missed(val index: Int) : Failure
    data class WrongTap(val lane: Int, val beat: Double) : Failure
}

/** A mistake that didn't end the game: when, and where on the board (lane and beat position). */
data class Mistake(val timeMs: Double, val lane: Int, val beat: Double)

data class GameResult(
    /** The score with the modifiers counted ([Modifiers.scoreFactor], halved after a No Fail failure); 0 in Zen. */
    val score: Int,
    /** The score as played, and a perfect game's. */
    val rawScore: Int,
    val maxScore: Int,
    /** The raw score against a perfect game's, 0 to 1. */
    val accuracy: Double,
    /** From [accuracy], capped by easier modifiers; null in Zen. */
    val rank: Rank?,
    val perfect: Int,
    val great: Int,
    val good: Int,
    val missed: Int,
    val maxCombo: Int,
    val completed: Boolean,
    /** How late taps were on average, in ms (negative: early); 0 without hits. */
    val meanOffsetMs: Int = 0,
    val modifiers: Modifiers = Modifiers.NONE,
    /** No Fail: the health bar ran out, and the score was halved. */
    val failedNoFail: Boolean = false,
)

/**
 * The rules of one game: which tile a tap hits and how well, misses, holds, slides, score and
 * combo. Times are song times in ms; positions on the board are beat positions.
 *
 * A tap hits a tile when the finger is on it (as in Piano Tiles) or when the tile is at the line
 * (within about a row's time). How close to the line it was decides the judgement. A tile that
 * gets away, or a tap on the empty board at or above the lowest row still to play, is a mistake:
 * it breaks the combo and counts as a miss (see [isWrongTap] for the taps that don't count).
 * - Any tile can be hit, and mistakes empty the [health] bar (round 11, as in Beat Saber): empty,
 *   the game is lost ([noFail]: it plays on, at half the score). Without [health], never lost.
 * - [classic] (1 Life, 4 Lives): plays like Piano Tiles. Only the lowest row can be hit and
 *   touching a later tile does nothing. With one life the first mistake ends the game; with
 *   more, each takes a life and the song plays on.
 *
 * Points are kept by [scoring] (round 11): up to 115 a tile by its timing, times a combo
 * multiplier, and points for each row a long tile is held through.
 *
 * [accuracy] (0 to 100, Settings; GitHub #7) is mostly about timing: higher, the window in time
 * gets shorter, and the room around a tile's edges and a lane's smaller. Below
 * [Timing.LAVA_ACCURACY] taps a little early for a tile are forgiven; from it on (the default) the
 * floor is lava: every tap that hits no tile is a mistake, below the lowest tile too. From
 * [Timing.LET_GO_ACCURACY], letting go of a long tile before its end is a mistake too. At 100 only a
 * finger on the tile hits it.
 *
 * A slide tile starts where a long tile ends, in the lane beside it: the finger keeping the long
 * tile can slide into it ([move]), or it can be tapped.
 *
 * A long tile may be pressed anywhere on it (round 7): its light rises from the finger, and it is
 * held to its end when the part under the finger has scrolled by its whole length ([holdEnds]):
 * pressed above the line (early), it ends that much earlier; pressed on the line, at its end.
 */
class GameSession(
    val tiles: List<Tile>,
    private val clock: BeatClock,
    private val tileBeats: Double,
    private val classic: Boolean,
    /** Mistakes a Classic game survives, plus one. */
    lives: Int = 1,
    /** Mistakes empty a health bar, and an empty one loses the game (round 11). */
    private val health: Boolean = false,
    /** With [health]: an empty bar doesn't lose the game; the score is halved instead. */
    private val noFail: Boolean = false,
    /** How exactly taps must land, 0 (the most forgiving) to [Timing.MAX_ACCURACY]. */
    accuracy: Int = 0,
    /** How much longer (beats) the board draws long tiles than they last: a tap there is on the tile's picture, never a mistake. */
    private val drawnLeadBeats: Double = 0.0,
    /** How the board scrolls ([ScrollMap]), so a long tile pressed away from the line ends where its light meets its end. */
    private val scroll: ScrollMap? = null,
) {
    // A gentle curve (rounds 7 and 8): 50% is looser than halfway (a window of 0.6 rows, not 0.55).
    private val strictness = (accuracy.coerceIn(0, Timing.MAX_ACCURACY) / Timing.MAX_ACCURACY.toDouble()).pow(STRICTNESS_CURVE)

    /** At full accuracy a tap must be on the tile; time alone doesn't hit it. */
    private val touchOnly = strictness >= 1.0

    /** Every tap that hits no tile is a mistake. */
    private val lava = accuracy >= Timing.LAVA_ACCURACY

    /** Letting go of a long tile early is a mistake. */
    private val strictHolds = accuracy >= Timing.LET_GO_ACCURACY
    private fun relaxed(loose: Double, strict: Double): Double = loose + (strict - loose) * strictness

    /** When each tile reaches the line, and when a long tile ends. */
    val times = DoubleArray(tiles.size) { clock.timeOf(tiles[it].beat) }
    val ends = DoubleArray(tiles.size) { if (tiles[it].isHold) clock.timeOf(tiles[it].endBeat) else times[it] }

    /** How far from its time a tile can be hit (and when it is missed), in ms. */
    val windowMs: Double = (tileBeats * clock.medianBeatMs * relaxed(Timing.WINDOW_ROWS, Timing.STRICT_WINDOW_ROWS))
        .coerceIn(relaxed(Timing.MIN_WINDOW, Timing.STRICT_MIN_WINDOW), relaxed(Timing.MAX_WINDOW, Timing.STRICT_MAX_WINDOW))

    /** How close to its lane's edge a finger may hit a tile in the next lane (a share of the lane's width). */
    val laneEdge: Float = relaxed(Timing.LANE_EDGE, 0.0).toFloat()
    private val earlyGrace = if (lava) 0.0 else Timing.EARLY_GRACE * (1.0 - accuracy.coerceAtLeast(0) / Timing.LAVA_ACCURACY.toDouble())

    private val beats = DoubleArray(tiles.size) { tiles[it].beat }
    private val longestBeats = max(tileBeats, tiles.maxOfOrNull { it.hold } ?: 0.0)
    private val slackBeats = tileBeats * relaxed(TOUCH_SLACK, 0.0)

    /** For each long tile, the slide tile that starts where it ends in the lane beside it; else -1. */
    private val slides = IntArray(tiles.size) { -1 }.also { slideOf ->
        for (slide in tiles.indices) {
            val tile = tiles[slide]
            if (!tile.slide) continue
            var index = slide - 1
            while (index >= 0 && beats[index] >= tile.beat - longestBeats - SLIDE_JOIN) {
                val hold = tiles[index]
                if (hold.isHold && hold.lane == (tile.lane xor 1) && abs(hold.endBeat - tile.beat) < SLIDE_JOIN) {
                    slideOf[index] = slide
                    break
                }
                index--
            }
        }
    }
    /** How far the board had scrolled when each tile's first row's top reached the line: off the screen once the board has scrolled by the height below the line more. */
    private val headTops = DoubleArray(tiles.size) { scrolled(clock.timeOf(tiles[it].beat + tileBeats)) }

    /** How far the board has scrolled at [timeMs] (time itself when it scrolls at one speed). */
    private fun scrolled(timeMs: Double): Double = scroll?.position(timeMs) ?: timeMs

    /** For each long tile once pressed: where it was pressed (song time of the point under the finger) and when it is held to its end. */
    private val contacts = DoubleArray(tiles.size) { times[it] }
    private val holdEnds = ends.copyOf()
    private val judgements = arrayOfNulls<Judgement>(tiles.size)
    private val judgedTimes = DoubleArray(tiles.size) { Double.NaN }
    private val holds = ByteArray(tiles.size)
    private val holding = HashMap<Long, Int>()

    /** Fingers still down after their long tile ended, which may slide into its slide tile. */
    private val sliding = HashMap<Long, Int>()
    private val counts = IntArray(Judgement.entries.size)

    /** The score, the combo multiplier and the health bar (round 11). */
    val scoring = ScoreKeeper(tiles) { holdBonus(it) }
    private var offsetSum = 0.0
    private var offsetCount = 0
    private var lastHitMs = Double.NEGATIVE_INFINITY

    /** Every tile before this one has been judged. */
    private var cursor = 0

    /** The score as played (without the modifiers). */
    val score: Int get() = scoring.score

    /** No Fail: the health bar ran out once. */
    var failedNoFail = false
        private set

    var combo = 0
        private set
    var maxCombo = 0
        private set
    var failure: Failure? = null
        private set

    /** Classic lives left; the game is lost when the last one goes. */
    var livesLeft: Int = lives.coerceAtLeast(1)
        private set

    /** The latest mistake that didn't end the game. */
    var lastMistake: Mistake? = null
        private set

    /** Taps on the empty board that counted as mistakes. */
    var wrongTaps = 0
        private set

    /** Long tiles let go of too early, counted as mistakes (the floor is lava). */
    var heldShort = 0
        private set

    val isComplete: Boolean get() = cursor >= tiles.size && holding.isEmpty()

    /** Tiles that got away so far (not taps on the empty board). */
    val missedTiles: Int get() = counts[Judgement.MISS.ordinal]

    fun judgementOf(index: Int): Judgement? = judgements[index]

    /** When the tile was hit or missed (song time), or NaN. */
    fun judgedAt(index: Int): Double = judgedTimes[index]

    fun isHolding(index: Int): Boolean = holds[index] == HOLDING

    /** A long tile that was let go before its end. */
    fun isBroken(index: Int): Boolean = holds[index] == BROKEN

    /** Where long tile [index] was pressed: the song time of the point that was under the finger (its start before it is pressed). */
    fun contactMs(index: Int): Double = contacts[index]

    /** When long tile [index] counts as held to its end (its end, until it is pressed away from the line). */
    fun holdEndMs(index: Int): Double = holdEnds[index]

    /** The slide tile that starts where long tile [index] ends, or -1. */
    fun slideAfter(index: Int): Int = slides[index]

    /** The bonus points long tile [index] gives when held to its end: one per row, at most [Timing.MAX_HOLD_BONUS]. */
    fun holdBonus(index: Int): Int = min((tiles[index].hold / tileBeats).roundToInt(), Timing.MAX_HOLD_BONUS)

    /**
     * A finger went down in [lane] at [timeMs], on the board at beat position [touchBeat]. When the
     * finger is near the edge of its lane, [neighbor] is the lane next to that edge (else -1): a
     * tile there counts too, as fingers often land a little off. A tap that hits no tile may be a
     * mistake ([isWrongTap]).
     */
    fun press(lane: Int, pointer: Long, timeMs: Double, touchBeat: Double = Double.NaN, neighbor: Int = -1): TileEvent? {
        if (failure != null) return null
        var index = if (classic) lowestRow(lane, neighbor, timeMs, touchBeat) else reachable(lane, timeMs, touchBeat)
        if (index < 0 && !classic && neighbor >= 0) index = reachable(neighbor, timeMs, touchBeat)
        // Classic: rows skipped below the line may have cost the last life.
        if (failure != null) return null
        if (index >= 0) return hit(index, pointer, timeMs, touchBeat)
        if (isWrongTap(lane, neighbor, timeMs, touchBeat)) wrongTap(lane, timeMs, touchBeat)
        return null
    }

    /**
     * A finger that is down moved into [lane]. From the long tile it keeps (or kept until its end)
     * into the lane of that tile's slide tile: the long tile ends there (held to its end if within
     * [Timing.HOLD_GRACE] of it, or within the slide tile's window: sliding is how it ends) and the
     * slide tile is pressed, judged like a tap. Nothing is judged once the game is lost.
     */
    fun move(pointer: Long, lane: Int, timeMs: Double, touchBeat: Double = Double.NaN): TileEvent? {
        if (failure != null) return null
        val held = holding[pointer]
        val slide = if (held != null) slides[held] else (sliding[pointer] ?: -1)
        if (slide < 0 || tiles[slide].lane != lane) return null
        if (held != null) {
            holding.remove(pointer)
            if (timeMs >= holdEnds[held] - max(Timing.HOLD_GRACE.toDouble(), windowMs)) completeHold(held) else letGo(held, timeMs)
        }
        sliding.remove(pointer)
        if (failure != null) return null
        if (judgements[slide] != null || !(inTime(slide, timeMs) || covers(slide, touchBeat))) return null
        return hit(slide, pointer, timeMs, touchBeat)
    }

    /**
     * The game was paused at [timeMs] (round 11): every long tile being held is let go, held to its
     * end if nearly there, else without its bonus but never as a mistake (pausing isn't one).
     */
    fun releaseAll(timeMs: Double) {
        for (index in holding.values) {
            if (timeMs >= holdEnds[index] - Timing.HOLD_GRACE) {
                completeHold(index)
            } else {
                holds[index] = BROKEN
                scoring.holdBroken(holdBonus(index))
            }
        }
        holding.clear()
        sliding.clear()
    }

    /** A finger went up: ends the hold it was keeping, with a bonus if held (nearly) to the end. */
    fun release(pointer: Long, timeMs: Double) {
        sliding.remove(pointer)
        val index = holding.remove(pointer) ?: return
        if (timeMs >= holdEnds[index] - Timing.HOLD_GRACE) completeHold(index) else letGo(index, timeMs)
    }

    /** Long tile [index] let go of before its end at [timeMs]: no bonus, and from [Timing.LET_GO_ACCURACY], a mistake. */
    private fun letGo(index: Int, timeMs: Double) {
        holds[index] = BROKEN
        scoring.holdBroken(holdBonus(index))
        if (!strictHolds || failure != null) return
        heldShort++
        if (mistake(timeMs, tiles[index].lane, beats[index], missedTile = false)) failure = Failure.Missed(index)
    }

    /**
     * Advances to [timeMs]: completes holds and misses tiles that got away. Without [belowLine], a
     * tile gets away once its hit window has passed; with it (round 8: the board's height below the
     * line, in scrolled ms), only once it has also scrolled off the bottom of the screen, so the
     * player can still hit it below the line (and the line moves down to them).
     */
    fun update(timeMs: Double, belowLine: Double = Double.NaN): List<TileEvent> {
        if (failure != null) return emptyList()
        if (holding.isNotEmpty()) {
            val iterator = holding.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                // Read before the entry is removed: Kotlin/JS (web/engine) can't read a removed entry.
                val pointer = entry.key
                val index = entry.value
                if (timeMs >= holdEnds[index]) {
                    iterator.remove()
                    completeHold(index)
                    // The finger is still down: it may slide on into the slide tile.
                    if (slides[index] >= 0) sliding[pointer] = slides[index]
                }
            }
        }
        var events: MutableList<TileEvent>? = null
        while (cursor < tiles.size) {
            if (judgements[cursor] != null) {
                cursor++
                continue
            }
            if (timeMs <= times[cursor] + windowMs) break
            if (!belowLine.isNaN() && scrolled(timeMs) - headTops[cursor] <= belowLine) break
            judge(cursor, Judgement.MISS, timeMs)
            if (events == null) events = ArrayList(2)
            events.add(TileEvent(cursor, Judgement.MISS, timeMs))
            if (mistake(timeMs, tiles[cursor].lane, beats[cursor] + tileBeats / 2)) {
                failure = Failure.Missed(cursor)
                cursor++
                break
            }
            cursor++
        }
        return events ?: emptyList()
    }

    /** Demo mode: hits every tile that has reached the line exactly on time, holding long ones to the end. */
    fun autoPlay(timeMs: Double): List<TileEvent> {
        if (failure != null) return emptyList()
        var events: MutableList<TileEvent>? = null
        var index = cursor
        while (index < tiles.size && times[index] <= timeMs) {
            if (judgements[index] == null) {
                val event = hit(index, AUTO_POINTER - index, times[index])
                if (events == null) events = ArrayList(2)
                events.add(event)
            }
            index++
        }
        return events ?: emptyList()
    }

    /** The game's result, with [modifiers] counted in the score and the rank. */
    fun result(modifiers: Modifiers = Modifiers.NONE): GameResult {
        val total = tiles.size
        val perfect = counts[Judgement.PERFECT.ordinal]
        val great = counts[Judgement.GREAT.ordinal]
        val good = counts[Judgement.GOOD.ordinal]
        // A tap on the empty board, and a long tile let go of too early, count as misses.
        val chances = total + wrongTaps + heldShort
        val accuracy = scoring.accuracy
        val halved = if (failedNoFail) NO_FAIL_FACTOR else 1.0
        val factor = modifiers.scoreFactor * halved
        return GameResult(
            score = (scoring.score * factor).roundToInt(),
            rawScore = scoring.score,
            maxScore = scoring.maxScore,
            accuracy = accuracy,
            rank = if (modifiers.zen) null else Rank.of(accuracy * modifiers.scoreFactor.coerceAtMost(1.0) * halved),
            perfect = perfect,
            great = great,
            good = good,
            missed = chances - perfect - great - good,
            maxCombo = maxCombo,
            completed = failure == null && cursor >= total,
            meanOffsetMs = if (offsetCount == 0) 0 else (offsetSum / offsetCount).roundToInt(),
            modifiers = modifiers,
            failedNoFail = failedNoFail,
        )
    }

    /**
     * The earliest unjudged tile in [lane] that a tap reaches: at the line in time, or under the
     * finger. A tile waiting below the line ([late]) that the finger reaches only by the slack
     * around it gives way to a later one the finger is on.
     */
    private fun reachable(lane: Int, timeMs: Double, touchBeat: Double): Int {
        val reachBeat = if (touchBeat.isNaN()) Double.NEGATIVE_INFINITY else touchBeat + slackBeats
        var edge = -1
        var index = cursor
        while (index < tiles.size && (times[index] <= timeMs + windowMs || beats[index] <= reachBeat)) {
            if (tiles[index].lane == lane && judgements[index] == null && reaches(index, timeMs, touchBeat)) {
                if (!late(index, timeMs) || onTile(index, touchBeat)) return index
                if (edge < 0) edge = index
            }
            index++
        }
        return edge
    }

    /**
     * Classic: a tile of the lowest row still to play (two for a double) that the tap reaches, or
     * -1. A row past its window waits below the line for a finger on it (round 8); a tap that
     * reaches the row after it instead lets it get away first: it is missed, costing a life.
     */
    private fun lowestRow(lane: Int, neighbor: Int, timeMs: Double, touchBeat: Double): Int {
        val first = firstUnjudged()
        var row = first
        while (row < tiles.size) {
            var index = row
            while (index < tiles.size && beats[index] - beats[row] < SAME_ROW) {
                val tileLane = tiles[index].lane
                if (judgements[index] == null && (tileLane == lane || tileLane == neighbor) && reaches(index, timeMs, touchBeat)) {
                    if (row > first && !missBefore(row, timeMs)) return -1
                    return index
                }
                index++
            }
            if (!late(row, timeMs)) return -1
            row = index
            while (row < tiles.size && judgements[row] != null) row++
        }
        return -1
    }

    /** Misses every tile not judged yet before [end] (rows that got away); false once that ends the game. */
    private fun missBefore(end: Int, timeMs: Double): Boolean {
        for (index in cursor until end) {
            if (judgements[index] != null) continue
            judge(index, Judgement.MISS, timeMs)
            if (mistake(timeMs, tiles[index].lane, beats[index] + tileBeats / 2)) {
                failure = Failure.Missed(index)
                return false
            }
        }
        return true
    }

    /** Whether tile [index] is past its hit window at [timeMs]: then only a finger on it can still hit it. */
    private fun late(index: Int, timeMs: Double): Boolean = timeMs > times[index] + windowMs

    /** Whether beat position [beat] is on the tile as drawn (no slack). */
    private fun onTile(index: Int, beat: Double): Boolean =
        !beat.isNaN() && beat >= beats[index] && beat <= beats[index] + max(tileBeats, tiles[index].hold)

    /** The earliest tile not judged yet ([tiles].size when there is none). */
    private fun firstUnjudged(): Int {
        while (cursor < tiles.size && judgements[cursor] != null) cursor++
        return cursor
    }

    /**
     * Whether a tap that hit no tile is a mistake: a tap on the empty board at or above the lowest
     * row still to play. Not mistakes: a tap without a known place; one on the cleared part of the
     * board below that row; one on a tile (hit, held, or further up and not due yet); one that
     * lands with another finger's hit (as on a double); one in the lane of a long tile being held;
     * and, in the forgiving mode, one near the edge of a lane with a tile under the finger in the
     * next lane, or a little early ([Timing.EARLY_GRACE]) for a tile in its lane.
     */
    private fun isWrongTap(lane: Int, neighbor: Int, timeMs: Double, touchBeat: Double): Boolean {
        if (touchBeat.isNaN()) return false
        val first = firstUnjudged()
        if (first >= tiles.size) return false
        if (!lava) {
            // Below the lowest row still to come (tiles waiting below the line aside), the board is cleared.
            var lowest = first
            while (lowest < tiles.size && (judgements[lowest] != null || late(lowest, timeMs))) lowest++
            if (lowest >= tiles.size || touchBeat < beats[lowest] - slackBeats) return false
        }
        if (tileUnder(lane, touchBeat) || timeMs - lastHitMs < SAME_ROW_MS) return false
        for (held in holding.values) {
            if (tiles[held].lane == lane) return false
        }
        if (classic) return true
        if (neighbor >= 0 && tileUnder(neighbor, touchBeat)) return false
        return !dueSoon(lane, timeMs) && (neighbor < 0 || !dueSoon(neighbor, timeMs))
    }

    /** Whether a tile in [lane] not judged yet reaches the line within [Timing.EARLY_GRACE] windows (less with [accuracy]) after [timeMs]. */
    private fun dueSoon(lane: Int, timeMs: Double): Boolean {
        if (earlyGrace <= 0.0) return false
        var index = firstUnjudged()
        while (index < tiles.size && times[index] <= timeMs + windowMs * earlyGrace) {
            if (tiles[index].lane == lane && judgements[index] == null) return true
            index++
        }
        return false
    }

    /** A tap on the empty board: a mistake, unless one was made just before (several fingers at once). */
    private fun wrongTap(lane: Int, timeMs: Double, touchBeat: Double) {
        val previous = lastMistake
        if (previous != null && timeMs - previous.timeMs < MISTAKE_GRACE_MS) return
        wrongTaps++
        if (mistake(timeMs, lane, touchBeat, missedTile = false)) failure = Failure.WrongTap(lane, touchBeat)
    }

    /**
     * A mistake at beat position [beat] (a tile that got away, already judged a miss, or else a
     * tap on the empty board or a long tile let go of too early): it breaks the combo, halves the
     * multiplier and takes health or, in Classic, a life. True when that lost the game.
     */
    private fun mistake(timeMs: Double, lane: Int, beat: Double, missedTile: Boolean = true): Boolean {
        combo = 0
        if (!missedTile) scoring.mistake()
        if (classic) {
            livesLeft--
            if (livesLeft <= 0) {
                livesLeft = 0
                return true
            }
        } else if (health && scoring.health <= 0.0) {
            if (!noFail) return true
            failedNoFail = true
            scoring.keepHealthAboveEmpty()
        }
        lastMistake = Mistake(timeMs, lane, beat)
        return false
    }

    private fun inTime(index: Int, timeMs: Double): Boolean = abs(timeMs - times[index]) <= windowMs

    /** Whether a tap reaches tile [index]: the finger on it, or (unless only touches count) the tile at the line in time. */
    private fun reaches(index: Int, timeMs: Double, touchBeat: Double): Boolean =
        covers(index, touchBeat) || (inTime(index, timeMs) && (!touchOnly || touchBeat.isNaN()))

    /** Whether beat position [beat] is on the tile, or within a little slack of its edges. */
    private fun covers(index: Int, beat: Double): Boolean =
        !beat.isNaN() && beat >= beats[index] - slackBeats && beat <= beats[index] + max(tileBeats, tiles[index].hold) + slackBeats

    /** Whether any tile in [lane], hit or not, is drawn at beat position [beat] (a long tile with its drawn lead, [drawnLeadBeats]). */
    private fun tileUnder(lane: Int, beat: Double): Boolean {
        var index = lowerBound(beats, beat - longestBeats - slackBeats - drawnLeadBeats)
        while (index < tiles.size && beats[index] <= beat + slackBeats) {
            val tile = tiles[index]
            val drawnTop = beats[index] + max(tileBeats, tile.hold) + slackBeats + (if (tile.isHold) drawnLeadBeats else 0.0)
            if (tile.lane == lane && (covers(index, beat) || (tile.isHold && beat >= beats[index] && beat <= drawnTop))) return true
            index++
        }
        return false
    }

    private fun hit(index: Int, pointer: Long, timeMs: Double, touchBeat: Double = Double.NaN): TileEvent {
        val offset = timeMs - times[index]
        val judgement = when {
            abs(offset) <= Timing.PERFECT -> Judgement.PERFECT
            abs(offset) <= Timing.GREAT -> Judgement.GREAT
            else -> Judgement.GOOD
        }
        if (abs(offset) <= windowMs) {
            offsetSum += offset
            offsetCount++
        }
        lastHitMs = timeMs
        judge(index, judgement, timeMs)
        if (tiles[index].isHold) {
            holds[index] = HOLDING
            pressedAt(index, timeMs, touchBeat)
            // One finger keeps one tile: a hold it was still keeping is let go.
            holding.put(pointer, index)?.let { previous -> letGo(previous, timeMs) }
        }
        return TileEvent(index, judgement, timeMs)
    }

    /**
     * Long tile [index] pressed at [timeMs] with the finger at beat position [touchBeat] (NaN: on
     * the line): the point under the finger, on the tile, is where its light rises from, and the
     * tile is held to its end once the board has scrolled by the length from there to its end,
     * at most [HOLD_SHIFT_SHARE] of its length earlier, or a window later, than its end.
     */
    private fun pressedAt(index: Int, timeMs: Double, touchBeat: Double) {
        val tile = tiles[index]
        val contact = if (touchBeat.isNaN()) timeMs.coerceIn(times[index], ends[index]) else clock.timeOf(touchBeat.coerceIn(tile.beat, tile.endBeat))
        contacts[index] = contact
        val end = if (scroll != null) scroll.timeAt(scroll.position(timeMs) + scroll.position(ends[index]) - scroll.position(contact)) else timeMs + ends[index] - contact
        holdEnds[index] = end.coerceIn(ends[index] - HOLD_SHIFT_SHARE * (ends[index] - times[index]), ends[index] + windowMs)
    }

    private fun completeHold(index: Int) {
        holds[index] = DONE
        holdPoints[index] = scoring.holdDone(holdBonus(index))
    }

    private val holdPoints = IntArray(tiles.size)

    /** The points a long tile held to its end gave: its rows, times the multiplier then. */
    fun holdPointsOf(index: Int): Int = holdPoints[index]

    private fun judge(index: Int, judgement: Judgement, timeMs: Double) {
        judgements[index] = judgement
        judgedTimes[index] = timeMs
        counts[judgement.ordinal]++
        if (judgement == Judgement.MISS) {
            scoring.miss()
            // A long tile that got away loses its rows too, in the accuracy so far as in the end.
            if (tiles[index].isHold) scoring.holdBroken(holdBonus(index))
            combo = 0
        } else {
            scoring.hit(timeMs - times[index], windowMs)
            combo++
            maxCombo = max(maxCombo, combo)
        }
    }

    companion object {
        private const val STRICTNESS_CURVE = 1.35
        /** A long tile pressed early ends at most this share of its length before its end. */
        private const val HOLD_SHIFT_SHARE = 0.5
        private const val HOLDING: Byte = 1
        private const val DONE: Byte = 2
        private const val BROKEN: Byte = 3
        private const val AUTO_POINTER = -1_000_000L
        /** How far past a tile's edges a touch still counts as on it, in tile heights. */
        private const val TOUCH_SLACK = 0.25
        /** Tiles closer than this (in beats) are in the same row: a double. */
        private const val SAME_ROW = 1e-6
        /** A slide tile starts this close (in beats) to the end of its long tile. */
        private const val SLIDE_JOIN = 1e-6
        /** Wrong taps this soon after a mistake are part of it. */
        private const val MISTAKE_GRACE_MS = 250.0
        /** A tap on the empty board this soon after another finger's hit landed with it, as on a double. */
        private const val SAME_ROW_MS = 100.0

        /** No Fail halves the score of a game that would have been lost. */
        const val NO_FAIL_FACTOR = 0.5
    }
}

/** Index of the first value in the sorted [values] that is at least [key]. */
fun lowerBound(values: DoubleArray, key: Double): Int {
    var low = 0
    var high = values.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (values[middle] < key) low = middle + 1 else high = middle
    }
    return low
}

/**
 * Turns the audio position, which arrives in uneven steps, into a steady clock for drawing: it
 * advances with the frame time and is nudged toward the audio, so tiles glide instead of jumping.
 */
class SmoothClock(
    /** How many ms of the song go by in a ms (the song's speed, round 11). */
    private val rate: Double = 1.0,
) {

    private var lastFrameNanos = Long.MIN_VALUE
    private var value = 0.0

    fun update(frameNanos: Long, targetMs: Double, running: Boolean): Double {
        value = if (!running || lastFrameNanos == Long.MIN_VALUE) {
            targetMs
        } else {
            val predicted = value + (frameNanos - lastFrameNanos) / 1_000_000.0 * rate
            val error = targetMs - predicted
            if (abs(error) > SNAP_MS) targetMs else predicted + error * CORRECTION
        }
        lastFrameNanos = if (running) frameNanos else Long.MIN_VALUE
        return value
    }

    private companion object {
        const val SNAP_MS = 60.0
        const val CORRECTION = 0.1
    }
}
