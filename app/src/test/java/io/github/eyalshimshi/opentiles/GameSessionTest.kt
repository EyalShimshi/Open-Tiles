package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.Tile
import io.github.eyalshimshi.opentiles.play.holdTicksBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class GameSessionTest {

    /** 120 BPM: beat n is at n * 500 ms. Half-beat rows: a tile can be hit 200 ms from its time. */
    private val clock = BeatClock(List(40) { it * 500 })
    private val tiles = listOf(Tile(2.0, 0), Tile(3.0, 1), Tile(4.0, 2, hold = 1.6), Tile(7.0, 3))

    private fun session(classic: Boolean, of: List<Tile> = tiles) = GameSession(of, clock, tileBeats = 0.5, classic = classic)

    @Test
    fun beatClockMapsBeatsToTimeAndBack() {
        val uneven = BeatClock(listOf(1000, 1500, 2100))
        assertEquals(1.0 + 250.0 / 600, uneven.beatAt(1750.0), 1e-9)
        assertEquals(1800.0, uneven.timeOf(1.5), 1e-9)
        assertEquals("before the first beat, its length continues", -1.0, uneven.beatAt(500.0), 1e-9)
        assertEquals("after the last beat too", 2700.0, uneven.timeOf(3.0), 1e-9)
        for (beat in listOf(-0.7, 0.0, 0.4, 1.9, 2.0, 3.3)) assertEquals(beat, uneven.beatAt(uneven.timeOf(beat)), 1e-9)
        assertEquals("no beats: a steady 120 BPM", 1000.0, BeatClock(emptyList()).timeOf(2.0), 1e-9)
        assertEquals(500.0, clock.medianBeatMs, 1e-9)
    }

    @Test
    fun judgesTapsByTheirTiming() {
        val session = session(classic = false)
        assertEquals(200.0, session.windowMs, 1e-9)
        assertEquals(Judgement.PERFECT, session.press(0, 1, 1020.0)?.judgement)
        assertEquals(Judgement.GREAT, session.press(1, 2, 1410.0)?.judgement)
        assertNull("too early to count by time, and the finger isn't on it", session.press(3, 3, 3000.0))
        assertEquals(Judgement.GOOD, session.press(3, 4, 3330.0)?.judgement)
        assertEquals("3 + 2 + 1 points", 6, session.score)
        assertEquals(3, session.combo)
    }

    @Test
    fun touchingATileOrMissingItsLaneSlightlyStillHitsIt() {
        val touched = session(classic = false)
        assertEquals("a finger on a tile that is still coming hits it", Judgement.GOOD, touched.press(3, 1, 1000.0, touchBeat = 7.2)?.judgement)

        val offLane = session(classic = false)
        assertEquals("a finger at the edge of the next lane counts", Judgement.PERFECT, offLane.press(1, 1, 1000.0, neighbor = 0)?.judgement)
    }

    @Test
    fun forgivingModeCountsMissesAndPlaysOn() {
        val session = session(classic = false)
        assertNull("a tap on the empty board is ignored", session.press(2, 1, 500.0, touchBeat = 1.0))
        assertNull(session.failure)
        assertEquals(listOf(Judgement.MISS), session.update(1250.0).map { it.judgement })
        assertNull(session.failure)
        assertEquals(Judgement.PERFECT, session.press(1, 2, 1500.0)?.judgement)
        assertEquals(1, session.combo)
    }

    @Test
    fun classicModePlaysByPianoTilesRules() {
        val missed = session(classic = true)
        missed.update(1250.0)
        assertEquals(Failure.Missed(0), missed.failure)

        val wrong = session(classic = true)
        wrong.press(3, 1, 1000.0, touchBeat = 2.0)
        assertTrue("a tap beside the lowest tile ends the game", wrong.failure is Failure.WrongTap)

        val later = session(classic = true)
        assertNull("a later tile can't be hit before the lowest one", later.press(3, 1, 1000.0, touchBeat = 7.1))
        assertNull("and touching it isn't a mistake", later.failure)

        val cleared = session(classic = true)
        assertEquals(Judgement.PERFECT, cleared.press(0, 1, 1000.0, touchBeat = 2.1)?.judgement)
        assertNull(cleared.press(2, 2, 1100.0, touchBeat = 1.5))
        assertNull("a tap on the cleared part of the board is ignored", cleared.failure)
    }

    @Test
    fun classicLivesLetTheGamePlayOnUntilTheyRunOut() {
        val session = GameSession(tiles, clock, tileBeats = 0.5, classic = true, lives = 3)
        session.press(3, 1, 1000.0, touchBeat = 2.0)
        session.press(2, 2, 1100.0, touchBeat = 2.0)
        assertNull("a mistake costs a life, not the game", session.failure)
        assertEquals("a second finger right after is the same mistake", 2, session.livesLeft)
        assertEquals(3, session.lastMistake?.lane)
        session.update(1250.0)
        assertNull("the tile that got away costs another", session.failure)
        assertEquals(1, session.livesLeft)
        assertEquals("and play goes on", Judgement.PERFECT, session.press(1, 3, 1500.0)?.judgement)
        session.update(2250.0)
        assertEquals("the last life ends it", Failure.Missed(2), session.failure)
        assertEquals(0, session.livesLeft)
    }

    @Test
    fun holdsGiveABonusWhenHeldToTheEnd() {
        val hold = listOf(Tile(2.0, 0, hold = 2.0))
        val held = session(classic = false, of = hold)
        held.press(0, 7, 1000.0)
        assertTrue(held.isHolding(0))
        held.update(2000.0)
        assertFalse(held.isHolding(0))
        assertEquals("3 for the tile, 1 for each of the 4 rows held", 7, held.score)

        val letGo = session(classic = false, of = hold)
        letGo.press(0, 7, 1000.0)
        letGo.release(7, 1400.0)
        assertTrue(letGo.isBroken(0))
        assertEquals(3, letGo.score)
    }

    @Test
    fun aHeldLongTileTicksOnEachBeatItPasses() {
        assertEquals("nothing before the first beat after its start", 0, holdTicksBy(2.0, 4.0, 2.9))
        assertEquals("a tick on beat 3", 1, holdTicksBy(2.0, 4.0, 3.0))
        assertEquals("none on its last beat, where the finish is felt", 1, holdTicksBy(2.0, 4.0, 4.0))
        assertEquals("beats 3, 4 and 5 of a hold from 2.5 to 6", 3, holdTicksBy(2.5, 6.0, 5.5))
        assertEquals("none right after the hit", 0, holdTicksBy(2.9, 4.5, 3.1))
        assertEquals("a hold between two beats has none", 0, holdTicksBy(2.1, 2.8, 2.8))
        assertEquals("none before the hold starts", 0, holdTicksBy(2.0, 4.0, 1.0))
    }

    @Test
    fun autoPlayHitsEveryTileOnTime() {
        val session = session(classic = true)
        var time = 0.0
        while (time < 4500.0) {
            session.autoPlay(time)
            session.update(time)
            time += 16.0
        }
        val result = session.result()
        assertNull(session.failure)
        assertEquals(4, result.perfect)
        assertEquals("four perfect tiles and a 3-row hold", 15, result.score)
        assertEquals(1.0, result.accuracy, 1e-9)
        assertEquals(0, result.meanOffsetMs)
        assertTrue(result.completed)
    }

    @Test
    fun smoothClockGlidesOverAudioJitter() {
        val smooth = SmoothClock()
        val random = Random(3)
        var previous = Double.NEGATIVE_INFINITY
        for (frame in 0 until 600) {
            val realMs = frame * 16.667
            val jittery = realMs + (random.nextDouble() - 0.5) * 16
            val shown = smooth.update((realMs * 1_000_000).toLong(), jittery, running = true)
            assertTrue("never goes back", shown >= previous)
            if (frame > 30) assertTrue("close to the audio at frame $frame", abs(shown - realMs) < 10)
            previous = shown
        }
    }
}
