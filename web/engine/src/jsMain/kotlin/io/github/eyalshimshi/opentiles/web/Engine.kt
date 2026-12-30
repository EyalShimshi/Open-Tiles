@file:OptIn(ExperimentalJsExport::class)

package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Modifier
import io.github.eyalshimshi.opentiles.game.SmoothClock
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import io.github.eyalshimshi.opentiles.game.holdTicksBy as gameHoldTicksBy

/*
 * The tile engine's face to JavaScript (web/app): the Android app's analysis/ and game/ code,
 * compiled as it is, behind a small API of numbers, strings and typed arrays (no Long). See
 * web/engine/API.md.
 */

/** The version of the charts this engine makes (the app's ChartGenerator.VERSION). */
@JsExport
fun chartVersion(): Int = ChartGenerator.VERSION

/** The levels, easiest first: EASY, NORMAL, HARD, HARDEST (shown as "Expert"). */
@JsExport
fun difficulties(): Array<String> = Difficulty.entries.map { it.name }.toTypedArray()

/** The 18 modifiers' names, in the app's order. */
@JsExport
fun modifierNames(): Array<String> = Modifier.entries.map { it.name }.toTypedArray()

/** What modifier [name] adds to the score, in percent (0 for an unknown name). */
@JsExport
fun modifierScorePercent(name: String): Int = modifierOf(name)?.scorePercent ?: 0

/** The group of modifier [name] (FAILING, SPEED, VISIBILITY, TIMING, LANES), or null. */
@JsExport
fun modifierGroup(name: String): String? = modifierOf(name)?.group?.name

/** How many ticks a long tile from [start] to [end] (beats) has given by beat position [beat] while held. */
@JsExport
fun holdTicksBy(start: Double, end: Double, beat: Double): Int = gameHoldTicksBy(start, end, beat)

/** A song's seed for its tiles, as the app makes it: Java's String.hashCode of its id. */
@JsExport
fun seedOf(id: String): Int {
    var hash = 0
    for (char in id) hash = 31 * hash + char.code
    return hash
}

/** The built-in song (Ode to Joy) as mono samples between -1 and 1, at [demoSongRate]. */
@JsExport
fun demoSong(): FloatArray = DemoSong.render()

@JsExport
fun demoSongRate(): Int = DemoSong.SAMPLE_RATE

/** The built-in song's title and artist (functions: Kotlin can't export a plain string constant). */
@Suppress("FunctionName")
@JsExport
fun DEMO_SONG_TITLE(): String = DemoSong.TITLE

@Suppress("FunctionName")
@JsExport
fun DEMO_SONG_ARTIST(): String = DemoSong.ARTIST

/** Turns the audio position, which arrives in uneven steps, into a steady clock for drawing (the app's SmoothClock). */
@JsExport
class WebSmoothClock(rate: Double) {
    private val clock = SmoothClock(rate)

    /** [frameMs]: the frame's time (requestAnimationFrame's), [targetMs]: the song time from the audio clock. */
    fun update(frameMs: Double, targetMs: Double, running: Boolean): Double =
        clock.update((frameMs * NANOS_PER_MS).toLong(), targetMs, running)

    private companion object {
        const val NANOS_PER_MS = 1_000_000.0
    }
}

internal fun modifierOf(name: String): Modifier? = Modifier.entries.firstOrNull { it.name == name }

internal fun difficultyOf(name: String): Difficulty =
    Difficulty.entries.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown difficulty: $name")
