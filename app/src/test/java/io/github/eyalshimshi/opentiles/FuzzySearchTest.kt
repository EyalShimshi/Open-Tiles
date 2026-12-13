package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.data.FuzzySearch
import io.github.eyalshimshi.opentiles.data.SearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzySearchTest {

    private data class Track(val title: String, val artist: String? = null, val album: String? = null, val file: String? = null)

    private val library = listOf(
        Track("Bohemian Rhapsody", "Queen", "A Night at the Opera", "01 Bohemian Rhapsody"),
        Track("Symphony No. 5", "Ludwig van Beethoven", "Symphonies", "beethoven_5"),
        Track("Für Elise", "Beethoven"),
        Track("Déjà Vu", "Beyoncé"),
        Track("Thunderstruck", "AC/DC", "The Razors Edge"),
        Track("Don't Stop Me Now", "Queen"),
        Track("שָׁלוֹם עֲלֵיכֶם", "מקהלה"),
        Track("ירושלים של זהב", "נעמי שמר"),
        Track("Queenie", "Someone Else"),
        Track("Call 2024-05-01", null, null, "Call recording Mom"),
    )

    private val index = SearchIndex(library) { listOf(it.title, it.artist, it.album, it.file) }

    private fun titles(query: String) = index.search(query)!!.map { library[it.position].title }

    @Test
    fun normalizesCaseAccentsNiqqudFinalsAndPunctuation() {
        assertEquals("deja vu", FuzzySearch.normalize("  Déjà   Vu! "))
        assertEquals("fur elise", FuzzySearch.normalize("Für Elise"))
        assertEquals("strasse", FuzzySearch.normalize("Straße"))
        assertEquals("dont stop me now", FuzzySearch.normalize("Don’t Stop—Me, Now"))
        assertEquals("ac dc", FuzzySearch.normalize("AC/DC"))
        // Niqqud goes, final letters become regular ones.
        assertEquals("שלומ עליכמ", FuzzySearch.normalize("שָׁלוֹם עֲלֵיכֶם"))
        assertEquals("כנ פ צ כ", FuzzySearch.normalize("כן ף ץ ך"))
        // Geresh and gershayim are part of the word; the maqaf separates words.
        assertEquals("צהל צ יפס", FuzzySearch.normalize("צה״ל צ׳ יפס"))
        assertEquals("בית ספר", FuzzySearch.normalize("בית־ספר"))
        assertEquals("", FuzzySearch.normalize(" -- "))
    }

    @Test
    fun damerauLevenshteinCountsASwapOnce() {
        assertEquals(0, FuzzySearch.distance("queen", "queen", 2))
        assertEquals(1, FuzzySearch.distance("bohemain", "bohemian", 2))
        assertEquals(1, FuzzySearch.distance("qeen", "queen", 1))
        assertEquals(2, FuzzySearch.distance("beethvn", "beethoven", 2))
        assertEquals(3, FuzzySearch.distance("abcdef", "uvwxyz", 2))
        assertEquals(0, FuzzySearch.typosAllowed(3))
        assertEquals(1, FuzzySearch.typosAllowed(4))
        assertEquals(1, FuzzySearch.typosAllowed(7))
        assertEquals(2, FuzzySearch.typosAllowed(8))
    }

    @Test
    fun smallTyposStillFindTheSong() {
        assertEquals("Bohemian Rhapsody", titles("bohemain rapsody").first())
        assertTrue(titles("beethovn").containsAll(listOf("Symphony No. 5", "Für Elise")))
        assertEquals("Thunderstruck", titles("thundrestruck").first())
        assertTrue("Queen songs", titles("qeen").containsAll(listOf("Bohemian Rhapsody", "Don't Stop Me Now")))
        // While typing: a typo in the start of a word.
        assertTrue(titles("bohem rhaps").contains("Bohemian Rhapsody"))
        assertTrue(titles("rhapsdy").contains("Bohemian Rhapsody"))
    }

    @Test
    fun shortWordsAndTooManyTyposDontMatch() {
        // 3 letters: no typos ("qen" isn't "queen"), and not inside words for 1–2 letters.
        assertTrue(titles("qen").isEmpty())
        assertTrue(titles("ue").isEmpty())
        // Two typos in a 6-letter word are too many.
        assertTrue(titles("qeeene").none { it == "Don't Stop Me Now" })
        assertTrue(titles("zzzz").isEmpty())
        // Every word must match.
        assertTrue(titles("queen thunder").isEmpty())
        assertNull(index.search("  "))
    }

    @Test
    fun accentsPunctuationAndSpacingDontMatter() {
        assertEquals("Déjà Vu", titles("deja vu").first())
        assertEquals("Déjà Vu", titles("beyonce").first())
        assertEquals("Für Elise", titles("fur elise").first())
        assertEquals("Thunderstruck", titles("acdc").first())
        assertEquals("Thunderstruck", titles("ac/dc").first())
        assertEquals("Don't Stop Me Now", titles("dont stop").first())
        assertEquals("Don't Stop Me Now", titles("dontstop").first())
    }

    @Test
    fun hebrewWithoutNiqqudFinalsOrWithATypo() {
        assertEquals("שָׁלוֹם עֲלֵיכֶם", titles("שלום").first())
        // A regular letter typed for a final one.
        assertEquals("שָׁלוֹם עֲלֵיכֶם", titles("שלומ עליכמ").first())
        assertEquals("ירושלים של זהב", titles("ירושלם").first())
        assertEquals("ירושלים של זהב", titles("נעמי").first())
        // Inside a word ("ושלים" in "ירושלים").
        assertEquals("ירושלים של זהב", titles("ושלים").first())
    }

    @Test
    fun ranksExactThenPrefixThenInsideThenTypos() {
        // "queen": the artist exactly (two songs, in the list's order), then "Queenie" (a title starting with it).
        assertEquals(listOf("Bohemian Rhapsody", "Don't Stop Me Now", "Queenie"), titles("queen"))
        // The same kind of match in the same field: the list's own order.
        val beethoven = titles("beethoven")
        assertEquals(listOf("Symphony No. 5", "Für Elise"), beethoven)
        // Exact word before a start before inside a word.
        val stop = SearchIndex(listOf("Unstoppable", "Stopwatch", "Stop")) { listOf(it) }.search("stop")!!.map { it.position }
        assertEquals(listOf(2, 1, 0), stop)
        // A typo comes last.
        val typo = SearchIndex(listOf("Lova", "Lovely", "Love")) { listOf(it) }.search("love")!!.map { it.position }
        assertEquals(listOf(2, 1, 0), typo)
        // Title before artist before album before the file's name.
        val fields = SearchIndex(listOf(listOf("x", "y", "z", "river"), listOf("x", "y", "river", "z"), listOf("x", "river", "y", "z"), listOf("river", "x", "y", "z"))) { it }
        assertEquals(listOf(3, 2, 1, 0), fields.search("river")!!.map { it.position })
    }

    @Test
    fun fastEnoughForThousandsOfSongs() {
        val words = listOf("love", "night", "dance", "heart", "fire", "rain", "summer", "dream", "light", "road", "שיר", "אהבה", "לילה")
        val songs = List(5_000) { i ->
            Track(
                title = "${words[i % words.size]} ${words[(i * 7 + 3) % words.size]} $i",
                artist = "Artist ${words[(i * 3) % words.size]}",
                album = "Album ${i / 12}",
                file = "track_${i}_${words[(i * 5) % words.size]}",
            )
        }
        val big = SearchIndex(songs) { listOf(it.title, it.artist, it.album, it.file) }
        val queries = listOf("l", "lo", "lov", "lovr", "lover nigth", "summmer", "dreem", "אהבח", "xyzzy", "artist fire")
        big.search("warm up")
        val started = System.nanoTime()
        queries.forEach { big.search(it) }
        val perQueryMs = (System.nanoTime() - started) / 1e6 / queries.size
        println("    Fuzzy search: ${"%.1f".format(perQueryMs)} ms a query over ${songs.size} songs")
        assertTrue("$perQueryMs ms a query", perQueryMs < 150)
    }
}
