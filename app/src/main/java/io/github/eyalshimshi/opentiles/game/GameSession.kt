package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How well a tile was hit, and the points it gives (as in Magic Tiles 3: 3, 2 or 1). */
enum class Judgement(val points: Int) { PERFECT(3), GREAT(2), GOOD(1), MISS(0) }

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
    /** The most bonus points a long tile gives (one per row it spans). */
    const val MAX_HOLD_BONUS = 10
}

/** A tile was hit or missed: what the board shows as feedback. */
data class TileEvent(val index: Int, val judgement: Judgement, val timeMs: Double)

/** Why a Classic game ended. */
sealed interface Failure {
    data class Missed(val index: Int) : Failure
    data class WrongTap(val lane: Int, val beat: Double) : Failure
}

/** A Classic mistake that cost a life but didn't end the game: when, and where on the board. */
data class Mistake(val timeMs: Double, val lane: Int, val beat: Double)

data class GameResult(
    val score: Int,
    val accuracy: Double,
    val stars: Int,
    val perfect: Int,
    val great: Int,
    val good: Int,
    val missed: Int,
    val maxCombo: Int,
    val completed: Boolean,
    /** How late taps were on average, in ms (negative: early); 0 without hits. */
    val meanOffsetMs: Int = 0,
)

/**
 * The rules of one game: which tile a tap hits and how well, misses, holds, score and combo. Times
 * are song times in ms; positions on the board are beat positions.
 *
 * A tap hits a tile when the finger is on it (as in Piano Tiles) or when the tile is at the line
 * (within about a row's time). How close to the line it was decides the judgement.
 * - Forgiving (the default): any tile can be hit; a missed tile only breaks the combo.
 * - [classic]: plays like Piano Tiles. Only the lowest row can be hit, touching a later tile does
 *   nothing, and a tap on the empty board at or above that row, or a tile that gets away, is a
 *   mistake. With one life (as in Piano Tiles) the first mistake ends the game; with more, each
 *   takes a life and the song plays on.
 */
class GameSession(
    val tiles: List<Tile>,
    clock: BeatClock,
    private val tileBeats: Double,
    private val classic: Boolean,
    /** Mistakes a Classic game survives, plus one. */
    lives: Int = 1,
) {
    /** When each tile reaches the line, and when a long tile ends. */
    val times = DoubleArray(tiles.size) { clock.timeOf(tiles[it].beat) }
    val ends = DoubleArray(tiles.size) { if (tiles[it].isHold) clock.timeOf(tiles[it].endBeat) else times[it] }

    /** How far from its time a tile can be hit (and when it is missed), in ms. */
    val windowMs: Double = (tileBeats * clock.medianBeatMs * Timing.WINDOW_ROWS).coerceIn(Timing.MIN_WINDOW, Timing.MAX_WINDOW)

    private val beats = DoubleArray(tiles.size) { tiles[it].beat }
    private val longestBeats = max(tileBeats, tiles.maxOfOrNull { it.hold } ?: 0.0)
    private val slackBeats = tileBeats * TOUCH_SLACK
    private val judgements = arrayOfNulls<Judgement>(tiles.size)
    private val judgedTimes = DoubleArray(tiles.size) { Double.NaN }
    private val holds = ByteArray(tiles.size)
    private val holding = HashMap<Long, Int>()
    private val counts = IntArray(Judgement.entries.size)
    private var offsetSum = 0.0
    private var offsetCount = 0

    /** Every tile before this one has been judged. */
    private var cursor = 0

    var score = 0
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

    /** The latest mistake that took a life without ending the game. */
    var lastMistake: Mistake? = null
        private set

    val isComplete: Boolean get() = cursor >= tiles.size && holding.isEmpty()

    fun judgementOf(index: Int): Judgement? = judgements[index]

    /** When the tile was hit or missed (song time), or NaN. */
    fun judgedAt(index: Int): Double = judgedTimes[index]

    fun isHolding(index: Int): Boolean = holds[index] == HOLDING

    /** A long tile that was let go before its end. */
    fun isBroken(index: Int): Boolean = holds[index] == BROKEN

    /**
     * A finger went down in [lane] at [timeMs], on the board at beat position [touchBeat]. When the
     * finger is near the edge of its lane, [neighbor] is the lane next to that edge (else -1): a
     * tile there counts too, as fingers often land a little off.
     */
    fun press(lane: Int, pointer: Long, timeMs: Double, touchBeat: Double = Double.NaN, neighbor: Int = -1): TileEvent? {
        if (failure != null) return null
        if (classic) return pressClassic(lane, neighbor, pointer, timeMs, touchBeat)
        var index = reachable(lane, timeMs, touchBeat)
        if (index < 0 && neighbor >= 0) index = reachable(neighbor, timeMs, touchBeat)
        return if (index >= 0) hit(index, pointer, timeMs) else null
    }

    /** A finger went up: ends the hold it was keeping, with a bonus if held (nearly) to the end. */
    fun release(pointer: Long, timeMs: Double) {
        val index = holding.remove(pointer) ?: return
        if (timeMs >= ends[index] - Timing.HOLD_GRACE) completeHold(index) else holds[index] = BROKEN
    }

    /** Advances to [timeMs]: completes holds and misses tiles whose time has passed. */
    fun update(timeMs: Double): List<TileEvent> {
        if (failure != null) return emptyList()
        if (holding.isNotEmpty()) {
            val iterator = holding.entries.iterator()
            while (iterator.hasNext()) {
                val index = iterator.next().value
                if (timeMs >= ends[index]) {
                    iterator.remove()
                    completeHold(index)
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
            judge(cursor, Judgement.MISS, timeMs)
            if (events == null) events = ArrayList(2)
            events.add(TileEvent(cursor, Judgement.MISS, timeMs))
            if (classic && loseLife(timeMs, tiles[cursor].lane, beats[cursor], wrongTap = false)) {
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

    fun result(): GameResult {
        val total = tiles.size
        val perfect = counts[Judgement.PERFECT.ordinal]
        val great = counts[Judgement.GREAT.ordinal]
        val good = counts[Judgement.GOOD.ordinal]
        val accuracy = if (total == 0) 1.0 else (perfect + great * 0.75 + good * 0.5) / total
        return GameResult(
            score = score,
            accuracy = accuracy,
            stars = starsFor(accuracy),
            perfect = perfect,
            great = great,
            good = good,
            missed = total - perfect - great - good,
            maxCombo = maxCombo,
            completed = failure == null && cursor >= total,
            meanOffsetMs = if (offsetCount == 0) 0 else (offsetSum / offsetCount).roundToInt(),
        )
    }

    /** The earliest unjudged tile in [lane] that a tap reaches: at the line in time, or under the finger. */
    private fun reachable(lane: Int, timeMs: Double, touchBeat: Double): Int {
        val reachBeat = if (touchBeat.isNaN()) Double.NEGATIVE_INFINITY else touchBeat + slackBeats
        var index = cursor
        while (index < tiles.size && (times[index] <= timeMs + windowMs || beats[index] <= reachBeat)) {
            if (tiles[index].lane == lane && judgements[index] == null && (inTime(index, timeMs) || covers(index, touchBeat))) return index
            index++
        }
        return -1
    }

    private fun pressClassic(lane: Int, neighbor: Int, pointer: Long, timeMs: Double, touchBeat: Double): TileEvent? {
        while (cursor < tiles.size && judgements[cursor] != null) cursor++
        if (cursor >= tiles.size) return null
        val rowBeat = beats[cursor]
        // Only the lowest row (two tiles for a double) can be hit.
        var index = cursor
        while (index < tiles.size && beats[index] - rowBeat < SAME_ROW) {
            val tileLane = tiles[index].lane
            if (judgements[index] == null && (tileLane == lane || tileLane == neighbor) && (inTime(index, timeMs) || covers(index, touchBeat))) {
                return hit(index, pointer, timeMs)
            }
            index++
        }
        // Below that row the board is already cleared, and a tile further up just isn't due yet.
        if (touchBeat.isNaN() || touchBeat < rowBeat - slackBeats || tileUnder(lane, touchBeat)) return null
        if (loseLife(timeMs, lane, touchBeat, wrongTap = true)) failure = Failure.WrongTap(lane, touchBeat)
        return null
    }

    /**
     * Takes a life for a Classic mistake; true when it was the last (the game is lost). Wrong taps
     * right after a mistake (several fingers at once) cost no more.
     */
    private fun loseLife(timeMs: Double, lane: Int, beat: Double, wrongTap: Boolean): Boolean {
        val previous = lastMistake
        if (wrongTap && previous != null && timeMs - previous.timeMs < MISTAKE_GRACE_MS) return false
        livesLeft--
        if (livesLeft <= 0) {
            livesLeft = 0
            return true
        }
        lastMistake = Mistake(timeMs, lane, beat)
        return false
    }

    private fun inTime(index: Int, timeMs: Double): Boolean = abs(timeMs - times[index]) <= windowMs

    /** Whether beat position [beat] is on the tile, or within a little slack of its edges. */
    private fun covers(index: Int, beat: Double): Boolean =
        !beat.isNaN() && beat >= beats[index] - slackBeats && beat <= beats[index] + max(tileBeats, tiles[index].hold) + slackBeats

    /** Whether any tile in [lane], hit or not, covers beat position [beat]. */
    private fun tileUnder(lane: Int, beat: Double): Boolean {
        var index = lowerBound(beats, beat - longestBeats - slackBeats)
        while (index < tiles.size && beats[index] <= beat + slackBeats) {
            if (tiles[index].lane == lane && covers(index, beat)) return true
            index++
        }
        return false
    }

    private fun hit(index: Int, pointer: Long, timeMs: Double): TileEvent {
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
        judge(index, judgement, timeMs)
        if (tiles[index].isHold) {
            holds[index] = HOLDING
            // One finger keeps one tile: a hold it was still keeping is let go.
            holding.put(pointer, index)?.let { previous -> holds[previous] = BROKEN }
        }
        return TileEvent(index, judgement, timeMs)
    }

    private fun completeHold(index: Int) {
        holds[index] = DONE
        score += min((tiles[index].hold / tileBeats).roundToInt(), Timing.MAX_HOLD_BONUS)
    }

    private fun judge(index: Int, judgement: Judgement, timeMs: Double) {
        judgements[index] = judgement
        judgedTimes[index] = timeMs
        counts[judgement.ordinal]++
        if (judgement == Judgement.MISS) {
            combo = 0
        } else {
            score += judgement.points
            combo++
            maxCombo = max(maxCombo, combo)
        }
    }

    companion object {
        private const val HOLDING: Byte = 1
        private const val DONE: Byte = 2
        private const val BROKEN: Byte = 3
        private const val AUTO_POINTER = -1_000_000L
        /** How far past a tile's edges a touch still counts as on it, in tile heights. */
        private const val TOUCH_SLACK = 0.25
        /** Tiles closer than this (in beats) are in the same row: a double. */
        private const val SAME_ROW = 1e-6
        /** Wrong taps this soon after a mistake are part of it. */
        private const val MISTAKE_GRACE_MS = 250.0

        fun starsFor(accuracy: Double): Int = when {
            accuracy >= 0.9 -> 3
            accuracy >= 0.75 -> 2
            accuracy >= 0.5 -> 1
            else -> 0
        }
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
class SmoothClock {

    private var lastFrameNanos = Long.MIN_VALUE
    private var value = 0.0

    fun update(frameNanos: Long, targetMs: Double, running: Boolean): Double {
        value = if (!running || lastFrameNanos == Long.MIN_VALUE) {
            targetMs
        } else {
            val predicted = value + (frameNanos - lastFrameNanos) / 1_000_000.0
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
