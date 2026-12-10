package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.LANES
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.SheetMaker
import io.github.eyalshimshi.opentiles.game.Tap
import io.github.eyalshimshi.opentiles.game.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class TapSheetTest {

    /** 120 BPM from 0.5 s: beat k is at 500 + 500k ms. */
    private val clock = BeatClock(List(400) { 500 + it * 500 })

    private fun at(beat: Double, lane: Int, holdMs: Int = 90) = Tap((500 + beat * 500).roundToInt(), lane, holdMs)

    @Test
    fun steadyLateTapsLandOnTheBeatOneRowEach() {
        val jitter = intArrayOf(-12, 7, 0, 15, -5, 10, -15, 3)
        // About 30 ms late overall, as a player can be after calibrating.
        val taps = List(32) { k -> Tap(500 + 500 * k + 30 + jitter[k % jitter.size], k % LANES, 90) }
        val level = SheetMaker.level(taps, clock)
        assertEquals(1.0, level.tileBeats, 0.0)
        assertEquals(List(32) { it.toDouble() }, level.tiles.map { it.beat })
        assertEquals(List(32) { it % LANES }, level.tiles.map { it.lane })
        assertTrue("short presses are taps", level.tiles.none { it.isHold })
        checkPlayable(level)
    }

    @Test
    fun quickPassagesSetTheRow() {
        val level = SheetMaker.level(List(32) { k -> at(k * 0.5, if (k % 2 == 0) 0 else 2) }, clock)
        assertEquals(0.5, level.tileBeats, 0.0)
        assertEquals(List(32) { it * 0.5 }, level.tiles.map { it.beat })
        checkPlayable(level)
    }

    @Test
    fun tapsTogetherMakeADouble() {
        val taps = (0 until 16).filter { it != 4 }.map { at(it.toDouble(), 1) } +
            listOf(Tap(2500, 0, 80), Tap(2515, 2, 80))
        val level = SheetMaker.level(taps, clock)
        val row = level.tiles.filter { it.beat == 4.0 }
        assertEquals(listOf(0, 2), row.map { it.lane })
        assertEquals(16, level.tiles.map { it.beat }.distinct().size)
        checkPlayable(level)
    }

    @Test
    fun aFingerKeptDownMakesALongTileOfWholeRows() {
        // 900 ms is 1.8 beats: four rows of half a beat.
        val taps = listOf(at(0.0, 1, holdMs = 900)) + List(16) { k -> at(4.0 + k * 0.5, 2 + k % 2) }
        val level = SheetMaker.level(taps, clock)
        assertEquals(0.5, level.tileBeats, 0.0)
        assertEquals(Tile(0.0, 1, 2.0), level.tiles.first())
        assertEquals(1, level.tiles.count { it.isHold })
        checkPlayable(level)
    }

    @Test
    fun aLongTileEndsWhereItsLaneIsTappedNext() {
        val taps = listOf(
            at(0.0, 1, holdMs = 1500),
            at(2.0, 1),
            at(20.0, 0, holdMs = 1000),
            at(20.5, 0),
        ) + List(16) { k -> at(6.0 + k * 0.5, 2 + k % 2) }
        val level = SheetMaker.level(taps, clock)
        assertEquals(0.5, level.tileBeats, 0.0)
        assertEquals(Tile(0.0, 1, 2.0), level.tiles.first { it.beat == 0.0 })
        assertEquals("too little room left for a long tile", Tile(20.0, 0, 0.0), level.tiles.first { it.beat == 20.0 })
        checkPlayable(level)
    }

    @Test
    fun tapsCloserThanARowJoinTheRowBeforeOrGo() {
        val eighths = List(48) { k -> at(k * 0.5, if (k % 2 == 0) 1 else 3) }
        val taps = eighths + listOf(at(30.0, 0), at(30.25, 0), at(32.0, 0), at(32.25, 3))
        val level = SheetMaker.level(taps, clock)
        assertEquals(0.5, level.tileBeats, 0.0)
        assertEquals("the same lane again so soon is left out", listOf(0), level.tiles.filter { it.beat in 30.0..30.4 }.map { it.lane })
        assertEquals("another lane joins as a double", listOf(0, 3), level.tiles.filter { it.beat in 32.0..32.4 }.map { it.lane })
        assertTrue(level.tiles.all { it.beat == 32.0 || it.beat !in 32.0..32.4 })
        checkPlayable(level)
    }

    @Test
    fun tripletsSnapToThirdsOfABeat() {
        val level = SheetMaker.level(List(48) { k -> at(k / 3.0, k % LANES) }, clock)
        assertEquals(0.25, level.tileBeats, 0.0)
        level.tiles.forEachIndexed { k, tile -> assertEquals(k / 3.0, tile.beat, 1e-6) }
        checkPlayable(level)
    }

    @Test
    fun nothingPlayableGivesAnEmptyLevel() {
        val level = SheetMaker.level(listOf(Tap(-300, 1), Tap(1000, 7)), clock)
        assertTrue(level.tiles.isEmpty())
        assertEquals(0.5, level.tileBeats, 0.0)
    }

    /** What every sheet must keep for the game: rows in order, a row apart, no lane held twice. */
    private fun checkPlayable(level: Level) {
        val tiles = level.tiles
        assertTrue("sorted", tiles.zipWithNext().all { (a, b) -> a.beat < b.beat || (a.beat == b.beat && a.lane < b.lane) })
        val rows = tiles.groupBy { it.beat }.toSortedMap()
        assertTrue("at most two tiles to a row", rows.values.all { it.size <= 2 })
        assertTrue("rows a row apart", rows.keys.zipWithNext().all { (a, b) -> b - a >= level.tileBeats - 1e-6 })
        for (lane in 0 until LANES) {
            val inLane = tiles.filter { it.lane == lane }
            for ((a, b) in inLane.zipWithNext()) {
                assertTrue("lane $lane: a tile at ${b.beat} starts inside the long tile at ${a.beat}", b.beat >= a.beat + a.hold - 1e-6)
            }
        }
        assertTrue("long tiles are whole rows, two or more", tiles.filter { it.isHold }.all { abs(it.hold / level.tileBeats - (it.hold / level.tileBeats).roundToInt()) < 1e-6 && it.hold >= 2 * level.tileBeats - 1e-6 })
    }
}
