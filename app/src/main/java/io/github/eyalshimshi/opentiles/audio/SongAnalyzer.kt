package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import io.github.eyalshimshi.opentiles.analysis.AnalysisResult
import io.github.eyalshimshi.opentiles.analysis.BeatTracking
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.MonoCollector
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** The song is too short to make tiles from. */
class TooShortException : Exception("Too short")

/** Decodes a song and makes its charts, off the main thread. */
object SongAnalyzer {

    /**
     * Where analyses run: one thread at background priority (the beat model's own threads, made
     * from it, get the same), so screens and games stay smooth while songs are analyzed (round 6).
     */
    val dispatcher: CoroutineDispatcher = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "analysis").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /** How often a paused analysis looks whether it may go on. */
    private const val PAUSE_POLL_MS = 100L

    /** While gentle (a game is on screen), an analysis rests this many times as long as it worked, at most [GENTLE_MAX_REST_MS] at once. */
    private const val GENTLE_REST = 2L
    private const val GENTLE_MAX_REST_MS = 600L

    private const val MIN_SECONDS = 10.0
    private const val MAX_SECONDS = 15 * 60
    /** Share of the progress bar for decoding; the rest is the analysis. */
    private const val DECODING_SHARE = 0.25

    /**
     * Makes the charts for the audio at [uri], finding the beat with [tracker] (null: the built-in
     * tracker), with Tile Lab's [tunings]. [onProgress] gets 0 to 99 (from a background thread).
     * While [paused] says so (Tap Studio, the calibration), the analysis waits; while [gentle] says
     * so (a game is on screen, round 10), it rests twice as long as it works, so the game keeps its
     * frames. Throws if the file can't be read or is too short.
     */
    suspend fun analyze(
        context: Context,
        uri: Uri,
        seed: Long,
        tracker: BeatTracking?,
        tunings: LevelTunings,
        paused: () -> Boolean = { false },
        gentle: () -> Boolean = { false },
        onProgress: (Int) -> Unit,
    ): AnalysisResult =
        withContext(dispatcher) {
            var workedSince = SystemClock.elapsedRealtime()
            fun waitWhilePaused() {
                while (paused()) {
                    ensureActive()
                    Thread.sleep(PAUSE_POLL_MS)
                    workedSince = SystemClock.elapsedRealtime()
                }
                if (gentle()) {
                    val rest = ((SystemClock.elapsedRealtime() - workedSince) * GENTLE_REST).coerceAtMost(GENTLE_MAX_REST_MS)
                    if (rest > 0) Thread.sleep(rest)
                }
                workedSince = SystemClock.elapsedRealtime()
            }
            val audio = PcmReader.open(context, uri).use { reader ->
                var chunk = reader.readChunk() ?: throw UnsupportedAudioException("No audio in the file")
                val collector = MonoCollector(reader.sampleRate, reader.channels, MAX_SECONDS)
                var lastProgress = -1
                while (true) {
                    ensureActive()
                    waitWhilePaused()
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
                waitWhilePaused()
                val progress = (100 * (DECODING_SHARE + (1 - DECODING_SHARE) * share)).roundToInt().coerceIn(0, 99)
                if (progress != lastProgress) {
                    lastProgress = progress
                    onProgress(progress)
                }
            }
        }
}
