package io.github.eyalshimshi.opentiles.analysis

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/**
 * What the analysis heard in a song: its sound features, attacks and beat grid, and how loud it
 * is. Kept with the song, so its charts can be made again with other settings (Tile Lab) and
 * shown (X-ray) without decoding the song again.
 */
class SongSounds(
    val features: Features,
    val grid: BeatGrid,
    val onsets: List<Onset>,
    /** Gated mean level of the song's 10 ms frames, in dB below full scale (see [loudnessDb]). */
    val loudnessDb: Double,
    /** The highest sample, in dB below full scale. */
    val peakDb: Double,
    /** Which tracker found the beats. */
    val beatSource: String,
    /** The beat tracker's own beats and downbeats (seconds) before the grid was made of them; empty for the built-in tracker. */
    val rawBeats: DoubleArray = DoubleArray(0),
    val rawDownbeats: DoubleArray = DoubleArray(0),
    /** The beat model's logit at each of [rawBeats] (how sure it is of the beat); empty for the built-in tracker. */
    val rawBeatLogits: FloatArray = FloatArray(0),
) {
    /** A melody note the analysis heard start: [time] in seconds, MIDI [pitch], [strength] 0 to 1.2. */
    class Note(val time: Double, val pitch: Float, val strength: Float)

    /**
     * The clear new pitched notes, in time order: pitch frames whose new-note strength is at least
     * [MIN_NOTE_STRENGTH] of the song's clear ones (its 95th percentile), as the chart generator
     * judges melody.
     */
    fun notes(): List<Note> {
        val strengths = features.newPitchStrength
        val positive = strengths.filter { it > 0f }.map { it.toDouble() }.toDoubleArray()
        if (positive.isEmpty()) return emptyList()
        val reference = max(percentile(positive, 0.95), 1e-6)
        val notes = ArrayList<Note>()
        for (k in strengths.indices) {
            val pitch = features.newPitch[k]
            val strength = (strengths[k] / reference).toFloat()
            if (pitch.isNaN() || strength < MIN_NOTE_STRENGTH) continue
            // A pitch frame ends a window in which the note started about a tenth of a second earlier.
            notes.add(Note(features.timeOf(k * features.pitchStride) - NOTE_LAG_SECONDS, pitch, strength.coerceAtMost(1.2f)))
        }
        return notes
    }

    companion object {
        const val MIN_NOTE_STRENGTH = 0.25f
        private const val NOTE_LAG_SECONDS = 0.08
        private const val ABSOLUTE_GATE_DB = -70.0
        private const val RELATIVE_GATE_DB = -10.0

        /**
         * Loudness from frame levels (RMS, full scale 1): the mean power of the frames above -70 dB,
         * then of those within 10 dB of that mean, in dB. The gating of EBU R 128, without its
         * weighting filter: silence and quiet tails don't make a song seem quieter than it sounds.
         */
        fun loudnessDb(energy: FloatArray): Double {
            val absolute = Math.pow(10.0, ABSOLUTE_GATE_DB / 10)
            var sum = 0.0
            var count = 0
            for (level in energy) {
                val power = level.toDouble() * level
                if (power > absolute) {
                    sum += power
                    count++
                }
            }
            if (count == 0) return ABSOLUTE_GATE_DB
            val relative = sum / count * Math.pow(10.0, RELATIVE_GATE_DB / 10)
            var gated = 0.0
            var kept = 0
            for (level in energy) {
                val power = level.toDouble() * level
                if (power > absolute && power > relative) {
                    gated += power
                    kept++
                }
            }
            return 10 * log10(gated / kept)
        }

        /** The highest of the first [length] samples (16-bit), in dB below full scale. */
        fun peakDb(samples: ShortArray, length: Int): Double {
            var peak = 1
            for (i in 0 until length) peak = max(peak, abs(samples[i].toInt()))
            return 20 * log10(peak / 32768.0)
        }
    }
}

/**
 * Reads and writes [SongSounds] as a compact binary file (about 1 MB for a 4-minute song): the
 * frame features as 32-bit floats, the beat grid, the tracker's own beats and the attacks, the
 * loudness. Reading makes the grid again from the tracker's beats with today's [BeatGridBuilder],
 * so a better grid reaches every song without decoding it again. A file of another format version
 * reads as null: the song is then analyzed again (version 1 kept no tracker beats, version 2 not
 * how sure the model was of each, which chart version 11 needs to tell music from talk and noise).
 */
object SongSoundsFile {

    private const val MAGIC = 0x4F54534E
    const val VERSION = 3

    fun write(sounds: SongSounds, output: OutputStream) {
        val out = DataOutputStream(BufferedOutputStream(output, BUFFER))
        out.writeInt(MAGIC)
        out.writeInt(VERSION)
        val features = sounds.features
        out.writeDouble(features.frameRate)
        out.writeDouble(features.timeOffset)
        out.writeInt(features.pitchStride)
        for (array in listOf(
            features.flux, features.lowFlux, features.midFlux, features.highFlux,
            features.lowLevel, features.midLevel, features.highLevel, features.energy,
            features.newPitch, features.newPitchStrength,
        )) writeFloats(out, array)
        val grid = sounds.grid
        out.writeInt(grid.beats.size)
        for (beat in grid.beats) out.writeDouble(beat)
        out.writeInt(grid.downbeat)
        out.writeInt(grid.beatsPerBar)
        out.writeBoolean(grid.steady)
        out.writeInt(sounds.onsets.size)
        for (onset in sounds.onsets) {
            out.writeDouble(onset.time)
            out.writeFloat(onset.strength)
            out.writeFloat(onset.low)
            out.writeFloat(onset.high)
            out.writeFloat(onset.persistence)
        }
        out.writeDouble(sounds.loudnessDb)
        out.writeDouble(sounds.peakDb)
        out.writeUTF(sounds.beatSource)
        out.writeInt(sounds.rawBeats.size)
        for (beat in sounds.rawBeats) out.writeDouble(beat)
        out.writeInt(sounds.rawDownbeats.size)
        for (beat in sounds.rawDownbeats) out.writeDouble(beat)
        writeFloats(out, sounds.rawBeatLogits)
        out.flush()
    }

    /** The sounds in [input], or null when it holds another format (or isn't one at all). */
    fun read(input: InputStream): SongSounds? {
        val data = DataInputStream(BufferedInputStream(input, BUFFER))
        if (data.readInt() != MAGIC || data.readInt() != VERSION) return null
        val frameRate = data.readDouble()
        val timeOffset = data.readDouble()
        val pitchStride = data.readInt()
        val arrays = List(FEATURE_ARRAYS) { readFloats(data) }
        val features = Features(
            frameRate = frameRate,
            timeOffset = timeOffset,
            flux = arrays[0],
            lowFlux = arrays[1],
            midFlux = arrays[2],
            highFlux = arrays[3],
            lowLevel = arrays[4],
            midLevel = arrays[5],
            highLevel = arrays[6],
            energy = arrays[7],
            pitchStride = pitchStride,
            newPitch = arrays[8],
            newPitchStrength = arrays[9],
        )
        val beats = DoubleArray(count(data)) { data.readDouble() }
        val stored = BeatGrid(beats, downbeat = data.readInt(), beatsPerBar = data.readInt(), steady = data.readBoolean())
        val onsets = List(count(data)) {
            Onset(time = data.readDouble(), strength = data.readFloat(), low = data.readFloat(), high = data.readFloat(), persistence = data.readFloat())
        }
        val loudnessDb = data.readDouble()
        val peakDb = data.readDouble()
        val beatSource = data.readUTF()
        val rawBeats = DoubleArray(count(data)) { data.readDouble() }
        val rawDownbeats = DoubleArray(count(data)) { data.readDouble() }
        val rawBeatLogits = readFloats(data)
        val grid = when {
            rawBeats.size >= BeatGridBuilder.MIN_BEATS ->
                BeatGridBuilder.build(rawBeats, rawDownbeats, features.durationSeconds, features, onsets, rawBeatLogits) ?: stored
            beatSource == SongAnalysis.SIMPLE -> SongAnalysis.simpleGrid(features, onsets)
            else -> stored
        }
        return SongSounds(features, grid, onsets, loudnessDb, peakDb, beatSource, rawBeats, rawDownbeats, rawBeatLogits)
    }

    private fun writeFloats(out: DataOutputStream, values: FloatArray) {
        out.writeInt(values.size)
        for (value in values) out.writeFloat(value)
    }

    private fun readFloats(data: DataInputStream): FloatArray = FloatArray(count(data)) { data.readFloat() }

    private fun count(data: DataInputStream): Int {
        val count = data.readInt()
        if (count !in 0..MAX_COUNT) throw IOException("Bad count $count")
        return count
    }

    private const val FEATURE_ARRAYS = 10
    private const val MAX_COUNT = 20_000_000
    private const val BUFFER = 64 * 1024
}
