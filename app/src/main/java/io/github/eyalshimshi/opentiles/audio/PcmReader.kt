package io.github.eyalshimshi.opentiles.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.eyalshimshi.opentiles.data.StarterSongs
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The file has no audio Android can decode. */
class UnsupportedAudioException(message: String) : IOException(message)

/**
 * Reads an audio file (MP3, AAC, Ogg, Opus, FLAC, WAV…) as interleaved 16-bit PCM chunks, with
 * Android's own decoders. Not thread-safe.
 */
class PcmReader private constructor(
    private val extractor: MediaExtractor,
    private val codec: MediaCodec?,
    sampleRate: Int,
    channels: Int,
    /** Length of the audio in microseconds, or 0 if unknown. */
    val durationUs: Long,
    private val rawBufferBytes: Int,
    /**
     * [seekTo] lands where it says. Not for MP3: Android seeks in it by its rough table (1/256 of
     * the file) or its bitrate and reports the time asked for, up to a second off (round 11 review).
     */
    val seeksExactly: Boolean,
) : Closeable {

    var sampleRate: Int = sampleRate
        private set
    var channels: Int = channels
        private set

    /** Presentation time of the last chunk read, in microseconds. */
    var positionUs: Long = 0L
        private set

    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false

    /** Something went into the decoder: a seek must flush it (before that, a flush would drop its setup). */
    private var queued = false
    private var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
    private var rawBuffer: ByteBuffer? = null

    /**
     * Goes to [timeUs] (round 11: resuming a little before the pause, and songs that start late):
     * the next chunk starts at or before it, at the nearest point the file allows; [positionUs]
     * says where.
     */
    fun seekTo(timeUs: Long) {
        extractor.seekTo(timeUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        if (queued) codec?.flush()
        inputDone = false
        outputDone = false
        positionUs = extractor.sampleTime.coerceAtLeast(0L)
    }

    /** The next chunk of interleaved samples, or null at the end of the audio. */
    fun readChunk(): ShortArray? = if (codec == null) readRaw() else readDecoded(codec)

    override fun close() {
        try {
            codec?.stop()
        } catch (ignored: IllegalStateException) {
            // Already stopped by an error; release anyway.
        }
        codec?.release()
        extractor.release()
    }

    private fun readRaw(): ShortArray? {
        val buffer = rawBuffer ?: ByteBuffer.allocateDirect(rawBufferBytes).also { rawBuffer = it }
        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size <= 0) return null
        positionUs = extractor.sampleTime
        extractor.advance()
        buffer.position(0)
        buffer.limit(size)
        val shorts = buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(shorts.remaining()).also { shorts.get(it) }
    }

    private fun readDecoded(codec: MediaCodec): ShortArray? {
        var idle = 0
        while (!outputDone) {
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                if (inputIndex >= 0) {
                    val buffer = codec.getInputBuffer(inputIndex) ?: throw IOException("The decoder gave no input buffer")
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        queued = true
                        extractor.advance()
                    }
                }
            }
            val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outputIndex >= 0) {
                var chunk: ShortArray? = null
                if (info.size > 0) {
                    val buffer = codec.getOutputBuffer(outputIndex) ?: throw IOException("The decoder gave no output buffer")
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    chunk = toShorts(buffer.order(ByteOrder.LITTLE_ENDIAN))
                }
                positionUs = info.presentationTimeUs
                codec.releaseOutputBuffer(outputIndex, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                if (chunk != null) return chunk
            } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = codec.outputFormat
                sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    pcmEncoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                }
            } else if (inputDone && ++idle > MAX_IDLE_POLLS) {
                // Some decoders never signal the end after the last input: stop waiting.
                outputDone = true
            }
        }
        return null
    }

    private fun toShorts(buffer: ByteBuffer): ShortArray = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_16BIT -> {
            val shorts = buffer.asShortBuffer()
            ShortArray(shorts.remaining()).also { shorts.get(it) }
        }
        AudioFormat.ENCODING_PCM_FLOAT -> {
            val floats = buffer.asFloatBuffer()
            ShortArray(floats.remaining()) { (floats.get(it).coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
        }
        else -> throw UnsupportedAudioException("PCM encoding $pcmEncoding")
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
        private const val MAX_IDLE_POLLS = 300
        private const val MIN_RAW_BUFFER = 64 * 1024

        /** Opens [uri] for reading; throws if it can't be read or has no audio Android can decode. */
        fun open(context: Context, uri: Uri): PcmReader {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                val asset = StarterSongs.assetPath(uri)
                if (asset != null) {
                    // A song that comes with the app, read from the app's assets (round 11).
                    context.assets.openFd(asset).use { extractor.setDataSource(it) }
                } else {
                    extractor.setDataSource(context, uri, null)
                }
                val track = (0 until extractor.trackCount).firstOrNull { index ->
                    extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: throw UnsupportedAudioException("No audio track")
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: throw UnsupportedAudioException("No audio type")
                val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
                // Plain 16-bit WAV needs no decoder.
                if (mime != MediaFormat.MIMETYPE_AUDIO_RAW || encoding != AudioFormat.ENCODING_PCM_16BIT) {
                    codec = try {
                        MediaCodec.createDecoderByType(mime)
                    } catch (e: Exception) {
                        throw UnsupportedAudioException("No decoder for $mime")
                    }
                    codec.configure(format, null, null, 0)
                    codec.start()
                }
                val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
                return PcmReader(
                    extractor = extractor,
                    codec = codec,
                    sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                    channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                    durationUs = duration,
                    rawBufferBytes = maxOf(maxInput, MIN_RAW_BUFFER),
                    seeksExactly = mime != MediaFormat.MIMETYPE_AUDIO_MPEG,
                )
            } catch (e: Throwable) {
                codec?.release()
                extractor.release()
                throw e
            }
        }
    }
}
