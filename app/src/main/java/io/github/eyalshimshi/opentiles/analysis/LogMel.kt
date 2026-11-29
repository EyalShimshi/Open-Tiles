package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The log-mel spectrogram Beat This! listens to, matched to its preprocessing (torchaudio's
 * MelSpectrogram): 22,050 Hz mono; 1024-point frames every 441 samples (50 per second), centered,
 * with the signal mirrored at both ends; a periodic Hann window; magnitudes divided by √1024;
 * 128 triangular Slaney-scale mel bands from 30 Hz to 11 kHz without normalization; then
 * log(1 + 1000 x).
 */
object LogMel {
    const val SAMPLE_RATE = 22_050
    const val FFT_SIZE = 1024
    const val HOP = 441
    const val BANDS = 128
    const val FRAMES_PER_SECOND = 50.0

    private const val MIN_HZ = 30.0
    private const val MAX_HZ = 11_000.0
    private const val LOG_GAIN = 1000.0
    private const val BINS = FFT_SIZE / 2 + 1

    // The Slaney mel scale: linear below 1 kHz, logarithmic above. Declared before the filters use it.
    private const val SLANEY_STEP_HZ = 200.0 / 3
    private const val SLANEY_BREAK_HZ = 1000.0
    private const val SLANEY_BREAK_MEL = SLANEY_BREAK_HZ / SLANEY_STEP_HZ
    private val SLANEY_LOG_STEP = ln(6.4) / 27.0

    /** For each band: its first FFT bin and its weights from there on. */
    private val firstBin = IntArray(BANDS)
    private val weights: Array<FloatArray>

    init {
        val binHz = DoubleArray(BINS) { it * (SAMPLE_RATE / 2).toDouble() / (BINS - 1) }
        val lowMel = hzToMel(MIN_HZ)
        val highMel = hzToMel(MAX_HZ)
        val edges = DoubleArray(BANDS + 2) { melToHz(lowMel + (highMel - lowMel) * it / (BANDS + 1)) }
        weights = Array(BANDS) { band ->
            val full = DoubleArray(BINS) { bin ->
                val rising = (binHz[bin] - edges[band]) / (edges[band + 1] - edges[band])
                val falling = (edges[band + 2] - binHz[bin]) / (edges[band + 2] - edges[band + 1])
                max(0.0, min(rising, falling))
            }
            val first = full.indexOfFirst { it > 0.0 }.coerceAtLeast(0)
            val last = full.indexOfLast { it > 0.0 }.coerceAtLeast(first)
            firstBin[band] = first
            FloatArray(last - first + 1) { full[first + it].toFloat() }
        }
    }

    /** Frames for [samples] samples: one every [HOP], the first centered on sample 0. */
    fun frameCount(samples: Int): Int = 1 + samples / HOP

    /**
     * The spectrogram of the first [length] samples of [signal] (22,050 Hz, 16-bit), as
     * frames x [BANDS] values, frame after frame. [onProgress] gets 0 to 1.
     */
    fun compute(signal: ShortArray, length: Int, onProgress: (Double) -> Unit = {}): FloatArray {
        val frames = frameCount(length)
        val out = FloatArray(frames * BANDS)
        val fft = Fft(FFT_SIZE)
        val frame = FloatArray(FFT_SIZE)
        val magnitudes = FloatArray(fft.bins)
        val scale = 1.0 / sqrt(FFT_SIZE.toDouble()) / 32768.0
        for (index in 0 until frames) {
            val start = index * HOP - FFT_SIZE / 2
            for (i in 0 until FFT_SIZE) frame[i] = signal[reflect(start + i, length)].toFloat()
            fft.magnitudes(frame, magnitudes)
            val base = index * BANDS
            for (band in 0 until BANDS) {
                val bandWeights = weights[band]
                val first = firstBin[band]
                var sum = 0.0
                for (k in bandWeights.indices) sum += bandWeights[k] * magnitudes[first + k]
                out[base + band] = ln(1.0 + LOG_GAIN * sum * scale).toFloat()
            }
            if (index % PROGRESS_EVERY == 0) onProgress(index.toDouble() / frames)
        }
        return out
    }

    /** The sample index for position [i] when the signal is mirrored at both ends (torch "reflect"). */
    private fun reflect(i: Int, length: Int): Int {
        if (length <= 1) return 0
        var position = i
        while (position < 0 || position >= length) {
            position = if (position < 0) -position else 2 * (length - 1) - position
        }
        return position
    }

    private fun hzToMel(hz: Double): Double =
        if (hz < SLANEY_BREAK_HZ) hz / SLANEY_STEP_HZ else SLANEY_BREAK_MEL + ln(hz / SLANEY_BREAK_HZ) / SLANEY_LOG_STEP

    private fun melToHz(mel: Double): Double =
        if (mel < SLANEY_BREAK_MEL) mel * SLANEY_STEP_HZ else SLANEY_BREAK_HZ * exp(SLANEY_LOG_STEP * (mel - SLANEY_BREAK_MEL))

    private const val PROGRESS_EVERY = 500
}
