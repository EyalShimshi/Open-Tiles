package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.analysis.BeatGridBuilder
import io.github.eyalshimshi.opentiles.analysis.BeatPicker
import io.github.eyalshimshi.opentiles.analysis.BeatThisModel
import io.github.eyalshimshi.opentiles.analysis.FeatureExtractor
import io.github.eyalshimshi.opentiles.analysis.LogMel
import io.github.eyalshimshi.opentiles.analysis.MonoAudio
import io.github.eyalshimshi.opentiles.analysis.OnsetDetector
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import io.github.eyalshimshi.opentiles.audio.DemoSong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Checks Open Tiles' Kotlin version of Beat This! against the original Python code, using the
 * reference data CI exports with the model (tools/beat_model/export.py). Skipped when the model
 * hasn't been exported (a local build without it).
 */
class BeatModelTest {

    @Before
    fun needsTheModel() {
        assumeTrue("the beat model is exported by CI (tools/beat_model/export.py)", model != null && reference != null)
    }

    @Test
    fun melSpectrogramMatchesBeatThis() {
        val reference = reference!!
        val ours = LogMel.compute(reference.signal, reference.signal.size)
        assertEquals("frames", reference.frames * LogMel.BANDS, ours.size)
        var worst = 0f
        for (i in ours.indices) worst = max(worst, abs(ours[i] - reference.mel[i]))
        println("Log-mel: largest difference from torchaudio ${"%.2e".format(worst)}")
        assertTrue("largest difference from torchaudio is $worst", worst < 2e-3f)
    }

    @Test
    fun modelGivesTheReferenceLogits() {
        val reference = reference!!
        val activations = model!!.activations(reference.mel, reference.frames) {}
        var worst = 0f
        for (i in 0 until reference.frames) {
            worst = max(worst, abs(activations.beat[i] - reference.beat[i]))
            worst = max(worst, abs(activations.downbeat[i] - reference.downbeat[i]))
        }
        println("Beat This! on ONNX Runtime: largest logit difference from PyTorch ${"%.2e".format(worst)} over ${reference.frames} frames")
        assertTrue("largest logit difference from PyTorch is $worst", worst < 5e-3f)
    }

    @Test
    fun findsTheBeatsOfTheReferenceBand() {
        val reference = reference!!
        val mel = LogMel.compute(reference.signal, reference.signal.size)
        val picked = BeatPicker.pick(model!!.activations(mel, LogMel.frameCount(reference.signal.size)) {})
        val versusPython = reference.beats.map { beat -> picked.beats.minOf { abs(it - beat) } * 1000 }
        println("Beats: ${picked.beats.size} (Python ${reference.beats.size}), largest difference from Python ${"%.1f".format(versusPython.maxOrNull() ?: 0.0)} ms")
        assertTrue("same beats as the Python code", abs(picked.beats.size - reference.beats.size) <= 1 && versusPython.all { it <= 20.0 })

        val duration = reference.signal.size / 22050.0
        val truth = reference.trueBeats.filter { it > 2.0 }
        val unaligned = BeatGridBuilder.build(picked.beats, picked.downbeats, duration, null)!!
        println("Grid from the model alone against the true beats: ${describeErrors(unaligned.beats, truth)}")
        val features = FeatureExtractor(LogMel.SAMPLE_RATE).also { extractor ->
            extractor.push(FloatArray(reference.signal.size) { reference.signal[it] / 32768f })
        }.finish()
        val grid = BeatGridBuilder.build(picked.beats, picked.downbeats, duration, features, OnsetDetector.detect(features))!!
        println("Grid moved onto the attacks against the true beats: ${describeErrors(grid.beats, truth)}, ${"%.2f".format(grid.bpm)} BPM, steady ${grid.steady}")
        assertEquals("tempo", 128.0, grid.bpm, 0.5)
        assertTrue("every beat on the grid within 10 ms", signedErrors(grid.beats, truth).all { abs(it) <= 10.0 })
    }

    @Test
    fun demoSongEndToEnd() {
        val samples = DemoSong.render()
        val audio = MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)
        val started = System.nanoTime()
        val result = SongAnalysis.analyze(audio, model, seed = 42) {}
        val millis = (System.nanoTime() - started) / 1_000_000
        val chart = result.chart
        AnalysisTest.describe("Demo song, ${result.beatSource}, analyzed in $millis ms", chart)
        assertEquals(SongAnalysis.NEURAL, result.beatSource)
        assertEquals("tempo", DemoSong.BPM, chart.bpm, 1.0)
        val truth = (2..60).map { 0.5 + 0.5 * it }
        println("Demo grid against its drums: ${describeErrors(chart.beats.map { it / 1000.0 }.toDoubleArray(), truth)}")
        assertTrue("grid on the drums within 10 ms", signedErrors(chart.beats.map { it / 1000.0 }.toDoubleArray(), truth).all { abs(it) <= 10.0 })
        AnalysisTest.checkPlayable(chart)
    }

    /** For each true beat inside the song, how far (ms, positive: late) the nearest grid beat is. */
    private fun signedErrors(grid: DoubleArray, truth: List<Double>): List<Double> =
        truth.filter { it < grid.last() - 1.0 }.map { beat -> (grid.minByOrNull { abs(it - beat) }!! - beat) * 1000 }

    private fun describeErrors(grid: DoubleArray, truth: List<Double>): String {
        val errors = signedErrors(grid, truth)
        return "mean ${"%+.1f".format(errors.average())} ms, from ${"%+.1f".format(errors.minOrNull() ?: 0.0)} to ${"%+.1f".format(errors.maxOrNull() ?: 0.0)} ms"
    }

    private class Reference(
        val signal: ShortArray,
        val frames: Int,
        val mel: FloatArray,
        val beat: FloatArray,
        val downbeat: FloatArray,
        val trueBeats: List<Double>,
        val beats: List<Double>,
    )

    companion object {
        private val modelFile = File("src/main/assets/beat_this_small0.onnx")
        private var model: BeatThisModel? = null
        private var reference: Reference? = null

        @BeforeClass
        @JvmStatic
        fun load() {
            val directory = BeatModelTest::class.java.getResource("/beat_reference/reference.json")?.let { File(it.toURI()).parentFile }
            if (!modelFile.exists() || directory == null) return
            model = BeatThisModel(modelFile.readBytes(), threads = 2)
            val json = Json.parseToJsonElement(File(directory, "reference.json").readText()).jsonObject
            fun list(name: String) = json.getValue(name).jsonArray.map { it.jsonPrimitive.double }
            reference = Reference(
                signal = readWav(File(directory, "signal.wav")),
                frames = json.getValue("frames").jsonPrimitive.int,
                mel = readFloats(File(directory, "mel.f32")),
                beat = readFloats(File(directory, "beat.f32")),
                downbeat = readFloats(File(directory, "downbeat.f32")),
                trueBeats = list("trueBeats"),
                beats = list("beats"),
            )
        }

        @AfterClass
        @JvmStatic
        fun close() {
            model?.close()
        }

        private fun readFloats(file: File): FloatArray {
            val buffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            return FloatArray(buffer.remaining()).also { buffer.get(it) }
        }

        /** The samples of a 16-bit mono WAV file. */
        private fun readWav(file: File): ShortArray {
            val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            var position = 12
            while (position + 8 <= bytes.limit()) {
                val id = String(ByteArray(4) { bytes.get(position + it) }, Charsets.US_ASCII)
                val size = bytes.getInt(position + 4)
                if (id == "data") {
                    val samples = ShortArray(size / 2)
                    for (i in samples.indices) samples[i] = bytes.getShort(position + 8 + 2 * i)
                    return samples
                }
                position += 8 + size + (size and 1)
            }
            error("No audio in $file")
        }
    }
}
