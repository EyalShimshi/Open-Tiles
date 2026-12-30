package io.github.eyalshimshi.opentiles.game

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * How many ticks a long tile from [startBeat] to [endBeat] has given by beat position [beat] while
 * held: one on each whole beat of the song it passes, but none within [HOLD_TICK_MARGIN] beats of
 * its start or end, where the hit and the finish are felt.
 */
fun holdTicksBy(startBeat: Double, endBeat: Double, beat: Double): Int {
    val first = ceil(startBeat + HOLD_TICK_MARGIN)
    val last = floor(min(beat, endBeat - HOLD_TICK_MARGIN))
    return if (last >= first) (last - first).toInt() + 1 else 0
}

private const val HOLD_TICK_MARGIN = 0.25
