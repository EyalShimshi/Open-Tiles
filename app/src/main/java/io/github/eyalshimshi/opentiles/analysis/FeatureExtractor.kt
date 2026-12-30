package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What the chart generator needs to know about a song. Per 10 ms frame: how much new sound starts
 * (spectral flux), how much of it is bass, and how loud the song is. Per pitch frame (every
 * [pitchStride] frames): the pitch of the strongest note that has just started, and its strength.
 */
class Features(
    /** Frames per second. */
    val frameRate: Double,
    /** The song time, in seconds, that frame 0 stands for. */
    val timeOffset: Double,
    val flux: FloatArray,
    val lowFlux: FloatArray,
    /** Flux from 150 Hz to 2 kHz, and above 2 kHz. */
    val midFlux: FloatArray,
    val highFlux: FloatArray,
    /** Sum of the log band levels below 150 Hz, from 150 Hz to 2 kHz, and above 2 kHz. */
    val lowLevel: FloatArray,
    val midLevel: FloatArray,
    val highLevel: FloatArray,
    val energy: FloatArray,
    val pitchStride: Int,
    /** MIDI note of the strongest new note in each pitch frame, or NaN where none stands out. */
    val newPitch: FloatArray,
    val newPitchStrength: FloatArray,
) {
    val frameCount: Int get() = flux.size

    val durationSeconds: Double get() = frameCount / frameRate

    fun timeOf(frame: Int): Double = timeOffset + frame / frameRate

    fun frameAt(seconds: Double): Int =
        ((seconds - timeOffset) * frameRate).roundToInt().coerceIn(0, max(0, frameCount - 1))

    /**
     * The pitch of a note that starts at [seconds]: the clearest new pitch in the pitch windows that
     * end 30 to 160 ms later (by then the note fills a good part of the window). NaN if none.
     */
    fun newNoteAt(seconds: Double): Float = newNote(seconds).first

    /** How clearly a new pitched note starts at [seconds] (0 when none): see [newNoteAt]. */
    fun newNoteStrength(seconds: Double): Float = newNote(seconds).second

    private fun newNote(seconds: Double): Pair<Float, Float> {
        if (newPitch.isEmpty()) return Pair(Float.NaN, 0f)
        // Pitch frame k is computed on the window that ends with frame k * pitchStride.
        val windowEnd = 1.0 / frameRate
        val first = max(0, ceil((seconds + 0.03 - windowEnd) * frameRate / pitchStride).toInt())
        val last = min(newPitch.size - 1, floor((seconds + 0.16 - windowEnd) * frameRate / pitchStride).toInt())
        var best = Float.NaN
        var bestStrength = 0f
        for (k in first..last) {
            val pitch = newPitch[k]
            if (!pitch.isNaN() && newPitchStrength[k] > bestStrength) {
                best = pitch
                bestStrength = newPitchStrength[k]
            }
        }
        return Pair(best, bestStrength)
    }
}

/**
 * Computes [Features] while a song is being decoded: mono samples go in with [push], in chunks of
 * any size, so the whole song never has to be held in memory.
 *
 * Onsets use SuperFlux (Böck and Widmer, 2013): the rise of a log-magnitude spectrum on semitone
 * bands over the previous frame's maximum of neighbouring bands, so a singer's vibrato doesn't count
 * as new notes. New-note pitches sum the harmonics of what rose since the previous pitch window,
 * so a chord that keeps ringing doesn't hide the melody note played over it.
 */
class FeatureExtractor(val sampleRate: Int) {

    private val hop = (sampleRate / FRAMES_PER_SECOND).coerceAtLeast(1)
    private val onsetFft = Fft(ONSET_FFT_SIZE)
    private val pitchFft = Fft(PITCH_FFT_SIZE)
    private val ring = FloatArray(PITCH_FFT_SIZE)
    private val onsetFrame = FloatArray(ONSET_FFT_SIZE)
    private val pitchFrame = FloatArray(PITCH_FFT_SIZE)
    private val onsetMagnitudes = FloatArray(onsetFft.bins)
    private val pitchMagnitudes = FloatArray(pitchFft.bins)
    private val previousPitchMagnitudes = FloatArray(pitchFft.bins)
    private val rises = FloatArray(pitchFft.bins)

    private val topBin = (MAX_FLUX_HZ * ONSET_FFT_SIZE / sampleRate).toInt().coerceIn(2, onsetFft.bins - 1)

    /** Band of each FFT bin: one per bin in the bass, one per semitone above (empty bands dropped). */
    private val bandOfBin = IntArray(topBin + 1) { -1 }
    private val bandCount: Int
    private val lowBands: Int
    private val highFrom: Int

    init {
        val binHz = sampleRate.toDouble() / ONSET_FFT_SIZE
        var band = -1
        var lastSemitone = Int.MIN_VALUE
        var low = 0
        var midEnd = 0
        for (k in 1..topBin) {
            val semitone = (12 * log2(max(k * binHz, MIN_BAND_HZ) / MIN_BAND_HZ)).roundToInt()
            if (semitone != lastSemitone) {
                band++
                lastSemitone = semitone
                if (k * binHz < LOW_BAND_HZ) low = band + 1
                if (k * binHz < HIGH_BAND_HZ) midEnd = band + 1
            }
            bandOfBin[k] = band
        }
        bandCount = band + 1
        lowBands = low
        highFrom = midEnd
    }

    private val bandMagnitudes = FloatArray(bandCount)
    private val levels = FloatArray(bandCount)
    private val previousLevels = FloatArray(bandCount)

    /** For every candidate note, the FFT bins of its first harmonics. */
    private val harmonicBins: Array<IntArray> = Array(MAX_NOTE - MIN_NOTE + 1) { index ->
        val binHz = sampleRate.toDouble() / PITCH_FFT_SIZE
        val fundamental = 440.0 * 2.0.pow((MIN_NOTE + index - 69) / 12.0)
        (1..HARMONICS)
            .map { harmonic -> (fundamental * harmonic / binHz).roundToInt() }
            .filter { it in 1 until pitchFft.bins - 1 }
            .toIntArray()
    }

    private val flux = FloatList()
    private val lowFlux = FloatList()
    private val midFlux = FloatList()
    private val highFlux = FloatList()
    private val lowLevel = FloatList()
    private val midLevel = FloatList()
    private val highLevel = FloatList()
    private val energy = FloatList()
    private val newPitch = FloatList()
    private val newPitchStrength = FloatList()
    /** Samples pushed so far (an Int, not a Long, which is slow in the web version: 2^31 samples is 27 hours at 22,050 Hz). */
    private var written = 0
    private var sinceHop = 0
    private var hopSquares = 0.0
    private var frames = 0

    /** Adds the next [count] mono samples (-1 to 1). */
    fun push(samples: FloatArray, count: Int = samples.size) {
        for (i in 0 until count) {
            val sample = samples[i]
            ring[written % ring.size] = sample
            written++
            hopSquares += sample * sample
            sinceHop++
            if (sinceHop == hop) {
                sinceHop = 0
                analyzeFrame()
            }
        }
    }

    fun finish(): Features = Features(
        frameRate = sampleRate.toDouble() / hop,
        // A frame's flux peaks when a new sound has just entered its window, about half a hop
        // before the window's end.
        timeOffset = (hop - REFERENCE_LAG_HOPS * hop) / sampleRate.toDouble(),
        flux = flux.toArray(),
        lowFlux = lowFlux.toArray(),
        midFlux = midFlux.toArray(),
        highFlux = highFlux.toArray(),
        lowLevel = lowLevel.toArray(),
        midLevel = midLevel.toArray(),
        highLevel = highLevel.toArray(),
        energy = energy.toArray(),
        pitchStride = PITCH_STRIDE,
        newPitch = newPitch.toArray(),
        newPitchStrength = newPitchStrength.toArray(),
    )

    private fun analyzeFrame() {
        copyLatest(onsetFrame)
        onsetFft.magnitudes(onsetFrame, onsetMagnitudes)
        bandMagnitudes.fill(0f)
        for (k in 1..topBin) bandMagnitudes[bandOfBin[k]] += onsetMagnitudes[k]
        var total = 0.0
        var low = 0.0
        var high = 0.0
        val groupLevels = DoubleArray(3)
        for (b in 0 until bandCount) {
            val level = ln(1f + LOG_GAIN * bandMagnitudes[b])
            levels[b] = level
            val group = if (b < lowBands) 0 else if (b < highFrom) 1 else 2
            groupLevels[group] += level
            var reference = previousLevels[b]
            if (b > 0) reference = max(reference, previousLevels[b - 1])
            if (b + 1 < bandCount) reference = max(reference, previousLevels[b + 1])
            val rise = level - reference
            if (rise > 0f) {
                total += rise
                if (group == 0) low += rise
                if (group == 2) high += rise
            }
        }
        levels.copyInto(previousLevels)
        flux.add(total.toFloat())
        lowFlux.add(low.toFloat())
        midFlux.add((total - low - high).toFloat())
        highFlux.add(high.toFloat())
        lowLevel.add(groupLevels[0].toFloat())
        midLevel.add(groupLevels[1].toFloat())
        highLevel.add(groupLevels[2].toFloat())
        energy.add(sqrt(hopSquares / hop).toFloat())
        hopSquares = 0.0
        if (frames % PITCH_STRIDE == 0) estimateNewPitch()
        frames++
    }

    /** The clearest note among the harmonics that rose since the previous pitch window. */
    private fun estimateNewPitch() {
        copyLatest(pitchFrame)
        pitchFft.magnitudes(pitchFrame, pitchMagnitudes)
        for (k in rises.indices) {
            rises[k] = max(0f, pitchMagnitudes[k] - previousPitchMagnitudes[k])
        }
        pitchMagnitudes.copyInto(previousPitchMagnitudes)
        var best = -1
        var bestScore = 0.0
        var sum = 0.0
        for (index in harmonicBins.indices) {
            var score = 0.0
            var weight = 1.0
            for (bin in harmonicBins[index]) {
                score += weight * max(rises[bin], max(rises[bin - 1], rises[bin + 1]))
                weight *= HARMONIC_WEIGHT
            }
            sum += score
            if (score > bestScore) {
                bestScore = score
                best = index
            }
        }
        val mean = sum / harmonicBins.size
        val clear = best >= 0 && bestScore >= MIN_PITCH_SCORE && bestScore >= mean * MIN_PITCH_CLARITY
        newPitch.add(if (clear) (MIN_NOTE + best).toFloat() else Float.NaN)
        newPitchStrength.add(if (clear) bestScore.toFloat() else 0f)
    }

    /** Copies the latest samples into [into]; before the song starts, they are silence. */
    private fun copyLatest(into: FloatArray) {
        var index = written - into.size
        for (i in into.indices) {
            into[i] = if (index < 0) 0f else ring[index % ring.size]
            index++
        }
    }

    private companion object {
        const val FRAMES_PER_SECOND = 100
        const val ONSET_FFT_SIZE = 1024
        const val PITCH_FFT_SIZE = 4096
        const val PITCH_STRIDE = 4
        const val MIN_BAND_HZ = 40.0
        const val LOW_BAND_HZ = 150.0
        const val HIGH_BAND_HZ = 2000.0
        const val MAX_FLUX_HZ = 10_000.0
        const val LOG_GAIN = 10f
        const val REFERENCE_LAG_HOPS = 0.5
        const val MIN_NOTE = 36
        const val MAX_NOTE = 88
        const val HARMONICS = 6
        const val HARMONIC_WEIGHT = 0.8
        const val MIN_PITCH_SCORE = 1.0
        const val MIN_PITCH_CLARITY = 2.0
    }
}
