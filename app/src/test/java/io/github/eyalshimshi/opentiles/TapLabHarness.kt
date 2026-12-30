package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.analysis.BeatGridBuilder
import io.github.eyalshimshi.opentiles.analysis.BeatPicker
import io.github.eyalshimshi.opentiles.analysis.BeatThisModel
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.FeatureExtractor
import io.github.eyalshimshi.opentiles.analysis.LogMel
import io.github.eyalshimshi.opentiles.analysis.OnsetDetector
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * The tap lab's bridge to the real tile maker (tools/tap-lab/README.md): with TAPLAB_DIR set, every
 * `pcm/<name>.pcm` there (16-bit little-endian mono at 22,050 Hz) is analyzed as the phone does,
 * with Beat This! from TAPLAB_MODEL, and `out/<name>.json` gets the grid, the charts and the
 * insight. The model's beats are kept in `beats/<name>.txt` (beats, downbeats and each beat's
 * logit, a line each), so later runs skip the model. Skipped otherwise (CI).
 */
class TapLabHarness {

    @Test
    fun analyzeTheTapLabSongs() {
        val dir = System.getenv("TAPLAB_DIR")?.let(::File)
        assumeTrue("TAPLAB_DIR isn't set", dir != null && dir.isDirectory)
        dir!!
        val only = System.getenv("TAPLAB_ONLY")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
        val out = File(dir, "out").apply { mkdirs() }
        val beatsDir = File(dir, "beats").apply { mkdirs() }
        var model: BeatThisModel? = null
        val json = Json { encodeDefaults = false }
        for (file in File(dir, "pcm").listFiles { f -> f.name.endsWith(".pcm") }.orEmpty().sortedBy { it.name }) {
            val name = file.name.removeSuffix(".pcm")
            if (only != null && name !in only) continue
            val started = System.nanoTime()
            val bytes = file.readBytes()
            val samples = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            val extractor = FeatureExtractor(LogMel.SAMPLE_RATE)
            val chunk = FloatArray(8192)
            var position = 0
            while (position < samples.size) {
                val count = minOf(chunk.size, samples.size - position)
                for (i in 0 until count) chunk[i] = samples[position + i] / 32768f
                extractor.push(chunk, count)
                position += count
            }
            val features = extractor.finish()
            val onsets = OnsetDetector.detect(features)
            val beatsFile = File(beatsDir, "$name.txt")
            // The third line, the model's logit for each beat, came with chart version 11: older
            // files are made again when the model is at hand.
            val cached = if (beatsFile.exists()) beatsFile.readLines() else emptyList()
            val (beats, downbeats, logits) = if (cached.isNotEmpty() && (cached.size >= 3 || System.getenv("TAPLAB_MODEL") == null)) {
                Triple(parse(cached[0]), parse(cached.getOrElse(1) { "" }), cached.getOrNull(2)?.let { parse(it).map(Double::toFloat).toFloatArray() })
            } else {
                val loaded = model ?: BeatThisModel(File(System.getenv("TAPLAB_MODEL")!!).readBytes(), threads = 4).also { model = it }
                val mel = LogMel.compute(samples, samples.size)
                val picked = BeatPicker.pick(loaded.activations(mel, LogMel.frameCount(samples.size)) {})
                beatsFile.writeText(picked.beats.joinToString(" ") + "\n" + picked.downbeats.joinToString(" ") + "\n" + picked.beatLogits.joinToString(" ") + "\n")
                Triple(picked.beats, picked.downbeats, picked.beatLogits)
            }
            val grid = BeatGridBuilder.build(beats, downbeats, features.durationSeconds, features, onsets, logits)!!
            val seed = name.hashCode().toLong()
            val tunings = LevelTunings()
            val chart = ChartGenerator.generate(features, grid, onsets, seed, tunings)
            val insight = ChartGenerator.insight(features, grid, onsets, seed, tunings)
            val result = buildJsonObject {
                put("name", name)
                put("bpm", grid.bpm)
                put("steady", grid.steady)
                put("rawBeats", JsonArray(beats.map { JsonPrimitive(Math.round(it * 1000.0) / 1000.0) }))
                put("rawDownbeats", JsonArray(downbeats.map { JsonPrimitive(Math.round(it * 1000.0) / 1000.0) }))
                put("chart", json.encodeToJsonElement(Chart.serializer(), chart))
                put("drive", insight.drive)
                put("sustain", insight.sustain)
                put(
                    "bars",
                    JsonArray(
                        insight.bars.map { bar ->
                            JsonArray(listOf(JsonPrimitive(bar.startBeat), JsonPrimitive(bar.intensity), JsonPrimitive(bar.loudness), JsonPrimitive(bar.section)))
                        },
                    ),
                )
                put(
                    "sections",
                    JsonArray(
                        insight.sections.map { s ->
                            JsonArray(listOf(JsonPrimitive(s.startBeat), JsonPrimitive(s.endBeat), JsonPrimitive(s.role.name), JsonPrimitive(s.energy)))
                        },
                    ),
                )
                put("reasons", JsonObject(Difficulty.entries.associate { d -> d.name to JsonArray(insight.reasons(d).map { JsonPrimitive(it.name) }) }))
            }
            File(out, "$name.json").writeText(result.toString())
            val clock = BeatClock(chart.beats)
            println("$name: ${"%.1f".format(grid.bpm)} BPM, steady ${grid.steady}, ${chart.beats.size} beats; " +
                Difficulty.entries.joinToString { "$it ${chart.level(it).tiles.size}" } +
                "; ${(System.nanoTime() - started) / 1_000_000} ms")
            println("  ${chart.durationMs} ms long, played from ${chart.playFromMs} to ${chart.playToMs} ms; tiles from " +
                Difficulty.entries.joinToString { d ->
                    val tiles = chart.level(d).tiles
                    "$d ${clock.timeOf(tiles.first().beat).roundToInt()}..${clock.timeOf(tiles.maxOf { it.endBeat }).roundToInt()}"
                })
        }
        model?.close()
    }

    private fun parse(line: String): DoubleArray =
        line.trim().split(' ').filter { it.isNotEmpty() }.map { it.toDouble() }.toDoubleArray()
}
