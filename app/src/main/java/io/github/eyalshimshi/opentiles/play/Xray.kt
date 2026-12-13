package io.github.eyalshimshi.opentiles.play

import io.github.eyalshimshi.opentiles.analysis.SongInsight
import io.github.eyalshimshi.opentiles.analysis.SongSounds
import io.github.eyalshimshi.opentiles.analysis.TileReason
import io.github.eyalshimshi.opentiles.game.LevelRating
import io.github.eyalshimshi.opentiles.game.Tile

/**
 * What X-ray draws over the board in Watch demo: the attacks and melody notes the analysis heard
 * (as song times in ms), and what the tile maker made of them: the song's parts, how intense each
 * bar is, why each tile is where it is, and how hard the level is.
 */
class Xray(
    sounds: SongSounds,
    /** The song's parts, bars and style; null when the tile maker couldn't say. */
    val insight: SongInsight?,
    /** One per row of the level being played, in beat order (the tiles of a double share one). */
    reasons: List<TileReason>,
    tiles: List<Tile>,
    /** How hard the level being played is. */
    val rating: LevelRating,
) {
    /** Attacks in time order: when, how strong (0 to 1) and in which band ([LOW], [MID] or [HIGH]). */
    val attackMs: DoubleArray
    val attackStrength: FloatArray
    val attackBand: ByteArray

    /** Melody notes in time order: when, MIDI pitch, how clear (0 to 1.2). */
    val noteMs: DoubleArray
    val notePitch: FloatArray
    val noteStrength: FloatArray

    /** Why each tile is where it is: a [TileReason] ordinal per tile, or -1 when unknown. */
    val tileReason: ByteArray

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
        tileReason = ByteArray(tiles.size) { -1 }
        var row = -1
        var rowBeat = Double.NEGATIVE_INFINITY
        for (index in tiles.indices) {
            if (tiles[index].beat - rowBeat > SAME_ROW) {
                row++
                rowBeat = tiles[index].beat
            }
            if (row < reasons.size) tileReason[index] = reasons[row].ordinal.toByte()
        }
    }

    companion object {
        /** Kick drums and bass. */
        const val LOW: Byte = 0
        /** Snares, voices, most instruments. */
        const val MID: Byte = 1
        /** Hi-hats and cymbals. */
        const val HIGH: Byte = 2
        private const val BAND_SHARE = 0.45f
        private const val SAME_ROW = 1e-6
    }
}