package io.github.eyalshimshi.opentiles.game

import kotlin.math.abs
import kotlin.math.max

enum class Judgement { PERFECT, GREAT, GOOD, MISS }

/** Timing windows, in ms between a tap and the moment its tile reaches the line. */
object Timing {
    const val PERFECT = 45
    const val GREAT = 90
    /** The latest a tile still counts. */
    const val LATE = 150
    /** The earliest a tile counts. */
    const val EARLY = 250
    /** In Classic mode, a tap this close to a tile in its lane is never a wrong tap. */
    const val NEAR = 600
    /** Letting go of a hold this close to its end counts as holding it to the end. */
    const val HOLD_GRACE = 150
}

/** A tile was hit or missed: what the board shows as feedback. */
data class TileEvent(val noteIndex: Int, val judgement: Judgement, val timeMs: Double)

/** Why a Classic game ended. */
sealed interface Failure {
    data class Missed(val noteIndex: Int) : Failure
    data class WrongTap(val lane: Int, val timeMs: Double) : Failure
}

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
)

/**
 * The rules of one game: which tile a tap hits and how well, misses, holds, score and combo.
 * Forgiving by default (a miss breaks the combo and the song plays on); in [classic] mode a missed
 * tile, or a tap where no tile is near, ends the game. Times are song times in ms.
 */
class GameSession(val notes: List<Note>, private val classic: Boolean) {

    private val times = IntArray(notes.size) { notes[it].t }
    private val judgements = arrayOfNulls<Judgement>(notes.size)
    private val hitTimes = DoubleArray(notes.size) { Double.NaN }
    private val held = BooleanArray(notes.size)
    private val holding = HashMap<Long, Int>()
    private val counts = IntArray(Judgement.entries.size)

    /** Every note before this one has been judged. */
    private var cursor = 0

    var score = 0
        private set
    var combo = 0
        private set
    var maxCombo = 0
        private set
    var failure: Failure? = null
        private set

    val isComplete: Boolean get() = cursor >= notes.size && holding.isEmpty()

    fun judgementOf(index: Int): Judgement? = judgements[index]

    /** When the tile was hit or missed (song time), or NaN. */
    fun judgedAt(index: Int): Double = hitTimes[index]

    fun isHolding(index: Int): Boolean = held[index]

    /** A finger went down in [lane]: hits the earliest tile there that is due, if any. */
    fun press(lane: Int, pointer: Long, timeMs: Double): TileEvent? {
        if (failure != null) return null
        var candidate = -1
        var i = cursor
        while (i < notes.size && times[i] <= timeMs + Timing.EARLY) {
            if (notes[i].lane == lane && judgements[i] == null && timeMs <= times[i] + Timing.LATE) {
                candidate = i
                break
            }
            i++
        }
        if (candidate < 0) {
            if (classic && !hasTileNear(lane, timeMs)) failure = Failure.WrongTap(lane, timeMs)
            return null
        }
        val offset = abs(timeMs - times[candidate])
        val judgement = when {
            offset <= Timing.PERFECT -> Judgement.PERFECT
            offset <= Timing.GREAT -> Judgement.GREAT
            else -> Judgement.GOOD
        }
        judge(candidate, judgement, timeMs)
        if (notes[candidate].isHold) {
            held[candidate] = true
            holding[pointer] = candidate
        }
        return TileEvent(candidate, judgement, timeMs)
    }

    /** A finger went up: ends the hold it was keeping, with a bonus if held to the end. */
    fun release(pointer: Long, timeMs: Double) {
        val index = holding.remove(pointer) ?: return
        held[index] = false
        if (timeMs >= notes[index].end - Timing.HOLD_GRACE) score++
    }

    /** Advances to [timeMs]: completes holds and misses tiles whose time has passed. */
    fun update(timeMs: Double): List<TileEvent> {
        if (failure != null) return emptyList()
        if (holding.isNotEmpty()) {
            val iterator = holding.entries.iterator()
            while (iterator.hasNext()) {
                val index = iterator.next().value
                if (timeMs >= notes[index].end) {
                    iterator.remove()
                    held[index] = false
                    score++
                }
            }
        }
        var events: MutableList<TileEvent>? = null
        while (cursor < notes.size && timeMs > times[cursor] + Timing.LATE) {
            if (judgements[cursor] == null) {
                judge(cursor, Judgement.MISS, timeMs)
                if (events == null) events = ArrayList(2)
                events.add(TileEvent(cursor, Judgement.MISS, timeMs))
                if (classic) {
                    failure = Failure.Missed(cursor)
                    cursor++
                    break
                }
            }
            cursor++
        }
        return events ?: emptyList()
    }

    fun result(): GameResult {
        val accuracy = if (notes.isEmpty()) {
            1.0
        } else {
            (counts[Judgement.PERFECT.ordinal] + counts[Judgement.GREAT.ordinal] * 0.75 + counts[Judgement.GOOD.ordinal] * 0.5) / notes.size
        }
        return GameResult(
            score = score,
            accuracy = accuracy,
            stars = starsFor(accuracy),
            perfect = counts[Judgement.PERFECT.ordinal],
            great = counts[Judgement.GREAT.ordinal],
            good = counts[Judgement.GOOD.ordinal],
            missed = notes.size - counts[Judgement.PERFECT.ordinal] - counts[Judgement.GREAT.ordinal] - counts[Judgement.GOOD.ordinal],
            maxCombo = maxCombo,
            completed = failure == null && cursor >= notes.size,
        )
    }

    private fun judge(index: Int, judgement: Judgement, timeMs: Double) {
        judgements[index] = judgement
        hitTimes[index] = timeMs
        counts[judgement.ordinal]++
        if (judgement == Judgement.MISS) {
            combo = 0
        } else {
            score++
            combo++
            maxCombo = max(maxCombo, combo)
        }
    }

    private fun hasTileNear(lane: Int, timeMs: Double): Boolean {
        var i = lowerBound(times, (timeMs - Timing.NEAR).toInt())
        while (i < notes.size && times[i] <= timeMs + Timing.NEAR) {
            if (notes[i].lane == lane) return true
            i++
        }
        return false
    }

    companion object {
        fun starsFor(accuracy: Double): Int = when {
            accuracy >= 0.9 -> 3
            accuracy >= 0.75 -> 2
            accuracy >= 0.5 -> 1
            else -> 0
        }
    }
}

/** Index of the first value in the sorted [values] that is at least [key]. */
fun lowerBound(values: IntArray, key: Int): Int {
    var low = 0
    var high = values.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (values[middle] < key) low = middle + 1 else high = middle
    }
    return low
}

/**
 * How long each tile looks, in ms of fall: taps reach up to the next tile's time (so tiles stack
 * like the rows of a piano-tiles board), within limits; holds are as long as the hold.
 */
fun tileLengths(notes: List<Note>): IntArray = IntArray(notes.size) { i ->
    val note = notes[i]
    if (note.isHold) {
        note.d
    } else {
        var next = i + 1
        while (next < notes.size && notes[next].t <= note.t) next++
        val following = if (next < notes.size) notes[next].t else note.t + MAX_TAP_LENGTH
        (following - note.t).coerceIn(MIN_TAP_LENGTH, MAX_TAP_LENGTH)
    }
}

private const val MIN_TAP_LENGTH = 110
private const val MAX_TAP_LENGTH = 420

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
