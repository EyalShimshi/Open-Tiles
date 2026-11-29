package io.github.eyalshimshi.opentiles.data

import io.github.eyalshimshi.opentiles.ui.theme.Lab

/** Colors taken from a song's artwork. */
object ArtworkColors {

    private const val HUE_BINS = 36
    private const val MIN_CHROMA = 12.0
    private const val MIN_COLORFUL_SHARE = 0.05

    /**
     * The artwork's dominant colorful hue, as one of its own pixels (the most colorful one of that
     * hue), to seed the game board's colors. Null for grey or nearly grey artwork.
     */
    fun seedColor(pixels: IntArray): Int? {
        val weight = DoubleArray(HUE_BINS)
        val bestChroma = DoubleArray(HUE_BINS)
        val bestPixel = IntArray(HUE_BINS)
        var colorful = 0
        for (argb in pixels) {
            val (lightness, chroma, hue) = Lab.lch(argb)
            if (chroma < MIN_CHROMA || lightness < 15.0 || lightness > 95.0) continue
            val bin = (hue / (360.0 / HUE_BINS)).toInt().coerceIn(0, HUE_BINS - 1)
            weight[bin] += chroma
            if (chroma > bestChroma[bin]) {
                bestChroma[bin] = chroma
                bestPixel[bin] = argb
            }
            colorful++
        }
        if (pixels.isEmpty() || colorful < pixels.size * MIN_COLORFUL_SHARE) return null
        val best = (0 until HUE_BINS).maxByOrNull { bin ->
            weight[(bin + HUE_BINS - 1) % HUE_BINS] + 2 * weight[bin] + weight[(bin + 1) % HUE_BINS]
        } ?: return null
        if (bestChroma[best] > 0.0) return bestPixel[best]
        // The strongest neighbourhood's own bin was empty: take its most colorful neighbour.
        val neighbour = listOf((best + HUE_BINS - 1) % HUE_BINS, (best + 1) % HUE_BINS).maxByOrNull { bestChroma[it] } ?: return null
        return if (bestChroma[neighbour] > 0.0) bestPixel[neighbour] else null
    }
}
