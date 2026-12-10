package io.github.eyalshimshi.opentiles.play

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import io.github.eyalshimshi.opentiles.audio.PlaybackGain
import io.github.eyalshimshi.opentiles.audio.SongPlayer
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.Tap
import io.github.eyalshimshi.opentiles.game.Take
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Tap Studio: plays a song while the player taps their own sheet on a blank board. Taps are timed
 * like game taps (by the touch's own time, against the audio clock, less the timing offset), and
 * kept exactly as tapped; [io.github.eyalshimshi.opentiles.game.SheetMaker] makes them playable.
 * Use it from the main thread.
 */
class StudioController(
    context: Context,
    val song: Song,
    chart: Chart,
    private val settings: AppSettings,
    private val onSave: (Take) -> Unit,
) {
    enum class Phase { LOADING, READY, RECORDING, PAUSED, SAVED, ERROR }

    /** A finger on the board: [endMs] follows the song while it stays down. */
    class Mark(val startMs: Double, val lane: Int) {
        var endMs: Double = startMs
            internal set
        var down: Boolean = true
            internal set
    }

    /** Beat times (ms), for the optional beat lines. */
    val beatTimes: DoubleArray = DoubleArray(chart.beats.size) { chart.beats[it].toDouble() }
    val downbeat: Int = chart.downbeat
    val beatsPerBar: Int = chart.beatsPerBar.coerceAtLeast(1)
    val songLengthMs: Double = max(chart.durationMs.toDouble(), song.durationMs.toDouble())

    /** Everything tapped so far, in the order the fingers went down. */
    val marks = ArrayList<Mark>()

    /** Lanes with a finger on them, for the board's press highlight. */
    val lanePressed = BooleanArray(LANES)
    private val pointerLanes = HashMap<Long, Int>()
    private val open = HashMap<Long, Mark>()

    private val phaseState = MutableStateFlow(Phase.LOADING)
    val phase: StateFlow<Phase> = phaseState.asStateFlow()
    private val tapsState = MutableStateFlow(0)

    /** How many taps were recorded so far. */
    val taps: StateFlow<Int> = tapsState.asStateFlow()
    private val beatLinesState = MutableStateFlow(false)

    /** Faint lines on the beats; off for a blank sheet. */
    val beatLines: StateFlow<Boolean> = beatLinesState.asStateFlow()

    /** The recording, once it has been saved. */
    var saved: Take? = null
        private set

    private val smoother = SmoothClock()
    private var lastFrameNanos = 0L
    private var frameNanos = DEFAULT_FRAME_NANOS
    private var closed = false

    /** The song time the board was last drawn at. */
    var drawnMs = -LEAD_IN_MS.toDouble()
        private set

    private val player = SongPlayer(
        context = context,
        uri = Uri.parse(song.uri),
        leadInMs = LEAD_IN_MS,
        gain = PlaybackGain.linear(song.loudnessDb, song.peakDb, settings.evenVolume, settings.volume),
        onReady = { if (phaseState.value == Phase.LOADING) phaseState.value = Phase.READY },
        onProblem = { problem ->
            when (problem) {
                SongPlayer.Problem.FOCUS_LOST -> pause()
                SongPlayer.Problem.CANT_PLAY -> if (phaseState.value != Phase.SAVED) phaseState.value = Phase.ERROR
            }
        },
    )

    init {
        player.prepare()
    }

    fun setBeatLines(on: Boolean) {
        beatLinesState.value = on
    }

    fun start() {
        if (phaseState.value != Phase.READY) return
        player.play()
        phaseState.value = Phase.RECORDING
    }

    fun pause() {
        if (phaseState.value != Phase.RECORDING) return
        val now = songTime()
        player.pause()
        liftFingers(now)
        phaseState.value = Phase.PAUSED
    }

    fun resume() {
        if (phaseState.value != Phase.PAUSED) return
        player.play()
        phaseState.value = Phase.RECORDING
    }

    /** Ends the recording and keeps it; returns false when nothing was tapped (nothing is kept). */
    fun stopAndSave(): Boolean {
        val phase = phaseState.value
        if (phase != Phase.RECORDING && phase != Phase.PAUSED) return false
        val endMs = if (phase == Phase.RECORDING) songTime() else drawnMs
        if (phase == Phase.RECORDING) player.pause()
        liftFingers(endMs)
        val taps = marks.filter { it.startMs >= 0.0 }.map { mark ->
            Tap(ms = mark.startMs.roundToInt(), lane = mark.lane, holdMs = (mark.endMs - mark.startMs).roundToInt().coerceAtLeast(0))
        }
        if (taps.isEmpty()) {
            phaseState.value = Phase.PAUSED
            return false
        }
        val now = System.currentTimeMillis()
        val take = Take(
            id = now.toString(),
            recordedAt = now,
            offsetMs = settings.offsetMs,
            endMs = endMs.roundToInt(),
            complete = endMs >= songLengthMs - COMPLETE_MARGIN_MS,
            taps = taps,
        )
        saved = take
        phaseState.value = Phase.SAVED
        onSave(take)
        Log.i(TAG, "Recorded ${taps.size} taps of ${song.title}")
        return true
    }

    /** Stops the music and frees the player. Safe to call more than once. */
    fun close() {
        if (closed) return
        closed = true
        player.release()
    }

    /** Advances to the frame at [frameTimeNanos] and returns the song time to draw. */
    fun onFrame(frameTimeNanos: Long): Double {
        if (lastFrameNanos != 0L) {
            val interval = frameTimeNanos - lastFrameNanos
            if (interval in MIN_FRAME_NANOS..MAX_FRAME_NANOS) frameNanos = frameNanos * 0.9 + interval * 0.1
        }
        lastFrameNanos = frameTimeNanos
        val recording = phaseState.value == Phase.RECORDING
        // A frame reaches the screen about two frames after it starts: draw where the song will be then.
        val lead = VISUAL_LEAD_FRAMES * frameNanos / 1_000_000.0
        val shown = smoother.update(frameTimeNanos, player.positionMs(frameTimeNanos) - settings.offsetMs + lead, recording)
        drawnMs = shown
        if (recording) {
            for (mark in open.values) mark.endMs = max(mark.startMs, shown)
            // At the end of the song the recording is kept; without a single tap it pauses instead.
            if (shown >= songLengthMs + END_MARGIN_MS) stopAndSave()
        }
        return shown
    }

    /** A finger went down in [lane] at [eventUptimeMs] (the touch event's own time). */
    fun press(lane: Int, pointer: Long, eventUptimeMs: Long) {
        lanePressed[lane] = true
        pointerLanes[pointer] = lane
        if (phaseState.value != Phase.RECORDING) return
        val time = eventTime(eventUptimeMs)
        // Taps during the count-in don't count.
        if (time < 0.0) return
        val mark = Mark(time, lane)
        open.put(pointer, mark)?.let { previous -> lift(previous, time) }
        marks.add(mark)
        tapsState.value = marks.size
    }

    fun release(pointer: Long, eventUptimeMs: Long) {
        pointerLanes.remove(pointer)?.let { lane -> lanePressed[lane] = pointerLanes.containsValue(lane) }
        val mark = open.remove(pointer) ?: return
        lift(mark, eventTime(eventUptimeMs))
    }

    private fun lift(mark: Mark, timeMs: Double) {
        mark.endMs = max(mark.startMs, timeMs)
        mark.down = false
    }

    private fun liftFingers(timeMs: Double) {
        for (mark in open.values) lift(mark, timeMs)
        open.clear()
        pointerLanes.clear()
        lanePressed.fill(false)
    }

    /** The song time now, as the player hears it. */
    private fun songTime(): Double = player.positionMs(System.nanoTime()) - settings.offsetMs

    /** The song time of a touch: the audio position now, minus how long ago the touch happened. */
    private fun eventTime(eventUptimeMs: Long): Double {
        val age = (SystemClock.uptimeMillis() - eventUptimeMs).coerceIn(0L, MAX_TOUCH_AGE_MS)
        return songTime() - age
    }

    companion object {
        /** Silence before the song: a count-in. */
        const val LEAD_IN_MS = 2000
        /** Where the line is, as a share of the board's height from the top: what was tapped slides down below it. */
        const val LINE_POSITION = 0.25f
        /** How much of the past the board shows below the line, in ms. */
        const val PAST_SHOWN_MS = 2600.0
        /** A tap is drawn at least this long, so it looks like a tile. */
        const val MIN_MARK_MS = 150.0
        private const val END_MARGIN_MS = 500.0
        private const val COMPLETE_MARGIN_MS = 2000.0
        private const val MAX_TOUCH_AGE_MS = 100L
        private const val VISUAL_LEAD_FRAMES = 2.0
        private const val DEFAULT_FRAME_NANOS = 16_666_667.0
        private const val MIN_FRAME_NANOS = 4_000_000L
        private const val MAX_FRAME_NANOS = 50_000_000L
        private const val TAG = "OpenTiles"
    }
}
