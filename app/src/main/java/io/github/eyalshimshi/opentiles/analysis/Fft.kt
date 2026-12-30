package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Magnitude spectra of real signals: a Hann window and an iterative radix-2 FFT. One instance per
 * frame size; it reuses its buffers, so it isn't thread-safe.
 */
class Fft(val size: Int) {

    init {
        require(size >= 4 && (size and (size - 1)) == 0) { "The FFT size must be a power of two" }
    }

    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val cosTable = DoubleArray(size / 2) { cos(2.0 * PI * it / size) }
    private val sinTable = DoubleArray(size / 2) { sin(2.0 * PI * it / size) }
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2.0 * PI * it / size) }
    private val bitReversed = IntArray(size).also { table ->
        val bits = size.countTrailingZeroBits()
        for (i in 0 until size) {
            var reversed = 0
            var rest = i
            repeat(bits) {
                reversed = (reversed shl 1) or (rest and 1)
                rest = rest ushr 1
            }
            table[i] = reversed
        }
    }

    /** Number of magnitudes [magnitudes] writes: bins 0 to size / 2. */
    val bins: Int get() = size / 2 + 1

    /** Writes the magnitudes of the windowed [frame] (exactly [size] samples) into [out]. */
    fun magnitudes(frame: FloatArray, out: FloatArray) {
        for (i in 0 until size) {
            re[i] = frame[i] * window[i]
            im[i] = 0.0
        }
        transform()
        for (k in 0 until bins) out[k] = sqrt(re[k] * re[k] + im[k] * im[k]).toFloat()
    }

    private fun transform() {
        for (i in 0 until size) {
            val j = bitReversed[i]
            if (j > i) {
                val r = re[i]
                re[i] = re[j]
                re[j] = r
                val m = im[i]
                im[i] = im[j]
                im[j] = m
            }
        }
        var length = 2
        while (length <= size) {
            val half = length / 2
            val step = size / length
            var start = 0
            while (start < size) {
                var k = 0
                for (j in 0 until half) {
                    val wr = cosTable[k]
                    val wi = -sinTable[k]
                    val a = start + j
                    val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    k += step
                }
                start += length
            }
            length *= 2
        }
    }
}
