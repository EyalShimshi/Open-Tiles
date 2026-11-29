package io.github.eyalshimshi.opentiles.audio

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The built-in song: Beethoven's "Ode to Joy" (a public-domain melody) with bass and drums,
 * synthesized on the device, so a first launch has something to play and nothing is downloaded.
 */
object DemoSong {

    const val SAMPLE_RATE = 22050
    const val BPM = 120.0
    const val TITLE = "Ode to Joy"
    const val ARTIST = "Ludwig van Beethoven"

    private const val BEAT = 60.0 / BPM
    private const val START_SECONDS = 0.5
    private const val INTRO_BEATS = 8
    private const val OUTRO_BEATS = 4
    private const val TAIL_SECONDS = 1.0

    private const val C3 = 48
    private const val G2 = 43
    private const val G3 = 55
    private const val C4 = 60
    private const val D4 = 62
    private const val E4 = 64
    private const val F4 = 65
    private const val G4 = 67

    /** The melody as (MIDI note, beats), 16 bars of 4/4. */
    private val MELODY: List<Pair<Int, Double>> = listOf(
        E4 to 1.0, E4 to 1.0, F4 to 1.0, G4 to 1.0,
        G4 to 1.0, F4 to 1.0, E4 to 1.0, D4 to 1.0,
        C4 to 1.0, C4 to 1.0, D4 to 1.0, E4 to 1.0,
        E4 to 1.5, D4 to 0.5, D4 to 2.0,
        E4 to 1.0, E4 to 1.0, F4 to 1.0, G4 to 1.0,
        G4 to 1.0, F4 to 1.0, E4 to 1.0, D4 to 1.0,
        C4 to 1.0, C4 to 1.0, D4 to 1.0, E4 to 1.0,
        D4 to 1.5, C4 to 0.5, C4 to 2.0,
        D4 to 1.0, D4 to 1.0, E4 to 1.0, C4 to 1.0,
        D4 to 1.0, E4 to 0.5, F4 to 0.5, E4 to 1.0, C4 to 1.0,
        D4 to 1.0, E4 to 0.5, F4 to 0.5, E4 to 1.0, D4 to 1.0,
        C4 to 1.0, D4 to 1.0, G3 to 2.0,
        E4 to 1.0, E4 to 1.0, F4 to 1.0, G4 to 1.0,
        G4 to 1.0, F4 to 1.0, E4 to 1.0, D4 to 1.0,
        C4 to 1.0, C4 to 1.0, D4 to 1.0, E4 to 1.0,
        D4 to 1.5, C4 to 0.5, C4 to 2.0,
    )

    /** Bass root of each bar: two intro bars, then one per melody bar. */
    private val BASS: List<Int> = listOf(
        C3, G2,
        C3, G2, C3, G2, C3, G2, C3, C3,
        G2, C3, G2, G2, C3, G2, C3, C3,
    )

    private val melodyBeats: Int = MELODY.sumOf { it.second }.roundToInt()

    val durationSeconds: Double =
        START_SECONDS + (INTRO_BEATS + melodyBeats + OUTRO_BEATS) * BEAT + TAIL_SECONDS

    /** When each melody note starts (seconds) and its MIDI note. */
    internal fun melodyStarts(): List<Pair<Double, Int>> {
        var time = START_SECONDS + INTRO_BEATS * BEAT
        return MELODY.map { (note, beats) ->
            val start = time
            time += beats * BEAT
            start to note
        }
    }

    /** The song as mono samples between -1 and 1, at [SAMPLE_RATE]. */
    fun render(): FloatArray {
        val buffer = FloatArray((durationSeconds * SAMPLE_RATE).toInt())
        val random = Random(SEED)
        val drumBeats = INTRO_BEATS + melodyBeats
        for (beat in 0 until drumBeats) {
            val time = START_SECONDS + beat * BEAT
            if (beat % 2 == 0) addKick(buffer, time) else addSnare(buffer, time, random)
            addHat(buffer, time, random)
            addHat(buffer, time + BEAT / 2, random)
            if (beat % 2 == 0) addBass(buffer, time, BASS[(beat / 4).coerceAtMost(BASS.size - 1)], 2.0)
        }
        var time = START_SECONDS + INTRO_BEATS * BEAT
        for ((note, beats) in MELODY) {
            addPiano(buffer, time, note, beats)
            time += beats * BEAT
        }
        val outro = START_SECONDS + drumBeats * BEAT
        addKick(buffer, outro)
        addCymbal(buffer, outro, random)
        addBass(buffer, outro, C3, OUTRO_BEATS.toDouble())
        for (note in intArrayOf(C4, E4, G4)) addPiano(buffer, outro, note, OUTRO_BEATS.toDouble(), 0.6f)

        var peak = 0f
        for (sample in buffer) peak = maxOf(peak, abs(sample))
        if (peak > 0f) {
            val scale = PEAK_LEVEL / peak
            for (i in buffer.indices) buffer[i] *= scale
        }
        return buffer
    }

    /** Writes [samples] as a 16-bit mono WAV file. */
    fun writeWav(samples: FloatArray, sampleRate: Int, out: OutputStream) {
        val dataBytes = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)
        out.write(header.array())
        val body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) body.putShort((sample.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
        out.write(body.array())
    }

    private fun addPiano(buffer: FloatArray, start: Double, note: Int, beats: Double, gain: Float = 1f) {
        val frequency = frequencyOf(note)
        val length = beats * BEAT
        val first = (start * SAMPLE_RATE).toInt()
        val count = ((length + 0.4) * SAMPLE_RATE).toInt()
        for (i in 0 until count) {
            val index = first + i
            if (index >= buffer.size) break
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = min(1.0, t / 0.005) * exp(-t / 0.7) * (if (t > length) exp(-(t - length) / 0.06) else 1.0)
            var sample = 0.0
            for (harmonic in PIANO_PARTIALS.indices) {
                val h = harmonic + 1
                sample += PIANO_PARTIALS[harmonic] * exp(-t * h / 1.2) * sin(2 * PI * frequency * h * t)
            }
            buffer[index] += (PIANO_GAIN * gain * envelope * sample).toFloat()
        }
    }

    private fun addBass(buffer: FloatArray, start: Double, note: Int, beats: Double) {
        val frequency = frequencyOf(note)
        val length = beats * BEAT
        val first = (start * SAMPLE_RATE).toInt()
        val count = ((length + 0.1) * SAMPLE_RATE).toInt()
        for (i in 0 until count) {
            val index = first + i
            if (index >= buffer.size) break
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = min(1.0, t / 0.01) * exp(-t / 0.9) * (if (t > length) exp(-(t - length) / 0.03) else 1.0)
            val sample = sin(2 * PI * frequency * t) + 0.35 * sin(4 * PI * frequency * t)
            buffer[index] += (BASS_GAIN * envelope * sample).toFloat()
        }
    }

    private fun addKick(buffer: FloatArray, start: Double) {
        val first = (start * SAMPLE_RATE).toInt()
        var phase = 0.0
        for (i in 0 until (0.35 * SAMPLE_RATE).toInt()) {
            val index = first + i
            if (index >= buffer.size) break
            val t = i.toDouble() / SAMPLE_RATE
            phase += 2 * PI * (45.0 + 100.0 * exp(-t / 0.03)) / SAMPLE_RATE
            buffer[index] += (KICK_GAIN * exp(-t / 0.12) * sin(phase)).toFloat()
        }
    }

    private fun addSnare(buffer: FloatArray, start: Double, random: Random) {
        val first = (start * SAMPLE_RATE).toInt()
        for (i in 0 until (0.22 * SAMPLE_RATE).toInt()) {
            val index = first + i
            if (index >= buffer.size) break
            val t = i.toDouble() / SAMPLE_RATE
            val noise = random.nextFloat() * 2f - 1f
            val sample = 0.7 * noise * exp(-t / 0.06) + 0.5 * sin(2 * PI * 185.0 * t) * exp(-t / 0.04)
            buffer[index] += (SNARE_GAIN * sample).toFloat()
        }
    }

    private fun addHat(buffer: FloatArray, start: Double, random: Random) = addNoise(buffer, start, random, 0.06, 0.015, HAT_GAIN)

    private fun addCymbal(buffer: FloatArray, start: Double, random: Random) = addNoise(buffer, start, random, 1.6, 0.45, CYMBAL_GAIN)

    /** High-passed noise with an exponential decay: hi-hats and cymbals. */
    private fun addNoise(buffer: FloatArray, start: Double, random: Random, seconds: Double, decay: Double, gain: Double) {
        val first = (start * SAMPLE_RATE).toInt()
        var previous = 0f
        for (i in 0 until (seconds * SAMPLE_RATE).toInt()) {
            val index = first + i
            if (index >= buffer.size) break
            val noise = random.nextFloat() * 2f - 1f
            val high = noise - previous
            previous = noise
            buffer[index] += (gain * high * exp(-i.toDouble() / SAMPLE_RATE / decay)).toFloat()
        }
    }

    private fun frequencyOf(note: Int): Double = 440.0 * 2.0.pow((note - 69) / 12.0)

    private const val SEED = 7
    private const val PEAK_LEVEL = 0.89f
    private const val PIANO_GAIN = 0.32
    private const val BASS_GAIN = 0.28
    private const val KICK_GAIN = 0.55
    private const val SNARE_GAIN = 0.28
    private const val HAT_GAIN = 0.07
    private const val CYMBAL_GAIN = 0.06
    private val PIANO_PARTIALS = doubleArrayOf(1.0, 0.5, 0.33, 0.2, 0.1)
}
