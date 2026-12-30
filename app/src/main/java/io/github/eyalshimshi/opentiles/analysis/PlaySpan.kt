package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The stretch of a song worth playing, in seconds (chart version 11): the game plays from [from]
 * to [to] ([io.github.eyalshimshi.opentiles.game.Chart.playFromMs] and `playToMs`), and tiles go
 * from the music's first attack, [firstNote], to its last, [lastNote].
 */
class PlaySpan(val from: Double, val to: Double, val firstNote: Double, val lastNote: Double)

/**
 * Finds a song's [PlaySpan]: where its music starts and ends, leaving out silence, sound too quiet
 * to hear, and sound at the song's edges that isn't its music: talk, crowds and logo jingles of a
 * music video.
 *
 * **Notes.** The music is made of attacks: onsets at least [NOTE_STRENGTH] strong whose sound is
 * loud enough to hear against the song's loud level (its 95th-percentile frame): within
 * [START_NOTE_DB] of it for the first note (quiet intros stay) and within [END_NOTE_DB] for the
 * last (so that a reverb tail or a fade-out ends the music rather than the crackle in it); nor is
 * the last note an echo, [ECHO_DB] quieter than a note up to [ECHO_SECONDS] before it. The span
 * starts [LEAD_IN_SECONDS] before the first note and ends once the sound after the last note has
 * died away to [AUDIBLE_DB] under the loud level: at least [MIN_TAIL_SECONDS] and at most
 * [MAX_TAIL_SECONDS] after it.
 *
 * **What isn't music** is only looked for at the song's edges (within [EDGE_SECONDS] and
 * [EDGE_SHARE] of its sound), and only with the beat model's evidence ([BeatGrid.tracked]); without
 * it, as with the built-in tracker, nothing is left out but silence and fading sound. Each beat of
 * the grid counts as music when the model hears a beat in it (a logit of at least [HIT_LOGIT]) in
 * tonal sound (at least [TONAL_SHARE] of its pitch frames hold a clear new note, which noise
 * doesn't), or when its attacks repeat with the beat (their correlation over [RHYTHM_BEATS] beats
 * with themselves one or two beats later is at least [RHYTHM]).
 *
 * First, from each end inwards, a short stretch set apart from the rest by [GAP_SECONDS] of
 * near-silence ([GAP_DB] under the loud level), at most [JINGLE_SECONDS] of sound with at least
 * [JINGLE_ATTACKS] attacks of [JINGLE_STRENGTH], is a jingle (a logo's, or a few words) and left
 * out when no rhythm is heard in it, nor a beat: before the song, any beat; after it (where the
 * model tends to hear the song's beat go on faintly), a strong one ([STRONG_SHARE] of the song's
 * median logit). Then the music starts at the first music beat from which at least
 * [WINDOW_SHARE] of the next [WINDOW_BEATS] sounding beats are music too (and ends at the last
 * such beat); what sounds before it (after it) is left out as talk or noise when it lasts at least
 * [MIN_TALK_SECONDS], at most [MAX_MUSIC_SHARE] of its beats are music, and it is busy with
 * attacks, at least [BUSY_ATTACKS] a second: speech, applause, sound effects. So a quiet or
 * ambient intro with few attacks stays, and so does any with a pulse the model or the rhythm
 * hears. When all that would leave out more than [MAX_CUT_SHARE] of the song's sound, it is all
 * kept after all.
 */
internal object PlaySpanFinder {

    fun find(features: Features, grid: BeatGrid, onsets: List<Onset>): PlaySpan {
        val duration = features.durationSeconds
        val whole = PlaySpan(0.0, duration, 0.0, duration)
        if (features.frameCount == 0) return whole
        val levels = Levels(features)
        if (!levels.heard) return whole
        val edges = grid.tracked?.let { Edges(features, grid, onsets, it, levels).find() }
        if (edges != null) span(features, onsets, levels, edges.first, edges.second)?.let { return it }
        return span(features, onsets, levels, 0.0, duration) ?: whole
    }

    /** The span of the music between [from] and [to] seconds; null when no notes are there. */
    private fun span(features: Features, onsets: List<Onset>, levels: Levels, from: Double, to: Double): PlaySpan? {
        val first = onsets.firstOrNull { it.time >= from && it.time <= to && levels.isNote(it, START_NOTE_DB) } ?: return null
        var last: Onset? = null
        for (i in onsets.indices.reversed()) {
            val onset = onsets[i]
            if (onset.time > to) continue
            if (onset.time < first.time) break
            if (levels.isNote(onset, END_NOTE_DB) && !isEcho(onsets, i, levels)) {
                last = onset
                break
            }
        }
        if (last == null) return null
        val playFrom = max(0.0, max(first.time - LEAD_IN_SECONDS, min(from, first.time - MIN_LEAD_SECONDS)))
        var end = last.time + MAX_TAIL_SECONDS
        var frame = features.frameAt(last.time + MIN_TAIL_SECONDS)
        while (frame < features.frameCount && features.timeOf(frame) < end) {
            if (levels.smooth[frame] < levels.loud - AUDIBLE_DB) {
                end = features.timeOf(frame)
                break
            }
            frame++
        }
        val playTo = min(features.durationSeconds, min(end, max(to, last.time + MIN_TAIL_SECONDS)))
        return PlaySpan(playFrom, playTo, first.time, last.time)
    }

    /** Whether onset [i] is an echo: within [ECHO_SECONDS] after a note [ECHO_DB] louder (a delay's repeat, a reverb's flutter). */
    private fun isEcho(onsets: List<Onset>, i: Int, levels: Levels): Boolean {
        val db = levels.noteDb(onsets[i])
        var k = i - 1
        while (k >= 0 && onsets[k].time >= onsets[i].time - ECHO_SECONDS) {
            if (onsets[k].strength >= NOTE_STRENGTH && levels.noteDb(onsets[k]) > db + ECHO_DB) return true
            k--
        }
        return false
    }

    /** The song's frame levels (dB) as heard, and its loud level. */
    internal class Levels(private val features: Features) {
        val frameDb = FloatArray(features.frameCount) { (20 * log10(features.energy[it] + 1e-9)).toFloat() }
        val heard: Boolean
        val loud: Double

        /** Frame levels over [SMOOTH_FRAMES] frames each side (mean power, in dB). */
        val smooth: FloatArray

        init {
            val audible = frameDb.filter { it > SILENCE_DB }.map { it.toDouble() }.toDoubleArray()
            heard = audible.isNotEmpty()
            loud = if (heard) percentile(audible, 0.95) else SILENCE_DB.toDouble()
            val n = frameDb.size
            val prefix = DoubleArray(n + 1)
            for (i in 0 until n) prefix[i + 1] = prefix[i] + features.energy[i].toDouble() * features.energy[i]
            smooth = FloatArray(n) { i ->
                val a = max(0, i - SMOOTH_FRAMES)
                val b = min(n, i + SMOOTH_FRAMES + 1)
                (10 * log10((prefix[b] - prefix[a]) / (b - a) + 1e-18)).toFloat()
            }
        }

        /** Whether [onset] is a note: strong enough, and its sound within [belowDb] of the loud level. */
        fun isNote(onset: Onset, belowDb: Double): Boolean = onset.strength >= NOTE_STRENGTH && noteDb(onset) >= loud - belowDb

        /** How loud [onset]'s sound is: the loudest frame from a little before it to a little after. */
        fun noteDb(onset: Onset): Double = peakDb(onset.time - NOTE_BEFORE_SECONDS, onset.time + NOTE_AFTER_SECONDS)

        /** The loudest frame from [from] to [to] seconds. */
        fun peakDb(from: Double, to: Double): Double {
            var most = -200f
            for (frame in features.frameAt(from)..features.frameAt(to)) most = max(most, frameDb[frame])
            return most.toDouble()
        }

        /** The loudest smoothed level from [from] to [to] seconds. */
        fun smoothPeakDb(from: Double, to: Double): Double {
            var most = -200f
            for (frame in features.frameAt(from)..features.frameAt(to)) most = max(most, smooth[frame])
            return most.toDouble()
        }
    }

    /**
     * The evidence, beat by beat (beat i lasts from grid beat i to i + 1), of where the music is,
     * and the edges of the song that aren't music: [find] returns where the music may start and end
     * (seconds).
     */
    internal class Edges(
        private val features: Features,
        private val grid: BeatGrid,
        private val onsets: List<Onset>,
        tracked: TrackedBeats,
        private val levels: Levels,
    ) {
        private val beats = grid.beats
        val count = beats.size - 1
        val sounding = BooleanArray(count)
        val hit = BooleanArray(count)
        val strongHit = BooleanArray(count)
        val tonal = BooleanArray(count)
        val rhythm = DoubleArray(count)
        val attacks = IntArray(count)
        val music = BooleanArray(count)
        val strongMusic = BooleanArray(count)
        private val usable = tracked.times.size >= BeatGridBuilder.MIN_BEATS

        init {
            if (usable) measure(tracked)
        }

        private fun measure(tracked: TrackedBeats) {
            val strong = STRONG_SHARE * median(DoubleArray(tracked.logits.size) { tracked.logits[it].toDouble() })
            val envelope = onsetStrength(features.flux, features.frameRate)
            val gapLevel = levels.loud - GAP_DB
            var next = 0
            for (onset in onsets) {
                if (onset.strength < NOTE_STRENGTH) continue
                while (next < count && beats[next + 1] <= onset.time) next++
                if (next < count && onset.time >= beats[next]) attacks[next]++
            }
            for (i in 0 until count) {
                val from = beats[i]
                val to = beats[i + 1]
                sounding[i] = levels.smoothPeakDb(from, to) >= gapLevel
                // Anywhere in the beat: where the tempo drifts (a ritardando), the model's beats leave the grid's.
                val reach = min(HIT_REACH_SECONDS, HIT_REACH_SHARE * (to - from))
                val logit = strongestIn(tracked, from - reach, to - reach)
                hit[i] = logit >= HIT_LOGIT
                strongHit[i] = logit >= max(HIT_LOGIT, strong)
                tonal[i] = tonalShare(from - TONAL_MARGIN_SECONDS, to + TONAL_MARGIN_SECONDS) >= TONAL_SHARE
                rhythm[i] = rhythmAt(envelope, tracked, i)
                music[i] = sounding[i] && (rhythm[i] >= RHYTHM || (hit[i] && tonal[i]))
                strongMusic[i] = sounding[i] && (rhythm[i] >= RHYTHM || strongHit[i])
            }
        }

        /** The highest logit of a tracked beat from [from] until [to] seconds (0 when none). */
        private fun strongestIn(tracked: TrackedBeats, from: Double, to: Double): Double {
            var index = lowerBound(tracked.times, from)
            var best = 0.0
            while (index < tracked.times.size && tracked.times[index] < to) {
                best = max(best, tracked.logits[index].toDouble())
                index++
            }
            return best
        }

        /** Share of the sounding pitch frames from [from] to [to] seconds that hold a clear new note. */
        private fun tonalShare(from: Double, to: Double): Double {
            val stride = features.pitchStride
            val first = (features.frameAt(from) + stride - 1) / stride
            val last = min(features.newPitch.size - 1, features.frameAt(to) / stride)
            var sounding = 0
            var pitched = 0
            for (k in first..last) {
                if (levels.smooth[min(k * stride, levels.smooth.size - 1)] < levels.loud - GAP_DB) continue
                sounding++
                if (!features.newPitch[k].isNaN()) pitched++
            }
            return if (sounding == 0) 0.0 else pitched.toDouble() / sounding
        }

        /**
         * How much the attacks around beat [i] repeat with the beat: the best correlation of the onset
         * envelope over [RHYTHM_BEATS] beats with itself a beat or two later, a beat being the grid's
         * or (where the tempo drifts) the spacing of the model's beats there.
         */
        private fun rhythmAt(envelope: FloatArray, tracked: TrackedBeats, i: Int): Double {
            val half = RHYTHM_BEATS / 2
            val start = grid.timeOf((i - half).toDouble())
            val stop = grid.timeOf((i + RHYTHM_BEATS - half).toDouble())
            val from = features.frameAt(start)
            val to = features.frameAt(stop)
            val periods = ArrayList<Double>(2)
            periods.add(grid.beatLength(i))
            val first = lowerBound(tracked.times, start)
            val last = lowerBound(tracked.times, stop) - 1
            if (last - first >= 2) periods.add((tracked.times[last] - tracked.times[first]) / (last - first))
            var best = 0.0
            for (period in periods) {
                for (beatsApart in 1..2) {
                    val lag = (beatsApart * period * features.frameRate).roundToInt()
                    for (shift in -1..1) best = max(best, correlation(envelope, from, to, lag + shift))
                }
            }
            return best
        }

        /** Pearson correlation of [values] from..to-lag with itself [lag] frames later. */
        private fun correlation(values: FloatArray, from: Int, to: Int, lag: Int): Double {
            val length = to - from - lag
            if (lag <= 0 || length < MIN_RHYTHM_FRAMES) return 0.0
            var sumA = 0.0
            var sumB = 0.0
            for (t in from until from + length) {
                sumA += values[t]
                sumB += values[t + lag]
            }
            val meanA = sumA / length
            val meanB = sumB / length
            var ab = 0.0
            var aa = 0.0
            var bb = 0.0
            for (t in from until from + length) {
                val a = values[t] - meanA
                val b = values[t + lag] - meanB
                ab += a * b
                aa += a * a
                bb += b * b
            }
            return if (aa <= 1e-12 || bb <= 1e-12) 0.0 else ab / sqrt(aa * bb)
        }

        /** Where the music may start and end (seconds): the song's edges less what isn't its music. */
        fun find(): Pair<Double, Double> {
            val duration = features.durationSeconds
            val none = Pair(0.0, duration)
            if (!usable) return none
            val firstSound = sounding.indexOfFirst { it }
            val lastSound = sounding.indexOfLast { it }
            if (firstSound < 0) return none
            val soundFrom = beats[firstSound]
            val soundTo = beats[lastSound + 1]
            val reach = min(EDGE_SECONDS, EDGE_SHARE * (soundTo - soundFrom))
            var from = 0.0
            var start = firstSound
            for (round in 0 until MAX_JINGLES) {
                val jingle = jingleBefore(start, soundFrom + reach) ?: break
                from = jingle.first
                start = jingle.second
            }
            talkBefore(start, soundFrom + reach)?.let { from = it }
            var to = duration
            var end = lastSound
            for (round in 0 until MAX_JINGLES) {
                val jingle = jingleAfter(end, soundTo - reach) ?: break
                to = jingle.first
                end = jingle.second
            }
            talkAfter(end, soundTo - reach)?.let { to = it }
            val cut = max(0.0, from - soundFrom) + max(0.0, soundTo - to)
            if (to <= from || cut > MAX_CUT_SHARE * (soundTo - soundFrom)) return none
            return Pair(from, to)
        }

        /**
         * Talk or noise from beat [start] until the music starts (before [limit] seconds): where the
         * music may start (a little before its first beat); null when there's none.
         */
        private fun talkBefore(start: Int, limit: Double): Double? {
            var first = -1
            for (i in start until count) {
                if (beats[i] > limit) break
                if (music[i] && shareAhead(i) >= WINDOW_SHARE) {
                    first = i
                    break
                }
            }
            if (first <= start || !isTalk(start, first)) return null
            return beats[first] - min(HIT_REACH_SECONDS, HIT_REACH_SHARE * (beats[first + 1] - beats[first]))
        }

        /** [talkBefore] at the song's end: talk or noise after the music, back from beat [end]; where the music may end. */
        private fun talkAfter(end: Int, limit: Double): Double? {
            var last = -1
            for (i in end downTo 0) {
                if (beats[i + 1] < limit) break
                if (music[i] && shareBehind(i) >= WINDOW_SHARE) {
                    last = i
                    break
                }
            }
            if (last < 0 || last >= end || !isTalk(last + 1, end + 1)) return null
            return beats[last + 1]
        }

        /** Whether beats from..until-1 are talk or noise: enough sound, little music in it, busy with attacks. */
        private fun isTalk(from: Int, until: Int): Boolean {
            var seconds = 0.0
            var soundingBeats = 0
            var musicBeats = 0
            var attackCount = 0
            for (i in from until until) {
                if (!sounding[i]) continue
                seconds += beats[i + 1] - beats[i]
                soundingBeats++
                if (music[i]) musicBeats++
                attackCount += attacks[i]
            }
            return seconds >= MIN_TALK_SECONDS &&
                musicBeats <= MAX_MUSIC_SHARE * soundingBeats &&
                attackCount >= BUSY_ATTACKS * seconds
        }

        /**
         * A short stretch from beat [start] set apart from what follows by a gap that ends before
         * [limit] seconds, which sounds like a jingle rather than the song: where the music may start
         * (the gap's end) and the beat it is in; null when there's none. Before the song, nothing
         * may sound like music in it, not even a weak beat: the model has no song yet to hear on.
         */
        private fun jingleBefore(start: Int, limit: Double): Pair<Double, Int>? {
            val gap = gapAfter(beats[start], limit) ?: return null
            val until = beatAt(gap.first)
            if (!isJingle(start, until + 1, beats[start], gap.first, music)) return null
            return Pair(gap.second, beatAt(gap.second))
        }

        /**
         * [jingleBefore] at the song's end: a short stretch up to beat [end] after a gap. After the
         * song, the model often hears its beat go on faintly for a while, so only a strong beat counts.
         */
        private fun jingleAfter(end: Int, limit: Double): Pair<Double, Int>? {
            val gap = gapBefore(beats[end + 1], limit) ?: return null
            val from = beatAt(gap.second)
            if (!isJingle(from, end + 1, gap.second, beats[end + 1], strongMusic)) return null
            return Pair(gap.first, beatAt(gap.first))
        }

        /**
         * Whether beats from..until-1 (sounding from [start] to [stop] seconds) are a jingle: short,
         * with a few strong attacks, and at most [MAX_MUSIC_SHARE] of its beats [musical].
         */
        private fun isJingle(from: Int, until: Int, start: Double, stop: Double, musical: BooleanArray): Boolean {
            var seconds = 0.0
            for (frame in features.frameAt(start) until features.frameAt(stop)) {
                if (levels.smooth[frame] >= levels.loud - GAP_DB) seconds += 1 / features.frameRate
            }
            val attackCount = onsets.count { it.time >= start && it.time < stop && it.strength >= JINGLE_STRENGTH }
            var soundingBeats = 0
            var musicBeats = 0
            for (i in max(0, from) until min(count, until)) {
                if (!sounding[i]) continue
                soundingBeats++
                if (musical[i]) musicBeats++
            }
            return seconds in MIN_JINGLE_SECONDS..JINGLE_SECONDS && attackCount >= JINGLE_ATTACKS &&
                musicBeats <= MAX_MUSIC_SHARE * soundingBeats
        }

        /** The first gap (start, end seconds) of near-silence after [from] that ends by [limit]. */
        private fun gapAfter(from: Double, limit: Double): Pair<Double, Double>? {
            val need = (GAP_SECONDS * features.frameRate).roundToInt()
            var run = 0
            var frame = features.frameAt(from)
            val last = features.frameAt(limit)
            var heard = false
            while (frame <= last) {
                if (levels.smooth[frame] < levels.loud - GAP_DB) {
                    run++
                } else {
                    if (heard && run >= need) return Pair(features.timeOf(frame - run), features.timeOf(frame))
                    heard = true
                    run = 0
                }
                frame++
            }
            return null
        }

        /** The last gap (start, end seconds) of near-silence before [to] that starts after [limit]. */
        private fun gapBefore(to: Double, limit: Double): Pair<Double, Double>? {
            val need = (GAP_SECONDS * features.frameRate).roundToInt()
            var run = 0
            var frame = features.frameAt(to)
            val first = features.frameAt(limit)
            var heard = false
            while (frame >= first) {
                if (levels.smooth[frame] < levels.loud - GAP_DB) {
                    run++
                } else {
                    if (heard && run >= need) return Pair(features.timeOf(frame + 1), features.timeOf(frame + 1 + run))
                    heard = true
                    run = 0
                }
                frame--
            }
            return null
        }

        /** The beat that [time] is in. */
        private fun beatAt(time: Double): Int = grid.positionAt(time).toInt().coerceIn(0, count - 1)

        /** Share of music among the next [WINDOW_BEATS] sounding beats from beat [i] on. */
        private fun shareAhead(i: Int): Double {
            var seen = 0
            var musical = 0
            var k = i
            while (k < count && seen < WINDOW_BEATS) {
                if (sounding[k]) {
                    seen++
                    if (music[k]) musical++
                }
                k++
            }
            return if (seen == 0) 0.0 else musical.toDouble() / seen
        }

        /** Share of music among the last [WINDOW_BEATS] sounding beats up to beat [i]. */
        private fun shareBehind(i: Int): Double {
            var seen = 0
            var musical = 0
            var k = i
            while (k >= 0 && seen < WINDOW_BEATS) {
                if (sounding[k]) {
                    seen++
                    if (music[k]) musical++
                }
                k--
            }
            return if (seen == 0) 0.0 else musical.toDouble() / seen
        }
    }

    /** Index of the first value in the sorted [values] that is at least [key]. */
    private fun lowerBound(values: DoubleArray, key: Double): Int {
        var low = 0
        var high = values.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (values[middle] < key) low = middle + 1 else high = middle
        }
        return low
    }

    private const val SILENCE_DB = -60f
    private const val SMOOTH_FRAMES = 5

    /** A note: an onset this strong, with a frame this loud from a little before it to a little after. */
    const val NOTE_STRENGTH = 0.1f
    private const val NOTE_BEFORE_SECONDS = 0.02
    private const val NOTE_AFTER_SECONDS = 0.1

    /** The first note is at most this far under the song's loud level, the last at most this far. */
    const val START_NOTE_DB = 30.0
    const val END_NOTE_DB = 25.0

    /** The last note isn't an echo: this much quieter than a note at most this long before it. */
    const val ECHO_DB = 15.0
    const val ECHO_SECONDS = 1.5

    /** The span starts this long before the first note (at least [MIN_LEAD_SECONDS] when talk ends right before it). */
    const val LEAD_IN_SECONDS = 0.75
    const val MIN_LEAD_SECONDS = 0.4

    /** The span ends when the sound has died away this far under the loud level, this long after the last note at the least and the most. */
    const val AUDIBLE_DB = 35.0
    const val MIN_TAIL_SECONDS = 0.5
    const val MAX_TAIL_SECONDS = 2.0

    /** Talk and noise are looked for this far into the song's sound from either end, at most this share of it. */
    const val EDGE_SECONDS = 90.0
    const val EDGE_SHARE = 0.4

    /** The model hears a beat: a tracked beat in the grid's beat (from a little before it) with this logit. */
    private const val HIT_REACH_SECONDS = 0.07
    private const val HIT_REACH_SHARE = 0.2
    const val HIT_LOGIT = 0.5

    /** A strong beat: this share of the song's median logit. */
    const val STRONG_SHARE = 0.4

    /** Tonal sound: this share of its pitch frames (from a little before the beat to a little after) hold a clear new note. */
    const val TONAL_SHARE = 0.6
    private const val TONAL_MARGIN_SECONDS = 0.1

    /** A rhythm: the attacks over this many beats correlate this well with themselves a beat or two later. */
    const val RHYTHM_BEATS = 6
    const val RHYTHM = 0.3
    private const val MIN_RHYTHM_FRAMES = 50

    /** The music starts where this share of the next this many sounding beats are music. */
    const val WINDOW_BEATS = 8
    const val WINDOW_SHARE = 0.3

    /** Talk or noise: at least this long, at most this share of music beats, at least this many attacks a second. */
    const val MIN_TALK_SECONDS = 2.0
    const val MAX_MUSIC_SHARE = 0.2
    const val BUSY_ATTACKS = 1.5

    /** A jingle: this much sound at the least and the most, with at least this many attacks this strong. */
    private const val MIN_JINGLE_SECONDS = 0.5
    const val JINGLE_SECONDS = 8.0
    const val JINGLE_ATTACKS = 3
    const val JINGLE_STRENGTH = 0.5f

    /** A gap: this long, this far under the loud level. */
    const val GAP_SECONDS = 0.5
    const val GAP_DB = 30.0

    /** At most this share of the song's sound is left out as talk, noise and jingles; at most this many jingles at each end. */
    const val MAX_CUT_SHARE = 0.4
    private const val MAX_JINGLES = 8
}
