package io.github.eyalshimshi.opentiles.analysis

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.nio.FloatBuffer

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
        val beat = FloatArray(frames) { BeatWindows.NO_BEAT }
        val downbeat = FloatArray(frames) { BeatWindows.NO_BEAT }
        val starts = BeatWindows.starts(frames)
        // Later windows first, so that where they overlap the earlier window's frames are kept.
        for ((done, start) in starts.reversed().withIndex()) {
            val input = BeatWindows.input(mel, frames, start)
            val length = input.size / LogMel.BANDS
            val (beatWindow, downbeatWindow) = run(input, length)
            BeatWindows.place(start, length, beatWindow, downbeatWindow, beat, downbeat)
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
        const val WINDOW = BeatWindows.WINDOW
        const val BORDER = BeatWindows.BORDER
        private const val MAX_THREADS = 4

        fun windowStarts(frames: Int): List<Int> = BeatWindows.starts(frames)
    }
}
