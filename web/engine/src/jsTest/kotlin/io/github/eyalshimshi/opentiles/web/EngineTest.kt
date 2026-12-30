package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.analysis.BeatWindows
import io.github.eyalshimshi.opentiles.analysis.LogMel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineTest {

    /** Eight bars of 4/4 at 120 BPM: tap tiles, a double, a long tile with its slide tile beside it. */
    private val chartJson = buildString {
        val beats = (0 until 40).joinToString(",") { (500 + it * 500).toString() }
        val tiles = listOf(
            """{"beat":0.0,"lane":0}""", """{"beat":1.0,"lane":1}""", """{"beat":2.0,"lane":2}""", """{"beat":2.0,"lane":0}""",
            """{"beat":4.0,"lane":2,"hold":2.0}""", """{"beat":6.0,"lane":3,"slide":true}""",
            """{"beat":8.0,"lane":1}""", """{"beat":9.0,"lane":0}""", """{"beat":10.0,"lane":3}""", """{"beat":12.0,"lane":1,"hold":1.0}""",
        ).joinToString(",")
        val level = """{"tileBeats":1.0,"tiles":[$tiles]}"""
        append("""{"version":11,"durationMs":21000,"bpm":120.0,"beats":[$beats],"downbeat":0,""")
        append(""""easy":$level,"normal":$level,"hard":$level,"hardest":$level,"playToMs":20500}""")
    }

    private fun game(modifiers: String, demo: Boolean, difficulty: String = "HARD") =
        WebGame(WebChart.parse(chartJson), difficulty, WebModifiers(modifiers), seedOf("test").toDouble(), 1.0, demo, 0.65, 2.0)

    @Test
    fun autoPlayHitsEveryTileOnTime() {
        val game = game("", demo = true)
        assertEquals(10, game.count)
        assertEquals(4, game.lanes)
        var events = 0
        var time = -2000.0
        while (time < 21000) {
            for (event in game.autoPlay(time)) {
                assertEquals("PERFECT", event.judgement)
                events++
            }
            assertEquals(0, game.update(time, Double.NaN).size, "nothing gets away in a demo")
            time += 1000.0 / 60
        }
        assertEquals(10, events)
        assertTrue(game.isComplete)
        assertEquals(5, game.slideAfter(4), "the long tile leads into the slide tile")
        assertEquals("SSS", game.rankSoFar)
        val result = game.result()
        assertTrue(""""perfect":10""" in result && """"completed":true""" in result && """"rank":"SSS"""" in result, result)
    }

    @Test
    fun aTileThatGetsAwayEndsAOneLifeGame() {
        val game = game("ONE_LIFE", demo = false, difficulty = "EASY")
        assertNull(game.failureKind)
        val events = game.update(1000.0, Double.NaN)
        assertEquals(1, events.size)
        assertEquals("MISS", events[0].judgement)
        assertTrue(game.failed)
        assertEquals("missed", game.failureKind)
        assertEquals(0, game.failureIndex)
        assertEquals(0, game.livesLeft)
    }

    @Test
    fun aDemoPlaysWithoutModifiers() {
        assertEquals(4, game("SIX_LANES", demo = true).lanes)
        assertEquals("", game("SIX_LANES", demo = true).modifiersCsv)
        assertEquals(6, game("SIX_LANES", demo = false).lanes)
    }

    @Test
    fun modifiersToggleWithinTheirGroups() {
        val faster = WebModifiers("FASTER,BOGUS")
        assertEquals("FASTER", faster.csv)
        assertEquals(1.2, faster.speed)
        val slower = faster.toggled("SLOWER")
        assertEquals("SLOWER", slower.csv, "one speed at a time")
        assertEquals("SLOWER,GHOST", slower.toggled("GHOST").csv, "other groups stay")
        assertEquals("", slower.toggled("SLOWER").csv)
        assertEquals("SUDDEN", WebModifiers("GHOST,SUDDEN").csv, "the later of a group wins, as Modifiers.decode")
        val lanes = WebModifiers("SIX_LANES,NO_LONG")
        assertEquals(6, lanes.lanes)
        assertEquals(2, lanes.count)
        assertTrue(lanes.has("NO_LONG"))
        assertFalse(lanes.has("GHOST"))
        assertEquals("LANES", modifierGroup("FIVE_LANES"))
        assertNull(modifierGroup("RANDOM"))
        assertNull(WebModifiers("ZEN").maxRank)
    }

    @Test
    fun seedsAreJavaHashCodes() {
        assertEquals(-1567723521, seedOf("starter-01"))
        assertEquals(3079651, seedOf("demo"))
    }

    @Test
    fun analysisWithoutTheModelMakesTiles() {
        // The built-in song, as the app's WAV file holds it.
        val song = demoSong()
        val job = AnalysisJob(demoSongRate(), 1, seedOf("demo"))
        job.push(ShortArray(song.size) { (max(-1f, min(1f, song[it])) * 32767f).roundToInt().toShort() })
        var last = 0.0
        assertEquals(0, job.prepare(false) { last = it })
        assertTrue(last > 0.0)
        val result = Json.parseToJsonElement(job.finish()).jsonObject
        assertEquals("built-in tracker", result["beatSource"]!!.jsonPrimitive.content)
        val chart = WebChart.parse(result["chart"]!!.jsonPrimitive.content)
        assertEquals(120.0, chart.bpm, 1.0)
        val tiles = Json.parseToJsonElement(chart.facts("NORMAL")).jsonObject["tiles"]!!.jsonPrimitive.content.toInt()
        assertTrue(tiles > 50, "tiles: $tiles")
    }

    @Test
    fun tooShortSongsAreRefused() {
        val job = AnalysisJob(RATE, 1, 7)
        job.push(clickTrack(5.0))
        val error = assertFailsWith<IllegalStateException> { job.prepare(false) {} }
        assertEquals("too-short", error.message)
    }

    @Test
    fun modelWindowsCanComeBackInAnyOrder() {
        val samples = clickTrack(75.0)
        val starts = BeatWindows.starts(LogMel.frameCount(samples.size))
        assertTrue(starts.size >= 3)
        // A stand-in for the model: a beat every 25 frames (on the clicks, 120 BPM), a downbeat every 100.
        fun logits(start: Int, length: Int, every: Int) = FloatArray(length) { k -> if (start + k >= 0 && (start + k) % every == 0) 6f else -6f }

        fun analyze(order: List<Int>): String {
            val job = AnalysisJob(RATE, 1, 7)
            job.push(samples)
            assertEquals(starts.size, job.prepare(true) {})
            for (i in order) {
                val length = job.windowLength(i)
                assertEquals(length * LogMel.BANDS, job.windowInput(i).size)
                job.acceptWindow(i, logits(starts[i], length, 25), logits(starts[i], length, 100))
            }
            return job.finish()
        }
        val inOrder = analyze(starts.indices.toList())
        assertTrue(""""beatSource":"Beat This!"""" in inOrder, inOrder.takeLast(200))
        assertEquals(inOrder, analyze(starts.indices.reversed().toList()))
        assertEquals(inOrder, analyze(listOf(1, 0) + (2 until starts.size)))
        assertTrue(""""beatSource":"built-in tracker"""" in analyze(starts.indices.drop(1)), "without every window, the built-in tracker")
    }

    @Test
    fun theDemoSongAndHoldTicks() {
        assertEquals(39_500, (demoSong().size * 1000L / demoSongRate()).toInt())
        assertEquals("Ode to Joy", DEMO_SONG_TITLE())
        assertEquals(3, holdTicksBy(2.5, 6.0, 5.5))
    }

    /** A 120 BPM click track from 0.5 s: a short decaying tone on every beat, higher and louder on each bar's first. */
    private fun clickTrack(seconds: Double): ShortArray {
        val samples = ShortArray((seconds * RATE).toInt())
        var beat = 0
        var start = 0.5
        while (start < seconds) {
            val first = (start * RATE).toInt()
            val gain = if (beat % 4 == 0) 0.9 else 0.5
            val frequency = if (beat % 4 == 0) 880.0 else 1320.0
            for (i in 0 until min(RATE / 10, samples.size - first)) {
                val t = i.toDouble() / RATE
                samples[first + i] = (max(-1.0, min(1.0, gain * exp(-t * 40) * sin(2 * PI * frequency * t))) * 32767).roundToInt().toShort()
            }
            start += 0.5
            beat++
        }
        return samples
    }

    private companion object {
        const val RATE = 22050
    }
}
