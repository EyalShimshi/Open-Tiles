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

/**
 * The best game on one difficulty: its score (with the modifiers), accuracy and rank (round 11).
 * Bests kept before round 11 ([scale] 0) count points on another scale: the next game replaces them.
 */
@Serializable
data class Best(val score: Int, val accuracy: Double, val rank: String? = null, val scale: Int = 0) {
    /** Scored the round 11 way. */
    val current: Boolean get() = scale >= SCALE

    companion object {
        /** Bests scored with up to 115 points a tile and the combo multiplier. */
        const val SCALE = 1
    }
}

/** What an album is: the built-in starter songs, the default album for added songs, or the player's own. */
@Serializable
enum class AlbumKind { STARTER, CUSTOM, USER }

/**
 * An album of songs (round 11, as in Beat Saber): the built-in [AlbumKind.STARTER] album (it can't
 * be changed), [AlbumKind.CUSTOM] songs (where added songs go by default; it can be changed but not
 * removed) and the player's own. It shows its [emoji] or its cover photo ([hasCover]) on its [color].
 */
@Serializable
data class Album(
    val id: String,
    val kind: AlbumKind = AlbumKind.USER,
    /** Null for the built-in albums' own names, in the app's language. */
    val name: String? = null,
    val color: Int = DEFAULT_COLOR,
    val emoji: String? = null,
    val hasCover: Boolean = false,
    val createdAt: Long = 0,
    /** The album tag of the songs it was made from (a suggestion), lower case: later songs with it are offered too. */
    val fromTag: String? = null,
) {
    val editable: Boolean get() = kind != AlbumKind.STARTER
    val removable: Boolean get() = kind == AlbumKind.USER

    companion object {
        const val STARTER_ID = "starter"
        const val CUSTOM_ID = "custom"
        const val DEFAULT_COLOR = 0xFF00F0FF.toInt()
        val STARTER = Album(STARTER_ID, AlbumKind.STARTER, color = 0xFFFF2BD6.toInt(), emoji = "\uD83C\uDFB9")
        val CUSTOM = Album(CUSTOM_ID, AlbumKind.CUSTOM, color = DEFAULT_COLOR, emoji = "\uD83C\uDFB5")
    }
}

/** The album [this] song is in: built-in songs in the starter album, others in theirs or in Custom songs. */
val Song.album: String get() = if (builtIn) Album.STARTER_ID else (albumId ?: Album.CUSTOM_ID)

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
    /** The album it is in (round 11); null: Custom songs ([album]). */
    val albumId: String? = null,
    /** The album named in the file's tags, for album suggestions. */
    val albumTag: String? = null,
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
    private val albumsFile = File(directory, "albums.json")
    private val coverDirectory = File(directory, "albums")
    private val albumsState = MutableStateFlow<List<Album>?>(null)

    /** The songs, newest first; null until the library has been read. */
    val songs: StateFlow<List<Song>?> = songsState.asStateFlow()

    /** The albums, the built-in ones first; null until read (round 11). */
    val albums: StateFlow<List<Album>?> = albumsState.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                if (songsState.value == null) songsState.value = read()
                if (albumsState.value == null) albumsState.value = readAlbums()
            }
        }
    }

    /** Changes the albums and saves them; the two built-in ones always stay, first. */
    suspend fun updateAlbums(transform: (List<Album>) -> List<Album>) {
        mutex.withLock {
            val next = withDefaults(transform(albumsState.value ?: readAlbums()))
            albumsState.value = next
            withContext(Dispatchers.IO) {
                directory.mkdirs()
                writeAtomically(albumsFile, json.encodeToString(ListSerializer(Album.serializer()), next))
            }
        }
    }

    fun coverFile(id: String): File = File(coverDirectory, "$id.jpg")

    fun prepareCoverDirectory() {
        coverDirectory.mkdirs()
    }

    private fun readAlbums(): List<Album> {
        val stored = if (albumsFile.exists()) {
            runCatching { json.decodeFromString(ListSerializer(Album.serializer()), albumsFile.readText()) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return withDefaults(stored)
    }

    private fun withDefaults(albums: List<Album>): List<Album> {
        val starter = Album.STARTER
        val custom = albums.firstOrNull { it.id == Album.CUSTOM_ID } ?: Album.CUSTOM
        return listOf(starter, custom) + albums.filter { it.id != Album.STARTER_ID && it.id != Album.CUSTOM_ID }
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
