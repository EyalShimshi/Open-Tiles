package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.net.Uri
import io.github.eyalshimshi.opentiles.analysis.AnalysisResult
import io.github.eyalshimshi.opentiles.analysis.BeatTracking
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.MonoCollector
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The song is too short to make tiles from. */
class TooShortException : Exception("Too short")

/** Decodes a song and makes its charts, off the main thread. */
object SongAnalyzer {

    private const val MIN_SECONDS = 10.0
    private const val MAX_SECONDS = 15 * 60
    /** Share of the progress bar for decoding; the rest is the analysis. */
    private const val DECODING_SHARE = 0.25

    /**
     * Makes the charts for the audio at [uri], finding the beat with [tracker] (null: the built-in
     * tracker), with Tile Lab's [tunings]. [onProgress] gets 0 to 99 (from a background thread).
     * Throws if the file can't be read or is too short.
     */
    suspend fun analyze(
        context: Context,
        uri: Uri,
        seed: Long,
        tracker: BeatTracking?,
        tunings: LevelTunings,
        onProgress: (Int) -> Unit,
    ): AnalysisResult =
        withContext(Dispatchers.Default) {
            val audio = PcmReader.open(context, uri).use { reader ->
                var chunk = reader.readChunk() ?: throw UnsupportedAudioException("No audio in the file")
                val collector = MonoCollector(reader.sampleRate, reader.channels, MAX_SECONDS)
                var lastProgress = -1
                while (true) {
                    ensureActive()
                    collector.push(chunk)
                    if (reader.durationUs > 0) {
                        val progress = (DECODING_SHARE * 100 * reader.positionUs / reader.durationUs).roundToInt().coerceIn(0, 99)
                        if (progress != lastProgress) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                    if (collector.isFull) break
                    chunk = reader.readChunk() ?: break
                }
                collector.finish()
            }
            if (audio.seconds < MIN_SECONDS) throw TooShortException()
            var lastProgress = -1
            SongAnalysis.analyze(audio, tracker, seed, tunings) { share ->
                ensureActive()
                val progress = (100 * (DECODING_SHARE + (1 - DECODING_SHARE) * share)).roundToInt().coerceIn(0, 99)
                if (progress != lastProgress) {
                    lastProgress = progress
                    onProgress(progress)
                }
            }
        }
}
