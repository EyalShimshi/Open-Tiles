package io.github.eyalshimshi.opentiles.game

import kotlin.math.roundToLong

/**
 * Rounds as java.lang.Math.round does (halves up, NaN to 0), in common Kotlin: the tile engine
 * also runs in the browser (web/engine).
 */
fun roundHalfUp(value: Double): Long = if (value.isNaN()) 0L else value.roundToLong()