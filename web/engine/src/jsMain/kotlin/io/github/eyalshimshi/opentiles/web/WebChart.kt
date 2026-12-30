@file:OptIn(ExperimentalJsExport::class, ExperimentalJsStatic::class)

package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.factsOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.js.ExperimentalJsExport
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/** As the app reads and writes charts (data/Library.kt). */
internal val chartJson = Json { ignoreUnknownKeys = true }

/** A song's chart: its beat grid and the tiles of each level, as the app keeps it in charts/<id>.json. */
@JsExport
class WebChart private constructor(internal val chart: Chart, val json: String) {

    internal val clock = BeatClock(chart.beats)

    val version: Int get() = chart.version
    val durationMs: Int get() = chart.durationMs
    val bpm: Double get() = chart.bpm
    val beatsPerBar: Int get() = chart.beatsPerBar
    val downbeat: Int get() = chart.downbeat
    val playFromMs: Int get() = chart.playFromMs
    val playToMs: Int get() = chart.playToMs

    /** The typical beat length in ms. */
    val medianBeatMs: Double get() = clock.medianBeatMs

    /** Song time in ms at beat position [beat]. */
    fun timeOf(beat: Double): Double = clock.timeOf(beat)

    /** Beat position at song time [ms]. */
    fun beatAt(ms: Double): Double = clock.beatAt(ms)

    /** How tall a row of [difficulty] is, in beats (its level's tileBeats). */
    fun tileBeats(difficulty: String): Double = chart.level(difficultyOf(difficulty)).tileBeats

    /** What level [difficulty] holds, as JSON: {tiles, perSecond, holds, slides, doubles} (the song panel's facts). */
    fun facts(difficulty: String): String {
        val facts = factsOf(chart.level(difficultyOf(difficulty)), chart.beats)
        return buildJsonObject {
            put("tiles", facts.tiles)
            put("perSecond", facts.perSecond)
            put("holds", facts.holds)
            put("slides", facts.slides)
            put("doubles", facts.doubles)
        }.toString()
    }

    companion object {
        /** Reads a chart as the app writes it; throws an Error when it isn't one. */
        @JsStatic
        fun parse(json: String): WebChart = WebChart(chartJson.decodeFromString(Chart.serializer(), json), json)

        internal fun of(chart: Chart): WebChart = WebChart(chart, chartJson.encodeToString(Chart.serializer(), chart))
    }
}
