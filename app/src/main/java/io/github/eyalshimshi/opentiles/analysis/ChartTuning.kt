package io.github.eyalshimshi.opentiles.analysis

import kotlinx.serialization.Serializable

/**
 * The tile maker's tuning, set in Tile Lab: the defaults are its own rules (SPEC-04 §7 and §13);
 * each value scales or replaces one of them for every level.
 */
@Serializable
data class ChartTuning(
    /** What the tiles follow: how much a melody note counts against a drum hit (0: drums only). */
    val melody: Double = 0.8,
    /** How quiet a sound may be and still get a tile (higher: more quiet notes). */
    val sensitivity: Double = 1.0,
    /** How readily off-beat notes (half and quarter beats) get tiles (higher: more). */
    val offBeats: Double = 1.0,
    /** A steady pulse on the beats of loud bars, on Easy and Normal (off: tiles only where something plays). */
    val pulse: Boolean = false,
    /** How much bars that sound alike share their rhythm and lanes (0: each bar on its own). */
    val repeatBars: Double = 0.7,
    /** How busy every level is: a factor on each level's target effort (SPEC-04 §7.7). */
    val density: Double = 1.0,
    /** Every song's levels brought to the same effort (notes per second), within a margin. */
    val evenLevels: Boolean = true,
    /** How much build-ups, drops and the climax shape how busy each part is (0: not at all). */
    val songShape: Double = 1.0,
    /** Some taps right where a long tile ends become slides into the lane beside it (Normal and harder). */
    val slides: Boolean = true,
    /** How much more intense bars get than calm ones, and how sparse quiet passages stay (0: the same everywhere). */
    val contrast: Double = 1.0,
    /** Row length, a factor on each level's target: higher gives longer, slower rows. */
    val rowLength: Double = 1.0,
    /** How many long tiles (a factor on each level's share). */
    val holds: Double = 1.0,
    /** How far a note may fade (dB) and still count as ringing on. */
    val holdFade: Double = 9.0,
    /** How many doubles (a factor on each level's share; Easy has none). */
    val doubles: Double = 1.0,
    /** How closely lanes follow the melody's ups and downs (0: not at all). */
    val laneMelody: Double = 1.0,
    /** Back-to-back rows alternate odd and even lanes, so both thumbs share the work. */
    val alternate: Boolean = true,
    /** How often lanes jump over a lane instead of stepping (a factor). */
    val jumps: Double = 1.0,
    /** How strongly recently used lanes are avoided. */
    val variety: Double = 0.35,
) {
    /** The values limited to what the tile maker can work with. */
    fun limited(): ChartTuning = copy(
        melody = melody.coerceIn(0.0, 2.0),
        sensitivity = sensitivity.coerceIn(0.25, 4.0),
        offBeats = offBeats.coerceIn(0.25, 4.0),
        repeatBars = repeatBars.coerceIn(0.0, 0.95),
        density = density.coerceIn(0.3, 2.0),
        songShape = songShape.coerceIn(0.0, 2.0),
        contrast = contrast.coerceIn(0.0, 2.0),
        rowLength = rowLength.coerceIn(0.5, 2.0),
        holds = holds.coerceIn(0.0, 3.0),
        holdFade = holdFade.coerceIn(2.0, 20.0),
        doubles = doubles.coerceIn(0.0, 4.0),
        laneMelody = laneMelody.coerceIn(0.0, 2.0),
        jumps = jumps.coerceIn(0.0, 3.0),
        variety = variety.coerceIn(0.0, 1.5),
    )

    val isDefault: Boolean get() = this == ChartTuning()
}
