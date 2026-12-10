package io.github.eyalshimshi.opentiles.play

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import io.github.eyalshimshi.opentiles.audio.PlaybackGain
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.Tile
import io.github.eyalshimshi.opentiles.game.TileEvent
import io.github.eyalshimshi.opentiles.game.lowerBound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * One game: the song's player, the rules and the clock the board is drawn with. Lives in the
 * view model, so a rotation doesn't stop the music. Use it from the main thread.
 *
 * The board scrolls along the beat grid rather than plain time: a tile [Tile.beat] beats ahead
 * sits that many beat lengths above the line, so tiles on the grid touch like the rows of a
 * piano-tiles board and every tile reaches the line exactly on its beat, even when the tempo moves.
 */
class GameController(
    context: Context,
    val song: Song,
    chart: Chart,
    /** What is played: a level Open Tiles made, or the player's own sheet... */
    val sheet: Sheet,
    /** ...and its tiles. */
    level: Level,
    private val settings: AppSettings,
    /** The game plays itself, with a tick on every tile: to see and hear that tiles sit on the music. */
    val demo: Boolean,
    private val scope: CoroutineScope,
    private val onFinish: (GameResult) -> Unit,
) {
    enum class Phase { LOADING, READY, PLAYING, PAUSED, FAILED, FINISHED, ERROR }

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
    val session = GameSession(tiles, clock, tileBeats, classic = settings.classic && !demo, lives = settings.lives)

    /** Classic lives at the start; the heads-up display shows them when there is more than one. */
    val lives: Int = if (settings.classic && !demo) session.livesLeft else 0

    /** What the analysis heard, for X-ray in Watch demo; set once it has been read. */
    var xray: Xray? = null

    /**
     * How many beats the board shows from top to bottom: [BOARD_ROWS] rows of one tile each (more
     * at a slower speed setting), so tiles are always about a quarter of the board tall, as in
     * Piano Tiles, and the board moves one row per row's worth of music.
     */
    val beatsOnBoard: Double = BOARD_ROWS * settings.speed.factor * tileBeats

    private val beats = DoubleArray(tiles.size) { tiles[it].beat }
    private val longestBeats = max(tileBeats, tiles.maxOfOrNull { it.hold } ?: 0.0)
    private val lastEndMs = session.ends.maxOrNull() ?: 0.0
    private val endMs = lastEndMs + END_MARGIN_MS

    val songLengthMs: Double = max(chart.durationMs.toDouble(), lastEndMs)

    /** The lane of the first tile, where the Start tile sits. */
    val startLane: Int = tiles.firstOrNull()?.lane ?: 1

    /** Lanes with a finger on them, for the board's press highlight. */
    val lanePressed = BooleanArray(LANES)
    private val pointerLanes = HashMap<Long, Int>()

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
    private var failBeat = 0.0

    /** The song time and beat position the board was last drawn at. */
    var drawnMs = -LEAD_IN_MS.toDouble()
        private set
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
        if (lastFrameNanos != 0L) {
            val interval = frameTimeNanos - lastFrameNanos
            if (interval in MIN_FRAME_NANOS..MAX_FRAME_NANOS) frameNanos = frameNanos * 0.9 + interval * 0.1
        }
        lastFrameNanos = frameTimeNanos
        val phase = phaseState.value
        if (phase == Phase.FAILED) {
            // As in Piano Tiles, the board slides back to show the tile that got away.
            val target = (session.failure as? Failure.Missed)?.let { tiles[it.index].beat } ?: failBeat
            val progress = ((frameTimeNanos - failNanos) / 1e6 / SCROLL_BACK_MS).coerceIn(0.0, 1.0)
            val eased = 1 - (1 - progress) * (1 - progress) * (1 - progress)
            drawnBeat = failBeat + (target - failBeat) * eased
            return drawnMs
        }
        val playing = phase == Phase.PLAYING
        // A frame reaches the screen about two frames after it starts: draw where the song will be then.
        val lead = VISUAL_LEAD_FRAMES * frameNanos / 1_000_000.0
        val shown = smoother.update(frameTimeNanos, player.positionMs(frameTimeNanos) - settings.offsetMs + lead, playing)
        drawnMs = shown
        drawnBeat = clock.beatAt(shown)
        if (playing) {
            if (demo) session.autoPlay(shown).lastOrNull()?.let { publish(it) }
            val events = session.update(player.positionMs(System.nanoTime()) - settings.offsetMs)
            if (events.isNotEmpty()) publish(events.last())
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
     * A finger went down in [lane] at [eventUptimeMs] (the touch event's own time), on the board
     * at beat position [touchBeat]; [neighbor] is the lane next to the finger if it is near the
     * lane's edge, else -1.
     */
    fun press(lane: Int, neighbor: Int, pointer: Long, eventUptimeMs: Long, touchBeat: Double) {
        lanePressed[lane] = true
        pointerLanes[pointer] = lane
        if (phaseState.value != Phase.PLAYING || demo) return
        session.press(lane, pointer, eventTime(eventUptimeMs), touchBeat, neighbor)?.let { publish(it) }
        showLives()
        if (session.failure != null) fail()
    }

    fun release(pointer: Long, eventUptimeMs: Long) {
        pointerLanes.remove(pointer)?.let { lane -> lanePressed[lane] = pointerLanes.containsValue(lane) }
        if (phaseState.value != Phase.PLAYING || demo) return
        session.release(pointer, eventTime(eventUptimeMs))
        hudState.value = hudState.value.copy(score = session.score)
    }

    /** Index of the first tile that can still be on screen when the board is at [fromBeat]. */
    fun firstVisible(fromBeat: Double): Int = lowerBound(beats, fromBeat - longestBeats)

    /** The song time of a touch: the audio position now, minus how long ago the touch happened. */
    private fun eventTime(eventUptimeMs: Long): Double {
        val age = (SystemClock.uptimeMillis() - eventUptimeMs).coerceIn(0L, MAX_TOUCH_AGE_MS)
        return player.positionMs(System.nanoTime()) - settings.offsetMs - age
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
        failBeat = drawnBeat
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
        private const val TAG = "OpenTiles"
    }
}
