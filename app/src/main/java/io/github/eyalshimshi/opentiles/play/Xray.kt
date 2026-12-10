package io.github.eyalshimshi.opentiles.play

import io.github.eyalshimshi.opentiles.analysis.SongSounds

/**
 * What X-ray draws over the board in Watch demo: the attacks and melody notes the analysis heard,
 * as song times in ms, so it can be seen which sounds the tiles follow.
 */
class Xray(sounds: SongSounds) {
    /** Attacks in time order: when, how strong (0 to 1) and in which band ([LOW], [MID] or [HIGH]). */
    val attackMs: DoubleArray
    val attackStrength: FloatArray
    val attackBand: ByteArray

    /** Melody notes in time order: when, MIDI pitch, how clear (0 to 1.2). */
    val noteMs: DoubleArray
    val notePitch: FloatArray
    val noteStrength: FloatArray

    init {
        val onsets = sounds.onsets.sortedBy { it.time }
        attackMs = DoubleArray(onsets.size) { onsets[it].time * 1000 }
        attackStrength = FloatArray(onsets.size) { onsets[it].strength.coerceIn(0f, 1f) }
        attackBand = ByteArray(onsets.size) {
            val onset = onsets[it]
            when {
                onset.low >= BAND_SHARE -> LOW
                onset.high >= BAND_SHARE -> HIGH
                else -> MID
            }
        }
        val notes = sounds.notes()
        noteMs = DoubleArray(notes.size) { notes[it].time * 1000 }
        notePitch = FloatArray(notes.size) { notes[it].pitch }
        noteStrength = FloatArray(notes.size) { notes[it].strength }
    }

    companion object {
        /** Kick drums and bass. */
        const val LOW: Byte = 0
        /** Snares, voices, most instruments. */
        const val MID: Byte = 1
        /** Hi-hats and cymbals. */
        const val HIGH: Byte = 2
        private const val BAND_SHARE = 0.45f
    }
}
