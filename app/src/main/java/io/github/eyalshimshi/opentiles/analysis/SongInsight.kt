package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.Difficulty

/**
 * What the tile maker made of a song, for X-ray: its parts (intro, build-up, drop, climax…), how
 * intense each bar is, the song's style, and why each tile is where it is. Made by
 * [ChartGenerator.insight] from the same input as the charts.
 */
class SongInsight(
    /** One per bar, in order. */
    val bars: List<BarInsight>,
    /** The song's parts, in order, covering the bars that have sound. */
    val sections: List<Section>,
    /** 0 to 1: how much the song drives on every eighth note. */
    val drive: Float,
    /** 0 to 1: how little its sound fades within a beat (ringing ballads). */
    val sustain: Float,
    /** Per level, one reason per row, in beat order (the two tiles of a double share one). */
    val reasons: Map<Difficulty, List<TileReason>>,
) {
    fun reasons(difficulty: Difficulty): List<TileReason> = reasons[difficulty].orEmpty()
}

/** A bar: from beat position [startBeat] to [endBeat] on the grid. */
class BarInsight(
    val startBeat: Double,
    val endBeat: Double,
    /** 0 (calm) to 1 (as intense as the song gets); -1 for near-silence. */
    val intensity: Float,
    /** 0 to 1: how loud the bar is against the song's loudest. */
    val loudness: Float,
    /** Index in [SongInsight.sections], or -1. */
    val section: Int,
)

/** A part of the song, from beat position [startBeat] to [endBeat]. */
class Section(val startBeat: Double, val endBeat: Double, val role: Role, val energy: Float) {
    enum class Role { INTRO, CALM, GROOVE, BUILD_UP, DROP, CLIMAX, BREAK, OUTRO }
}

/** Why a tile is where it is. */
enum class TileReason {
    /** A drum hit or another strong attack. */
    ATTACK,

    /** A melody note starting. */
    MELODY,

    /** The same rhythm as a bar that sounds just like this one. */
    REPEAT,

    /** The strongest beat of a bar that would otherwise have none. */
    ANCHOR,

    /** Added to keep a busy level busy where the song is sparse. */
    FILL,

    /** Part of a build-up's rising pattern. */
    BUILD,
}
