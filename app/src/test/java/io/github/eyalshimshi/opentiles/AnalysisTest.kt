package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.analysis.BeatTracker
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.Downmixer
import io.github.eyalshimshi.opentiles.analysis.FeatureExtractor
import io.github.eyalshimshi.opentiles.analysis.Features
import io.github.eyalshimshi.opentiles.analysis.Fft
import io.github.eyalshimshi.opentiles.analysis.TempoEstimator
import io.github.eyalshimshi.opentiles.analysis.onsetStrength
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LANES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class AnalysisTest {

    @Test
    fun fftFindsTheFrequencyOfASine() {
        val fft = Fft(1024)
        val frame = FloatArray(1024) { sin(2 * PI * 40 * it / 1024).toFloat() }
        val magnitudes = FloatArray(fft.bins)
        fft.magnitudes(frame, magnitudes)
        assertEquals(40, magnitudes.indices.maxByOrNull { magnitudes[it] })
    }

    @Test
    fun downmixerAveragesChannelsAndHalvesTheRateAcrossChunks() {
        val mixer = Downmixer(channels = 2, factor = 2)
        val output = ArrayList<Float>()
        val collect = { samples: FloatArray, count: Int -> for (i in 0 until count) output.add(samples[i]) }
        // Stereo frames (1000, 3000), (2000, 2000), (4000, 0), (0, 0); the first chunk ends mid-frame.
        mixer.process(shortArrayOf(1000, 3000, 2000), sink = collect)
        mixer.process(shortArrayOf(2000, 4000, 0, 0, 0), sink = collect)
        assertEquals(2, output.size)
        assertEquals(2000f / 32768f, output[0], 1e-6f)
        assertEquals(1000f / 32768f, output[1], 1e-6f)
    }

    @Test
    fun onsetsLandOnTheClicksAndTheBeatIsFound() {
        for (bpm in listOf(96.0, 128.0)) {
            val clicks = ArrayList<Double>()
            var t = 0.5
            while (t < 29.5) {
                clicks.add(t)
                t += 60.0 / bpm
            }
            val features = extract(clickTrack(clicks, 30.0), RATE)
            val onset = onsetStrength(features.flux, features.frameRate)

            // Each click's onset peak, against the click's real time (positive: detected late).
            val errors = clicks.map { click ->
                val center = features.frameAt(click)
                val frame = (center - 5..center + 5).filter { it in onset.indices }.maxByOrNull { onset[it] }!!
                (features.timeOf(frame) - click) * 1000
            }
            val medianError = errors.sorted()[errors.size / 2]
            assertTrue("median onset error $medianError ms at $bpm BPM", abs(medianError) <= 12)

            val tempo = TempoEstimator.estimate(onset, features.frameRate)
            assertEquals("tempo of a $bpm BPM click track", bpm, tempo, bpm * 0.03)
            val beats = BeatTracker.track(onset, features.frameRate, tempo).map { features.timeOf(it) }
            val offsets = beats.map { beat -> clicks.minOf { abs(it - beat) } * 1000 }.sorted()
            assertTrue("median beat offset ${offsets[offsets.size / 2]} ms at $bpm BPM", offsets[offsets.size / 2] <= 20)
            assertTrue("found ${beats.size} beats of ${clicks.size} at $bpm BPM", beats.size >= clicks.size * 0.8)
        }
    }

    @Test
    fun makesPlayableChartsFromTheDemoSong() {
        val features = extract(DemoSong.render(), DemoSong.SAMPLE_RATE)
        val chart = ChartGenerator.generate(features, seed = 42)
        assertEquals("tempo", DemoSong.BPM, chart.bpm, 3.0)
        val sizes = Difficulty.entries.map { chart.notes(it).size }
        assertTrue("tiles per level $sizes", sizes[0] >= 20 && sizes[0] < sizes[1] && sizes[1] <= sizes[2])

        for (difficulty in Difficulty.entries) {
            val notes = chart.notes(difficulty)
            assertTrue("$difficulty is sorted", notes.zipWithNext().all { (a, b) -> a.t <= b.t })
            assertTrue("$difficulty lanes", notes.all { it.lane in 0 until LANES })
            assertTrue("$difficulty uses several lanes", notes.map { it.lane }.toSet().size >= 3)
            for (lane in 0 until LANES) {
                val inLane = notes.filter { it.lane == lane }
                assertTrue("$difficulty reuses lane $lane too soon", inLane.zipWithNext().all { (a, b) -> b.t > a.end })
            }
            assertEquals("$difficulty is deterministic", notes, ChartGenerator.generate(features, seed = 42).notes(difficulty))
        }

        // The demo's drums play every beat from 0.5 s, so Easy tiles must land on them.
        val offsets = chart.easy.map { note ->
            val beat = ((note.t - 500) / 500.0).roundToInt()
            note.t - (500 + beat * 500)
        }
        val onBeat = offsets.count { abs(it) <= 30 }
        val median = offsets.sorted()[offsets.size / 2]
        assertTrue("Easy tiles on the beat: $onBeat of ${offsets.size}, median offset $median ms", onBeat >= offsets.size * 0.9)
    }

    @Test
    fun lanesFollowTheMelody() {
        val features = extract(DemoSong.render(), DemoSong.SAMPLE_RATE)
        val notes = ChartGenerator.generate(features, seed = 7).normal
        // Melody notes that don't start together with a kick drum (beats 1 and 3 of each bar).
        val pairs = DemoSong.melodyStarts().mapNotNull { (start, pitch) ->
            val beatInBar = ((start - 0.5) / 0.5).roundToInt().mod(4)
            val onKick = abs((start - 0.5) / 0.5 - ((start - 0.5) / 0.5).roundToInt()) < 0.01 && beatInBar % 2 == 0
            val note = notes.firstOrNull { abs(it.t - start * 1000) <= 40 }
            if (onKick || note == null) null else pitch.toDouble() to note.lane.toDouble()
        }
        val correlation = correlation(pairs)
        assertTrue("pitch-to-lane correlation $correlation over ${pairs.size} melody notes", pairs.size >= 10 && correlation > 0.2)
    }

    private fun correlation(pairs: List<Pair<Double, Double>>): Double {
        if (pairs.size < 2) return 0.0
        val meanX = pairs.sumOf { it.first } / pairs.size
        val meanY = pairs.sumOf { it.second } / pairs.size
        var xy = 0.0
        var xx = 0.0
        var yy = 0.0
        for ((x, y) in pairs) {
            xy += (x - meanX) * (y - meanY)
            xx += (x - meanX) * (x - meanX)
            yy += (y - meanY) * (y - meanY)
        }
        return if (xx == 0.0 || yy == 0.0) 0.0 else xy / sqrt(xx * yy)
    }

    /** Short noise bursts at [clicks] seconds, like a drum machine's hi-hat. */
    private fun clickTrack(clicks: List<Double>, seconds: Double): FloatArray {
        val samples = FloatArray((RATE * seconds).toInt())
        val random = Random(1)
        for (click in clicks) {
            val start = (click * RATE).roundToInt()
            for (i in 0 until (0.03 * RATE).toInt()) {
                if (start + i >= samples.size) break
                samples[start + i] += ((random.nextFloat() * 2 - 1) * 0.8 * exp(-i / (0.005 * RATE))).toFloat()
            }
        }
        return samples
    }

    /** Runs the extractor in uneven chunks, as decoders deliver audio. */
    private fun extract(samples: FloatArray, rate: Int): Features {
        val extractor = FeatureExtractor(rate)
        var offset = 0
        while (offset < samples.size) {
            val count = min(1531, samples.size - offset)
            extractor.push(samples.copyOfRange(offset, offset + count))
            offset += count
        }
        return extractor.finish()
    }

    private companion object {
        const val RATE = 22050
    }
}
