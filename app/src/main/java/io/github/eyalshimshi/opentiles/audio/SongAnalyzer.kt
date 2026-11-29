package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.net.Uri
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.Downmixer
import io.github.eyalshimshi.opentiles.analysis.FeatureExtractor
import io.github.eyalshimshi.opentiles.game.Chart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The song is too short to make tiles from. */
class TooShortException : Exception("Too short")

/** Decodes a song and makes its charts, off the main thread. */
object SongAnalyzer {

    private const val MIN_SECONDS = 10.0
    private const val MAX_SECONDS = 20 * 60

    /**
     * Makes the charts for the audio at [uri]. [onProgress] gets 0 to 100 as the file is read
     * (from a background thread). Throws if the file can't be read or is too short.
     */
    suspend fun analyze(context: Context, uri: Uri, seed: Long, onProgress: (Int) -> Unit): Chart =
        withContext(Dispatchers.Default) {
            PcmReader.open(context, uri).use { reader ->
                var chunk = reader.readChunk() ?: throw UnsupportedAudioException("No audio in the file")
                // Analysis needs about 22 kHz at most: halve the usual 44.1 and 48 kHz rates.
                val factor = if (reader.sampleRate >= 32_000) 2 else 1
                val downmixer = Downmixer(reader.channels, factor)
                val extractor = FeatureExtractor(reader.sampleRate / factor)
                var lastProgress = -1
                while (true) {
                    ensureActive()
                    downmixer.process(chunk) { samples, count -> extractor.push(samples, count) }
                    if (reader.durationUs > 0) {
                        val progress = (reader.positionUs * 100.0 / reader.durationUs).roundToInt().coerceIn(0, 99)
                        if (progress != lastProgress) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                    if (reader.positionUs > MAX_SECONDS * 1_000_000L) break
                    chunk = reader.readChunk() ?: break
                }
                val features = extractor.finish()
                if (features.durationSeconds < MIN_SECONDS) throw TooShortException()
                ChartGenerator.generate(features, seed)
            }
        }
}
