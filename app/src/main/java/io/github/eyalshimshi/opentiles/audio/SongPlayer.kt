package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.IOException
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Plays a song through an AudioTrack, after [leadInMs] of silence, and says where playback is with
 * the track's presentation timestamps: when each sample actually leaves the speaker or headphones,
 * which is what tiles must line up with. Control it from the main thread; [onProblem] is called
 * there too.
 */
class SongPlayer(
    context: Context,
    private val uri: Uri,
    private val leadInMs: Int,
    /** Song times (ms, increasing) to tick at, mixed into the song itself so they are never late. */
    private val clicksMs: DoubleArray? = null,
    /** Linear gain on the music (even volume and the game's volume), not on the ticks. */
    private val gain: Float = 1f,
    private val onReady: () -> Unit,
    private val onProblem: (Problem) -> Unit,
) {
    enum class Problem { CANT_PLAY, FOCUS_LOST }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val thread = Thread({ decodeAndWrite() }, "OpenTiles-player")

    @Volatile private var track: AudioTrack? = null
    @Volatile private var sampleRate = 44_100
    @Volatile private var released = false
    @Volatile private var playing = false

    private val timestamp = AudioTimestamp()
    private var anchorFrames = 0L
    private var anchorNanos = 0L
    private var anchorValid = false
    private var nextPollNanos = 0L
    private var resumeNanos = 0L
    private var resumeMs = -leadInMs.toDouble()
    private var pausedMs = -leadInMs.toDouble()
    private var focusRequest: AudioFocusRequest? = null

    fun prepare() {
        thread.start()
    }

    fun play() {
        if (released || playing) return
        requestFocus()
        resumeNanos = System.nanoTime()
        resumeMs = pausedMs
        anchorValid = false
        nextPollNanos = 0L
        playing = true
        track?.play()
    }

    fun pause() {
        if (!playing) return
        pausedMs = positionMs(System.nanoTime())
        playing = false
        track?.pause()
    }

    /** Lowers the volume, 0 to 1. */
    fun setVolume(volume: Float) {
        track?.setVolume(volume.coerceIn(0f, 1f))
    }

    fun release() {
        if (released) return
        released = true
        playing = false
        thread.interrupt()
        try {
            thread.join(JOIN_TIMEOUT_MS)
        } catch (ignored: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        track?.let { current ->
            try {
                current.pause()
                current.flush()
            } catch (ignored: IllegalStateException) {
                // Never started.
            }
            current.release()
        }
        track = null
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    /** Song time in ms at [nanoTime] (System.nanoTime); negative during the lead-in. */
    fun positionMs(nanoTime: Long): Double {
        if (!playing) return pausedMs
        val current = track ?: return resumeMs + (nanoTime - resumeNanos) / 1e6
        if (nanoTime >= nextPollNanos) {
            nextPollNanos = nanoTime + if (anchorValid) STABLE_POLL_NANOS else WARM_UP_POLL_NANOS
            if (current.getTimestamp(timestamp) && timestamp.nanoTime > resumeNanos && timestamp.framePosition > 0) {
                anchorFrames = timestamp.framePosition
                anchorNanos = timestamp.nanoTime
                anchorValid = true
            }
        }
        // Until the first timestamp after a (re)start, follow the clock from where playback was.
        if (!anchorValid) return resumeMs + (nanoTime - resumeNanos) / 1e6
        val frames = anchorFrames + (nanoTime - anchorNanos) * sampleRate / 1e9
        return frames * 1000.0 / sampleRate - leadInMs
    }

    private fun decodeAndWrite() {
        try {
            PcmReader.open(appContext, uri).use { reader ->
                var chunk = reader.readChunk() ?: throw IOException("No audio in the file")
                val sourceChannels = reader.channels
                val channels = min(sourceChannels, 2)
                val rate = reader.sampleRate
                sampleRate = rate
                val created = createTrack(rate, channels)
                track = created
                if (released) return
                if (playing) created.play()
                mainHandler.post { if (!released) onReady() }
                write(ShortArray(rate * leadInMs / 1000 * channels))
                val tick = if (clicksMs != null) tickSound(rate) else null
                var songFrame = 0L
                while (!released) {
                    val data = if (sourceChannels > 2) firstTwoChannels(chunk, sourceChannels) else chunk
                    if (gain != 1f) applyGain(data)
                    if (tick != null && clicksMs != null) mixTicks(data, channels, songFrame, rate, clicksMs, tick)
                    write(data)
                    songFrame += data.size / channels
                    chunk = reader.readChunk() ?: break
                }
                // Silence after the end, so the last notes play out of the track's buffer.
                write(ShortArray(rate * channels))
            }
        } catch (e: Throwable) {
            if (!released) {
                Log.w(TAG, "Can't play $uri", e)
                mainHandler.post { if (!released) onProblem(Problem.CANT_PLAY) }
            }
        }
    }

    private fun write(data: ShortArray) {
        var offset = 0
        while (offset < data.size && !released) {
            val current = track ?: return
            val written = current.write(data, offset, data.size - offset, AudioTrack.WRITE_NON_BLOCKING)
            if (written < 0) throw IOException("AudioTrack.write failed with $written")
            offset += written
            if (written == 0) Thread.sleep(WRITE_WAIT_MS)
        }
    }

    private fun createTrack(rate: Int, channels: Int): AudioTrack {
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minimum = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        // The buffer must hold whole frames: 250 ms of 22,050 Hz mono is 11,025 bytes, which isn't.
        val frameBytes = channels * 2
        val wanted = max(minimum * 2, rate * channels * 2 * BUFFER_MS / 1000)
        val bytes = (wanted + frameBytes - 1) / frameBytes * frameBytes
        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(mask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bytes)
            .build()
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    onProblem(Problem.FOCUS_LOST)
                }
            }, mainHandler)
            .build()
        focusRequest = request
        audioManager?.requestAudioFocus(request)
    }

    private fun firstTwoChannels(chunk: ShortArray, channels: Int): ShortArray {
        val frames = chunk.size / channels
        return ShortArray(frames * 2) { chunk[(it / 2) * channels + it % 2] }
    }

    private fun applyGain(data: ShortArray) {
        for (i in data.indices) {
            data[i] = (data[i] * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /** First tick that may still sound in the chunk being mixed (the chunks come in order). */
    private var nextTick = 0

    /** Adds the ticks that sound during [data] (interleaved, starting at song frame [startFrame]). */
    private fun mixTicks(data: ShortArray, channels: Int, startFrame: Long, rate: Int, times: DoubleArray, tick: FloatArray) {
        val endFrame = startFrame + data.size / channels
        fun frameOf(index: Int): Long = Math.round(times[index] * rate / 1000.0)
        while (nextTick < times.size && frameOf(nextTick) + tick.size <= startFrame) nextTick++
        var index = nextTick
        while (index < times.size && frameOf(index) < endFrame) {
            val tickStart = frameOf(index)
            val from = max(tickStart, startFrame)
            val to = min(tickStart + tick.size, endFrame)
            var frame = from
            while (frame < to) {
                val value = tick[(frame - tickStart).toInt()] * TICK_LEVEL
                val base = ((frame - startFrame) * channels).toInt()
                for (channel in 0 until channels) {
                    val mixed = data[base + channel] + value
                    data[base + channel] = mixed.coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat()).toInt().toShort()
                }
                frame++
            }
            index++
        }
    }

    /** A short, bright wood-block tick. */
    private fun tickSound(rate: Int): FloatArray = FloatArray(rate * TICK_MS / 1000) { i ->
        val t = i.toDouble() / rate
        (0.7 * sin(2 * PI * 2200.0 * t) * exp(-t / 0.005) + 0.3 * sin(2 * PI * 1100.0 * t) * exp(-t / 0.012)).toFloat()
    }

    private companion object {
        const val TAG = "OpenTiles"
        const val BUFFER_MS = 250
        const val WRITE_WAIT_MS = 8L
        const val JOIN_TIMEOUT_MS = 500L
        const val WARM_UP_POLL_NANOS = 100_000_000L
        const val STABLE_POLL_NANOS = 1_000_000_000L
        const val TICK_MS = 40
        const val TICK_LEVEL = 0.6f * Short.MAX_VALUE
    }
}
