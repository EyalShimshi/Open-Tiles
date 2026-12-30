package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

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
            val absolute = 10.0.pow(ABSOLUTE_GATE_DB / 10)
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
            val relative = sum / count * 10.0.pow(RELATIVE_GATE_DB / 10)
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
