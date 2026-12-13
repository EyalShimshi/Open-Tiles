package io.github.eyalshimshi.opentiles.data

import io.github.eyalshimshi.opentiles.analysis.SongSounds
import io.github.eyalshimshi.opentiles.analysis.SongSoundsFile
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.rate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Why a song can't be played. */
@Serializable
enum class SongProblem { MISSING, UNSUPPORTED, TOO_SHORT }

/** The best game on one difficulty. */
@Serializable
data class Best(val score: Int, val accuracy: Double, val stars: Int)

/** A song in the library: the file stays where it is; only its tiles and artwork are stored. */
@Serializable
data class Song(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String? = null,
    val durationMs: Long = 0,
    val addedAt: Long = 0,
    val builtIn: Boolean = false,
    /** The file is Open Tiles' own copy (of a song shared from another app), removed with the song. */
    val ownCopy: Boolean = false,
    /** Seed of the game board's colors, from the artwork. */
    val seedColor: Int? = null,
    val hasArtwork: Boolean = false,
    /** Version of the generator that made the stored chart; 0 while there is none. */
    val chartVersion: Int = 0,
    val bpm: Double = 0.0,
    /** How long making the tiles took, in ms. */
    val analysisMs: Long = 0,
    val problem: SongProblem? = null,
    /** Best games by sheet: a difficulty's name, or "MINE" for the player's own sheet. */
    val best: Map<String, Best> = emptyMap(),
    val lastPlayedAt: Long = 0,
    /** How many Tap Studio recordings the song has. */
    val takes: Int = 0,
    /** How loud the song is and its highest sample, in dB below full scale; null until analyzed (v0.3). */
    val loudnessDb: Double? = null,
    val peakDb: Double? = null,
    /** Each level's rating ([rate]), by difficulty name; empty before chart version 8. */
    val ratings: Map<String, Rating> = emptyMap(),
)

/** How hard a level plays: effort per second and 0 to 5 stars (game/Rating.kt). */
@Serializable
data class Rating(val perSecond: Double, val stars: Double)

/** The ratings of [chart]'s levels, by difficulty name. */
fun ratingsOf(chart: Chart): Map<String, Rating> =
    Difficulty.entries.associate { difficulty ->
        val rated = rate(chart.level(difficulty), chart.beats)
        difficulty.name to Rating(Math.round(rated.notesPerSecond * 100) / 100.0, rated.stars)
    }

/** The song list, charts and artwork, stored as files in the app's private storage. */
class LibraryRepository(private val directory: File, private val scope: CoroutineScope) {

    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(directory, "library.json")
    private val chartDirectory = File(directory, "charts")
    private val artworkDirectory = File(directory, "artwork")
    private val soundsDirectory = File(directory, "sounds")
    private val mutex = Mutex()
    private val songsState = MutableStateFlow<List<Song>?>(null)

    /** The songs, newest first; null until the library has been read. */
    val songs: StateFlow<List<Song>?> = songsState.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            mutex.withLock { if (songsState.value == null) songsState.value = read() }
        }
    }

    /** Changes the song list and saves it. */
    fun update(transform: (List<Song>) -> List<Song>) {
        scope.launch(Dispatchers.IO) { updateNow(transform) }
    }

    suspend fun updateNow(transform: (List<Song>) -> List<Song>) {
        mutex.withLock {
            val next = transform(songsState.value ?: read())
            songsState.value = next
            write(next)
        }
    }

    /** Applies [change] to the song with [id], if it is still in the library. */
    fun updateSong(id: String, change: (Song) -> Song) = update { songs -> songs.map { if (it.id == id) change(it) else it } }

    suspend fun loadChart(id: String): Chart? = withContext(Dispatchers.IO) {
        val chartFile = chartFile(id)
        if (!chartFile.exists()) return@withContext null
        runCatching { json.decodeFromString(Chart.serializer(), chartFile.readText()) }.getOrNull()
    }

    suspend fun saveChart(id: String, chart: Chart) = withContext(Dispatchers.IO) {
        chartDirectory.mkdirs()
        writeAtomically(chartFile(id), json.encodeToString(Chart.serializer(), chart))
    }

    suspend fun hasSounds(id: String): Boolean = withContext(Dispatchers.IO) { soundsFile(id).exists() }

    /** What the analysis heard in the song, or null (not kept by older versions, or unreadable). */
    suspend fun loadSounds(id: String): SongSounds? = withContext(Dispatchers.IO) {
        val source = soundsFile(id)
        if (!source.exists()) return@withContext null
        runCatching { FileInputStream(source).use { SongSoundsFile.read(it) } }.getOrNull()
    }

    suspend fun saveSounds(id: String, sounds: SongSounds) = withContext(Dispatchers.IO) {
        soundsDirectory.mkdirs()
        val target = soundsFile(id)
        val temporary = File(soundsDirectory, "$id.tmp")
        FileOutputStream(temporary).use { SongSoundsFile.write(sounds, it) }
        if (!temporary.renameTo(target)) {
            target.delete()
            temporary.renameTo(target)
        }
    }

    fun artworkFile(id: String): File = File(artworkDirectory, "$id.jpg")

    fun prepareArtworkDirectory() {
        artworkDirectory.mkdirs()
    }

    /** Removes the song's stored tiles, sounds and artwork (not the song file itself). */
    suspend fun deleteFiles(id: String) = withContext(Dispatchers.IO) {
        chartFile(id).delete()
        soundsFile(id).delete()
        artworkFile(id).delete()
    }

    private fun chartFile(id: String) = File(chartDirectory, "$id.json")

    private fun soundsFile(id: String) = File(soundsDirectory, "$id.bin")

    private fun read(): List<Song> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(Song.serializer()), file.readText()) }.getOrDefault(emptyList())
    }

    private fun write(songs: List<Song>) {
        directory.mkdirs()
        writeAtomically(file, json.encodeToString(ListSerializer(Song.serializer()), songs))
    }

    /** Writes a temporary file and renames it, so a crash never leaves half a file. */
    private fun writeAtomically(target: File, text: String) {
        val temporary = File(target.parentFile, target.name + ".tmp")
        temporary.writeText(text)
        if (!temporary.renameTo(target)) {
            target.delete()
            temporary.renameTo(target)
        }
    }
}
