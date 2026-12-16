package io.github.eyalshimshi.opentiles.play

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.SongSounds
import io.github.eyalshimshi.opentiles.audio.PlaybackGain
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.ScrollMap
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.Tile
import io.github.eyalshimshi.opentiles.game.TileEvent
import io.github.eyalshimshi.opentiles.game.lowerBound
import io.github.eyalshimshi.opentiles.game.rate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * One game: the song's player, the rules and the clock the board is drawn with. Lives in the
 * view model, so a rotation doesn't stop the music. Use it from the main thread.
 *
 * The board scrolls in time ([msOnBoard] at the level's own speed), a little slower or faster with
 * the song's parts ([scroll], round 6): every tile reaches the line exactly at its time on the
 * beat grid, and tiles on the grid touch like the rows of a piano-tiles board.
 */
class GameController(
    context: Context,
    val song: Song,
    chart: Chart,
    /** What is played: a level Open Tiles made, or the player's own sheet... */
    val sheet: Sheet,
    /** ...and its tiles. */
    private val level: Level,
    private val settings: AppSettings,
    /** The game plays itself, with a tick on every tile: to see and hear that tiles sit on the music. */
    val demo: Boolean,
    /** The phone's vibrator: used when the player wants it, never in Watch demo. */
    haptics: Haptics?,
    private val scope: CoroutineScope,
    private val onFinish: (GameResult) -> Unit,
) {
    enum class Phase { LOADING, READY, PLAYING, PAUSED, FAILED, FINISHED, ERROR }

    /** A hit, or a long tile held to its end, as the board's touch effects need it. */
    class Strike {
        enum class Kind {
            /** A tap tile was hit. */
            TAP,

            /** A long tile's head was hit. */
            HOLD,

            /** A long tile was held to its end. */
            END,
        }

        /** The tile, or -1 for a place in the ring not used yet. */
        var index = -1
        var lane = 0
        var kind = Kind.TAP
        var judgement = Judgement.PERFECT

        /** The fingertip, as shares of the board's width and height. */
        var x = 0f
        var y = 0f

        /** The tile's top and bottom edges when it was hit, as shares of the board's height. */
        var top = 0f
        var bottom = 0f

        /** The bonus points of a long tile held to its end. */
        var bonus = 0

        /** When, on the frame clock ([System.nanoTime]). */
        var nanos = 0L
    }

    /** What the heads-up display shows: score, combo and the latest judgement. */
    data class Hud(
        val score: Int = 0,
        val combo: Int = 0,
        val judgement: Judgement? = null,
        /** Song time of the latest judgement. */
        val judgedAt: Double = Double.NEGATIVE_INFINITY,
        val lane: Int = 0,
        /** Song time when the combo last reached a milestone. */
        val milestoneAt: Double = Double.NEGATIVE_INFINITY,
        /** Classic lives left. */
        val lives: Int = 1,
    )

    val clock = BeatClock(chart.beats)
    val tiles: List<Tile> = level.tiles
    val tileBeats: Double = level.tileBeats
    /** Index of a beat that starts a bar. */
    val downbeat: Int = chart.downbeat
    val beatsPerBar: Int = chart.beatsPerBar.coerceAtLeast(1)

    /** What the analysis heard and what the tile maker made of it, for X-ray in Watch demo; set once it has been made ([xrayOf]). */
    var xray: Xray? = null

    /** The song's tempo, for X-ray. */
    val bpm: Double = chart.bpm
    private val chartBeats = chart.beats

    /**
     * The board scrolls at one speed through the whole song, in time: a row's worth of music at
     * the song's typical tempo ([msPerRow]) is one row tall, and the board shows [BOARD_ROWS] rows
     * from top to bottom (more at a slower speed setting), so tiles are about a quarter of the
     * board tall, as in Piano Tiles. A tile reaches the line at its time; where the beat grid
     * bends, tiles stretch or shrink instead of the board changing speed.
     */
    val msPerRow: Double = tileBeats * clock.medianBeatMs

    /** How many ms of the song the board shows from top to bottom, at the level's own speed. */
    val msOnBoard: Double = BOARD_ROWS * settings.speed.factor * msPerRow

    /**
     * How far the board has scrolled at each song time: the level's speed changes with the song's
     * parts, never so fast that less than [MIN_LOOKAHEAD_MS] of the song shows above the line
     * (unless the level is that fast anyway).
     */
    val scroll = ScrollMap(level.speeds, clock, max(1.0, LINE_POSITION * msOnBoard / MIN_LOOKAHEAD_MS))

    // Long tiles are drawn a little longer than they last (D-68): a tap on that part is no mistake.
    // The speed profile can stretch it a little, so it is counted a bit generously.
    val session = GameSession(
        tiles,
        clock,
        tileBeats,
        classic = settings.classic && !demo,
        lives = settings.lives,
        accuracy = settings.accuracy,
        drawnLeadBeats = HOLD_LEAD_ROWS * tileBeats * DRAWN_LEAD_MARGIN,
        scroll = scroll,
    )

    /** The level has slides: the slide tutorial is shown before the first such game. */
    val hasSlides: Boolean = tiles.any { it.slide }

    /** Classic lives at the start; the heads-up display shows them when there is more than one. */
    val lives: Int = if (settings.classic && !demo) session.livesLeft else 0

    /**
     * Where the line is, as a share of the board's height from the top (round 7): it starts where it
     * was at the end of the last game and follows where the player taps ([followLine]), as in Magic
     * Tiles. Tiles reach it at their time wherever it is.
     */
    var lineShare: Float = if (settings.followTaps && !demo) settings.linePosition.coerceIn(MIN_LINE, MAX_LINE) else LINE_POSITION
        private set
    private var lineTarget = lineShare
    private val follows = settings.followTaps && !demo

    /** Where the latest hits were tapped: song time and height (share of the board), oldest first. */
    private val tapTimes = DoubleArray(TAP_MEMORY)
    private val tapHeights = FloatArray(TAP_MEMORY)
    private var tapCount = 0
    private var tapNext = 0

    /** Where the line ended up, to start the next game there; null when it doesn't follow the taps. */
    val learnedLine: Float? get() = if (follows) lineShare else null

    /** When each tile's top edge passes the line: its end for a long tile, a row after its time for a tap tile. */
    val tileEndMs = DoubleArray(tiles.size) { clock.timeOf(tiles[it].beat + max(tileBeats, tiles[it].hold)) }
    private val longestMs = tiles.indices.maxOfOrNull { tileEndMs[it] - session.times[it] } ?: msPerRow
    private val lastEndMs = session.ends.maxOrNull() ?: 0.0
    private val endMs = lastEndMs + END_MARGIN_MS

    val songLengthMs: Double = max(chart.durationMs.toDouble(), lastEndMs)

    /** The lane of the first tile, where the Start tile sits, and how long (in ms) that tile is. */
    val startLane: Int = tiles.firstOrNull()?.lane ?: 1
    val startTileMs: Double = if (tiles.isEmpty()) msPerRow else clock.timeOf(tiles[0].beat + tileBeats) - session.times[0]

    /** Lanes with a finger on them, for the board's press highlight. */
    val lanePressed = BooleanArray(LANES)
    private val pointerLanes = HashMap<Long, Int>()

    /** The latest hits, newest at [newestStrike]: a ring that is reused, for the board's touch effects. */
    val strikes = Array(STRIKES) { Strike() }

    /** Where in [strikes] the newest is; -1 before the first hit. */
    var newestStrike = -1
        private set

    /** Long tiles being held (their indexes, or -1): the board lights where they meet the line. */
    val heldTiles = IntArray(MAX_HELD) { -1 }

    /** Where on the board (share of its height) each held long tile in [heldTiles] is touched: its light rises from there. */
    private val heldContact = FloatArray(MAX_HELD)

    /** How many beat ticks each long tile in [heldTiles] has given. */
    private val heldTicks = IntArray(MAX_HELD)

    /** When the latest mistake was made, on the frame clock ([System.nanoTime]); 0 before the first. */
    var mistakeNanos = 0L
        private set

    /** When the score last went up, on the frame clock; 0 before. */
    var scoredNanos = 0L
        private set

    private val haptics: Haptics? = haptics?.takeIf { settings.vibration && !demo }

    private val phaseState = MutableStateFlow(Phase.LOADING)
    val phase: StateFlow<Phase> = phaseState.asStateFlow()
    private val hudState = MutableStateFlow(Hud(lives = session.livesLeft))
    val hud: StateFlow<Hud> = hudState.asStateFlow()

    val failure: Failure? get() = session.failure

    private val smoother = SmoothClock()
    private var lastFrameNanos = 0L
    private var frameNanos = DEFAULT_FRAME_NANOS
    private var closed = false
    private var failNanos = 0L
    private var failMs = 0.0

    /** The song time the board was last drawn at. */
    var drawnMs = -LEAD_IN_MS.toDouble()
        private set

    /** Where the board is scrolled to, as a song time: [drawnMs], except while it slides back after a Classic failure. */
    var boardMs = drawnMs
        private set

    /** How far the board has scrolled at [boardMs] ([scroll]). */
    var boardPosition = scroll.position(boardMs)
        private set

    /** The beat position at [boardMs]. */
    var drawnBeat = clock.beatAt(drawnMs)
        private set

    private val player = SongPlayer(
        context = context,
        uri = Uri.parse(song.uri),
        leadInMs = LEAD_IN_MS,
        clicksMs = if (demo || settings.clicks) clickTimes() else null,
        gain = PlaybackGain.linear(song.loudnessDb, song.peakDb, settings.evenVolume, settings.volume),
        onReady = { onPlayerReady() },
        onProblem = { onPlayerProblem(it) },
    )

    init {
        player.prepare()
    }

    fun start() {
        if (phaseState.value != Phase.READY) return
        player.play()
        phaseState.value = Phase.PLAYING
    }

    fun pause() {
        if (phaseState.value != Phase.PLAYING) return
        player.pause()
        phaseState.value = Phase.PAUSED
        releaseFingers()
        Log.i(TAG, "Paused at song time ${drawnMs.toInt()} ms")
    }

    fun resume() {
        if (phaseState.value != Phase.PAUSED) return
        player.play()
        phaseState.value = Phase.PLAYING
    }

    /** Stops the music and frees the player. Safe to call more than once. */
    fun close() {
        if (closed) return
        closed = true
        player.release()
    }

    /** Advances the game to the frame at [frameTimeNanos] and returns the song time to draw. */
    fun onFrame(frameTimeNanos: Long): Double {
        var intervalMs = 0.0
        if (lastFrameNanos != 0L) {
            val interval = frameTimeNanos - lastFrameNanos
            if (interval in MIN_FRAME_NANOS..MAX_FRAME_NANOS) frameNanos = frameNanos * 0.9 + interval * 0.1
            intervalMs = interval.coerceIn(0L, MAX_FRAME_NANOS) / 1e6
        }
        lastFrameNanos = frameTimeNanos
        val phase = phaseState.value
        if (phase == Phase.FAILED) {
            // As in Piano Tiles, the board slides back to show the tile that got away.
            val target = (session.failure as? Failure.Missed)?.let { session.times[it.index] } ?: failMs
            val progress = ((frameTimeNanos - failNanos) / 1e6 / SCROLL_BACK_MS).coerceIn(0.0, 1.0)
            val eased = 1 - (1 - progress) * (1 - progress) * (1 - progress)
            boardMs = failMs + (target - failMs) * eased
            boardPosition = scroll.position(boardMs)
            drawnBeat = clock.beatAt(boardMs)
            return drawnMs
        }
        val playing = phase == Phase.PLAYING
        // A frame reaches the screen about two frames after it starts: draw where the song will be then.
        val lead = VISUAL_LEAD_FRAMES * frameNanos / 1_000_000.0
        val shown = smoother.update(frameTimeNanos, player.positionMs(frameTimeNanos) - settings.offsetMs + lead, playing)
        if (playing && follows) followLine(shown, intervalMs)
        drawnMs = shown
        boardMs = shown
        boardPosition = scroll.position(shown)
        drawnBeat = clock.beatAt(shown)
        if (playing) {
            if (demo) {
                // Watch demo's fingers land on the line, in the middle of each lane.
                val hits = session.autoPlay(shown)
                for (hit in hits.indices) struck(hits[hit], -1f, lineShare, frameTimeNanos)
                hits.lastOrNull()?.let { publish(it) }
            }
            val heardMs = player.positionMs(System.nanoTime()) - settings.offsetMs
            // A tile only gets away once it has left the bottom of the screen (round 8).
            val missed = session.update(heardMs, belowLine = (1 - lineShare) * msOnBoard)
            if (missed.isNotEmpty()) publish(missed.last())
            val finished = endHolds(frameTimeNanos)
            val ticked = tickHolds(clock.beatAt(heardMs))
            when {
                missed.isNotEmpty() -> mistake(frameTimeNanos)
                finished -> haptics?.finish()
                ticked -> haptics?.tick()
            }
            showLives()
            when {
                session.failure != null -> fail()
                session.isComplete && shown >= endMs -> finish()
            }
        }
        return shown
    }

    /** Milliseconds since the game was lost, for the board's blinking; 0 before. */
    fun msSinceFailure(frameTimeNanos: Long): Double = if (failNanos == 0L) 0.0 else (frameTimeNanos - failNanos) / 1e6

    /**
     * A finger went down in [lane] at [eventUptimeMs] (the touch event's own time), at ([x], [y])
     * as shares of the board's width and height; [neighbor] is the lane next to the finger if it is
     * near the lane's edge, else -1. A hit or a mistake is felt at once, while the finger is still
     * on the glass.
     */
    fun press(lane: Int, neighbor: Int, pointer: Long, eventUptimeMs: Long, x: Float, y: Float) {
        lanePressed[lane] = true
        pointerLanes[pointer] = lane
        if (phaseState.value != Phase.PLAYING || demo) return
        val wrongBefore = session.wrongTaps
        val short = session.heldShort
        val missedBefore = session.missedTiles
        val timeMs = eventTime(eventUptimeMs)
        val event = session.press(lane, pointer, timeMs, touchBeat(y), neighbor)
        val now = System.nanoTime()
        if (session.heldShort > short) letGoTooEarly(timeMs, now)
        // Classic: a row left waiting below the line got away as the next one was tapped.
        if (session.missedTiles > missedBefore) mistake(now)
        if (event != null && follows) rememberTap(timeMs, y)
        if (event != null) {
            haptics?.hit(event.judgement)
            struck(event, x, y, now)
            publish(event)
        } else if (session.wrongTaps > wrongBefore) {
            mistake(now)
            publishMiss(timeMs, lane)
        }
        showLives()
        if (session.failure != null) fail()
    }

    /**
     * A finger that is down moved to [lane] at ([x], [y]): from a long tile into its slide tile,
     * that is a press of the slide tile.
     */
    fun move(pointer: Long, lane: Int, eventUptimeMs: Long, x: Float, y: Float) {
        val previous = pointerLanes[pointer] ?: return
        if (previous == lane) return
        pointerLanes[pointer] = lane
        lanePressed[previous] = pointerLanes.containsValue(previous)
        lanePressed[lane] = true
        if (phaseState.value != Phase.PLAYING || demo) return
        val short = session.heldShort
        val timeMs = eventTime(eventUptimeMs)
        val event = session.move(pointer, lane, timeMs, touchBeat(y))
        val now = System.nanoTime()
        if (session.heldShort > short) letGoTooEarly(timeMs, now)
        val finished = endHolds(now)
        if (event != null) {
            haptics?.hit(event.judgement)
            struck(event, x, y, now)
            publish(event)
        } else if (finished) {
            haptics?.finish()
        }
        if (session.failure != null) fail()
    }

    fun release(pointer: Long, eventUptimeMs: Long) {
        pointerLanes.remove(pointer)?.let { lane -> lanePressed[lane] = pointerLanes.containsValue(lane) }
        if (phaseState.value != Phase.PLAYING || demo) return
        val short = session.heldShort
        val timeMs = eventTime(eventUptimeMs)
        session.release(pointer, timeMs)
        val now = System.nanoTime()
        if (session.heldShort > short) {
            letGoTooEarly(timeMs, now)
        } else {
            hudState.value = hudState.value.copy(score = session.score)
        }
        // Let go right at its end, a long tile counts as held to the end.
        if (endHolds(now)) haptics?.finish()
        showLives()
        if (session.failure != null) fail()
    }

    /** A long tile let go of too early, where the floor is lava: a mistake, felt and shown as a miss. */
    private fun letGoTooEarly(timeMs: Double, nanos: Long) {
        mistake(nanos)
        publishMiss(timeMs, session.lastMistake?.lane ?: 0)
    }

    /** Index of the first tile that can still be on screen when the board's bottom edge is at song time [fromMs]. */
    fun firstVisible(fromMs: Double): Int = lowerBound(session.times, fromMs - longestMs)

    /**
     * Makes X-ray from the song's kept sounds: what the analysis heard, and what the tile maker made
     * of it (with the same seed as the song's tiles and the current tuning). Slow: it runs the
     * tile maker again, so call it off the main thread.
     */
    fun xrayOf(sounds: SongSounds): Xray {
        val difficulty = (sheet as? Sheet.Made)?.difficulty
        val insight = try {
            ChartGenerator.levelInsight(sounds.features, sounds.grid, sounds.onsets, song.id.hashCode().toLong(), settings.tunings, difficulty ?: Difficulty.HARD)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No X-ray insight for this song", e)
            null
        }
        val reasons = if (insight != null && difficulty != null) insight.reasons(difficulty) else emptyList()
        return Xray(sounds, insight, reasons, tiles, rate(level, chartBeats))
    }

    /** The beat position on the board at [y] (a share of its height from the top). */
    private fun touchBeat(y: Float): Double = clock.beatAt(scroll.timeAt(boardPosition + (lineShare - y) * msOnBoard))

    /** How far ahead of the finger a held long tile's light reaches, and how much longer long tiles show, as a share of the board's height. */
    fun holdLeadShare(): Float = (HOLD_LEAD_ROWS * msPerRow * scroll.factorAt(boardMs) / msOnBoard).toFloat()

    /** Where on the board (share of its height) long tile [index] is held, or the line when it isn't. */
    fun contactShareOf(index: Int): Float {
        val slot = heldTiles.indexOf(index)
        return if (slot >= 0) heldContact[slot] else lineShare
    }

    /** A hit tapped at height [y] (share of the board) at song time [timeMs], for [followLine]. */
    private fun rememberTap(timeMs: Double, y: Float) {
        tapTimes[tapNext] = timeMs
        tapHeights[tapNext] = y
        tapNext = (tapNext + 1) % TAP_MEMORY
        tapCount = min(tapCount + 1, TAP_MEMORY)
    }

    /**
     * Moves the line toward where the player taps (round 7, as Magic Tiles does): when the hits of
     * the last [TAP_WINDOW_MS] (at least [MIN_TAPS] of them) average, plus [LINE_BELOW_TAPS], more
     * than [LINE_DEADBAND] of the board away from it, that becomes its target. It glides there at most [LINE_SPEED] of
     * the scroll speed, so tiles only seem to slow down or speed up a little, and stays put while a
     * long tile is held (its light is under a finger).
     */
    private fun followLine(nowMs: Double, intervalMs: Double) {
        var sum = 0.0
        var count = 0
        for (back in 0 until tapCount) {
            val index = (tapNext - 1 - back + TAP_MEMORY) % TAP_MEMORY
            if (nowMs - tapTimes[index] > TAP_WINDOW_MS) break
            sum += tapHeights[index]
            count++
        }
        if (count >= MIN_TAPS) {
            // A little below where the taps average (round 8): fingers land just above where they mean to.
            val wanted = (sum / count).toFloat() + LINE_BELOW_TAPS
            if (abs(wanted - lineShare) > LINE_DEADBAND) lineTarget = wanted.coerceIn(MIN_LINE, MAX_LINE)
        }
        if (intervalMs <= 0.0 || heldTiles.any { it >= 0 }) return
        val distance = lineTarget - lineShare
        if (abs(distance) < LINE_DONE) return
        val seconds = intervalMs / 1000
        val fastest = LINE_SPEED * 1000.0 / msOnBoard * scroll.factorAt(nowMs) * seconds
        val step = min(fastest, max(abs(distance) * LINE_EASE, LINE_SLOWEST) * seconds).coerceAtMost(abs(distance).toDouble())
        lineShare += (if (distance > 0) step else -step).toFloat()
    }

    /** Where song time [timeMs] is on the board now, as a share of its height from the top. */
    fun shareAt(timeMs: Double): Double = lineShare - (scroll.position(timeMs) - boardPosition) / msOnBoard

    /** The song times at the board's top and bottom edges now. */
    val topMs: Double get() = scroll.timeAt(boardPosition + lineShare * msOnBoard)
    val bottomMs: Double get() = scroll.timeAt(boardPosition - (1 - lineShare) * msOnBoard)

    /** The song time of a touch: the audio position now, minus how long ago the touch happened. */
    private fun eventTime(eventUptimeMs: Long): Double {
        val age = (SystemClock.uptimeMillis() - eventUptimeMs).coerceIn(0L, MAX_TOUCH_AGE_MS)
        return player.positionMs(System.nanoTime()) - settings.offsetMs - age
    }

    /**
     * Keeps where [event]'s tile was hit, for the board's touch effects, and follows it if it is a
     * long tile; [x] below 0 puts the finger on the line in the tile's lane.
     */
    private fun struck(event: TileEvent, x: Float, y: Float, nanos: Long) {
        val tile = tiles[event.index]
        addStrike(if (tile.isHold) Strike.Kind.HOLD else Strike.Kind.TAP, event.index, event.judgement, x, y, nanos)
        if (tile.isHold) {
            val slot = heldTiles.indexOf(-1)
            if (slot >= 0) {
                heldTiles[slot] = event.index
                heldTicks[slot] = holdTicksBy(tile.beat, tile.endBeat, clock.beatAt(event.timeMs))
                // Wherever the finger pressed it, the light rises from there (round 7).
                heldContact[slot] = shareAt(session.contactMs(event.index)).toFloat()
            }
        }
        scoredNanos = nanos
    }

    private fun addStrike(kind: Strike.Kind, index: Int, judgement: Judgement, x: Float, y: Float, nanos: Long) {
        val tile = tiles[index]
        newestStrike = (newestStrike + 1) % STRIKES
        val strike = strikes[newestStrike]
        strike.index = index
        strike.lane = tile.lane
        strike.kind = kind
        strike.judgement = judgement
        strike.x = if (x < 0f) (tile.lane + 0.5f) / LANES else x
        strike.y = y
        // Where the board showed the tile when it was hit.
        strike.top = shareOfHeight(clock.timeOf(tile.beat + tileBeats))
        strike.bottom = shareOfHeight(session.times[index])
        strike.bonus = if (kind == Strike.Kind.END) session.holdBonus(index) else 0
        strike.nanos = nanos
    }

    /** Where song time [timeMs] was last drawn, as a share of the board's height from the top. */
    private fun shareOfHeight(timeMs: Double): Float = shareAt(timeMs).toFloat()

    /**
     * Lets go of the long tiles that are no longer held; one held to its end shatters where its
     * light's front meets its end, a little above the line, and its bonus shows. True if one was.
     */
    private fun endHolds(nanos: Long): Boolean {
        var finished = false
        for (slot in heldTiles.indices) {
            val index = heldTiles[slot]
            if (index < 0 || session.isHolding(index)) continue
            heldTiles[slot] = -1
            if (!session.isBroken(index)) {
                // Where its light met its end: a little above where the finger keeps it.
                addStrike(Strike.Kind.END, index, Judgement.PERFECT, -1f, heldContact[slot] - holdLeadShare(), nanos)
                finished = true
            }
        }
        if (finished) {
            scoredNanos = nanos
            hudState.value = hudState.value.copy(score = session.score)
        }
        return finished
    }

    /** True when a long tile being held has passed one of the song's beats since the last call. */
    private fun tickHolds(beat: Double): Boolean {
        var ticked = false
        for (slot in heldTiles.indices) {
            val index = heldTiles[slot]
            if (index < 0) continue
            val tile = tiles[index]
            val due = holdTicksBy(tile.beat, tile.endBeat, beat)
            if (due > heldTicks[slot]) {
                heldTicks[slot] = due
                ticked = true
            }
        }
        return ticked
    }

    /** A tile got away, or a tap on the empty board was a mistake: the board shakes, and the phone buzzes. */
    private fun mistake(nanos: Long) {
        mistakeNanos = nanos
        haptics?.mistake()
    }

    /** A tap on the empty board at [timeMs] in [lane]: shown as a miss. */
    private fun publishMiss(timeMs: Double, lane: Int) {
        hudState.value = hudState.value.copy(
            score = session.score,
            combo = session.combo,
            judgement = Judgement.MISS,
            judgedAt = timeMs,
            lane = lane,
            lives = session.livesLeft,
        )
    }

    private fun publish(event: TileEvent) {
        val previous = hudState.value
        val combo = session.combo
        val milestone = combo > previous.combo && combo >= FIRST_MILESTONE && (combo == FIRST_MILESTONE || combo % MILESTONE_EVERY == 0)
        hudState.value = Hud(
            score = session.score,
            combo = combo,
            judgement = event.judgement,
            judgedAt = event.timeMs,
            lane = tiles[event.index].lane,
            milestoneAt = if (milestone) event.timeMs else previous.milestoneAt,
            lives = session.livesLeft,
        )
    }

    private fun showLives() {
        if (hudState.value.lives != session.livesLeft) hudState.value = hudState.value.copy(lives = session.livesLeft)
    }

    /** One tick per beat that has tiles: at each tile's start. */
    private fun clickTimes(): DoubleArray {
        val times = ArrayList<Double>(tiles.size)
        for (index in tiles.indices) {
            val time = session.times[index]
            if (times.isEmpty() || time - times.last() > 1.0) times.add(time)
        }
        return times.toDoubleArray()
    }

    private fun onPlayerReady() {
        if (phaseState.value != Phase.LOADING) return
        phaseState.value = Phase.READY
        if (demo) start()
    }

    private fun fail() {
        if (phaseState.value != Phase.PLAYING) return
        player.pause()
        failNanos = System.nanoTime()
        failMs = boardMs
        phaseState.value = Phase.FAILED
        releaseFingers()
    }

    private fun finish() {
        if (phaseState.value != Phase.PLAYING) return
        phaseState.value = Phase.FINISHED
        releaseFingers()
        val result = session.result()
        scope.launch {
            for (step in FADE_STEPS downTo 0) {
                player.setVolume(step.toFloat() / FADE_STEPS)
                delay(FADE_STEP_MS)
            }
            close()
        }
        onFinish(result)
    }

    private fun releaseFingers() {
        pointerLanes.clear()
        lanePressed.fill(false)
    }

    private fun onPlayerProblem(problem: SongPlayer.Problem) {
        when (problem) {
            SongPlayer.Problem.FOCUS_LOST -> pause()
            SongPlayer.Problem.CANT_PLAY -> if (phaseState.value != Phase.FINISHED) phaseState.value = Phase.ERROR
        }
    }

    companion object {
        /** Silence before the song, so the first tiles can fall into place. */
        const val LEAD_IN_MS = 2000
        /** Where the line is, as a share of the board's height from the top (Magic Tiles 3: about 72%). */
        const val LINE_POSITION = 0.75f
        /** Rows of tiles on the board at the normal speed. */
        private const val BOARD_ROWS = 4.25
        /** A held long tile is lit this many rows ahead of the finger, and long tiles show this much longer than they last. */
        const val HOLD_LEAD_ROWS = 0.5
        /** The drawn lead counted as the tile's picture, with room for the speed changes. */
        private const val DRAWN_LEAD_MARGIN = 1.3
        /** The line follows the hits of the last [TAP_WINDOW_MS] ([MIN_TAPS] at least, [TAP_MEMORY] kept), between [MIN_LINE] and [MAX_LINE] of the board. */
        private const val TAP_WINDOW_MS = 2000.0
        private const val MIN_TAPS = 4
        private const val TAP_MEMORY = 32
        const val MIN_LINE = 0.45f
        const val MAX_LINE = 0.88f
        /** The line settles this much of the board below where the taps average (round 8). */
        private const val LINE_BELOW_TAPS = 0.05f
        /** Taps averaging this close to the line (share of the board) don't move it. */
        private const val LINE_DEADBAND = 0.06f
        /** It glides at most this share of the scroll speed, easing in at [LINE_EASE] a second but at least [LINE_SLOWEST] of the board a second; closer than [LINE_DONE] it is there. */
        private const val LINE_SPEED = 0.15
        private const val LINE_EASE = 2.5
        private const val LINE_SLOWEST = 0.02
        private const val LINE_DONE = 0.002f
        /** The board never speeds up so far that less of the song than this shows above the line. */
        private const val MIN_LOOKAHEAD_MS = 450.0
        private const val END_MARGIN_MS = 1500.0
        private const val MAX_TOUCH_AGE_MS = 100L
        private const val FADE_STEPS = 12
        private const val FADE_STEP_MS = 80L
        private const val VISUAL_LEAD_FRAMES = 2.0
        private const val SCROLL_BACK_MS = 500.0
        private const val DEFAULT_FRAME_NANOS = 16_666_667.0
        private const val MIN_FRAME_NANOS = 4_000_000L
        private const val MAX_FRAME_NANOS = 50_000_000L
        private const val FIRST_MILESTONE = 25
        private const val MILESTONE_EVERY = 50
        /** Hits kept for the board's touch effects: more than can be on screen at once. */
        private const val STRIKES = 16
        /** Long tiles followed at once: one per finger. */
        private const val MAX_HELD = 10
        private const val TAG = "OpenTiles"
    }
}
