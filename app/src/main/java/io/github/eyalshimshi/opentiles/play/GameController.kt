package io.github.eyalshimshi.opentiles.play

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Note
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.TileEvent
import io.github.eyalshimshi.opentiles.game.lowerBound
import io.github.eyalshimshi.opentiles.game.tileLengths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One game: the song's player, the rules and the clock the board is drawn with. Lives in the
 * view model, so a rotation doesn't stop the music. Use it from the main thread.
 */
class GameController(
    context: Context,
    val song: Song,
    chart: Chart,
    val difficulty: Difficulty,
    private val settings: AppSettings,
    private val scope: CoroutineScope,
    private val onFinish: (GameResult) -> Unit,
) {
    enum class Phase { LOADING, READY, PLAYING, PAUSED, FAILED, FINISHED, ERROR }

    /** What the heads-up display shows: score, combo and the latest judgement. */
    data class Hud(
        val score: Int = 0,
        val combo: Int = 0,
        val judgement: Judgement? = null,
        val judgedAt: Double = Double.NEGATIVE_INFINITY,
    )

    val notes: List<Note> = chart.notes(difficulty)
    val lengths: IntArray = tileLengths(notes)
    private val times = IntArray(notes.size) { notes[it].t }
    private val maxLength = lengths.maxOrNull() ?: 0

    /** Time a tile takes from the top of the board to the line, in ms. */
    val fallMs: Float = difficulty.fallMillis * settings.speed.factor
    val songLengthMs: Int = maxOf(chart.durationMs, notes.lastOrNull()?.end ?: 0)
    private val endMs: Int = (notes.maxOfOrNull { it.end } ?: 0) + END_MARGIN_MS

    /** The lane of the first tile, where the Start tile sits. */
    val startLane: Int = notes.firstOrNull()?.lane ?: 1

    val session = GameSession(notes, settings.classic)

    /** Lanes with a finger on them, for the board's press highlight. */
    val lanePressed = BooleanArray(LANES)
    private val pointerLanes = HashMap<Long, Int>()

    private val phaseState = MutableStateFlow(Phase.LOADING)
    val phase: StateFlow<Phase> = phaseState.asStateFlow()
    private val hudState = MutableStateFlow(Hud())
    val hud: StateFlow<Hud> = hudState.asStateFlow()

    val failure: Failure? get() = session.failure

    private val clock = SmoothClock()
    private var lastTime = -LEAD_IN_MS.toDouble()
    private var closed = false

    private val player = SongPlayer(
        context = context,
        uri = Uri.parse(song.uri),
        leadInMs = LEAD_IN_MS,
        onReady = { if (phaseState.value == Phase.LOADING) phaseState.value = Phase.READY },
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
        Log.i(TAG, "Paused at song time ${lastTime.toInt()} ms")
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

    /** Advances the game to the frame at [frameNanos] and returns the song time to draw. */
    fun onFrame(frameNanos: Long): Double {
        val playing = phaseState.value == Phase.PLAYING
        val now = clock.update(frameNanos, player.positionMs(frameNanos) - settings.offsetMs, playing)
        lastTime = now
        if (playing) {
            val events = session.update(now)
            if (events.isNotEmpty()) publish(events.last())
            when {
                session.failure != null -> fail()
                session.isComplete && now >= endMs -> finish()
            }
        }
        return now
    }

    /** A finger went down in [lane] at [eventUptimeMs] (the touch event's own time). */
    fun press(lane: Int, pointer: Long, eventUptimeMs: Long) {
        lanePressed[lane] = true
        pointerLanes[pointer] = lane
        if (phaseState.value != Phase.PLAYING) return
        session.press(lane, pointer, eventTime(eventUptimeMs))?.let { publish(it) }
        if (session.failure != null) fail()
    }

    fun release(pointer: Long, eventUptimeMs: Long) {
        pointerLanes.remove(pointer)?.let { lane -> lanePressed[lane] = pointerLanes.containsValue(lane) }
        if (phaseState.value != Phase.PLAYING) return
        session.release(pointer, eventTime(eventUptimeMs))
        hudState.value = hudState.value.copy(score = session.score)
    }

    /** Index of the first tile that can still be on screen at [timeMs]. */
    fun firstVisible(timeMs: Double, belowLineMs: Double): Int =
        lowerBound(times, (timeMs - belowLineMs - maxLength).toInt())

    /** The song time of a touch: the audio position now, minus how long ago the touch happened. */
    private fun eventTime(eventUptimeMs: Long): Double {
        val age = (SystemClock.uptimeMillis() - eventUptimeMs).coerceIn(0L, MAX_TOUCH_AGE_MS)
        return player.positionMs(System.nanoTime()) - settings.offsetMs - age
    }

    private fun publish(event: TileEvent) {
        hudState.value = Hud(session.score, session.combo, event.judgement, event.timeMs)
    }

    private fun fail() {
        if (phaseState.value != Phase.PLAYING) return
        player.pause()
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
        private const val END_MARGIN_MS = 1500
        private const val MAX_TOUCH_AGE_MS = 100L
        private const val FADE_STEPS = 12
        private const val FADE_STEP_MS = 80L
        private const val TAG = "OpenTiles"
    }
}
