package io.github.eyalshimshi.opentiles.audio

import kotlin.math.min
import kotlin.math.pow

/** How loud a song plays: evened out across songs, then the game's volume. */
object PlaybackGain {

    /** The loudness every song is brought to, in dB below full scale (as streaming services do). */
    const val TARGET_DB = -14.0
    private const val MAX_BOOST_DB = 9.0
    private const val MAX_CUT_DB = -20.0
    /** Room left under full scale when a quiet song is raised, for peaks the analysis didn't see. */
    private const val HEADROOM_DB = 1.5

    /**
     * The linear gain for a song of [loudnessDb] with its highest sample at [peakDb] (both null
     * until the song is analyzed): toward [TARGET_DB] when [even], never raising peaks past full
     * scale, times [volumePercent].
     */
    fun linear(loudnessDb: Double?, peakDb: Double?, even: Boolean, volumePercent: Int): Float {
        var db = 0.0
        if (even && loudnessDb != null && peakDb != null) {
            db = (TARGET_DB - loudnessDb).coerceIn(MAX_CUT_DB, MAX_BOOST_DB)
            db = min(db, -peakDb - HEADROOM_DB).coerceAtLeast(MAX_CUT_DB)
        }
        return (10.0.pow(db / 20) * volumePercent.coerceIn(0, 100) / 100.0).toFloat()
    }
}
