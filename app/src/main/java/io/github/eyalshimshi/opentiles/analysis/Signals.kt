package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The largest value of [values] (one per frame) within [radius] frames of [time] seconds. */
internal fun peakNear(values: FloatArray, features: Features, time: Double, radius: Int): Double {
    if (values.isEmpty()) return 0.0
    val center = features.frameAt(time)
    var best = 0f
    for (frame in max(0, center - radius)..min(values.size - 1, center + radius)) best = max(best, values[frame])
    return best.toDouble()
}

/** [values] (one per frame) at [time] seconds, interpolated between frames; 0 outside the song. */
internal fun valueAt(values: FloatArray, features: Features, time: Double): Double {
    val position = (time - features.timeOffset) * features.frameRate
    if (position < 0 || position > values.size - 1) return 0.0
    val index = floor(position).toInt()
    if (index >= values.size - 1) return values[values.size - 1].toDouble()
    val fraction = position - index
    return values[index] * (1 - fraction) + values[index + 1] * fraction
}

/** Mean of [values] over a window of ±[radius] frames. */
internal fun movingAverage(values: FloatArray, radius: Int): FloatArray {
    val prefix = DoubleArray(values.size + 1)
    for (i in values.indices) prefix[i + 1] = prefix[i] + values[i]
    return FloatArray(values.size) { i ->
        val from = max(0, i - radius)
        val to = min(values.size, i + radius + 1)
        ((prefix[to] - prefix[from]) / (to - from)).toFloat()
    }
}

/** [values] smoothed by a Gaussian of [sigma] frames. */
internal fun gaussianSmooth(values: FloatArray, sigma: Double): FloatArray {
    val radius = max(1, (sigma * 3).roundToInt())
    val kernel = DoubleArray(2 * radius + 1) { val x = (it - radius) / sigma; exp(-0.5 * x * x) }
    val total = kernel.sum()
    return FloatArray(values.size) { i ->
        var sum = 0.0
        for (k in kernel.indices) {
            val j = i + k - radius
            if (j in values.indices) sum += kernel[k] * values[j]
        }
        (sum / total).toFloat()
    }
}

/** Moves [pitch] by octaves to within half an octave of [reference], so octave errors don't jump lanes. */
internal fun foldOctave(pitch: Float, reference: Float): Float {
    if (pitch.isNaN() || reference.isNaN()) return pitch
    var folded = pitch
    while (folded - reference > 6f) folded -= 12f
    while (reference - folded > 6f) folded += 12f
    return folded
}

internal fun percentile(values: DoubleArray, fraction: Double): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sortedArray()
    return sorted[((sorted.size - 1) * fraction).roundToInt()]
}
