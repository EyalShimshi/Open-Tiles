package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.data.Album
import io.github.eyalshimshi.opentiles.data.AlbumKind
import io.github.eyalshimshi.opentiles.data.AlbumSuggestions
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.LaneLayout
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Modifier
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.game.ScoreKeeper
import io.github.eyalshimshi.opentiles.game.Tile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round 11: Beat Saber–style scoring, ranks, modifiers, the lanes they lay out, and album suggestions. */
class ScoringTest {

    @Test
    fun theMultiplierDoublesWithHitsInARowAndHalvesOnAMiss() {
        val keeper = ScoreKeeper(List(30) { Tile(it.toDouble(), 0) }) { 0 }
        keeper.hit(0.0, 200.0)
        keeper.hit(0.0, 200.0)
        assertEquals("x2 after 2 hits", 2, keeper.multiplier)
        repeat(4) { keeper.hit(0.0, 200.0) }
        assertEquals("x4 after 4 more", 4, keeper.multiplier)
        repeat(8) { keeper.hit(0.0, 200.0) }
        assertEquals("x8 after 8 more", 8, keeper.multiplier)
        assertEquals(115 * (2 + 2 * 4 + 4 * 8), keeper.score)
        assertEquals("perfect so far", 1.0, keeper.accuracySoFar, 1e-9)
        keeper.miss()
        assertEquals(4, keeper.multiplier)
        keeper.mistake()
        assertEquals(2, keeper.multiplier)
        assertTrue(keeper.accuracySoFar < 1.0)
    }

    @Test
    fun pointsFallWithTimingAndHealthRunsOut() {
        assertEquals(115, ScoreKeeper.pointsFor(-60.0, 200.0))
        assertEquals(70, ScoreKeeper.pointsFor(200.0, 200.0))
        assertEquals("past the window, still the least", 70, ScoreKeeper.pointsFor(260.0, 200.0))
        val keeper = ScoreKeeper(List(10) { Tile(it.toDouble(), 0) }) { 0 }
        repeat(3) { keeper.miss() }
        assertTrue(keeper.health > 0.0)
        keeper.miss()
        assertTrue("four misses empty a half-full bar", keeper.health <= 0.0)
    }

    @Test
    fun ranksAreLettersByAccuracy() {
        assertEquals(Rank.SSS, Rank.of(1.0))
        assertEquals(Rank.SS, Rank.of(0.98))
        assertEquals(Rank.A, Rank.of(0.949))
        assertEquals(Rank.E, Rank.of(0.1))
    }

    @Test
    fun modifiersAddUpAndRuleOutTheirGroup() {
        val fast = Modifiers.NONE.toggled(Modifier.FASTER).toggled(Modifier.SUPER_FAST)
        assertEquals("one speed at a time", setOf(Modifier.SUPER_FAST), fast.chosen)
        assertEquals(1.4, fast.speed, 1e-9)
        val harder = Modifiers.NONE.toggled(Modifier.GHOST).toggled(Modifier.FASTER)
        assertEquals(1.19, harder.scoreFactor, 1e-9)
        assertEquals(Rank.SSS, harder.maxRank)
        assertEquals("70% at most: a C", Rank.C, Modifiers.NONE.toggled(Modifier.SLOWER).maxRank)
        val zen = Modifiers.NONE.toggled(Modifier.ZEN)
        assertEquals(0.0, zen.scoreFactor, 1e-9)
        assertNull(zen.maxRank)
        assertEquals(6, Modifiers.NONE.toggled(Modifier.SIX_LANES).lanes)
        val kept = Modifiers.NONE.toggled(Modifier.ONE_LIFE).toggled(Modifier.STRICT).toggled(Modifier.RANDOM)
        assertEquals(kept, Modifiers.decode(kept.encode()))
        assertEquals("unknown names are skipped", Modifiers.NONE.toggled(Modifier.GHOST), Modifiers.decode("GHOST,MIRROR"))
    }

    private val level = Level(
        0.5,
        listOf(
            Tile(0.0, 0), Tile(0.0, 3), Tile(1.0, 1), Tile(2.0, 2, hold = 1.0), Tile(3.0, 3, slide = true),
            Tile(4.0, 0, hold = 1.0), Tile(5.0, 1, slide = true), Tile(6.0, 3), Tile(6.5, 2), Tile(7.0, 1),
        ),
    )

    private fun arranged(vararg chosen: Modifier, playSeed: Long = 0) =
        LaneLayout.arrange(level, Modifiers(chosen.toSet()), beatsPerBar = 4, downbeat = 0, seed = 7, playSeed = playSeed)

    @Test
    fun theLaneModifiersKeepTilesApartAndOnTheBoard() {
        for (modifiers in listOf(arrayOf(Modifier.ONE_HAND), arrayOf(Modifier.FIVE_LANES), arrayOf(Modifier.SIX_LANES), arrayOf(Modifier.RANDOM))) {
            val lanes = Modifiers(modifiers.toSet()).lanes
            val tiles = arranged(*modifiers).tiles
            assertTrue(tiles.all { it.lane in 0 until lanes })
            for (lane in 0 until lanes) {
                val inLane = tiles.filter { it.lane == lane }
                inLane.zipWithNext().forEach { (a, b) -> assertTrue("no overlap in lane $lane", b.beat >= a.beat + maxOf(0.5, a.hold) - 1e-6) }
            }
            for (slide in tiles.filter { it.slide }) {
                assertTrue("a slide stays beside its long tile", tiles.any { it.isHold && it.lane == (slide.lane xor 1) && it.endBeat == slide.beat })
            }
        }
        assertEquals("one hand: one tile a row", level.tiles.map { it.beat }.distinct().size, arranged(Modifier.ONE_HAND).tiles.size)
        assertEquals("the same layout every game", arranged(Modifier.SIX_LANES), arranged(Modifier.SIX_LANES, playSeed = 99))
    }

    @Test
    fun noLongTilesMeansNoSlidesEither() {
        val tiles = arranged(Modifier.NO_LONG).tiles
        assertEquals(level.tiles.size, tiles.size)
        assertFalse(tiles.any { it.isHold || it.slide })
        assertEquals("no doubles keeps one tile a row", 9, arranged(Modifier.NO_DOUBLES).tiles.size)
    }

    @Test
    fun albumsAreSuggestedFromTheSongsTags() {
        fun song(id: String, tag: String?, albumId: String? = null) = Song(id, "file:///$id", id, albumTag = tag, albumId = albumId)
        val songs = listOf(song("a", "Abbey Road"), song("b", " abbey  road "), song("c", "Help!"), song("d", "Help!", albumId = "mine"))
        val fresh = AlbumSuggestions.of(songs, listOf(Album.STARTER, Album.CUSTOM), emptySet())
        assertEquals("two songs make a new album; one doesn't", listOf("abbey road"), fresh.map { it.tag })
        assertNull(fresh.single().existing)
        val mine = Album("mine", AlbumKind.USER, name = "Help!")
        val move = AlbumSuggestions.of(songs, listOf(Album.STARTER, Album.CUSTOM, mine), setOf("abbey road"))
        assertEquals("one song is offered a move into the album named like its tag", listOf("c"), move.single().songs.map { it.id })
        assertEquals(mine, move.single().existing)
    }
}
