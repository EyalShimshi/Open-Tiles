package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.audio.SongAnalyzer
import io.github.eyalshimshi.opentiles.audio.TooShortException
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.GameResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.min

/**
 * Adds songs, makes their tiles in the background and keeps their best games. All methods are
 * called on the main thread.
 */
class SongLibrary(
    context: Context,
    private val repository: LibraryRepository,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val progressState = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val jobs = HashMap<String, Job>()

    /** Songs whose tiles are being made, with their progress (0 to 100). */
    val progress: StateFlow<Map<String, Int>> = progressState.asStateFlow()

    val songs: StateFlow<List<Song>?> get() = repository.songs

    /** Creates the built-in demo song once, and remakes tiles that an older version made. */
    fun start() {
        scope.launch {
            val songs = repository.songs.filterNotNull().first()
            val demo = songs.firstOrNull { it.builtIn }
            if (demo == null) {
                addDemo()
            } else if (!File(Uri.parse(demo.uri).path.orEmpty()).exists()) {
                withContext(Dispatchers.IO) { writeDemo() }
                analyze(demo)
            }
            songs.filter { it.problem == null && it.chartVersion < ChartGenerator.VERSION }.forEach { analyze(it) }
        }
    }

    /** Adds the song file the user picked and starts making its tiles. */
    fun add(uri: Uri) {
        scope.launch {
            val songs = repository.songs.filterNotNull().first()
            val existing = songs.firstOrNull { it.uri == uri.toString() }
            if (existing != null) {
                if (existing.problem != null || existing.chartVersion < ChartGenerator.VERSION) analyze(existing)
                return@launch
            }
            // Keeps access to the file after a restart; the file itself stays where it is.
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Log.w(TAG, "No lasting access to $uri", e)
            }
            val id = UUID.randomUUID().toString()
            val metadata = withContext(Dispatchers.IO) { readMetadata(uri, id) }
            val song = Song(
                id = id,
                uri = uri.toString(),
                title = metadata.title,
                artist = metadata.artist,
                durationMs = metadata.durationMs,
                addedAt = System.currentTimeMillis(),
                seedColor = metadata.seedColor,
                hasArtwork = metadata.hasArtwork,
            )
            repository.updateNow { listOf(song) + it }
            analyze(song)
        }
    }

    /** Makes (or remakes) the song's tiles. */
    fun analyze(song: Song) {
        if (jobs[song.id]?.isActive == true) return
        progressState.update { it + (song.id to 0) }
        jobs[song.id] = scope.launch {
            val started = SystemClock.elapsedRealtime()
            try {
                val uri = Uri.parse(song.uri)
                if (!withContext(Dispatchers.IO) { isReadable(uri) }) {
                    repository.updateSong(song.id) { it.copy(problem = SongProblem.MISSING) }
                    return@launch
                }
                val chart = SongAnalyzer.analyze(context, uri, song.id.hashCode().toLong()) { percent ->
                    progressState.update { if (it.containsKey(song.id)) it + (song.id to percent) else it }
                }
                repository.saveChart(song.id, chart)
                val millis = SystemClock.elapsedRealtime() - started
                repository.updateSong(song.id) {
                    it.copy(
                        chartVersion = chart.version,
                        bpm = chart.bpm,
                        analysisMs = millis,
                        problem = null,
                        durationMs = if (it.durationMs > 0) it.durationMs else chart.durationMs.toLong(),
                    )
                }
                Log.i(TAG, "Tiles for ${song.title} made in $millis ms at ${chart.bpm} BPM")
            } catch (e: CancellationException) {
                throw e
            } catch (e: TooShortException) {
                repository.updateSong(song.id) { it.copy(problem = SongProblem.TOO_SHORT) }
            } catch (e: Throwable) {
                Log.w(TAG, "Can't make tiles for ${song.uri}", e)
                repository.updateSong(song.id) { it.copy(problem = SongProblem.UNSUPPORTED) }
            } finally {
                progressState.update { it - song.id }
                jobs.remove(song.id)
            }
        }
    }

    /** Removes the song from Open Tiles; the song file itself stays on the phone. */
    fun remove(song: Song) {
        jobs.remove(song.id)?.cancel()
        scope.launch {
            if (!song.builtIn) {
                try {
                    context.contentResolver.releasePersistableUriPermission(Uri.parse(song.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: SecurityException) {
                    // There was no lasting access to release.
                }
            }
            repository.deleteFiles(song.id)
            repository.updateNow { songs -> songs.filterNot { it.id == song.id } }
        }
    }

    /** Saves a finished game; returns whether it beat the song's best on that difficulty. */
    fun record(song: Song, difficulty: Difficulty, result: GameResult): Boolean {
        val previous = song.best[difficulty.name]
        val better = previous == null || result.score > previous.score ||
            (result.score == previous.score && result.accuracy > previous.accuracy)
        repository.updateSong(song.id) {
            val best = if (better) it.best + (difficulty.name to Best(result.score, result.accuracy, result.stars)) else it.best
            it.copy(best = best, lastPlayedAt = System.currentTimeMillis())
        }
        return better
    }

    fun artworkFile(song: Song): File? = if (song.hasArtwork) repository.artworkFile(song.id) else null

    private suspend fun addDemo() {
        val file = withContext(Dispatchers.IO) { writeDemo() }
        val song = Song(
            id = DEMO_ID,
            uri = Uri.fromFile(file).toString(),
            title = DemoSong.TITLE,
            artist = DemoSong.ARTIST,
            durationMs = (DemoSong.durationSeconds * 1000).toLong(),
            builtIn = true,
            seedColor = DEMO_SEED,
        )
        repository.updateNow { it + song }
        analyze(song)
    }

    private fun writeDemo(): File {
        val file = File(context.filesDir, "demo/ode-to-joy.wav")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "ode-to-joy.tmp")
            FileOutputStream(temporary).use { DemoSong.writeWav(DemoSong.render(), DemoSong.SAMPLE_RATE, it) }
            temporary.renameTo(file)
        }
        return file
    }

    private fun isReadable(uri: Uri): Boolean = try {
        if (uri.scheme == "file") {
            File(uri.path.orEmpty()).canRead()
        } else {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.close()
            true
        }
    } catch (e: FileNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private class Metadata(
        val title: String,
        val artist: String?,
        val durationMs: Long,
        val seedColor: Int?,
        val hasArtwork: Boolean,
    )

    private fun readMetadata(uri: Uri, id: String): Metadata {
        var title: String? = null
        var artist: String? = null
        var duration = 0L
        var picture: ByteArray? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            picture = retriever.embeddedPicture
        } catch (e: Exception) {
            Log.w(TAG, "No tags in $uri", e)
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Nothing to release.
            }
        }
        var seed: Int? = null
        var hasArtwork = false
        if (picture != null) {
            val pixels = saveArtwork(picture, id)
            if (pixels != null) {
                hasArtwork = true
                seed = ArtworkColors.seedColor(pixels)
            }
        }
        val name = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: displayName(uri)
            ?: context.getString(R.string.untitled_song)
        return Metadata(name, artist?.trim()?.takeIf { it.isNotEmpty() }, duration, seed, hasArtwork)
    }

    /** Saves the artwork as a small square JPEG; returns a few of its pixels for its colors. */
    private fun saveArtwork(bytes: ByteArray, id: String): IntArray? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= ARTWORK_SIZE && bounds.outHeight / (sample * 2) >= ARTWORK_SIZE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        if (decoded == null || decoded.width < MIN_ARTWORK_SIZE || decoded.height < MIN_ARTWORK_SIZE) {
            null
        } else {
            val side = min(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val sized = if (side > ARTWORK_SIZE) Bitmap.createScaledBitmap(square, ARTWORK_SIZE, ARTWORK_SIZE, true) else square
            repository.prepareArtworkDirectory()
            FileOutputStream(repository.artworkFile(id)).use { sized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            val tiny = Bitmap.createScaledBitmap(sized, COLOR_SAMPLE_SIZE, COLOR_SAMPLE_SIZE, true)
            IntArray(COLOR_SAMPLE_SIZE * COLOR_SAMPLE_SIZE).also {
                tiny.getPixels(it, 0, COLOR_SAMPLE_SIZE, 0, 0, COLOR_SAMPLE_SIZE, COLOR_SAMPLE_SIZE)
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unusable artwork", e)
        null
    }

    private fun displayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } else null
        }
    } catch (e: Exception) {
        null
    }

    companion object {
        const val DEMO_ID = "demo"
        private const val DEMO_SEED = 0xFF6750A4.toInt()
        private const val TAG = "OpenTiles"
        private const val ARTWORK_SIZE = 256
        private const val MIN_ARTWORK_SIZE = 32
        private const val COLOR_SAMPLE_SIZE = 24
        private const val JPEG_QUALITY = 88
    }
}
