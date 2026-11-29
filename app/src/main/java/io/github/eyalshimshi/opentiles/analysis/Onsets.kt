package io.github.eyalshimshi.opentiles.analysis

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * A note or drum attack. [strength] (about 0 to 1.5) is the onset's size relative to the song's
 * strongest, already weighted by [persistence]: how much of the new sound is still there 40 to 80 ms
 * later, so clicks, crackle and other sounds without musical content count for little. [low] and
 * [high] are the bass and treble parts of the attack.
 */
class Onset(val time: Double, val strength: Float, val low: Float, val high: Float, val persistence: Float)

/** Finds attacks in the spectral flux: peaks clearly above their surroundings. */
object OnsetDetector {

    private const val PRE_MAX = 3
    private const val POST_MAX = 3
    private const val PRE_AVERAGE = 9
    private const val POST_AVERAGE = 6
    private const val DELTA = 0.06f
    private const val MIN_VALUE = 0.04f
    private const val MIN_GAP_FRAMES = 4
    private const val SILENCE_DB = -55.0

    fun detect(features: Features): List<Onset> {
        val n = features.frameCount
        if (n < 3) return emptyList()
        val active = activeFrames(features)
        val total = normalize(features.flux, active)
        val low = normalize(features.lowFlux, active)
        val high = normalize(features.highFlux, active)
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + total[i]
        val out = ArrayList<Onset>()
        var last = -MIN_GAP_FRAMES - 1
        for (t in 0 until n) {
            val value = total[t]
            if (value < MIN_VALUE || !active[t]) continue
            var isMax = true
            for (k in max(0, t - PRE_MAX)..min(n - 1, t + POST_MAX)) {
                if (total[k] > value || (total[k] == value && k < t)) {
                    isMax = false
                    break
                }
            }
            if (!isMax) continue
            val from = max(0, t - PRE_AVERAGE)
            val to = min(n, t + POST_AVERAGE + 1)
            if (value < (prefix[to] - prefix[from]) / (to - from) + DELTA) continue
            if (t - last <= MIN_GAP_FRAMES) continue
            last = t
            val offset = if (t in 1 until n - 1) parabolicOffset(total[t - 1], value, total[t + 1]) else 0.0
            val persistence = persistence(features, t)
            out.add(
                Onset(
                    time = max(0.0, features.timeOf(t) + offset / features.frameRate),
                    strength = value * (0.4f + 0.6f * persistence),
                    low = localMax(low, t),
                    high = localMax(high, t),
                    persistence = persistence,
                ),
            )
        }
        return out
    }

    /** Frames that aren't (nearly) digital silence, widened by 40 ms so attacks after silence count. */
    private fun activeFrames(features: Features): BooleanArray {
        val n = features.frameCount
        val loud = BooleanArray(n) { 20 * log10(features.energy[it] + 1e-9) > SILENCE_DB }
        val active = BooleanArray(n)
        for (t in 0 until n) {
            if (!loud[t]) continue
            for (k in max(0, t - 4)..min(n - 1, t + 4)) active[k] = true
        }
        return active
    }

    /** [values] divided by their 99th percentile over active frames, capped at 1.5. */
    private fun normalize(values: FloatArray, active: BooleanArray): FloatArray {
        val kept = ArrayList<Double>(values.size)
        for (i in values.indices) if (active[i]) kept.add(values[i].toDouble())
        val reference = max(percentile(kept.toDoubleArray(), 0.99), 1e-6)
        return FloatArray(values.size) { min(values[it] / reference.toFloat(), 1.5f) }
    }

    /**
     * 0 to 1: how much of the level rise at frame [t] is still there 40 to 80 ms later, per band
     * group (bass, middle, treble), weighted by each group's share of the flux.
     */
    internal fun persistence(features: Features, t: Int): Float {
        var weighted = 0f
        var total = 0f
        for (group in 0..2) {
            val flux = when (group) {
                0 -> features.lowFlux[t]
                1 -> features.midFlux[t]
                else -> features.highFlux[t]
            }
            if (flux <= 1e-6f) continue
            val level = when (group) {
                0 -> features.lowLevel
                1 -> features.midLevel
                else -> features.highLevel
            }
            val rise = average(level, t + 4, t + 8) - average(level, t - 6, t - 2)
            weighted += flux * (rise / flux).coerceIn(0f, 1f)
            total += flux
        }
        return if (total > 0f) weighted / total else 0f
    }

    private fun average(values: FloatArray, from: Int, to: Int): Float {
        val low = from.coerceIn(0, values.size - 1)
        val high = to.coerceIn(0, values.size - 1)
        var sum = 0f
        for (i in low..high) sum += values[i]
        return sum / (high - low + 1)
    }

    private fun localMax(values: FloatArray, t: Int): Float {
        var most = 0f
        for (k in max(0, t - 1)..min(values.size - 1, t + 1)) most = max(most, values[k])
        return most
    }

    /** Where the parabola through three values tops, from -0.5 to 0.5 around the middle one. */
    private fun parabolicOffset(before: Float, at: Float, after: Float): Double {
        val curvature = before - 2 * at + after
        if (curvature >= 0f) return 0.0
        return (0.5 * (before - after) / curvature).coerceIn(-0.5, 0.5)
    }
}
