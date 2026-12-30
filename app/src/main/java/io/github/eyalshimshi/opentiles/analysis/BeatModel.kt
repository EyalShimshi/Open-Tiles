package io.github.eyalshimshi.opentiles.analysis

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/** Per spectrogram frame (50 per second): how likely a beat and a downbeat start there, as logits (> 0: likely). */
class BeatActivations(val beat: FloatArray, val downbeat: FloatArray) {
    val frames: Int get() = beat.size
}

/** Finds beats in a [LogMel] spectrogram. */
fun interface BeatTracking {
    fun activations(mel: FloatArray, frames: Int, onProgress: (Double) -> Unit): BeatActivations
}

/**
 * Beat This! (Foscarin, Schlüter and Widmer, ISMIR 2024; github.com/CPJKU/beat_this, MIT
 * license), the "small0" model exported to ONNX by CI, run with ONNX Runtime on the phone's CPU.
 * Long songs are cut into 30-second windows exactly as the reference code does: windows overlap
 * by 12 frames, 6 frames are dropped at each window's edges, and where windows overlap the
 * earlier one wins.
 */
class BeatThisModel(model: ByteArray, threads: Int) : BeatTracking, Closeable {

    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = environment.createSession(
        model,
        OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads.coerceIn(1, MAX_THREADS))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            // The attention matrices are large; don't keep their memory once a window is done.
            setCPUArenaAllocator(false)
            setMemoryPatternOptimization(false)
        },
    )
    private val inputName = session.inputNames.first()
    private val beatOutput: String
    private val downbeatOutput: String

    init {
        val outputs = session.outputNames.toList()
        beatOutput = outputs.firstOrNull { it == "beat" } ?: outputs[0]
        downbeatOutput = outputs.firstOrNull { it == "downbeat" } ?: outputs[1]
    }

    override fun activations(mel: FloatArray, frames: Int, onProgress: (Double) -> Unit): BeatActivations {
        val beat = FloatArray(frames) { NO_BEAT }
        val downbeat = FloatArray(frames) { NO_BEAT }
        val starts = windowStarts(frames)
        // Later windows first, so that where they overlap the earlier window's frames are kept.
        for ((done, start) in starts.reversed().withIndex()) {
            val from = max(start, 0)
            val to = min(start + WINDOW, frames)
            val padLeft = max(0, -start)
            val padRight = max(0, min(BORDER, start + WINDOW - frames))
            val length = padLeft + (to - from) + padRight
            val input = FloatArray(length * LogMel.BANDS)
            System.arraycopy(mel, from * LogMel.BANDS, input, padLeft * LogMel.BANDS, (to - from) * LogMel.BANDS)
            val (beatWindow, downbeatWindow) = run(input, length)
            for (i in BORDER until length - BORDER) {
                val frame = start + i
                if (frame in 0 until frames) {
                    beat[frame] = beatWindow[i]
                    downbeat[frame] = downbeatWindow[i]
                }
            }
            onProgress((done + 1).toDouble() / starts.size)
        }
        return BeatActivations(beat, downbeat)
    }

    private fun run(input: FloatArray, frames: Int): Pair<FloatArray, FloatArray> {
        OnnxTensor.createTensor(environment, FloatBuffer.wrap(input), longArrayOf(1, frames.toLong(), LogMel.BANDS.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val beat = (result.get(beatOutput).get() as OnnxTensor).floatBuffer
                val downbeat = (result.get(downbeatOutput).get() as OnnxTensor).floatBuffer
                return Pair(FloatArray(beat.remaining()).also { beat.get(it) }, FloatArray(downbeat.remaining()).also { downbeat.get(it) })
            }
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        /** Frames per window (30 s), as in training. */
        const val WINDOW = 1500
        /** Frames dropped at each side of a window. */
        const val BORDER = 6
        private const val MAX_THREADS = 4
        private const val NO_BEAT = -1000f

        /** Where each window starts (the first one before the song, padded with silence). */
        fun windowStarts(frames: Int): List<Int> {
            val starts = ArrayList<Int>()
            var start = -BORDER
            while (start < frames - BORDER) {
                starts.add(start)
                start += WINDOW - 2 * BORDER
            }
            // The last window ends at the end of the song rather than running past it.
            if (frames > WINDOW - 2 * BORDER && starts.isNotEmpty()) starts[starts.size - 1] = frames - (WINDOW - BORDER)
            return starts
        }
    }
}

/**
 * Beats and downbeats picked from [BeatActivations], in seconds, and how sure the model is of each
 * beat: [beatLogits] holds the logit at each beat's peak (above 0), one per beat.
 */
class PickedBeats(val beats: DoubleArray, val downbeats: DoubleArray, val beatLogits: FloatArray = FloatArray(0))

/**
 * Beat This!'s "minimal" post-processing: a frame is a beat when its logit is positive and the
 * largest within 3 frames (±60 ms); neighbouring peak frames merge into their average. Each
 * isolated peak is then placed between frames by fitting a parabola to its logit and its
 * neighbours', so beats are finer than the 20 ms frames. Downbeats move to the nearest beat.
 */
object BeatPicker {

    private const val RADIUS = 3

    fun pick(activations: BeatActivations): PickedBeats {
        val (beats, logits) = peaks(activations.beat)
        val downbeats = peaks(activations.downbeat).first.map { time -> beats.minByOrNull { kotlin.math.abs(it - time) } ?: time }.distinct().sorted()
        return PickedBeats(beats.toDoubleArray(), downbeats.toDoubleArray(), logits.toFloatArray())
    }

    /** Peak times in seconds, and the logit at each peak. */
    internal fun peaks(logits: FloatArray): Pair<List<Double>, List<Float>> {
        val frames = ArrayList<Int>()
        for (t in logits.indices) {
            val value = logits[t]
            if (value <= 0f) continue
            var isMax = true
            for (k in max(0, t - RADIUS)..min(logits.size - 1, t + RADIUS)) {
                if (logits[k] > value) {
                    isMax = false
                    break
                }
            }
            if (isMax) frames.add(t)
        }
        val times = ArrayList<Double>()
        val heights = ArrayList<Float>()
        var index = 0
        while (index < frames.size) {
            var end = index
            while (end + 1 < frames.size && frames[end + 1] - frames[end] <= 1) end++
            val position = if (end > index) {
                (index..end).sumOf { frames[it] }.toDouble() / (end - index + 1)
            } else {
                frames[index] + parabolicOffset(logits, frames[index])
            }
            times.add(position / LogMel.FRAMES_PER_SECOND)
            heights.add(logits[frames[index]])
            index = end + 1
        }
        return Pair(times, heights)
    }

    /** Where the parabola through the peak and its neighbours tops, in frames from the peak (within ±0.5). */
    private fun parabolicOffset(values: FloatArray, t: Int): Double {
        if (t <= 0 || t >= values.size - 1) return 0.0
        val before = values[t - 1].toDouble()
        val at = values[t].toDouble()
        val after = values[t + 1].toDouble()
        val curvature = before - 2 * at + after
        if (curvature >= 0) return 0.0
        return (0.5 * (before - after) / curvature).coerceIn(-0.5, 0.5)
    }
}
