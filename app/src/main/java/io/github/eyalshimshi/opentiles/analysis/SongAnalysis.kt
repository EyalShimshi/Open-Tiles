package io.github.eyalshimshi.opentiles.analysis

import io.github.eyalshimshi.opentiles.game.Chart
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** A song's audio as 16-bit mono at [LogMel.SAMPLE_RATE] (22,050 Hz): what the analysis works on. */
class MonoAudio(val samples: ShortArray, val length: Int) {
    val seconds: Double get() = length.toDouble() / LogMel.SAMPLE_RATE
}

/**
 * Collects [MonoAudio] from decoded audio of any sample rate and channel count: channels are
 * averaged (as Beat This! does) and the rate converted to 22,050 Hz. Keeps at most [maxSeconds].
 */
class MonoCollector(sourceRate: Int, channels: Int, private val maxSeconds: Int) {
    private val downmixer = Downmixer(channels, 1)
    private val resampler = Resampler(sourceRate, LogMel.SAMPLE_RATE)
    private var samples = ShortArray(LogMel.SAMPLE_RATE * 30)
    private var length = 0
    private val limit = LogMel.SAMPLE_RATE * maxSeconds

    val isFull: Boolean get() = length >= limit

    /** Adds interleaved 16-bit samples. */
    fun push(chunk: ShortArray, count: Int = chunk.size) {
        downmixer.process(chunk, count) { mono, frames -> resampler.push(mono, frames, ::append) }
    }

    fun finish(): MonoAudio {
        resampler.finish(::append)
        return MonoAudio(samples, length)
    }

    private fun append(values: FloatArray, count: Int) {
        val room = minOf(count, limit - length)
        if (room <= 0) return
        if (samples.size < length + room) samples = samples.copyOf(max(length + room, minOf(limit, samples.size * 2)))
        for (i in 0 until room) {
            samples[length + i] = (values[i] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
        length += room
    }
}

/** What the analysis made, how it found the beat, and what it heard (kept for remaking the charts). */
class AnalysisResult(val chart: Chart, val beatSource: String, val sounds: SongSounds)

/**
 * The whole analysis of a song: sound features and attacks, the beat grid (Beat This! when its
 * model is available, else the built-in tracker), then the charts.
 */
object SongAnalysis {

    const val NEURAL = "Beat This!"
    const val SIMPLE = "built-in tracker"

    /**
     * Analyzes [audio]. [tracker] finds the beats (null: the built-in tracker); [tunings] are Tile
     * Lab's, one per level. [onProgress] gets 0 to 1 and may throw [CancellationException] to stop.
     */
    fun analyze(
        audio: MonoAudio,
        tracker: BeatTracking?,
        seed: Long,
        tunings: LevelTunings = LevelTunings(),
        onProgress: (Double) -> Unit,
    ): AnalysisResult {
        val features = features(audio)
        val onsets = OnsetDetector.detect(features)
        onProgress(FEATURES_DONE)
        var neural: Pair<BeatGrid, PickedBeats>? = null
        if (tracker != null) {
            try {
                val mel = LogMel.compute(audio.samples, audio.length) { onProgress(FEATURES_DONE + (MEL_DONE - FEATURES_DONE) * it) }
                val activations = tracker.activations(mel, LogMel.frameCount(audio.length)) { onProgress(MEL_DONE + (MODEL_DONE - MEL_DONE) * it) }
                neural = neuralGrid(activations, features, onsets)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                neural = null
            } catch (e: Error) {
                // Out of memory on a phone: the built-in tracker instead. Other errors go on.
                if (e::class.simpleName != "OutOfMemoryError") throw e
                neural = null
            }
        }
        onProgress(MODEL_DONE)
        val result = conclude(audio, features, onsets, neural?.first, neural?.second, seed, tunings)
        onProgress(1.0)
        return result
    }

    /**
     * The beat grid made of the model's [activations] (Beat This!), with the beats picked from
     * them; null when no grid can be made of them. The analysis's middle step, which the web
     * version (web/engine) runs with the model in the browser.
     */
    internal fun neuralGrid(activations: BeatActivations, features: Features, onsets: List<Onset>): Pair<BeatGrid, PickedBeats>? {
        val picked = BeatPicker.pick(activations)
        val grid = BeatGridBuilder.build(picked.beats, picked.downbeats, features.durationSeconds, features, onsets, picked.beatLogits) ?: return null
        return Pair(grid, picked)
    }

    /**
     * The analysis's last step: the charts and what was heard, from the model's [grid] (and its
     * [raw] beats), or from the built-in tracker's when [grid] is null.
     */
    internal fun conclude(
        audio: MonoAudio,
        features: Features,
        onsets: List<Onset>,
        grid: BeatGrid?,
        raw: PickedBeats?,
        seed: Long,
        tunings: LevelTunings,
    ): AnalysisResult {
        val source = if (grid != null) NEURAL else SIMPLE
        val beats = grid ?: simpleGrid(features, onsets)
        val chart = ChartGenerator.generate(features, beats, onsets, seed, tunings)
        val sounds = SongSounds(
            features = features,
            grid = beats,
            onsets = onsets,
            loudnessDb = SongSounds.loudnessDb(features.energy),
            peakDb = SongSounds.peakDb(audio.samples, audio.length),
            beatSource = source,
            rawBeats = raw?.beats ?: DoubleArray(0),
            rawDownbeats = raw?.downbeats ?: DoubleArray(0),
            rawBeatLogits = raw?.beatLogits ?: FloatArray(0),
        )
        return AnalysisResult(chart, source, sounds)
    }

    /** The sound features of [audio] (the analysis's first step, with the attacks). */
    internal fun features(audio: MonoAudio): Features {
        val extractor = FeatureExtractor(LogMel.SAMPLE_RATE)
        val chunk = FloatArray(CHUNK)
        var position = 0
        while (position < audio.length) {
            val count = minOf(CHUNK, audio.length - position)
            for (i in 0 until count) chunk[i] = audio.samples[position + i] / 32768f
            extractor.push(chunk, count)
            position += count
        }
        return extractor.finish()
    }

    /** The beat grid from the built-in tracker (Ellis's dynamic programming), when the model can't run. */
    internal fun simpleGrid(features: Features, onsets: List<Onset>): BeatGrid {
        val onset = onsetStrength(features.flux, features.frameRate)
        val bpm = TempoEstimator.estimate(onset, features.frameRate)
        val beats = BeatTracker.track(onset, features.frameRate, bpm).map { features.timeOf(it) }.toDoubleArray()
        return BeatGridBuilder.build(beats, DoubleArray(0), features.durationSeconds, features, onsets)
            ?: evenGrid(bpm, features.durationSeconds)
    }

    private fun evenGrid(bpm: Double, duration: Double): BeatGrid {
        val step = 60.0 / bpm
        val count = max(2, ceil(duration / step).toInt() + 1)
        return BeatGrid(DoubleArray(count) { it * step }, downbeat = 0, beatsPerBar = 4, steady = true)
    }

    private const val CHUNK = 8192
    // Shares of the progress: the features and attacks, the spectrogram, the model (the web version reports the same).
    internal const val FEATURES_DONE = 0.05
    internal const val MEL_DONE = 0.10
    internal const val MODEL_DONE = 0.92
}
