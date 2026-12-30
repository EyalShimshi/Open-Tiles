@file:OptIn(ExperimentalJsExport::class)

package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.LaneLayout
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.game.ScrollMap
import io.github.eyalshimshi.opentiles.game.TileEvent
import io.github.eyalshimshi.opentiles.game.Timing
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/** A tile was hit or missed: [index] (tile), [judgement] (PERFECT, GREAT, GOOD, MISS), song time [timeMs]. */
@JsExport
class WebEvent internal constructor(val index: Int, val judgement: String, val timeMs: Double)

/**
 * One game's rules (the app's GameSession), built exactly as the app's GameController builds them:
 * the level of [difficulty], laid out by [LaneLayout.arrange] for the modifiers ([seed]: the song's,
 * [seedOf]; [playSeed]: a new one each game, for Random), the beat clock, the scroll map (speed
 * factors up to [maxScrollFactor]) and the session. A [demo] plays without modifiers (Watch demo).
 * Times are song times in ms; positions on the board are beat positions.
 */
@JsExport
class WebGame(
    chart: WebChart,
    difficulty: String,
    modifiers: WebModifiers,
    seed: Double,
    playSeed: Double,
    demo: Boolean,
    drawnLeadBeats: Double,
    maxScrollFactor: Double,
) {
    private val chosen: Modifiers = if (demo) Modifiers.NONE else modifiers.modifiers
    private val played: Level = LaneLayout.arrange(
        chart.chart.level(difficultyOf(difficulty)), chosen, chart.beatsPerBar, chart.downbeat, seed.toLong(), playSeed.toLong(),
    )
    private val tiles = played.tiles
    private val scroll = ScrollMap(played.speeds, chart.clock, maxScrollFactor)
    private val zen = chosen.zen
    private val session = GameSession(
        tiles,
        chart.clock,
        played.tileBeats,
        classic = chosen.lives > 0,
        lives = chosen.lives.coerceAtLeast(1),
        health = !demo && !zen && chosen.lives == 0,
        noFail = chosen.noFail,
        accuracy = if (demo) Timing.LAVA_ACCURACY else chosen.accuracy,
        drawnLeadBeats = drawnLeadBeats,
        scroll = scroll,
    )

    /** The modifiers in play (none in a demo), as settings text. */
    val modifiersCsv: String = chosen.encode()

    /** Lanes on the board (4, or 2, 5 or 6 with a modifier). */
    val lanes: Int = chosen.lanes
    val tileBeats: Double = played.tileBeats

    /** Tiles in the level as played. */
    val count: Int = tiles.size

    fun beat(i: Int): Double = tiles[i].beat
    fun lane(i: Int): Int = tiles[i].lane
    fun hold(i: Int): Double = tiles[i].hold
    fun slide(i: Int): Boolean = tiles[i].slide

    /** When tile [i] reaches the line, and when it ends (a long tile's end; else its time), in ms. */
    fun time(i: Int): Double = session.times[i]
    fun end(i: Int): Double = session.ends[i]

    fun scrollPosition(ms: Double): Double = scroll.position(ms)
    fun scrollTimeAt(position: Double): Double = scroll.timeAt(position)
    fun scrollFactorAt(ms: Double): Double = scroll.factorAt(ms)

    /** A finger went down. [pointer]: any integer id; [touchBeat]: NaN when unknown; [neighbor]: -1 when none. */
    fun press(lane: Int, pointer: Double, timeMs: Double, touchBeat: Double, neighbor: Int): WebEvent? =
        session.press(lane, pointer.toLong(), timeMs, touchBeat, neighbor)?.let(::eventOf)

    fun move(pointer: Double, lane: Int, timeMs: Double, touchBeat: Double): WebEvent? =
        session.move(pointer.toLong(), lane, timeMs, touchBeat)?.let(::eventOf)

    fun release(pointer: Double, timeMs: Double) = session.release(pointer.toLong(), timeMs)

    fun releaseAll(timeMs: Double) = session.releaseAll(timeMs)

    /** Advances to [timeMs]; [belowLineMs]: NaN for no limit. The empty result is shared: don't change it. */
    fun update(timeMs: Double, belowLineMs: Double): Array<WebEvent> = eventsOf(session.update(timeMs, belowLineMs))

    /** Demo: hits every tile that has reached the line. The empty result is shared: don't change it. */
    fun autoPlay(timeMs: Double): Array<WebEvent> = eventsOf(session.autoPlay(timeMs))

    /** PERFECT, GREAT, GOOD, MISS or null. */
    fun judgementOf(i: Int): String? = session.judgementOf(i)?.name
    fun judgedAt(i: Int): Double = session.judgedAt(i)
    fun isHolding(i: Int): Boolean = session.isHolding(i)
    fun isBroken(i: Int): Boolean = session.isBroken(i)
    fun contactMs(i: Int): Double = session.contactMs(i)
    fun holdEndMs(i: Int): Double = session.holdEndMs(i)
    fun slideAfter(i: Int): Int = session.slideAfter(i)
    fun holdBonus(i: Int): Int = session.holdBonus(i)
    fun holdPointsOf(i: Int): Int = session.holdPointsOf(i)

    /** The score as played (without the modifiers), as the app's heads-up display shows it. */
    val score: Int get() = session.score
    val multiplier: Int get() = session.scoring.multiplier
    val multiplierProgress: Double get() = session.scoring.multiplierProgress.toDouble()
    val health: Double get() = session.scoring.health.coerceIn(0.0, 1.0)
    val accuracySoFar: Double get() = session.scoring.accuracySoFar

    /** The rank the game is on its way to, as the app's heads-up display shows it; null in Zen. */
    val rankSoFar: String?
        get() = if (zen) {
            null
        } else {
            val halved = if (session.failedNoFail) GameSession.NO_FAIL_FACTOR else 1.0
            Rank.of(session.scoring.accuracySoFar * chosen.scoreFactor.coerceAtMost(1.0) * halved).name
        }
    val combo: Int get() = session.combo
    val maxCombo: Int get() = session.maxCombo
    val livesLeft: Int get() = session.livesLeft
    val isComplete: Boolean get() = session.isComplete
    val failed: Boolean get() = session.failure != null
    val failedNoFail: Boolean get() = session.failedNoFail

    /** "missed" (a tile got away, or a long tile let go of too early) or "wrongTap", or null. */
    val failureKind: String?
        get() = when (session.failure) {
            is Failure.Missed -> "missed"
            is Failure.WrongTap -> "wrongTap"
            null -> null
        }

    /** The tile that got away, or -1. */
    val failureIndex: Int get() = (session.failure as? Failure.Missed)?.index ?: -1

    /** Where the game was lost: the wrong tap's lane and beat, or the lost tile's; -1 and NaN when it wasn't. */
    val failureLane: Int
        get() = when (val failure = session.failure) {
            is Failure.Missed -> tiles[failure.index].lane
            is Failure.WrongTap -> failure.lane
            null -> -1
        }
    val failureBeat: Double
        get() = when (val failure = session.failure) {
            is Failure.Missed -> tiles[failure.index].beat
            is Failure.WrongTap -> failure.beat
            null -> Double.NaN
        }

    /** The latest mistake that didn't end the game: NaN, -1 and NaN before the first. */
    val mistakeTimeMs: Double get() = session.lastMistake?.timeMs ?: Double.NaN
    val mistakeLane: Int get() = session.lastMistake?.lane ?: -1
    val mistakeBeat: Double get() = session.lastMistake?.beat ?: Double.NaN

    val windowMs: Double get() = session.windowMs
    val laneEdge: Double get() = session.laneEdge.toDouble()
    val missedTiles: Int get() = session.missedTiles
    val wrongTaps: Int get() = session.wrongTaps

    /** Long tiles let go of too early that counted as mistakes. */
    val heldShort: Int get() = session.heldShort

    /** The game's result with the modifiers counted, as JSON (the app's GameResult; modifiers as settings text, rank null in Zen). */
    fun result(): String {
        val result = session.result(chosen)
        return buildJsonObject {
            put("score", result.score)
            put("rawScore", result.rawScore)
            put("maxScore", result.maxScore)
            put("accuracy", result.accuracy)
            put("rank", result.rank?.name)
            put("perfect", result.perfect)
            put("great", result.great)
            put("good", result.good)
            put("missed", result.missed)
            put("maxCombo", result.maxCombo)
            put("completed", result.completed)
            put("meanOffsetMs", result.meanOffsetMs)
            put("modifiers", result.modifiers.encode())
            put("failedNoFail", result.failedNoFail)
        }.toString()
    }

    private fun eventOf(event: TileEvent): WebEvent = WebEvent(event.index, event.judgement.name, event.timeMs)

    private fun eventsOf(events: List<TileEvent>): Array<WebEvent> =
        if (events.isEmpty()) NO_EVENTS else Array(events.size) { eventOf(events[it]) }
}

/** What update() and autoPlay() return on most frames: nothing, without making a new array. */
private val NO_EVENTS = arrayOf<WebEvent>()
