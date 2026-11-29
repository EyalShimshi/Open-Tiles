package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.Note
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.tileLengths
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class GameSessionTest {

    private val notes = listOf(Note(1000, 0), Note(1500, 1), Note(2000, 2, d = 800), Note(3500, 3))

    @Test
    fun judgesTapsByTheirTiming() {
        val session = GameSession(notes, classic = false)
        assertEquals(Judgement.PERFECT, session.press(0, 1, 1020.0)?.judgement)
        assertEquals(Judgement.GREAT, session.press(1, 2, 1430.0)?.judgement)
        assertNull("too early to count", session.press(3, 3, 3000.0))
        assertEquals(Judgement.GOOD, session.press(3, 4, 3300.0)?.judgement)
        assertEquals(3, session.score)
        assertEquals(3, session.combo)
    }

    @Test
    fun forgivingModeCountsMissesAndPlaysOn() {
        val session = GameSession(notes, classic = false)
        assertNull("a tap with no tile near is ignored", session.press(2, 1, 500.0))
        assertEquals(listOf(Judgement.MISS), session.update(1200.0).map { it.judgement })
        assertNull(session.failure)
        assertEquals(Judgement.PERFECT, session.press(1, 2, 1500.0)?.judgement)
        assertEquals(1, session.combo)
    }

    @Test
    fun classicModeEndsOnAMissOrAWrongTap() {
        val missed = GameSession(notes, classic = true)
        missed.update(1200.0)
        assertEquals(Failure.Missed(0), missed.failure)

        val wrong = GameSession(notes, classic = true)
        wrong.press(3, 1, 1000.0)
        assertTrue(wrong.failure is Failure.WrongTap)

        val early = GameSession(notes, classic = true)
        early.press(1, 1, 1000.0)
        assertNull("a tap on a tile that is still coming is not a wrong tap", early.failure)
    }

    @Test
    fun holdsScoreWhenHeldToTheEnd() {
        val held = GameSession(listOf(Note(1000, 0, d = 1000)), classic = false)
        held.press(0, 7, 1000.0)
        assertTrue(held.isHolding(0))
        held.update(2000.0)
        assertFalse(held.isHolding(0))
        assertEquals("the tile and the full hold", 2, held.score)

        val letGo = GameSession(listOf(Note(1000, 0, d = 1000)), classic = false)
        letGo.press(0, 7, 1000.0)
        letGo.release(7, 1400.0)
        assertEquals(1, letGo.score)
    }

    @Test
    fun tapTilesReachUpToTheNextTile() {
        val lengths = tileLengths(listOf(Note(0, 0), Note(0, 1), Note(200, 2), Note(5000, 3, d = 900)))
        assertArrayEquals(intArrayOf(200, 200, 420, 900), lengths)
    }

    @Test
    fun smoothClockGlidesOverAudioJitter() {
        val clock = SmoothClock()
        val random = Random(3)
        var previous = Double.NEGATIVE_INFINITY
        for (frame in 0 until 600) {
            val realMs = frame * 16.667
            val jittery = realMs + (random.nextDouble() - 0.5) * 16
            val shown = clock.update((realMs * 1_000_000).toLong(), jittery, running = true)
            assertTrue("never goes back", shown >= previous)
            if (frame > 30) assertTrue("close to the audio at frame $frame", abs(shown - realMs) < 10)
            previous = shown
        }
    }
}
