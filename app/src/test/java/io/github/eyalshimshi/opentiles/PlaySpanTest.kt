package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.analysis.BeatActivations
import io.github.eyalshimshi.opentiles.analysis.BeatTracking
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.LogMel
import io.github.eyalshimshi.opentiles.analysis.MonoAudio
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import io.github.eyalshimshi.opentiles.analysis.SongSoundsFile
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The play span (chart version 11): silence, sound fading below hearing, and talk or noise at a
 * song's edges are left out, and no tile lies outside it.
 */
class PlaySpanTest {

    @Test
    fun silenceAroundTheMusicIsLeftOut() {
        // 5 s of silence, 30 s of music, 6 s of silence.
        val beats = beatsFrom(5.0, 60)
        val samples = FloatArray(seconds(41.0))
        addMusic(samples, beats)
        val chart = SongAnalysis.analyze(audio(samples), tracker = null, seed = 31) {}.chart
        val (first, last) = tileTimes(chart)
        println("Silence, music, silence: play ${chart.playFromMs} to ${chart.playToMs} ms of ${chart.durationMs}; tiles start from $first to $last ms")
        assertEquals("starts shortly before the music", 4250.0, chart.playFromMs.toDouble(), 150.0)
        assertTrue("ends after the last note's sound (${chart.playToMs})", chart.playToMs in 35_000..37_000)
        assertTrue("first tile on the music ($first)", first >= 4900)
        assertTrue("last tile on the music, its last hi-hat ($last)", last <= (beats.last() + BEAT / 2) * 1000 + 80)
        AnalysisTest.checkPlayable(chart)
    }

    @Test
    fun noTilesInAFadingTail() {
        // The music stops on a chord that rings on and fades for 8 s: still clearly heard at
        // first, so earlier versions filled its bars with tiles.
        val beats = beatsFrom(0.5, 48)
        val end = beats.last() + 0.5
        val samples = FloatArray(seconds(end + 9.0))
        addMusic(samples, beats)
        for (i in seconds(end) until samples.size) {
            val t = i.toDouble() / LogMel.SAMPLE_RATE - end
            val chord = sin(2 * PI * 220.0 * t) + 0.7 * sin(2 * PI * 277.2 * t) + 0.6 * sin(2 * PI * 329.6 * t)
            samples[i] += (0.25 * chord * 10.0.pow(-4.5 * t / 20)).toFloat()
        }
        val chart = SongAnalysis.analyze(audio(samples), tracker = null, seed = 32) {}.chart
        val (first, last) = tileTimes(chart)
        val lastNote = end * 1000
        println("Music with a fading tail: last note at ${lastNote.roundToInt()} ms, play to ${chart.playToMs} ms; tiles start from $first to $last ms")
        assertTrue("no tile after the music ($last ms)", last <= lastNote + 80)
        assertTrue("the play span ends within two seconds of the last note (${chart.playToMs})", chart.playToMs.toDouble() in lastNote + 400..lastNote + 2100)
        AnalysisTest.checkPlayable(chart)
    }

    @Test
    fun talkBeforeTheMusicIsLeftOut() {
        // 12 s of speech-like syllables (pitched, busy, without a beat), then the music. The beat
        // model hears no beat in the talk, as Beat This! doesn't in speech.
        val beats = beatsFrom(12.0, 56)
        val samples = FloatArray(seconds(41.0))
        addTalk(samples, 0.3, 11.6, Random(4))
        addMusic(samples, beats)
        val result = SongAnalysis.analyze(audio(samples), ModelLike(beats), seed = 33) {}
        val chart = result.chart
        val (first, last) = tileTimes(chart)
        println("Talk, then music: play ${chart.playFromMs} to ${chart.playToMs} ms; tiles start from $first to $last ms")
        assertEquals(SongAnalysis.NEURAL, result.beatSource)
        assertTrue("the talk is left out (play from ${chart.playFromMs})", chart.playFromMs in 11_000..11_900)
        assertTrue("first tile on the music ($first)", first >= 11_900)
        AnalysisTest.checkPlayable(chart)

        // The kept sounds remake the same charts, play span included.
        val bytes = ByteArrayOutputStream().also { SongSoundsFile.write(result.sounds, it) }.toByteArray()
        val read = SongSoundsFile.read(ByteArrayInputStream(bytes))
        assertNotNull(read)
        assertEquals("the same charts from what was kept", chart, ChartGenerator.generate(read!!.features, read.grid, read.onsets, 33L))
    }

    @Test
    fun crowdNoiseBeforeTheMusicIsLeftOut() {
        // 10 s of applause (random claps over a murmur), in which the model hears a weak beat now
        // and then: noise isn't music however the model guesses.
        val beats = beatsFrom(10.0, 56)
        val samples = FloatArray(seconds(39.0))
        val random = Random(6)
        var t = 0.2
        while (t < 9.6) {
            addBurst(samples, t, 0.02, 0.2 + 0.5 * random.nextDouble(), 0.004, random)
            t += -kotlin.math.ln(1 - random.nextDouble()) / 15
        }
        for (i in seconds(0.2) until seconds(9.7)) samples[i] += (0.03 * (random.nextDouble() * 2 - 1)).toFloat()
        addMusic(samples, beats)
        val weak = beatsFrom(0.4, 18).toList()
        val chart = SongAnalysis.analyze(audio(samples), ModelLike(beats, weak), seed = 34) {}.chart
        val (first, _) = tileTimes(chart)
        println("Applause, then music: play ${chart.playFromMs} to ${chart.playToMs} ms; first tile at $first ms")
        assertTrue("the applause is left out (play from ${chart.playFromMs})", chart.playFromMs in 9_000..9_900)
        assertTrue("first tile on the music ($first)", first >= 9_900)
        AnalysisTest.checkPlayable(chart)
    }

    @Test
    fun aSoftRhythmicIntroStays() {
        // 12 s of soft, steady plucked notes (20 dB under the music) before the drums come in; the
        // model is unsure of its beat there, as Beat This! is of quiet intros.
        val intro = beatsFrom(0.5, 23)
        val beats = beatsFrom(12.0, 56)
        val samples = FloatArray(seconds(41.0))
        for ((k, beat) in intro.withIndex()) {
            for (half in 0..1) addNote(samples, beat + half * 0.25, 0.25, SCALE[(2 * k + half) % SCALE.size], 0.06)
        }
        addMusic(samples, beats)
        val chart = SongAnalysis.analyze(audio(samples), ModelLike(beats, intro.toList(), weakLogit = 0.3f), seed = 35) {}.chart
        val (first, _) = tileTimes(chart)
        val clock = BeatClock(chart.beats)
        val introTiles = chart.normal.tiles.count { clock.timeOf(it.beat) < 11_500 }
        println("Soft intro, then drums: play ${chart.playFromMs} to ${chart.playToMs} ms; first tile at $first ms, $introTiles Normal tiles in the intro")
        assertTrue("the intro stays (play from ${chart.playFromMs})", chart.playFromMs <= 100)
        assertTrue("its tiles too ($first, $introTiles)", first <= 1_000 && introTiles >= 6)
        AnalysisTest.checkPlayable(chart)
    }

    @Test
    fun aQuietAmbientIntroStays() {
        // 10 s of a held pad with few attacks before the music, and no beat for the model: kept.
        val beats = beatsFrom(10.5, 56)
        val samples = FloatArray(seconds(39.5))
        for (start in listOf(0.5, 5.5)) {
            for (i in seconds(start) until seconds(start + 5.0)) {
                val t = i.toDouble() / LogMel.SAMPLE_RATE - start
                val pad = sin(2 * PI * 196.0 * t) + 0.8 * sin(2 * PI * 246.9 * t) + 0.6 * sin(2 * PI * 293.7 * t)
                samples[i] += (0.05 * pad * minOf(1.0, t / 0.05) * exp(-t / 6)).toFloat()
            }
        }
        addMusic(samples, beats)
        val chart = SongAnalysis.analyze(audio(samples), ModelLike(beats), seed = 36) {}.chart
        println("Ambient intro, then music: play ${chart.playFromMs} to ${chart.playToMs} ms")
        assertTrue("the intro stays (play from ${chart.playFromMs})", chart.playFromMs <= 500)
        AnalysisTest.checkPlayable(chart)
    }

    @Test
    fun aJingleAfterTheSongIsLeftOut() {
        // The song, a second of silence, then a loud logo jingle of three orchestra hits with no beat
        // or rhythm (the model hears the song's beat go on faintly), as at the end of a lyric video.
        val beats = beatsFrom(0.5, 56)
        val songEnd = beats.last() + BEAT
        val jingle = songEnd + 1.2
        val samples = FloatArray(seconds(jingle + 4.0))
        addMusic(samples, beats)
        val random = Random(8)
        for ((k, offset) in listOf(0.0, 0.7, 1.9).withIndex()) {
            addBurst(samples, jingle + offset, 0.15, 0.5, 0.03, random)
            for (hz in doubleArrayOf(196.0, 246.9, 293.7)) addNote(samples, jingle + offset, 1.2 + k, hz * (1 + k % 2), 0.2)
        }
        val chart = SongAnalysis.analyze(audio(samples), ModelLike(beats, beatsFrom(songEnd, 9).toList()), seed = 37) {}.chart
        val (_, last) = tileTimes(chart)
        println("Song, then a jingle at ${(jingle * 1000).roundToInt()} ms: play to ${chart.playToMs} ms; last tile at $last ms")
        assertTrue("the jingle is left out (play to ${chart.playToMs})", chart.playToMs < jingle * 1000)
        assertTrue("last tile on the song ($last)", last <= (songEnd - BEAT / 2) * 1000 + 80)
        AnalysisTest.checkPlayable(chart)
    }

    /**
     * Beat activations as Beat This! gives them: a clear peak on every beat of the music, a weak
     * one ([weakLogit]) on each of [weak], nothing elsewhere.
     */
    private class ModelLike(val beats: DoubleArray, val weak: List<Double> = emptyList(), val weakLogit: Float = 0.8f) : BeatTracking {
        override fun activations(mel: FloatArray, frames: Int, onProgress: (Double) -> Unit): BeatActivations {
            val beat = FloatArray(frames) { -6f }
            val downbeat = FloatArray(frames) { -6f }
            fun peak(values: FloatArray, time: Double, height: Float) {
                val frame = (time * LogMel.FRAMES_PER_SECOND).roundToInt()
                if (frame !in 1 until frames - 1) return
                values[frame] = maxOf(values[frame], height)
                values[frame - 1] = maxOf(values[frame - 1], height - 3)
                values[frame + 1] = maxOf(values[frame + 1], height - 3)
            }
            for ((k, time) in beats.withIndex()) {
                peak(beat, time, 7f)
                if (k % 4 == 0) peak(downbeat, time, 5f)
            }
            for (time in weak) peak(beat, time, weakLogit)
            onProgress(1.0)
            return BeatActivations(beat, downbeat)
        }
    }

    private companion object {
        const val BEAT = 0.5
        val SCALE = doubleArrayOf(261.6, 293.7, 329.6, 349.2, 392.0, 349.2, 329.6, 293.7)

        fun seconds(time: Double): Int = (time * LogMel.SAMPLE_RATE).roundToInt()

        /** [count] beats at 120 BPM from [start] seconds. */
        fun beatsFrom(start: Double, count: Int) = DoubleArray(count) { start + it * BEAT }

        /** Music on [beats]: a kick and a melody note on every beat, a hi-hat between, a held bass. */
        fun addMusic(samples: FloatArray, beats: DoubleArray) {
            val random = Random(2)
            for ((k, beat) in beats.withIndex()) {
                addKick(samples, beat)
                addNote(samples, beat, BEAT, SCALE[k % SCALE.size], 0.18)
                addBurst(samples, beat + BEAT / 2, 0.04, 0.3, 0.01, random)
            }
            val from = seconds(beats.first())
            val to = minOf(samples.size, seconds(beats.last() + BEAT))
            val release = seconds(0.02)
            for (i in from until to) samples[i] += (0.04 * sin(2 * PI * 110.0 * i / LogMel.SAMPLE_RATE) * minOf(1.0, (to - i).toDouble() / release)).toFloat()
        }

        fun addKick(samples: FloatArray, time: Double) {
            val start = seconds(time)
            for (i in 0 until seconds(0.25)) {
                if (start + i >= samples.size) break
                val t = i.toDouble() / LogMel.SAMPLE_RATE
                samples[start + i] += (0.5 * sin(2 * PI * 60.0 * t) * exp(-t / 0.08)).toFloat()
            }
        }

        /** A plucked note: harmonics of [hz] fading over [length] seconds. */
        fun addNote(samples: FloatArray, time: Double, length: Double, hz: Double, gain: Double) {
            val start = seconds(time)
            for (i in 0 until seconds(length)) {
                if (start + i >= samples.size) break
                val t = i.toDouble() / LogMel.SAMPLE_RATE
                var value = 0.0
                for (h in 1..4) value += sin(2 * PI * hz * h * t) / h
                samples[start + i] += (gain * value * minOf(1.0, t / 0.005, (length - t) / 0.02) * exp(-t / 0.3)).toFloat()
            }
        }

        /** A burst of noise (a clap, a hi-hat). */
        fun addBurst(samples: FloatArray, time: Double, length: Double, gain: Double, decay: Double, random: Random) {
            val start = seconds(time)
            for (i in 0 until seconds(length)) {
                if (start + i >= samples.size) break
                samples[start + i] += ((random.nextDouble() * 2 - 1) * gain * exp(-i / (decay * LogMel.SAMPLE_RATE))).toFloat()
            }
        }

        /**
         * Speech-like sound from [from] to [to] seconds: voiced syllables of 80 to 250 ms with a
         * gliding pitch, apart by uneven gaps, in phrases with pauses between them.
         */
        fun addTalk(samples: FloatArray, from: Double, to: Double, random: Random) {
            var time = from
            var inPhrase = 0
            while (time < to - 0.3) {
                val length = 0.08 + 0.17 * random.nextDouble()
                val pitch = 110 + 90 * random.nextDouble()
                val glide = (random.nextDouble() - 0.5) * 40
                val gain = 0.06 + 0.08 * random.nextDouble()
                val start = seconds(time)
                var phase = 0.0
                for (i in 0 until seconds(length)) {
                    val t = i.toDouble() / LogMel.SAMPLE_RATE
                    phase += 2 * PI * (pitch + glide * t / length) / LogMel.SAMPLE_RATE
                    var value = 0.0
                    for (h in 1..10) value += sin(h * phase) / h
                    val envelope = minOf(1.0, t / 0.01) * minOf(1.0, (length - t) / 0.03)
                    samples[start + i] += (gain * value * envelope).toFloat()
                }
                time += length + 0.03 + 0.17 * random.nextDouble()
                if (++inPhrase >= 5 + random.nextInt(5)) {
                    time += 0.3 + 0.4 * random.nextDouble()
                    inPhrase = 0
                }
            }
        }

        fun audio(samples: FloatArray) =
            MonoAudio(ShortArray(samples.size) { (samples[it] * 32767).roundToInt().coerceIn(-32768, 32767).toShort() }, samples.size)

        /** When the first tile and the last tile start, in ms, over all levels ([AnalysisTest.checkPlayable] checks that they end in the play span). */
        fun tileTimes(chart: Chart): Pair<Int, Int> {
            val clock = BeatClock(chart.beats)
            val tiles = Difficulty.entries.flatMap { chart.level(it).tiles }
            return Pair(clock.timeOf(tiles.minOf { it.beat }).roundToInt(), clock.timeOf(tiles.maxOf { it.beat }).roundToInt())
        }
    }
}
