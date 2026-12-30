@file:OptIn(ExperimentalJsExport::class)

package io.github.eyalshimshi.opentiles.web

import io.github.eyalshimshi.opentiles.analysis.BeatActivations
import io.github.eyalshimshi.opentiles.analysis.BeatGrid
import io.github.eyalshimshi.opentiles.analysis.BeatWindows
import io.github.eyalshimshi.opentiles.analysis.Features
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.LogMel
import io.github.eyalshimshi.opentiles.analysis.MonoAudio
import io.github.eyalshimshi.opentiles.analysis.MonoCollector
import io.github.eyalshimshi.opentiles.analysis.Onset
import io.github.eyalshimshi.opentiles.analysis.OnsetDetector
import io.github.eyalshimshi.opentiles.analysis.PickedBeats
import io.github.eyalshimshi.opentiles.analysis.SongAnalysis
import io.github.eyalshimshi.opentiles.game.Chart
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport

/**
 * The app's analysis of a song (SongAnalyzer and SongAnalysis), in steps, so that JavaScript can run
 * the Beat This! model between them (with ONNX Runtime Web, or Node):
 * 1. [push] the decoded audio (16-bit, interleaved; at most 15 minutes are kept);
 * 2. [prepare]: the sound features, the attacks and, for the model, the spectrogram; returns how
 *    many windows the model is to run (0 without it); throws Error("too-short") under 10 s;
 * 3. for each window, in any order: run the model on [windowInput] ([1, [windowLength], 128]) and
 *    give its "beat" and "downbeat" logits to [acceptWindow]; where windows overlap the earlier
 *    one wins, as in the app;
 * 4. [finish]: the beat grid (the model's when every window came back, else the built-in
 *    tracker's, as the app does when the model fails) and the charts, as JSON.
 */
@JsExport
class AnalysisJob(sourceRate: Int, channels: Int, seed: Int) {

    private val seed: Long = seed.toLong()
    private val collector = MonoCollector(sourceRate, channels, MAX_SECONDS)
    private var audio: MonoAudio? = null
    private var features: Features? = null
    private var onsets: List<Onset> = emptyList()
    private var mel: FloatArray? = null
    private var frames = 0
    private var starts: List<Int> = emptyList()
    private var beatWindows: Array<FloatArray?> = emptyArray()
    private var downbeatWindows: Array<FloatArray?> = emptyArray()

    /** Adds decoded audio: 16-bit samples, the channels interleaved. */
    fun push(interleaved: ShortArray) {
        check(audio == null) { "Already prepared" }
        if (!collector.isFull) collector.push(interleaved)
    }

    /**
     * Works out the sound features and attacks and, when [useModel], the spectrogram the model
     * reads. [onProgress] gets the share of the whole analysis done (0 to 1; the model's windows
     * then take it from 0.10 to 0.92). Returns the number of model windows (0 without the model).
     */
    fun prepare(useModel: Boolean, onProgress: (Double) -> Unit): Int {
        check(audio == null) { "Already prepared" }
        val audio = collector.finish().also { this.audio = it }
        if (audio.seconds < MIN_SECONDS) throw IllegalStateException(TOO_SHORT)
        val features = SongAnalysis.features(audio).also { this.features = it }
        onsets = OnsetDetector.detect(features)
        onProgress(SongAnalysis.FEATURES_DONE)
        if (!useModel) return 0
        return try {
            mel = LogMel.compute(audio.samples, audio.length) {
                onProgress(SongAnalysis.FEATURES_DONE + (SongAnalysis.MEL_DONE - SongAnalysis.FEATURES_DONE) * it)
            }
            frames = LogMel.frameCount(audio.length)
            starts = BeatWindows.starts(frames)
            beatWindows = arrayOfNulls(starts.size)
            downbeatWindows = arrayOfNulls(starts.size)
            onProgress(SongAnalysis.MEL_DONE)
            starts.size
        } catch (e: Exception) {
            mel = null
            starts = emptyList()
            0
        }
    }

    /** The model's input for window [i]: [windowLength] frames of 128 mel bands, frame by frame. */
    fun windowInput(i: Int): FloatArray = BeatWindows.input(checkNotNull(mel) { "No spectrogram" }, frames, starts[i])

    /** How many frames window [i] has (the model's input and output length). */
    fun windowLength(i: Int): Int = BeatWindows.length(frames, starts[i])

    /** The model's output for window [i]: its "beat" and "downbeat" logits, one per frame. */
    fun acceptWindow(i: Int, beat: FloatArray, downbeat: FloatArray) {
        val length = windowLength(i)
        require(beat.size >= length && downbeat.size >= length) { "Window $i has $length frames" }
        beatWindows[i] = beat
        downbeatWindows[i] = downbeat
    }

    /**
     * The charts, as JSON: {chart: "<the chart's JSON, as the app writes it>", beatSource, bpm,
     * loudnessDb, peakDb, durationMs, playFromMs, playToMs}.
     */
    fun finish(): String {
        val audio = checkNotNull(audio) { "Not prepared" }
        val features = checkNotNull(features)
        var neural: Pair<BeatGrid, PickedBeats>? = null
        if (starts.isNotEmpty() && beatWindows.all { it != null } && downbeatWindows.all { it != null }) {
            try {
                neural = SongAnalysis.neuralGrid(stitched(), features, onsets)
            } catch (e: Exception) {
                neural = null
            }
        }
        mel = null
        val result = SongAnalysis.conclude(audio, features, onsets, neural?.first, neural?.second, seed, LevelTunings())
        val chart = result.chart
        return buildJsonObject {
            put("chart", chartJson.encodeToString(Chart.serializer(), chart))
            put("beatSource", result.beatSource)
            put("bpm", chart.bpm)
            put("loudnessDb", result.sounds.loudnessDb)
            put("peakDb", result.sounds.peakDb)
            put("durationMs", chart.durationMs)
            put("playFromMs", chart.playFromMs)
            put("playToMs", chart.playToMs)
        }.toString()
    }

    /** The song's logits from the windows: later windows first, so that where they overlap the earlier one wins (as BeatThisModel). */
    private fun stitched(): BeatActivations {
        val beat = FloatArray(frames) { BeatWindows.NO_BEAT }
        val downbeat = FloatArray(frames) { BeatWindows.NO_BEAT }
        for (i in starts.indices.reversed()) {
            BeatWindows.place(starts[i], windowLength(i), beatWindows[i]!!, downbeatWindows[i]!!, beat, downbeat)
        }
        return BeatActivations(beat, downbeat)
    }
}

/** As the app's SongAnalyzer: songs shorter than this make no tiles; longer, only this much is analyzed. */
private const val MIN_SECONDS = 10.0
private const val MAX_SECONDS = 15 * 60
private const val TOO_SHORT = "too-short"
