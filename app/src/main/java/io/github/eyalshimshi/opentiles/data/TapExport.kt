package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Take
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A file of Tap Studio recordings for tuning the tile maker: the player's taps with what Open Tiles
 * made of each song (its beat grid and its own levels). No audio, and nothing is sent: the player
 * chooses where the file goes. TUNING.md describes the format.
 */
@Serializable
class TapExport(
    val format: String,
    val formatVersion: Int,
    val app: String,
    val chartVersion: Int,
    val device: String,
    val androidSdk: Int,
    val exportedAt: Long,
    /** The timing offset in Settings when the file was made (each take keeps its own). */
    val offsetMs: Int,
    val songs: List<ExportedSong>,
)

@Serializable
class ExportedSong(
    val title: String,
    val artist: String?,
    /** The song file's name, to find the same song again. */
    val fileName: String?,
    val durationMs: Long,
    val bpm: Double,
    val beatsPerBar: Int,
    /** Index of a beat that starts a bar. */
    val downbeat: Int,
    /** Beat times in ms. */
    val beats: List<Int>,
    /** The levels Open Tiles made, by difficulty name. */
    val levels: Map<String, Level>,
    val takes: List<Take>,
)

/** Writes Tap Studio recordings to a file in the cache, to share. */
class TapExporter(
    context: Context,
    private val repository: LibraryRepository,
    private val takes: TakesRepository,
) {
    private val context = context.applicationContext
    private val json = Json { encodeDefaults = true }

    /** Writes the recordings of [songs] (those that have any); null when none has. */
    suspend fun export(songs: List<Song>, offsetMs: Int): File? = withContext(Dispatchers.IO) {
        val exported = songs.mapNotNull { song ->
            val songTakes = takes.load(song.id)
            if (songTakes.isEmpty()) return@mapNotNull null
            val chart = repository.loadChart(song.id)
            ExportedSong(
                title = song.title,
                artist = song.artist,
                fileName = fileName(Uri.parse(song.uri)),
                durationMs = song.durationMs,
                bpm = chart?.bpm ?: song.bpm,
                beatsPerBar = chart?.beatsPerBar ?: DEFAULT_BEATS_PER_BAR,
                downbeat = chart?.downbeat ?: 0,
                beats = chart?.beats.orEmpty(),
                levels = if (chart == null) emptyMap() else Difficulty.entries.associate { it.name to chart.level(it) },
                takes = songTakes,
            )
        }
        if (exported.isEmpty()) return@withContext null
        val export = TapExport(
            format = FORMAT,
            formatVersion = FORMAT_VERSION,
            app = BuildConfig.VERSION_NAME,
            chartVersion = ChartGenerator.VERSION,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidSdk = Build.VERSION.SDK_INT,
            exportedAt = System.currentTimeMillis(),
            offsetMs = offsetMs,
            songs = exported,
        )
        val directory = File(context.cacheDir, EXPORT_DIRECTORY).apply { mkdirs() }
        // Only the newest file is kept: older ones were shared already or not wanted.
        directory.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())
        val slug = if (exported.size == 1) slug(exported[0].title) else ""
        val name = if (slug.isEmpty()) "open-tiles-taps-$stamp.json" else "open-tiles-taps-$slug-$stamp.json"
        File(directory, name).apply { writeText(json.encodeToString(TapExport.serializer(), export)) }
    }

    private fun fileName(uri: Uri): String? = try {
        if (uri.scheme == "file") {
            uri.lastPathSegment
        } else {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
    } catch (e: Exception) {
        null
    }

    /** The title in lowercase Latin letters and digits, for the file name ("" if none are left). */
    private fun slug(title: String): String = title.lowercase(Locale.ROOT)
        .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
        .joinToString("")
        .split('-')
        .filter { it.isNotEmpty() }
        .joinToString("-")
        .take(MAX_SLUG)

    companion object {
        const val FORMAT = "open-tiles-taps"
        const val FORMAT_VERSION = 1
        /** The cache folder shared through the file provider (res/xml/file_paths.xml). */
        const val EXPORT_DIRECTORY = "exports"
        private const val DEFAULT_BEATS_PER_BAR = 4
        private const val MAX_SLUG = 40
    }
}
