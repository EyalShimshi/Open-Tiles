package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Finds a song's parts from what each bar sounds like (SPEC-04 §7.8): where the sound changes
 * (novelty between the four bars before and after a bar line, preferring four-bar phrases), then
 * a role for each part from its energy and its neighbours': the intro and outro, calm parts and
 * grooves, breaks, the drops (a big jump in energy), the climax (the most intense parts), and the
 * build-ups (the rising bars before a drop or a climax). The climax must stand out by at least
 * [CLIMAX_CONTRAST] from the song's middle part, or there is none.
 */
internal object SectionFinder {

    /** A part: bars [from] until [to]. */
    class Span(val from: Int, val to: Int, var role: Section.Role, val energy: Double) {
        val length: Int get() = to - from
    }

    /**
     * Parts of a song from its bars: [vectors] describe each bar's sound (any number of features,
     * the same for every bar), [intensity] is 0 to 1, or below 0 for near-silence.
     */
    fun find(vectors: Array<DoubleArray>, intensity: DoubleArray): List<Span> {
        val n = intensity.size
        if (n == 0) return emptyList()
        val sounding = BooleanArray(n) { intensity[it] >= 0 }
        val first = sounding.indexOfFirst { it }
        if (first < 0) return listOf(Span(0, n, Section.Role.CALM, 0.0))
        val standard = standardize(vectors, sounding)
        val novelty = DoubleArray(n)
        for (b in 1 until n) novelty[b] = novelty(standard, sounding, b)
        val inner = (1 until n).map { novelty[it] }.toDoubleArray()
        val mean = inner.average()
        val spread = sqrt(inner.sumOf { (it - mean) * (it - mean) } / max(1, inner.size))
        val threshold = mean + NOVELTY_SPREAD * spread
        val candidates = (1 until n).filter { b ->
            val score = novelty[b]
            score >= threshold && (max(1, b - PEAK_REACH)..min(n - 1, b + PEAK_REACH)).all { novelty[it] <= score }
        }.sortedByDescending { b -> novelty[b] * (if ((b - first) % PHRASE == 0) PHRASE_BONUS else 1.0) }
        val bounds = mutableListOf(0, n)
        for (b in candidates) {
            if (bounds.any { abs(it - b) < MIN_SECTION_BARS }) continue
            bounds.addSorted(b)
        }
        // Silence starting or ending is always a boundary.
        for (b in 1 until n) {
            if (sounding[b] != sounding[b - 1] && bounds.none { abs(it - b) <= 1 }) bounds.addSorted(b)
        }
        val edges = bounds.toList()
        val spans = edges.zipWithNext { from, to ->
            val energies = (from until to).filter { sounding[it] }.map { intensity[it] }
            Span(from, to, Section.Role.CALM, if (energies.isEmpty()) -1.0 else energies.average())
        }.toMutableList()
        assignRoles(spans)
        return splitBuildUps(spans, intensity)
    }

    private fun assignRoles(spans: List<Span>) {
        val energies = spans.filter { it.energy >= 0 }.map { it.energy }
        if (energies.isEmpty()) return
        val top = energies.max()
        val sorted = energies.sorted()
        val middle = sorted[energies.size / 2]
        val lowerMiddle = sorted[(energies.size - 1) / 2]
        val total = spans.sumOf { if (it.energy >= 0) it.length else 0 }
        // The climax: the most intense parts, as long as they stand out and are a minority of the song.
        val climax = HashSet<Span>()
        var climaxBars = 0
        for (span in spans.filter { it.energy >= 0 }.sortedByDescending { it.energy }) {
            if (span.energy < top - CLIMAX_REACH || span.energy < CLIMAX_MIN || top - lowerMiddle < CLIMAX_CONTRAST) break
            if (climaxBars + span.length > (if (climax.isEmpty()) MAIN_CLIMAX_SHARE else CLIMAX_SHARE) * total) break
            climax.add(span)
            climaxBars += span.length
        }
        for ((i, span) in spans.withIndex()) {
            val previous = spans.getOrNull(i - 1)?.energy ?: -1.0
            val next = spans.getOrNull(i + 1)?.energy ?: -1.0
            span.role = when {
                span.energy < 0 -> Section.Role.BREAK
                span in climax -> Section.Role.CLIMAX
                previous >= 0 && span.energy >= DROP_MIN && span.energy - previous >= DROP_JUMP -> Section.Role.DROP
                i == 0 && span.energy < middle - EDGE_DIP -> Section.Role.INTRO
                i == spans.size - 1 && span.energy < middle - EDGE_DIP -> Section.Role.OUTRO
                previous >= 0 && next >= 0 && span.energy <= previous - BREAK_DIP && next >= span.energy + BREAK_DIP -> Section.Role.BREAK
                span.energy >= middle -> Section.Role.GROOVE
                else -> Section.Role.CALM
            }
        }
    }

    /**
     * The bars that rise into a drop or a climax: up to [BUILD_BARS] at the end of the part before
     * it, when that part gets more intense toward its end (or is calm and the jump is big).
     */
    private fun splitBuildUps(spans: MutableList<Span>, intensity: DoubleArray): List<Span> {
        val out = ArrayList<Span>(spans.size + 4)
        for ((i, span) in spans.withIndex()) {
            val next = spans.getOrNull(i + 1)
            val rising = next != null && (next.role == Section.Role.DROP || next.role == Section.Role.CLIMAX) &&
                span.energy >= 0 && span.role != Section.Role.CLIMAX && span.role != Section.Role.DROP && next.energy - span.energy >= BUILD_JUMP
            if (!rising) {
                out.add(span)
                continue
            }
            val length = min(span.length, BUILD_BARS)
            val tail = (span.to - length until span.to).map { max(0.0, intensity[it]) }
            val half = max(1, tail.size / 2)
            val climbs = tail.takeLast(half).average() - tail.take(half).average() >= BUILD_RISE || next.energy - span.energy >= BIG_JUMP
            if (!climbs) {
                out.add(span)
                continue
            }
            if (span.length > length) {
                val head = (span.from until span.to - length).filter { intensity[it] >= 0 }.map { intensity[it] }
                out.add(Span(span.from, span.to - length, span.role, if (head.isEmpty()) -1.0 else head.average()))
            }
            out.add(Span(span.to - length, span.to, Section.Role.BUILD_UP, tail.average()))
        }
        return out
    }

    private fun standardize(vectors: Array<DoubleArray>, sounding: BooleanArray): Array<DoubleArray> {
        val dims = vectors.firstOrNull()?.size ?: 0
        val out = Array(vectors.size) { DoubleArray(dims) }
        for (d in 0 until dims) {
            val values = vectors.indices.filter { sounding[it] }.map { vectors[it][d] }
            if (values.isEmpty()) continue
            val mean = values.average()
            val deviation = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
            if (deviation < 1e-9) continue
            for (b in vectors.indices) out[b][d] = if (sounding[b]) (vectors[b][d] - mean) / deviation else 0.0
        }
        return out
    }

    /** How different the [WINDOW] bars after bar line [b] sound from the [WINDOW] bars before it. */
    private fun novelty(vectors: Array<DoubleArray>, sounding: BooleanArray, b: Int): Double {
        val dims = vectors[0].size
        if (dims == 0) return 0.0
        val before = DoubleArray(dims)
        val after = DoubleArray(dims)
        var countBefore = 0
        var countAfter = 0
        for (k in max(0, b - WINDOW) until b) if (sounding[k]) { for (d in 0 until dims) before[d] += vectors[k][d]; countBefore++ }
        for (k in b until min(vectors.size, b + WINDOW)) if (sounding[k]) { for (d in 0 until dims) after[d] += vectors[k][d]; countAfter++ }
        if (countBefore == 0 || countAfter == 0) return if (countBefore + countAfter > 0) SILENCE_NOVELTY else 0.0
        var squares = 0.0
        for (d in 0 until dims) {
            val delta = after[d] / countAfter - before[d] / countBefore
            squares += delta * delta
        }
        return sqrt(squares / dims)
    }

    private const val WINDOW = 4
    private const val PHRASE = 4
    private const val PHRASE_BONUS = 1.2
    private const val PEAK_REACH = 2
    private const val NOVELTY_SPREAD = 0.5
    private const val MIN_SECTION_BARS = 4
    private const val SILENCE_NOVELTY = 3.0

    /** The climax: parts within this much of the most intense one, at least this intense, at most this share of the song. */
    private const val CLIMAX_REACH = 0.08
    private const val CLIMAX_MIN = 0.65
    private const val CLIMAX_SHARE = 0.4
    private const val MAIN_CLIMAX_SHARE = 0.5
    private const val CLIMAX_CONTRAST = 0.08

    /** An intro or outro: this much calmer than the song's middle part. */
    private const val EDGE_DIP = 0.08

    /** A drop: at least this intense and this much more intense than the part before. */
    private const val DROP_MIN = 0.55
    private const val DROP_JUMP = 0.15

    /** A break: this much calmer than the parts around it. */
    private const val BREAK_DIP = 0.15

    /** A build-up: at most this many bars, before a part at least [BUILD_JUMP] more intense, rising by [BUILD_RISE] (or before a jump of [BIG_JUMP]). */
    private const val BUILD_BARS = 8
    private const val BUILD_JUMP = 0.1
    private const val BUILD_RISE = 0.05
    private const val BIG_JUMP = 0.25
}

/** Adds [value] where it keeps this sorted list in order, once (as a sorted set would). */
private fun MutableList<Int>.addSorted(value: Int) {
    val at = binarySearch(value)
    if (at < 0) add(-at - 1, value)
}
