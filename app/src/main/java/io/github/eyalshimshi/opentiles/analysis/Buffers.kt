package io.github.eyalshimshi.opentiles.analysis

/** A growable list of floats, without boxing. */
class FloatList(initialCapacity: Int = 1024) {

    private var data = FloatArray(initialCapacity.coerceAtLeast(16))

    var size: Int = 0
        private set

    fun add(value: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = value
    }

    operator fun get(index: Int): Float = data[index]

    fun toArray(): FloatArray = data.copyOf(size)
}

/**
 * Turns interleaved 16-bit audio into mono floats (-1 to 1), and lowers the sample rate by a whole
 * [factor] by averaging neighbouring samples, which is plenty for finding beats and notes. Keeps
 * partial frames between calls, so chunks of any size can be pushed.
 */
class Downmixer(private val channels: Int, private val factor: Int) {

    init {
        require(channels >= 1 && factor >= 1)
    }

    private var output = FloatArray(4096)
    private var frameSum = 0f
    private var channelIndex = 0
    private var pendingSum = 0f
    private var pendingCount = 0

    /** Converts [count] samples and hands the mono result to [sink], valid only during the call. */
    fun process(samples: ShortArray, count: Int = samples.size, sink: (FloatArray, Int) -> Unit) {
        val needed = count / (channels * factor) + 2
        if (output.size < needed) output = FloatArray(needed)
        var produced = 0
        for (i in 0 until count) {
            frameSum += samples[i].toFloat()
            channelIndex++
            if (channelIndex == channels) {
                pendingSum += frameSum / channels
                frameSum = 0f
                channelIndex = 0
                pendingCount++
                if (pendingCount == factor) {
                    output[produced++] = pendingSum / factor / 32768f
                    pendingSum = 0f
                    pendingCount = 0
                }
            }
        }
        if (produced > 0) sink(output, produced)
    }
}
