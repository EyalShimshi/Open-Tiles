package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Failure
import io.github.eyalshimshi.opentiles.game.GameSession
import io.github.eyalshimshi.opentiles.game.Judgement
import io.github.eyalshimshi.opentiles.game.ScrollMap
import io.github.eyalshimshi.opentiles.game.SmoothClock
import io.github.eyalshimshi.opentiles.game.SpeedPoint
import io.github.eyalshimshi.opentiles.game.Tile
import io.github.eyalshimshi.opentiles.play.holdTicksBy
import io.github.eyalshimshi.opentiles.ui.screens.tapOffset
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
        assertEquals("115 + 105 points, then 80 at x2 from the third hit in a row", 115 + 105 + 2 * 80, session.score)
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
    fun accuracyTakesTheSlackAway() {
        val forgiving = session(classic = false)
        assertEquals("forgiving: a tile at the line is hit in time, finger on it or not", Judgement.PERFECT, forgiving.press(0, 1, 1020.0, touchBeat = 2.7)?.judgement)
        assertEquals(0.22f, forgiving.laneEdge, 1e-6f)

        val exact = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 100)
        assertEquals("a window of 0.3 rows, at least 80 ms", 80.0, exact.windowMs, 1e-9)
        assertEquals("no help from the next lane", 0f, exact.laneEdge, 1e-6f)
        assertNull("exact: in time but beside the tile hits nothing", exact.press(0, 1, 1020.0, touchBeat = 2.7))
        assertEquals("and is a mistake", 1, exact.wrongTaps)
        assertEquals("a finger on the tile hits it", Judgement.PERFECT, exact.press(0, 2, 1030.0, touchBeat = 2.2)?.judgement)
        exact.press(3, 3, 3300.0, touchBeat = 6.0)
        assertEquals("an early tap in a tile's lane is a mistake too", 2, exact.wrongTaps)

        val below = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 100)
        below.press(2, 1, 900.0, touchBeat = 1.5)
        assertEquals("and so is a tap below the lowest tile", 1, below.wrongTaps)

        val half = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 50)
        assertTrue("half way: a narrower window than forgiving", half.windowMs < forgiving.windowMs && half.windowMs > exact.windowMs)
    }

    @Test
    fun theBoardScrollsFasterWhereTheSongDoes() {
        val speeds = listOf(SpeedPoint(0.0, 0.9), SpeedPoint(8.0, 0.9), SpeedPoint(12.0, 1.1))
        val map = ScrollMap(speeds, clock, 2.0)
        assertEquals(0.9, map.factorAt(2000.0), 1e-9)
        assertEquals("halfway through the change", 1.0, map.factorAt(5000.0), 1e-9)
        assertEquals(1.1, map.factorAt(9000.0), 1e-9)
        assertEquals("at 0.9, a second of song scrolls 900 ms of board", 900.0, map.position(2000.0) - map.position(1000.0), 1e-9)
        for (time in listOf(-500.0, 1000.0, 4500.0, 5500.0, 9000.0)) assertEquals("position and time agree at $time", time, map.timeAt(map.position(time)), 1e-6)
        assertEquals("never faster than the cap", 1.05, ScrollMap(speeds, clock, 1.05).factorAt(9000.0), 1e-9)
        assertEquals("no points: one speed", 1000.0, ScrollMap(emptyList(), clock, 2.0).position(1000.0), 1e-9)
    }

    @Test
    fun fromHalfPrecisionTheFloorIsLava() {
        val below = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 50)
        below.press(2, 1, 900.0, touchBeat = 1.5)
        assertEquals("a tap below the lowest tile is a mistake", 1, below.wrongTaps)

        val early = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 50)
        early.press(1, 1, 1250.0, touchBeat = 2.5)
        assertEquals("a tap a little early in a tile's lane is no longer forgiven", 1, early.wrongTaps)

        val held = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 50)
        assertEquals(Judgement.PERFECT, held.press(2, 5, 2000.0, touchBeat = 4.1)?.judgement)
        held.release(5, 2300.0)
        assertTrue(held.isBroken(2))
        assertEquals("at 50, letting go of a long tile early only loses the bonus", 0, held.heldShort)

        val strict = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 90)
        assertEquals(Judgement.PERFECT, strict.press(2, 5, 2000.0, touchBeat = 4.1)?.judgement)
        strict.release(5, 2300.0)
        assertEquals("from 90, letting go of a long tile early is a mistake", 1, strict.heldShort)
        assertEquals(0, strict.combo)
        assertEquals("and counts as a miss", 4 + 1, strict.result().missed + strict.result().perfect)

        val loose = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 40)
        loose.press(2, 5, 2000.0, touchBeat = 4.1)
        loose.release(5, 2300.0)
        assertEquals("below 50, letting go early only loses the bonus", 0, loose.heldShort)
        loose.press(1, 6, 1250.0, touchBeat = 2.5)
        assertEquals("and a tap a little early is still forgiven", 0, loose.wrongTaps)

        // Long tiles are drawn a little longer than they last: a tap on that part is no mistake.
        val drawn = GameSession(tiles, clock, tileBeats = 0.5, classic = false, accuracy = 50, drawnLeadBeats = 0.25)
        drawn.press(2, 1, 1500.0, touchBeat = 5.8)
        assertEquals("a tap on a long tile's drawn top is no mistake", 0, drawn.wrongTaps)

        // Sliding into the slide tile within its window ends the long tile as held to its end...
        val slide = listOf(Tile(2.0, 0, hold = 1.0), Tile(3.0, 1, slide = true), Tile(5.0, 3))
        val slid = GameSession(slide, clock, tileBeats = 0.5, classic = true, accuracy = 50)
        slid.press(0, 7, 1000.0, touchBeat = 2.0)
        assertEquals(Judgement.GOOD, slid.move(7, 1, 1370.0, touchBeat = 2.74)?.judgement)
        assertNull("a slide in its window is no mistake", slid.failure)
        // ...but well before, it lets go early: from 90 that ends a Classic game, and nothing more is judged.
        val early2 = GameSession(slide, clock, tileBeats = 0.5, classic = true, accuracy = 90)
        early2.press(0, 7, 1000.0, touchBeat = 2.0)
        assertNull(early2.move(7, 1, 1250.0, touchBeat = 2.5))
        assertTrue("letting go that early ends a Classic game", early2.failure != null)
        assertNull("and the slide tile isn't judged", early2.judgementOf(1))
        val early50 = GameSession(slide, clock, tileBeats = 0.5, classic = true, accuracy = 50)
        early50.press(0, 7, 1000.0, touchBeat = 2.0)
        early50.move(7, 1, 1250.0, touchBeat = 2.5)
        assertNull("at 50 it is no mistake", early50.failure)
    }

    @Test
    fun aTileBelowTheLineGetsAwayOnlyOnceItLeavesTheScreen() {
        // 300 ms of board below the line. The tile at 1000 ms is past its window at 1200 ms, but its
        // first row (up to 1250 ms) leaves the screen only after 1550 ms.
        val kept = session(classic = true)
        assertTrue(kept.update(1250.0, belowLine = 300.0).isEmpty())
        assertNull("past its window, still on screen: no miss yet", kept.failure)
        assertEquals("and a finger on it there still hits it", Judgement.GOOD, kept.press(0, 1, 1400.0, touchBeat = 2.2)?.judgement)

        val away = session(classic = true)
        assertTrue(away.update(1500.0, belowLine = 300.0).isEmpty())
        assertEquals(listOf(Judgement.MISS), away.update(1600.0, belowLine = 300.0).map { it.judgement })
        assertEquals("off the screen, it got away", Failure.Missed(0), away.failure)

        // Classic: the next row tapped in time lets a waiting row get away (one life), not every row after it.
        val skipped = GameSession(tiles, clock, tileBeats = 0.5, classic = true, lives = 3)
        assertEquals(Judgement.PERFECT, skipped.press(1, 1, 1500.0, touchBeat = 3.1)?.judgement)
        assertEquals(Judgement.MISS, skipped.judgementOf(0))
        assertEquals(1, skipped.missedTiles)
        assertEquals(2, skipped.livesLeft)
        assertNull(skipped.failure)
        val lastLife = session(classic = true)
        assertNull(lastLife.press(1, 1, 1500.0, touchBeat = 3.1))
        assertEquals("with the last life, that ends the game", Failure.Missed(0), lastLife.failure)
    }

    @Test
    fun aLongTilePressedAboveTheLineEndsWhereItsLightMeetsItsEnd() {
        // The long tile at beat 4 lasts 1.6 beats: from 2000 to 2800 ms. Pressed 150 ms early with
        // the finger 0.3 beats up the tile (at 2150 ms), it is held to its end 300 ms sooner.
        val early = session(classic = false)
        assertEquals(Judgement.GOOD, early.press(2, 5, 1850.0, touchBeat = 4.3)?.judgement)
        assertEquals(2150.0, early.contactMs(2), 1e-9)
        assertEquals(2500.0, early.holdEndMs(2), 1e-9)
        early.release(5, 2400.0)
        assertFalse("let go as its light meets its end, it is held to the end", early.isBroken(2))
        assertEquals(1, early.result().perfect + early.result().great + early.result().good)

        val held = session(classic = false)
        held.press(2, 5, 1850.0, touchBeat = 4.3)
        held.update(2520.0)
        assertFalse("kept down, it ends by itself there", held.isHolding(2))

        val onTheLine = session(classic = false)
        onTheLine.press(2, 5, 2010.0, touchBeat = 4.02)
        assertEquals("pressed on the line, it ends at its end", 2800.0, onTheLine.holdEndMs(2), 1.0)
    }

    @Test
    fun tapCalibrationKeepsLongDelaysPositive() {
        val beat = 1000.0 + 6 * 750.0
        assertEquals("a tap 300 ms after a click is late, not early (GitHub #10)", 300.0, tapOffset(beat + 300.0)!!, 1e-9)
        assertEquals(480.0, tapOffset(beat + 480.0)!!, 1e-9)
        assertEquals(-100.0, tapOffset(beat - 100.0)!!, 1e-9)
        assertNull("the count-in doesn't count", tapOffset(1000.0 + 750.0))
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
        assertEquals("115 for the tile, 20 for each of the 4 rows held", 115 + 4 * 20, held.score)

        val letGo = session(classic = false, of = hold)
        letGo.press(0, 7, 1000.0)
        letGo.release(7, 1400.0)
        assertTrue(letGo.isBroken(0))
        assertEquals(115, letGo.score)
    }

    @Test
    fun aTapOnTheEmptyBoardIsAMistakeInEveryMode() {
        val forgiving = session(classic = false)
        assertEquals(Judgement.PERFECT, forgiving.press(0, 1, 1000.0, touchBeat = 2.0)?.judgement)
        assertNull("the cleared board below the next row is safe", forgiving.press(2, 2, 1200.0, touchBeat = 2.4))
        assertEquals(0, forgiving.wrongTaps)
        assertNull("a tap beside the tile at the line hits nothing", forgiving.press(3, 3, 1500.0, touchBeat = 3.0))
        assertEquals("and is a mistake", 1, forgiving.wrongTaps)
        assertEquals("that breaks the combo", 0, forgiving.combo)
        assertEquals(3, forgiving.lastMistake?.lane)
        forgiving.press(2, 4, 1600.0, touchBeat = 3.1)
        assertEquals("a second finger right after is the same mistake", 1, forgiving.wrongTaps)
        assertNull("the song plays on", forgiving.failure)
        assertEquals("a wrong tap counts as a miss", 4, forgiving.result().missed)

        val early = session(classic = false)
        early.press(1, 1, 1250.0, touchBeat = 2.5)
        assertEquals("a tap a little early for a tile in its lane is no mistake", 0, early.wrongTaps)
        early.press(2, 2, 1450.0, touchBeat = 2.9)
        assertEquals("but one in a lane with no tile near is", 1, early.wrongTaps)

        val double = session(classic = false, of = listOf(Tile(2.0, 0), Tile(2.5, 2)))
        double.press(0, 1, 1000.0, touchBeat = 2.0)
        double.press(1, 2, 1040.0, touchBeat = 2.4)
        assertEquals("a second finger landing with a hit is no mistake", 0, double.wrongTaps)

        val classic = GameSession(tiles, clock, tileBeats = 0.5, classic = true, lives = 3)
        assertEquals(Judgement.PERFECT, classic.press(0, 1, 1000.0, touchBeat = 2.0)?.judgement)
        classic.press(3, 2, 1500.0, touchBeat = 3.0)
        assertEquals("in Classic a wrong tap costs a life", 2, classic.livesLeft)
        assertEquals(0, classic.combo)
        assertEquals(1, classic.wrongTaps)
    }

    @Test
    fun aFingerSlidesFromALongTileIntoItsSlideTile() {
        val slide = listOf(Tile(2.0, 0, hold = 1.0), Tile(3.0, 1, slide = true), Tile(5.0, 3))
        val moved = session(classic = false, of = slide)
        assertEquals(1, moved.slideAfter(0))
        moved.press(0, 7, 1000.0, touchBeat = 2.0)
        assertNull("sliding into another lane does nothing", moved.move(7, 2, 1300.0, touchBeat = 2.6))
        assertTrue(moved.isHolding(0))
        assertEquals("sliding into the slide tile's lane at its time hits it", Judgement.PERFECT, moved.move(7, 1, 1490.0, touchBeat = 2.98)?.judgement)
        assertFalse("and ends the long tile, held to its end", moved.isHolding(0) || moved.isBroken(0))
        assertEquals("115 for the long tile, 20 for each of its 2 rows, 115 for the slide", 115 + 2 * 20 + 115, moved.score)

        val late = session(classic = false, of = slide)
        late.press(0, 7, 1000.0, touchBeat = 2.0)
        late.update(1510.0)
        assertEquals("a finger still down after the long tile ended can slide on", Judgement.PERFECT, late.move(7, 1, 1530.0, touchBeat = 3.06)?.judgement)

        val tapped = session(classic = false, of = slide)
        tapped.press(0, 7, 1000.0, touchBeat = 2.0)
        tapped.release(7, 1460.0)
        assertEquals("the slide tile can be tapped too", Judgement.GREAT, tapped.press(1, 8, 1580.0, touchBeat = 3.15)?.judgement)
        assertEquals("80 ms late: 109 points", 115 + 2 * 20 + 109, tapped.score)

        val broken = session(classic = false, of = slide)
        broken.press(0, 7, 1000.0, touchBeat = 2.0)
        assertNull("sliding long before the end hits nothing", broken.move(7, 1, 1200.0, touchBeat = 2.4))
        assertTrue("and breaks the long tile", broken.isBroken(0))
        assertNull(broken.move(7, 1, 1500.0, touchBeat = 3.0))
        assertEquals("then the slide tile is an ordinary tile", Judgement.PERFECT, broken.press(1, 9, 1500.0, touchBeat = 3.0)?.judgement)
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
        assertEquals("four perfect tiles and a 3-row hold, x2 from the third tile", 115 + 115 + 2 * (115 + 3 * 20) + 2 * 115, result.score)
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
