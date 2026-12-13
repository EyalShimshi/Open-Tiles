package io.github.eyalshimshi.opentiles.data

import java.text.Normalizer
import java.util.Locale

/**
 * A forgiving search for the music scanner: a tiny typo, a missing accent or niqqud, a final Hebrew letter or a
 * hyphen doesn't hide an obvious match. Pure, so it's unit-tested.
 *
 * A song matches when every word of the query matches some word of its title, artist, album or file name: the same
 * word, its start, inside it (3 letters or more), or with typos (Damerau–Levenshtein, a swap counting once): one for
 * words of 4–7 letters, two from 8. Shorter words must match exactly or as a start.
 */
object FuzzySearch {

    /** Where a query word was found, best first. */
    enum class Kind { EXACT, PREFIX, SUBSTRING, TYPO }

    /**
     * [text] for comparing: lowercase, without accents, niqqud or cantillation, with Hebrew final letters as regular
     * ones, apostrophes and geresh dropped ("don't" is "dont"), other punctuation as spaces, and single spaces.
     */
    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        val out = StringBuilder(decomposed.length)
        var space = true
        for (c in decomposed) {
            when (Character.getType(c)) {
                Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt() -> Unit
                else -> {
                    if (c in DROPPED) continue
                    val mapped = FOLDED[c]
                    if (mapped != null) {
                        out.append(mapped)
                        space = false
                    } else if (Character.isLetterOrDigit(c)) {
                        out.append(finalToRegular(c))
                        space = false
                    } else if (!space) {
                        out.append(' ')
                        space = true
                    }
                }
            }
        }
        if (out.isNotEmpty() && out[out.length - 1] == ' ') out.setLength(out.length - 1)
        return out.toString()
    }

    /** The words of [text], normalized. */
    fun words(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val normal = normalize(text)
        return if (normal.isEmpty()) emptyList() else normal.split(' ')
    }

    /** How many typos a query word of [length] letters may have. */
    fun typosAllowed(length: Int): Int = when {
        length >= 8 -> 2
        length >= 4 -> 1
        else -> 0
    }

    /** Hebrew's five final letters as their regular forms: ך כ, ם מ, ן נ, ף פ, ץ צ. */
    private fun finalToRegular(c: Char): Char = when (c) {
        'ך' -> 'כ'
        'ם' -> 'מ'
        'ן' -> 'נ'
        'ף' -> 'פ'
        'ץ' -> 'צ'
        else -> c
    }

    /** Apostrophes and Hebrew geresh and gershayim: part of the word, not a break in it. */
    private val DROPPED = setOf('\'', '’', '‘', '`', '´', 'ʼ', '׳', '״', '"')

    /** Letters that don't decompose into a base letter and a mark. */
    private val FOLDED = mapOf(
        'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ø' to "o", 'đ' to "d", 'ð' to "d", 'ł' to "l", 'ı' to "i", 'þ' to "th",
    )

    /**
     * The optimal-string-alignment (restricted Damerau–Levenshtein) distance between [a] and [b], or [max] + 1 as soon
     * as it's certainly more than [max].
     */
    fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        return Typos(a.length + b.length + 2).distance(a, b, max, prefix = false)
    }

    /** One search's way of comparing words, with its rows reused from word to word. */
    internal class Typos(capacity: Int) {
        private var before = IntArray(capacity)
        private var previous = IntArray(capacity)
        private var current = IntArray(capacity)

        /**
         * The distance between [query] and [word], or (with [prefix]) between [query] and the closest start of [word]
         * (so "bethov" is one typo from "beethoven"); [max] + 1 when it's more than [max].
         */
        fun distance(query: String, word: String, max: Int, prefix: Boolean): Int {
            val m = query.length
            // Only the part of the word a match could use: up to max letters longer than the query.
            val n = if (prefix) minOf(word.length, m + max) else word.length
            if (!prefix && kotlin.math.abs(m - n) > max) return max + 1
            if (prefix && n < m - max) return max + 1
            if (current.size < n + 1) {
                before = IntArray(n + 1)
                previous = IntArray(n + 1)
                current = IntArray(n + 1)
            }
            for (j in 0..n) previous[j] = j
            for (i in 1..m) {
                current[0] = i
                var rowBest = i
                val qc = query[i - 1]
                for (j in 1..n) {
                    val wc = word[j - 1]
                    val cost = if (qc == wc) 0 else 1
                    var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                    if (i > 1 && j > 1 && qc == word[j - 2] && query[i - 2] == wc) value = minOf(value, before[j - 2] + 1)
                    current[j] = value
                    if (value < rowBest) rowBest = value
                }
                if (rowBest > max) return max + 1
                val spare = before
                before = previous
                previous = current
                current = spare
            }
            // The last row is in previous now.
            val result = if (prefix) {
                var best = max + 1
                for (j in maxOf(0, m - max)..n) best = minOf(best, previous[j])
                best
            } else {
                previous[n]
            }
            return if (result > max) max + 1 else result
        }
    }
}

/**
 * Items made searchable once, then searched as the player types: [fields] gives each item's fields, most important
 * first (for a song: title, artist, album, file name). Fast enough for thousands of songs on every key.
 */
class SearchIndex<T>(val items: List<T>, fields: (T) -> List<String?>) {

    /** An item that matched, with its [score]: lower is better. */
    data class Hit(val position: Int, val score: Int)

    /** Per item, per field: its words, and the field run together ("AC/DC" is also "acdc"). */
    private val terms: List<List<List<String>>> = items.map { item ->
        fields(item).map { field ->
            val words = FuzzySearch.words(field)
            if (words.size > 1) words + words.joinToString("") else words
        }
    }

    /**
     * The items every word of [query] matches, best first: by how each word matched (the same word, its start, inside
     * it, with typos), then by field (title before artist before the others), then in the items' own order. Null for
     * an empty query.
     */
    fun search(query: String): List<Hit>? {
        val queryWords = FuzzySearch.words(query).distinct()
        if (queryWords.isEmpty()) return null
        val typos = FuzzySearch.Typos(MAX_WORD * 2)
        val hits = ArrayList<Hit>()
        items.indices.forEach { position ->
            var total = 0
            for (word in queryWords) {
                val score = wordScore(word, terms[position], typos) ?: return@forEach
                total += score
            }
            hits.add(Hit(position, total))
        }
        hits.sortWith(compareBy<Hit> { it.score }.thenBy { it.position })
        return hits
    }

    /** How well [word] matches an item's [fields] (lower is better), or null when it doesn't. */
    private fun wordScore(word: String, fields: List<List<String>>, typos: FuzzySearch.Typos): Int? {
        var best = Int.MAX_VALUE
        val inside = word.length >= MIN_SUBSTRING
        fields.forEachIndexed { field, words ->
            for (term in words) {
                val kind = when {
                    term == word -> FuzzySearch.Kind.EXACT
                    term.startsWith(word) -> FuzzySearch.Kind.PREFIX
                    inside && term.contains(word) -> FuzzySearch.Kind.SUBSTRING
                    else -> continue
                }
                best = minOf(best, score(kind, 0, field))
            }
        }
        if (best != Int.MAX_VALUE) return best
        // Typos only when nothing matched better: most songs don't match at all, and this is the costly part.
        val allowed = FuzzySearch.typosAllowed(word.length)
        if (allowed == 0 || word.length > MAX_WORD) return null
        fields.forEachIndexed { field, words ->
            for (term in words) {
                val typoCount = typos.distance(word, term, allowed, prefix = true)
                if (typoCount <= allowed) best = minOf(best, score(FuzzySearch.Kind.TYPO, typoCount, field))
            }
        }
        return best.takeIf { it != Int.MAX_VALUE }
    }

    private fun score(kind: FuzzySearch.Kind, typos: Int, field: Int): Int =
        kind.ordinal * KIND_WEIGHT + typos * TYPO_WEIGHT + minOf(field, MAX_FIELD)

    private companion object {
        /** Words of 3 letters or more also match inside other words. */
        const val MIN_SUBSTRING = 3

        /** Longer query words aren't compared letter by letter (nobody types them; it keeps typing fast). */
        const val MAX_WORD = 40
        const val KIND_WEIGHT = 100
        const val TYPO_WEIGHT = 10
        const val MAX_FIELD = 9
    }
}
