package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Changes the sample rate of a mono signal, in chunks of any size: a windowed-sinc low-pass
 * (Kaiser window) evaluated at each output sample's exact position, from a finely sampled table.
 * The pass band ends near 95% of the lower rate's Nyquist frequency, close to soxr's "HQ" setting
 * that Beat This! was trained with.
 */
class Resampler(private val inputRate: Int, private val outputRate: Int) {

    init {
        require(inputRate > 0 && outputRate > 0)
    }

    /** Input samples per output sample. */
    private val step = inputRate.toDouble() / outputRate

    /** The low-pass cutoff as a share of the input rate. */
    private val cutoff = 0.5 * min(1.0, outputRate.toDouble() / inputRate) * ROLLOFF

    /** The filter reaches this many input samples to each side. */
    private val reach = ceil(ZERO_CROSSINGS / (2 * cutoff)).toInt()

    /** The filter at [PHASES] points per input sample, from 0 to [reach]. */
    private val table = FloatArray(reach * PHASES + 2) { index ->
        val x = index.toDouble() / PHASES
        kernel(x).toFloat()
    }

    // Positions are Ints, not Longs (slow in the web version's JavaScript): 2^31 input samples is
    // over 12 hours at 48 kHz, and songs are analyzed up to 15 minutes.

    /** Input samples not yet fully used, starting at input index [bufferStart]. */
    private var buffer = FloatArray(4096)
    private var bufferSize = 0
    private var bufferStart = 0

    /** Position of the next output sample, in input samples. */
    private var nextOutput = 0
    private var output = FloatArray(4096)

    val isIdentity: Boolean get() = inputRate == outputRate

    /** Adds [count] input samples and hands the new output samples to [sink] (valid only during the call). */
    fun push(input: FloatArray, count: Int, sink: (FloatArray, Int) -> Unit) {
        if (isIdentity) {
            sink(input, count)
            return
        }
        ensureBuffer(bufferSize + count)
        input.copyInto(buffer, bufferSize, 0, count)
        bufferSize += count
        produce(final = false, sink)
    }

    /** Ends the signal: the last output samples, with silence after the end. */
    fun finish(sink: (FloatArray, Int) -> Unit) {
        if (isIdentity) return
        produce(final = true, sink)
    }

    private fun produce(final: Boolean, sink: (FloatArray, Int) -> Unit) {
        val available = bufferStart + bufferSize
        var produced = 0
        while (true) {
            val center = nextOutput * step
            val last = floor(center).toInt() + reach
            if (!final && last >= available) break
            if (final && center >= available) break
            if (produced == output.size) output = output.copyOf(output.size * 2)
            output[produced++] = sampleAt(center)
            nextOutput++
        }
        if (produced > 0) sink(output, produced)
        // Keep only what the next output samples still need.
        val keepFrom = floor(nextOutput * step).toInt() - reach - 1
        val drop = (keepFrom - bufferStart).coerceIn(0, bufferSize)
        if (drop > 0) {
            buffer.copyInto(buffer, 0, drop, bufferSize)
            bufferSize -= drop
            bufferStart += drop
        }
    }

    private fun sampleAt(center: Double): Float {
        val first = floor(center).toInt() - reach + 1
        var sum = 0.0
        var index = first
        val end = floor(center).toInt() + reach
        while (index <= end) {
            val local = index - bufferStart
            if (local >= 0 && local < bufferSize) {
                val distance = abs(center - index) * PHASES
                val position = distance.toInt()
                if (position < table.size - 1) {
                    val fraction = (distance - position).toFloat()
                    val weight = table[position] + (table[position + 1] - table[position]) * fraction
                    sum += buffer[local] * weight
                }
            }
            index++
        }
        return sum.toFloat()
    }

    private fun ensureBuffer(size: Int) {
        if (buffer.size < size) buffer = buffer.copyOf(maxOf(size, buffer.size * 2))
    }

    /** The windowed-sinc filter at [x] input samples from the center (unit gain at DC). */
    private fun kernel(x: Double): Double {
        if (x >= reach) return 0.0
        val sinc = if (x < 1e-9) 1.0 else sin(2 * PI * cutoff * x) / (PI * x)
        val ratio = x / reach
        val window = besselI0(KAISER_BETA * sqrt(1 - ratio * ratio)) / besselI0(KAISER_BETA)
        return (if (x < 1e-9) 2 * cutoff else sinc) * window
    }

    private companion object {
        const val ROLLOFF = 0.957
        /** Long enough that the band from about 9.9 to 11.3 kHz is the only transition, like soxr's. */
        const val ZERO_CROSSINGS = 40
        const val PHASES = 256
        const val KAISER_BETA = 8.6

        /** Modified Bessel function of the first kind, order 0 (series). */
        fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            val half = x / 2
            var k = 1
            while (k < 60) {
                term *= (half / k) * (half / k)
                sum += term
                if (term < sum * 1e-12) break
                k++
            }
            return sum
        }
    }
}
