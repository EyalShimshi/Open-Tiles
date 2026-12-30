package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.analysis.BeatActivations
import io.github.eyalshimshi.opentiles.analysis.BeatGridBuilder
import io.github.eyalshimshi.opentiles.analysis.BeatPicker
import io.github.eyalshimshi.opentiles.analysis.BeatThisModel
import io.github.eyalshimshi.opentiles.analysis.BeatTracker
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.ChartTuning
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.Downmixer
import io.github.eyalshimshi.opentiles.analysis.FeatureExtractor
import io.github.eyalshimshi.opentiles.analysis.Features
import io.github.eyalshimshi.opentiles.analysis.Fft
import io.github.eyalshimshi.opentiles.analysis.LogMel
import io.github.eyalshimshi.opentiles.analysis.MonoAudio
import io.github.eyalshimshi.opentiles.analysis.OnsetDetector
import io.github.eyalshimshi.opentiles.analysis.Resampler
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import io.github.eyalshimshi.opentiles.analysis.SongSounds
import io.github.eyalshimshi.opentiles.analysis.SongSoundsFile
import io.github.eyalshimshi.opentiles.analysis.TempoEstimator
import io.github.eyalshimshi.opentiles.analysis.onsetStrength
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.audio.PlaybackGain
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.ScrollMap
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.rate
import io.github.eyalshimshi.opentiles.analysis.Section
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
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
    fun resamplerKeepsTheMusicAndDropsWhatCantFit() {
        for (rate in listOf(44_100, 48_000)) {
            val kept = resample(sine(1000.0, rate, 2.0), rate)
            assertEquals("length from $rate Hz", 2.0 * LogMel.SAMPLE_RATE, kept.size.toDouble(), 2.0)
            val middle = kept.copyOfRange(2000, kept.size - 2000)
            assertEquals("a 1 kHz tone keeps its level from $rate Hz", 0.5 / sqrt(2.0), rms(middle), 0.005)
            val crossings = (1 until middle.size).count { middle[it - 1] < 0 && middle[it] >= 0 }
            assertEquals("and its pitch", 1000.0 * middle.size / LogMel.SAMPLE_RATE, crossings.toDouble(), 2.0)
            val dropped = resample(sine(15_000.0, rate, 2.0), rate)
            val leak = rms(dropped.copyOfRange(2000, dropped.size - 2000))
            assertTrue("a 15 kHz tone can't fold back into the audio from $rate Hz: $leak", leak < 1e-3)
        }
    }

    @Test
    fun logMelMatchesItsShapeAndPutsAToneInOneBand() {
        val samples = sine(1000.0, LogMel.SAMPLE_RATE, 1.0).map { (it * 32767).roundToInt().toShort() }.toShortArray()
        val mel = LogMel.compute(samples, samples.size)
        val frames = LogMel.frameCount(samples.size)
        assertEquals(1 + samples.size / LogMel.HOP, frames)
        assertEquals(frames * LogMel.BANDS, mel.size)
        val middle = frames / 2
        val loudest = (0 until LogMel.BANDS).maxByOrNull { mel[middle * LogMel.BANDS + it] }!!
        // Slaney mel: 1 kHz is mel 15; the bands span mel 0.45 to 49.85 in 129 steps.
        assertEquals("band of 1 kHz", ((15.0 - 0.45) / ((49.85 - 0.45) / 129) - 1).roundToInt().toDouble(), loudest.toDouble(), 1.0)
        val silence = LogMel.compute(ShortArray(4410), 4410)
        assertTrue("silence is zero", silence.all { it == 0f })
    }

    @Test
    fun modelWindowsAreCutLikeTheReference() {
        assertEquals(listOf(-6), BeatThisModel.windowStarts(1000))
        assertEquals(listOf(-6, -4), BeatThisModel.windowStarts(1490))
        assertEquals(listOf(-6, 506), BeatThisModel.windowStarts(2000))
        assertEquals(listOf(-6, 1482, 2506), BeatThisModel.windowStarts(4000))
    }

    @Test
    fun beatPickerFindsPeaksBetweenFrames() {
        val logits = FloatArray(200) { -5f }
        for (center in listOf(20.3, 70.0, 140.7)) {
            for (t in logits.indices) {
                val x = (t - center) / 1.5
                logits[t] = maxOf(logits[t], (8 * exp(-0.5 * x * x) - 4).toFloat())
            }
        }
        val picked = BeatPicker.pick(BeatActivations(logits, FloatArray(200) { -5f }))
        assertEquals(3, picked.beats.size)
        for ((found, center) in picked.beats.zip(listOf(20.3, 70.0, 140.7))) {
            assertEquals("peak at frame $center", center / LogMel.FRAMES_PER_SECOND, found, 0.25 / LogMel.FRAMES_PER_SECOND)
        }
    }

    @Test
    fun beatGridIsEvenForASteadySongAndBendsWithAChangingTempo() {
        val random = Random(5)
        val period = 0.47
        val truth = DoubleArray(80) { 0.5 + it * period }
        val detected = ArrayList<Double>()
        for ((i, beat) in truth.withIndex()) {
            if (i == 20) continue // a beat the tracker skipped
            detected.add(beat + (random.nextDouble() - 0.5) * 0.016)
            if (i == 30) detected.add(beat + 0.03) // and one it found twice
        }
        val downbeats = truth.filterIndexed { i, _ -> i % 4 == 2 }.toDoubleArray()
        val grid = BeatGridBuilder.build(detected.toDoubleArray(), downbeats, 40.0, null)!!
        assertTrue("a steady song gets an even grid", grid.steady)
        assertEquals(60 / period, grid.bpm, 0.2)
        for (beat in truth) {
            val nearest = grid.beats.minOf { abs(it - beat) }
            assertTrue("grid beat near $beat is ${nearest * 1000} ms off", nearest < 0.004)
        }
        assertTrue("covers the start", grid.beats.first() < period)
        assertTrue("covers the end", grid.beats.last() > 40.0 - period)
        val second = grid.beats.indexOfFirst { abs(it - truth[2]) < 0.01 }
        assertTrue("bars start on the downbeats", grid.isDownbeat(second))
        assertEquals(4, grid.beatsPerBar)

        val slowing = ArrayList<Double>()
        var time = 0.5
        for (i in 0 until 70) {
            slowing.add(time)
            time += 0.5 + 0.2 * i / 70
        }
        val bent = BeatGridBuilder.build(slowing.toDoubleArray(), DoubleArray(0), time + 1, null)!!
        assertFalse("a ritardando isn't steady", bent.steady)
        for (beat in slowing) assertTrue("follows the ritardando at $beat", bent.beats.minOf { abs(it - beat) } < 0.015)

        val waltz = BeatGridBuilder.build(truth, truth.filterIndexed { i, _ -> i % 3 == 0 }.toDoubleArray(), 40.0, null)!!
        assertEquals("downbeats every third beat make a waltz", 3, waltz.beatsPerBar)
    }

    @Test
    fun onsetsAndTheSimpleTrackerFindClicks() {
        for (bpm in listOf(96.0, 128.0)) {
            val clicks = ArrayList<Double>()
            var t = 0.5
            while (t < 29.5) {
                clicks.add(t)
                t += 60.0 / bpm
            }
            val features = extract(clickTrack(clicks, 30.0), LogMel.SAMPLE_RATE)
            val onsets = OnsetDetector.detect(features)
            val errors = clicks.mapNotNull { click -> onsets.minByOrNull { abs(it.time - click) }?.let { (it.time - click) * 1000 } }
            val median = errors.sorted()[errors.size / 2]
            println("Onsets at $bpm BPM: ${onsets.size} for ${clicks.size} clicks, median error ${"%.1f".format(median)} ms")
            assertTrue("median onset error $median ms at $bpm BPM", abs(median) <= 12)
            assertTrue("one onset per click", onsets.size in clicks.size - 2..clicks.size + 2)

            val strength = onsetStrength(features.flux, features.frameRate)
            val tempo = TempoEstimator.estimate(strength, features.frameRate)
            assertEquals("tempo of a $bpm BPM click track", bpm, tempo, bpm * 0.03)
            val beats = BeatTracker.track(strength, features.frameRate, tempo).map { features.timeOf(it) }
            assertTrue("found ${beats.size} beats of ${clicks.size} at $bpm BPM", beats.size >= clicks.size * 0.8)
        }
    }

    @Test
    fun demoSongChartsArePlayable() {
        val audio = demoAudio()
        val result = SongAnalysis.analyze(audio, tracker = null, seed = 42) {}
        val chart = result.chart
        describe("Demo song, built-in tracker", chart)
        assertEquals("tempo", DemoSong.BPM, chart.bpm, 2.0)
        // The demo's drums play every beat from 0.5 s.
        val offsets = chart.beats.filter { it in 600..28_000 }.map { beat -> (beat - 500) - Math.round((beat - 500) / 500.0) * 500.0 }
        println("Demo grid by the built-in tracker against its drums: mean ${"%+.1f".format(offsets.average())} ms, from ${offsets.minOrNull()} to ${offsets.maxOrNull()} ms")
        assertTrue("grid on the drums: offsets $offsets", offsets.all { abs(it) <= 15 })
        checkPlayable(chart)
        val again = SongAnalysis.analyze(audio, tracker = null, seed = 42) {}.chart
        assertEquals("the same song and seed give the same charts", chart, again)
        val sizes = Difficulty.entries.map { chart.level(it).tiles.size }
        assertTrue("tiles per level $sizes", sizes[0] >= 16 && sizes[0] < sizes[2])
    }

    @Test
    fun lanesFollowTheMelody() {
        val chart = SongAnalysis.analyze(demoAudio(), tracker = null, seed = 7) {}.chart
        val clock = BeatClock(chart.beats)
        val tiles = chart.normal.tiles
        // Melody notes that don't start together with a kick drum (beats 1 and 3 of each bar).
        val pairs = DemoSong.melodyStarts().mapNotNull { (start, pitch) ->
            val beatInBar = ((start - 0.5) / 0.5).roundToInt().mod(4)
            val onKick = abs((start - 0.5) / 0.5 - ((start - 0.5) / 0.5).roundToInt()) < 0.01 && beatInBar % 2 == 0
            val tile = tiles.firstOrNull { abs(clock.timeOf(it.beat) - start * 1000) <= 40 }
            if (onKick || tile == null) null else pitch.toDouble() to tile.lane.toDouble()
        }
        val correlation = correlation(pairs)
        println("Pitch-to-lane correlation ${"%.2f".format(correlation)} over ${pairs.size} melody notes")
        assertTrue("pitch-to-lane correlation $correlation over ${pairs.size} melody notes", pairs.size >= 8 && correlation > 0.1)
    }

    @Test
    fun keptSoundsReadBackTheSameAndRemakeTheSameCharts() {
        val result = SongAnalysis.analyze(demoAudio(), tracker = null, seed = 3) {}
        val sounds = result.sounds
        val bytes = ByteArrayOutputStream().also { SongSoundsFile.write(sounds, it) }.toByteArray()
        val read = SongSoundsFile.read(ByteArrayInputStream(bytes))
        assertNotNull(read)
        read!!
        assertArrayEquals(sounds.features.flux, read.features.flux, 0f)
        assertArrayEquals(sounds.features.newPitch, read.features.newPitch, 0f)
        assertArrayEquals(sounds.grid.beats, read.grid.beats, 0.0)
        assertEquals(sounds.onsets.size, read.onsets.size)
        assertEquals(sounds.loudnessDb, read.loudnessDb, 0.0)
        assertEquals(sounds.beatSource, read.beatSource)
        assertEquals("the same charts from what was kept", result.chart, ChartGenerator.generate(read.features, read.grid, read.onsets, 3L))
        assertNull("another format reads as nothing", SongSoundsFile.read(ByteArrayInputStream(ByteArray(64))))
        println(
            "Kept sounds of the demo song: ${bytes.size / 1024} KB, loudness ${"%.1f".format(sounds.loudnessDb)} dB, " +
                "peak ${"%.1f".format(sounds.peakDb)} dB, ${sounds.notes().size} melody notes",
        )
    }

    @Test
    fun loudnessIgnoresSilenceAndEvenVolumeMeetsInTheMiddle() {
        // A sine at half of full scale (RMS -9 dB), every other frame silent: the silence doesn't count.
        val energy = FloatArray(1000) { if (it % 2 == 0) (0.5 / sqrt(2.0)).toFloat() else 0f }
        assertEquals(-9.03, SongSounds.loudnessDb(energy), 0.01)
        fun gainDb(loudness: Double, peak: Double) = 20 * log10(PlaybackGain.linear(loudness, peak, true, 100).toDouble())
        assertEquals("a loud master is turned down to the target", -6.0, gainDb(-8.0, -0.1), 0.01)
        assertEquals("a quiet song is raised, but never past its peak", 4.5, gainDb(-22.0, -6.0), 0.01)
        assertEquals("even volume off: only the game's volume", 0.5f, PlaybackGain.linear(-8.0, -0.1, false, 50), 1e-6f)
        assertEquals("not analyzed yet: as recorded", 1f, PlaybackGain.linear(null, null, true, 100), 1e-6f)
    }

    @Test
    fun tileLabSettingsDoWhatTheySay() {
        val sounds = SongAnalysis.analyze(demoAudio(), tracker = null, seed = 5) {}.sounds
        fun chart(tuning: ChartTuning) = ChartGenerator.generate(sounds.features, sounds.grid, sounds.onsets, 5L, tuning)
        val usual = chart(ChartTuning())
        val sparse = chart(ChartTuning(density = 0.5))
        val plain = chart(ChartTuning(holds = 0.0, doubles = 0.0))
        val free = chart(ChartTuning(alternate = false, laneMelody = 0.0, jumps = 2.0, variety = 0.0))
        for (difficulty in Difficulty.entries) {
            assertTrue("$difficulty: fewer tiles at half density", sparse.level(difficulty).tiles.size < usual.level(difficulty).tiles.size)
            assertTrue("$difficulty: no long tiles", plain.level(difficulty).tiles.none { it.isHold })
            assertTrue("$difficulty: no doubles", plain.level(difficulty).tiles.groupBy { it.beat }.values.all { it.size == 1 })
        }
        checkPlayable(sparse)
        checkPlayable(plain)
        checkPlayable(free)
        describe("Demo song at half density", sparse)

        // Each level has its own tuning (GitHub #9): Normal without long tiles leaves the others as they were.
        val normalPlain = ChartGenerator.generate(sounds.features, sounds.grid, sounds.onsets, 5L, LevelTunings().with(Difficulty.NORMAL, ChartTuning(holds = 0.0)))
        assertTrue("Normal usually has long tiles", usual.normal.tiles.any { it.isHold })
        assertTrue("Normal alone loses them", normalPlain.normal.tiles.none { it.isHold })
        for (difficulty in Difficulty.entries.filter { it != Difficulty.NORMAL }) {
            assertEquals("$difficulty as usual", usual.level(difficulty), normalPlain.level(difficulty))
        }

        // Max speed (GitHub #8): at most so many rows in any two seconds, on every level.
        val capped = chart(ChartTuning(maxSpeed = 2.0))
        val clock = BeatClock(capped.beats)
        for (difficulty in Difficulty.entries) {
            val times = capped.level(difficulty).tiles.map { it.beat }.distinct().map { clock.timeOf(it) }
            val busiest = times.maxOf { start -> times.count { it >= start && it < start + 2000.0 } }
            assertTrue("$difficulty: at most 2 tiles a second in any 2 s ($busiest)", busiest <= 4)
        }
        checkPlayable(capped)
    }

    @Test
    fun hardestStaysBusyOnASparseSong() {
        // A click every 1.2 s over a quiet pad: little to make tiles from. Hard follows the song, as
        // a player taps it; Hardest stays busy however sparse the song (#4).
        val rate = LogMel.SAMPLE_RATE
        val clicks = clickTrack((0 until 24).map { 0.6 + it * 1.2 }, 30.0)
        val samples = FloatArray(clicks.size) { clicks[it] + (0.05 * sin(2 * PI * 220.0 * it / rate)).toFloat() }
        val audio = MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)
        val chart = SongAnalysis.analyze(audio, tracker = null, seed = 9) {}.chart
        describe("Sparse song", chart)
        val clock = BeatClock(chart.beats)
        fun perSecond(difficulty: Difficulty): Double = chart.level(difficulty).tiles.count { clock.timeOf(it.beat) in 5000.0..25000.0 } / 20.0
        println("Sparse song, tiles per second from 5 to 25 s: " + Difficulty.entries.joinToString { "$it ${"%.2f".format(perSecond(it))}" })
        assertTrue("Hardest stays busy", perSecond(Difficulty.HARDEST) >= 2.5)
        assertTrue("Hardest is busier than Hard", perSecond(Difficulty.HARDEST) > perSecond(Difficulty.HARD))
        assertTrue("Easy is the least busy", perSecond(Difficulty.EASY) <= perSecond(Difficulty.HARD))
        checkPlayable(chart)
    }

    @Test
    fun quietPassagesStaySparse() {
        // Soft clicks over a soft pad for 16 s, then loud ones: a player taps the quiet part sparsely
        // and fills the loud one (SPEC-04 §13), and so does Normal (round 6: what Hard was).
        val rate = LogMel.SAMPLE_RATE
        val clicks = clickTrack((0 until 128).map { 0.5 + it * 0.25 }, 34.0)
        val samples = FloatArray(clicks.size) {
            val quiet = it < 16.4 * rate
            val pad = (if (quiet) 0.006 else 0.1) * sin(2 * PI * 220.0 * it / rate)
            (if (quiet) 0.06f else 1f) * clicks[it] + pad.toFloat()
        }
        val audio = MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)
        val chart = SongAnalysis.analyze(audio, tracker = null, seed = 11) {}.chart
        describe("Soft, then loud clicks", chart)
        val clock = BeatClock(chart.beats)
        fun rows(difficulty: Difficulty, from: Double, to: Double): Int =
            chart.level(difficulty).tiles.map { it.beat }.distinct().count { clock.timeOf(it) in from..to }
        for (difficulty in Difficulty.entries) {
            println("Soft, then loud clicks, $difficulty: ${rows(difficulty, 2000.0, 15000.0)} rows in the soft part, ${rows(difficulty, 19000.0, 32000.0)} in the loud part")
        }
        val quiet = rows(Difficulty.NORMAL, 2000.0, 15000.0)
        val loud = rows(Difficulty.NORMAL, 19000.0, 32000.0)
        assertTrue("Normal: the soft part still has tiles ($quiet rows)", quiet >= 4)
        assertTrue("Normal: the loud part ($loud rows) is at least twice as busy as the soft one ($quiet)", loud >= 2 * quiet)
        // Hard and Hardest keep a floor of tiles a second, but the loud part is still the busier.
        for (difficulty in listOf(Difficulty.HARD, Difficulty.HARDEST)) {
            assertTrue("$difficulty: the loud part is busier", rows(difficulty, 19000.0, 32000.0) > rows(difficulty, 2000.0, 15000.0))
        }
        checkPlayable(chart)
    }

    @Test
    fun theGridKeepsOneTempoWhenTheTrackerDoublesIt() {
        // The tracker followed double time for the first 10 s (an intro), then the song's 120 BPM.
        val raw = (0 until 40).map { 0.3 + it * 0.25 } + (0 until 80).map { 10.3 + it * 0.5 }
        val grid = BeatGridBuilder.build(raw.toDoubleArray(), DoubleArray(0), 52.0, null)!!
        val gaps = grid.beats.toList().zipWithNext { a, b -> b - a }
        println("Grid after a double-time intro: ${grid.beats.size} beats, steady ${grid.steady}, gaps ${"%.3f".format(gaps.min())} to ${"%.3f".format(gaps.max())} s")
        assertTrue("one steady grid", grid.steady)
        assertTrue("every beat half a second: $gaps", gaps.all { abs(it - 0.5) < 0.002 })
        assertEquals("the intro's beats are on it", 0.3, grid.timeOf(grid.positionAt(0.3)), 1e-6)
    }

    @Test
    fun levelsAreEquallyHardOnEverySong() {
        // A busy song (eighth-note clicks with accents) and the demo: Hard is about as busy on both.
        val rate8 = LogMel.SAMPLE_RATE
        val busy = clickTrack((0 until 240).map { 0.5 + it * 0.25 }, 62.0)
        val loudness = FloatArray(busy.size) { (0.05 * sin(2 * PI * 110.0 * it / rate8)).toFloat() }
        val busyAudio = MonoAudio(ShortArray(busy.size) { ((busy[it] + loudness[it]) * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, busy.size)
        val charts = listOf(
            "busy clicks" to SongAnalysis.analyze(busyAudio, tracker = null, seed = 21) {}.chart,
            "demo song" to SongAnalysis.analyze(demoAudio(), tracker = null, seed = 22) {}.chart,
        )
        val efforts = charts.map { (name, chart) ->
            val levels = Difficulty.entries.map { rate(chart.level(it), chart.beats) }
            println("Effort per second, $name: " + Difficulty.entries.zip(levels).joinToString { (d, r) -> "$d ${"%.2f".format(r.notesPerSecond)} (peak ${"%.2f".format(r.peakPerSecond)}, ${r.stars} stars)" })
            checkPlayable(chart)
            levels.map { it.notesPerSecond }
        }
        for (level in Difficulty.entries.indices) {
            val (a, b) = efforts[0][level] to efforts[1][level]
            assertTrue("${Difficulty.entries[level]}: $a and $b per second are close", abs(a - b) <= 0.3 * max(a, b))
        }
        assertTrue("levels get harder", efforts.all { it.zipWithNext().all { (a, b) -> b > a } })
    }

    @Test
    fun fastSongsGetShortRunsAndNoCrowdedStretches() {
        // Sixteenth-note clicks at 170 BPM: as busy as music gets.
        val clicks = clickTrack((0 until 360).map { 0.5 + it * 60.0 / 170 / 4 }, 34.0)
        val audio = MonoAudio(ShortArray(clicks.size) { ((clicks[it] + 0.05 * sin(2 * PI * 110.0 * it / LogMel.SAMPLE_RATE)) * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, clicks.size)
        val chart = SongAnalysis.analyze(audio, tracker = null, seed = 23) {}.chart
        describe("Sixteenths at 170 BPM", chart)
        val clock = BeatClock(chart.beats)
        for (difficulty in Difficulty.entries) {
            val level = chart.level(difficulty)
            val rowMs = level.tileBeats * clock.medianBeatMs
            val rows = level.tiles.map { it.beat }.distinct().sorted()
            var longest = 1
            var run = 1
            for ((a, b) in rows.zipWithNext()) {
                run = if (b - a <= level.tileBeats + 1e-6) run + 1 else 1
                longest = maxOf(longest, run)
            }
            val rating = rate(level, chart.beats)
            println("Sixteenths at 170 BPM, $difficulty: rows of ${"%.0f".format(rowMs)} ms, longest run $longest, peak ${"%.2f".format(rating.peakPerSecond)} per second")
            // Each level's limits (SPEC-04 §7.7): longest runs at 215 ms rows, and the busiest four seconds.
            val runs = doubleArrayOf(3.0, 6.0, 12.0, 28.0)[difficulty.ordinal]
            val peak = doubleArrayOf(2.0, 4.2, 5.4, 6.8)[difficulty.ordinal]
            assertTrue("$difficulty rows of $rowMs ms aren't too fast", rowMs >= 115)
            assertTrue("$difficulty: a run of $longest back-to-back rows at $rowMs ms is short", longest <= maxOf(3.0, runs * (rowMs / 215) * (rowMs / 215)).roundToInt() + 1)
            assertTrue("$difficulty: the busiest stretch (${rating.peakPerSecond} per second) stays playable", rating.peakPerSecond <= peak + 0.6)
        }
        checkPlayable(chart)
    }

    @Test
    fun aDropAfterABuildUpIsFound() {
        // 8 calm bars, 4 bars rising (clicks getting denser and louder), then 12 loud bars with a kick.
        val rate8 = LogMel.SAMPLE_RATE
        val clicks = ArrayList<Double>()
        val gains = HashMap<Double, Float>()
        for (beat in 0 until 32) clicks.add(0.5 + beat * 0.5).also { gains[clicks.last()] = 0.15f }
        for (bar in 0 until 4) for (sixteenth in 0 until 16 step (if (bar < 2) 4 else 2)) {
            val time = 16.5 + bar * 2.0 + sixteenth * 0.125
            clicks.add(time)
            gains[time] = 0.25f + 0.15f * bar
        }
        for (eighth in 0 until 96) clicks.add(24.5 + eighth * 0.25).also { gains[clicks.last()] = 1f }
        val samples = FloatArray((50.0 * rate8).toInt())
        val noise = Random(5)
        for (click in clicks) {
            val start = (click * rate8).roundToInt()
            for (i in 0 until (0.03 * rate8).toInt()) {
                if (start + i >= samples.size) break
                samples[start + i] += ((noise.nextFloat() * 2 - 1) * 0.8f * gains.getValue(click) * exp(-i / (0.005 * rate8))).toFloat()
            }
        }
        for (i in samples.indices) {
            val time = i.toDouble() / rate8
            // A soft pad all along, louder in the drop, as real music never falls silent.
            samples[i] += ((if (time < 24.5) 0.02 else 0.08) * sin(2 * PI * 220.0 * time)).toFloat()
            if (time >= 24.5 && ((time - 24.5) % 0.5) < 0.08) samples[i] += (0.5 * sin(2 * PI * 55.0 * time) * exp(-((time - 24.5) % 0.5) / 0.03)).toFloat()
        }
        val audio = MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)
        val result = SongAnalysis.analyze(audio, tracker = null, seed = 24) {}
        val sounds = result.sounds
        val insight = ChartGenerator.insight(sounds.features, sounds.grid, sounds.onsets, 24)
        val clock = BeatClock(result.chart.beats)
        val parts = insight.sections.joinToString { "${"%.1f".format(clock.timeOf(it.startBeat) / 1000)} s ${it.role}" }
        println("Calm, build-up, drop: parts $parts")
        val loud = insight.sections.firstOrNull { it.role == Section.Role.DROP || it.role == Section.Role.CLIMAX }
        assertNotNull("a drop or a climax in $parts", loud)
        assertEquals("it starts with the loud bars, give or take two bars ($parts)", 24.5, clock.timeOf(loud!!.startBeat) / 1000, 4.0)
        val index = insight.sections.indexOf(loud)
        assertTrue("a build-up leads into it ($parts)", index > 0 && insight.sections[index - 1].role == Section.Role.BUILD_UP)
        fun rows(from: Double, to: Double) = result.chart.normal.tiles.map { it.beat }.distinct().count { clock.timeOf(it) / 1000 in from..to }
        println("Calm, build-up, drop: Normal has ${rows(2.0, 15.5)} rows in the calm part, ${rows(24.5, 48.0)} in the drop")
        assertTrue("the drop is busier than the calm part", rows(24.5, 48.0) > 1.5 * rows(2.0, 15.5) * (23.5 / 13.5))

        // The board speeds up into the drop (§7.11), within ± 20%.
        val speeds = result.chart.normal.speeds
        val scroll = ScrollMap(speeds, clock, 2.0)
        println("Calm, build-up, drop: speed ${"%.3f".format(scroll.factorAt(8000.0))} in the calm part, ${"%.3f".format(scroll.factorAt(36000.0))} in the drop; points $speeds")
        assertTrue("a speed profile", speeds.isNotEmpty())
        assertTrue("faster in the drop than in the calm part", scroll.factorAt(36000.0) > scroll.factorAt(8000.0))
        assertTrue("within ± 20%", speeds.all { it.factor in 0.8..1.2 })
        checkPlayable(result.chart)
    }

    private fun demoAudio(): MonoAudio {
        val samples = DemoSong.render()
        return MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)
    }

    private fun resample(input: FloatArray, rate: Int): FloatArray {
        val resampler = Resampler(rate, LogMel.SAMPLE_RATE)
        val out = ArrayList<Float>()
        val collect = { values: FloatArray, count: Int -> for (i in 0 until count) out.add(values[i]) }
        var offset = 0
        while (offset < input.size) {
            val count = min(1777, input.size - offset)
            resampler.push(input.copyOfRange(offset, offset + count), count, collect)
            offset += count
        }
        resampler.finish(collect)
        return out.toFloatArray()
    }

    private fun sine(hz: Double, rate: Int, seconds: Double) = FloatArray((rate * seconds).toInt()) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun rms(values: FloatArray): Double = sqrt(values.sumOf { it.toDouble() * it } / values.size)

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
        val rate = LogMel.SAMPLE_RATE
        val samples = FloatArray((rate * seconds).toInt())
        val random = Random(1)
        for (click in clicks) {
            val start = (click * rate).roundToInt()
            for (i in 0 until (0.03 * rate).toInt()) {
                if (start + i >= samples.size) break
                samples[start + i] += ((random.nextFloat() * 2 - 1) * 0.8 * exp(-i / (0.005 * rate))).toFloat()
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

    companion object {
        /** Checks the rules every chart must keep, whatever the song. */
        fun checkPlayable(chart: Chart) {
            assertTrue("beats increase", chart.beats.zipWithNext().all { (a, b) -> b > a })
            assertTrue("the play span ${chart.playFromMs} to ${chart.playToMs} is within the song", chart.playFromMs in 0 until chart.playToMs && chart.playToMs <= chart.durationMs)
            val clock = BeatClock(chart.beats)
            for (difficulty in Difficulty.entries) {
                val level = chart.level(difficulty)
                val tiles = level.tiles
                val unit = level.tileBeats
                assertTrue("$difficulty has tiles", tiles.isNotEmpty())
                for (tile in tiles) {
                    assertTrue("$difficulty: the tile at ${clock.timeOf(tile.beat)} ms starts in the play span", clock.timeOf(tile.beat) >= chart.playFromMs)
                    assertTrue("$difficulty: the tile at ${clock.timeOf(tile.beat)} ms ends in the play span (${chart.playToMs} ms)", clock.timeOf(tile.endBeat) <= chart.playToMs)
                }
                assertTrue("$difficulty lanes", tiles.all { it.lane in 0 until LANES })
                assertTrue("$difficulty is sorted", tiles.zipWithNext().all { (a, b) -> a.beat < b.beat || (a.beat == b.beat && a.lane < b.lane) })
                val rows = tiles.groupBy { it.beat }.toSortedMap().values.toList()
                for (row in rows) {
                    assertTrue("$difficulty rows hold one tile or a double", row.size <= 2)
                    if (row.size == 2) assertEquals("$difficulty doubles are two lanes apart", 2, abs(row[0].lane - row[1].lane))
                }
                for ((previous, next) in rows.zipWithNext()) {
                    val end = previous.maxOf { it.beat + maxOf(unit, it.hold) }
                    assertTrue("$difficulty tiles never overlap: ${previous.first().beat} to ${next.first().beat}", next.first().beat >= end - 1e-6)
                    if (next.first().beat - end < 0.5 * unit) {
                        val lanes = previous.map { it.lane }
                        assertTrue("$difficulty never repeats a lane in the next row", next.none { it.lane in lanes })
                    }
                }
                for (tile in tiles.filter { it.isHold }) assertTrue("$difficulty holds last two rows or more", tile.hold >= 2 * unit - 1e-6)
                for (slide in tiles.filter { it.slide }) {
                    val row = tiles.filter { abs(it.beat - slide.beat) < 1e-6 }
                    assertEquals("$difficulty: a slide is alone in its row", 1, row.size)
                    val from = tiles.firstOrNull { it.isHold && abs(it.endBeat - slide.beat) < 1e-6 }
                    assertNotNull("$difficulty: a slide at ${slide.beat} starts where a long tile ends", from)
                    assertEquals("$difficulty: a slide goes to the lane paired with its long tile's (0-1, 2-3)", from!!.lane xor 1, slide.lane)
                }
                if (difficulty == Difficulty.EASY) assertTrue("Easy has no slides", tiles.none { it.slide })
            }
        }

        fun describe(name: String, chart: Chart) {
            val parts = Difficulty.entries.joinToString("; ") { difficulty ->
                val level = chart.level(difficulty)
                val tiles = level.tiles
                val doubles = tiles.groupBy { it.beat }.count { it.value.size == 2 }
                "$difficulty ${tiles.size} tiles, rows of ${"%.3f".format(level.tileBeats)} beat, ${tiles.count { it.isHold }} holds, $doubles doubles"
            }
            println("$name: ${chart.bpm} BPM, ${chart.beats.size} beats, ${chart.beatsPerBar}/bar; $parts")
        }
    }
}
