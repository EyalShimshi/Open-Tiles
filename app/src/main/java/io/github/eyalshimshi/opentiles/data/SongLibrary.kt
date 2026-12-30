package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.analysis.BeatTracking
import io.github.eyalshimshi.opentiles.analysis.ChartGenerator
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.analysis.SongSounds
import io.github.eyalshimshi.opentiles.audio.DemoSong
import io.github.eyalshimshi.opentiles.audio.SongAnalyzer
import io.github.eyalshimshi.opentiles.audio.TooShortException
import io.github.eyalshimshi.opentiles.audio.WavFile
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.game.Take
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val takes: TakesRepository,
    private val scope: CoroutineScope,
    /** The beat model, loaded on first use (null when it can't run on this phone). */
    private val beatTracker: () -> BeatTracking?,
    /** Tile Lab's tuning of each level, as it is now. */
    private val tunings: () -> LevelTunings,
) {
    private val context = context.applicationContext
    private val progressState = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val jobs = HashMap<String, Job>()
    private val analysisLock = Mutex()
    private var lastCheck = 0L

    /** Songs whose tiles are being made, with their progress (0 to 100). */
    val progress: StateFlow<Map<String, Int>> = progressState.asStateFlow()

    /**
     * True while something that must be smooth and on time is on screen (a game, Tap Studio, the
     * calibration): analyses wait meanwhile, so they don't make it stutter (round 6).
     */
    @Volatile
    var quiet: Boolean = false

    /** True while a game is on screen and tiles are made meanwhile: analyses go on at a third of their pace (round 10). */
    @Volatile
    var gentle: Boolean = false

    val songs: StateFlow<List<Song>?> get() = repository.songs

    /** Creates the built-in demo song once, and remakes tiles that an older version made. */
    fun start() {
        scope.launch {
            val songs = repository.songs.filterNotNull().first()
            val demo = songs.firstOrNull { it.id == DEMO_ID }
            if (demo == null) {
                addDemo()
            } else if (!File(Uri.parse(demo.uri).path.orEmpty()).exists()) {
                withContext(Dispatchers.IO) { writeDemo() }
                analyze(demo)
            }
            addStarterSongs(songs)
            readAlbumTags(songs)
            // Tiles made by an older tile maker are made again: in an instant from what the analysis
            // kept, or by a new analysis.
            for (song in songs) {
                if (song.problem != null || song.chartVersion >= ChartGenerator.VERSION) continue
                val remade = try {
                    remake(song, tunings())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Can't remake ${song.title} from its kept sounds", e)
                    null
                }
                if (remade == null) analyze(song)
            }
            removeDeleted()
        }
    }

    /**
     * Removes songs whose file was deleted from the phone (#6). Songs with Tap Studio recordings
     * stay, marked missing, so their taps can still be shared. A file on a storage card that is
     * only unmounted, or one Open Tiles merely lost access to, doesn't count as deleted.
     */
    fun removeDeleted() {
        val now = SystemClock.elapsedRealtime()
        if (lastCheck != 0L && now - lastCheck < CHECK_EVERY_MS) return
        lastCheck = now
        scope.launch {
            val songs = repository.songs.filterNotNull().first()
            for (song in songs) {
                if (song.builtIn || song.ownCopy || jobs[song.id]?.isActive == true) continue
                if (!withContext(Dispatchers.IO) { isDeleted(Uri.parse(song.uri)) }) continue
                if (song.takes > 0) {
                    if (song.problem != SongProblem.MISSING) repository.updateSong(song.id) { it.copy(problem = SongProblem.MISSING) }
                } else {
                    Log.i(TAG, "Removing ${song.title}: its file was deleted")
                    remove(song)
                }
            }
        }
    }

    /** Whether the file at [uri] is certainly gone, not just unreadable for a while. */
    private fun isDeleted(uri: Uri): Boolean = try {
        if (uri.scheme == "file") {
            !File(uri.path.orEmpty()).exists()
        } else {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.close()
            false
        }
    } catch (e: FileNotFoundException) {
        !onUnmountedVolume(uri)
    } catch (e: SecurityException) {
        // Access was lost (a revoked permission): the file may well still be there.
        false
    } catch (e: Exception) {
        false
    }

    /** Whether [uri] points to a storage card or USB drive that isn't mounted now. */
    private fun onUnmountedVolume(uri: Uri): Boolean {
        val volume: String? = when {
            uri.authority == EXTERNAL_STORAGE_DOCUMENTS && DocumentsContract.isDocumentUri(context, uri) ->
                DocumentsContract.getDocumentId(uri).substringBefore(':')
            uri.authority == MediaStore.AUTHORITY -> uri.pathSegments.firstOrNull()
            else -> null
        }
        if (volume == null || volume.equals("primary", true) || volume.startsWith("external")) return false
        val storage = context.getSystemService(StorageManager::class.java) ?: return true
        return storage.storageVolumes.none { it.uuid.equals(volume, true) && it.state == Environment.MEDIA_MOUNTED }
    }

    /** The albums (round 11), the built-in ones first; null until read. */
    val albums: StateFlow<List<Album>?> get() = repository.albums

    /** Where album [id]'s cover photo is kept. */
    fun coverFile(id: String): File = repository.coverFile(id)

    /**
     * Makes an album: [name], [color], and an [emoji] or a cover ([coverUri], a photo from the
     * gallery, or [coverFromSong], that song's artwork). [songIds] move into it. Returns its id.
     */
    fun createAlbum(
        name: String,
        color: Int,
        emoji: String?,
        coverUri: Uri? = null,
        coverFromSong: String? = null,
        songIds: List<String> = emptyList(),
        fromTag: String? = null,
    ): String {
        val id = UUID.randomUUID().toString()
        scope.launch {
            val cover = withContext(Dispatchers.IO) { saveCover(id, coverUri, coverFromSong) }
            val album = Album(id, AlbumKind.USER, name.trim(), color, emoji?.takeIf { !cover }, cover, System.currentTimeMillis(), fromTag)
            repository.updateAlbums { it + album }
            if (songIds.isNotEmpty()) repository.updateNow { songs -> songs.map { if (it.id in songIds) it.copy(albumId = id) else it } }
        }
        return id
    }

    /** Changes an album's name, color and emoji, and its cover to the photo at [coverUri] (if any), or none ([removeCover]). */
    fun updateAlbum(album: Album, coverUri: Uri? = null, removeCover: Boolean = false) {
        if (!album.editable) return
        scope.launch {
            val hasCover = when {
                coverUri != null -> withContext(Dispatchers.IO) { saveCover(album.id, coverUri, null) }
                removeCover -> {
                    withContext(Dispatchers.IO) { repository.coverFile(album.id).delete() }
                    false
                }
                else -> album.hasCover
            }
            repository.updateAlbums { albums -> albums.map { if (it.id == album.id) album.copy(hasCover = hasCover) else it } }
        }
    }

    /** Removes the player's album; its songs go back to Custom songs. */
    fun removeAlbum(album: Album) {
        if (!album.removable) return
        scope.launch {
            repository.updateNow { songs -> songs.map { if (it.albumId == album.id) it.copy(albumId = null) else it } }
            repository.updateAlbums { albums -> albums.filter { it.id != album.id } }
            withContext(Dispatchers.IO) { repository.coverFile(album.id).delete() }
        }
    }

    /** Moves songs to album [albumId] (Custom songs: null). Built-in songs stay where they are. */
    fun moveSongs(songIds: Collection<String>, albumId: String) {
        val target = albumId.takeIf { it != Album.CUSTOM_ID && it != Album.STARTER_ID }
        repository.update { songs -> songs.map { if (it.id in songIds && !it.builtIn) it.copy(albumId = target) else it } }
    }

    /** Saves album [id]'s cover from a photo or a song's artwork, as a square JPEG; whether there is one. */
    private fun saveCover(id: String, photo: Uri?, fromSong: String?): Boolean {
        val bytes = try {
            when {
                photo != null -> context.contentResolver.openInputStream(photo)?.use { it.readBytes() }
                fromSong != null -> repository.artworkFile(fromSong).takeIf { it.exists() }?.readBytes()
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Can't read the album cover", e)
            null
        } ?: return false
        repository.prepareCoverDirectory()
        return squareJpeg(bytes, repository.coverFile(id), COVER_SIZE) != null
    }

    /** Adds the song file the user picked, to album [albumId] (Custom songs by default), and starts making its tiles. */
    fun add(uri: Uri, albumId: String? = null) {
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
                albumId = albumId?.takeIf { it != Album.CUSTOM_ID && it != Album.STARTER_ID },
                albumTag = metadata.album,
            )
            repository.updateNow { listOf(song) + it }
            analyze(song)
        }
    }

    /**
     * Adds a song shared to Open Tiles (or opened with it) from another app. Access to a shared
     * file ends when the app closes, so Open Tiles keeps its own copy.
     */
    fun addShared(uri: Uri) {
        scope.launch {
            val id = UUID.randomUUID().toString()
            val name = withContext(Dispatchers.IO) { displayName(uri) }
            val copy = withContext(Dispatchers.IO) { copyToLibrary(uri, id, name) }
            if (copy == null) {
                Log.w(TAG, "Can't copy the shared song $uri")
                return@launch
            }
            val fileUri = Uri.fromFile(copy)
            val metadata = withContext(Dispatchers.IO) { readMetadata(fileUri, id, name) }
            val song = Song(
                id = id,
                uri = fileUri.toString(),
                title = metadata.title,
                artist = metadata.artist,
                durationMs = metadata.durationMs,
                addedAt = System.currentTimeMillis(),
                seedColor = metadata.seedColor,
                hasArtwork = metadata.hasArtwork,
                ownCopy = true,
                albumTag = metadata.album,
            )
            repository.updateNow { listOf(song) + it }
            analyze(song)
        }
    }

    private fun copyToLibrary(uri: Uri, id: String, name: String?): File? = try {
        val directory = File(context.filesDir, SONGS_DIRECTORY).apply { mkdirs() }
        val extension = name?.substringAfterLast('.', "")?.takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) } ?: "audio"
        val target = File(directory, "$id.$extension")
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
        if (copied == null || copied <= 0L) {
            target.delete()
            null
        } else {
            target
        }
    } catch (e: Exception) {
        Log.w(TAG, "Copying $uri failed", e)
        null
    }

    /** Makes (or remakes) the song's tiles. Songs are analyzed one at a time: the beat model needs a lot of memory. */
    fun analyze(song: Song) {
        if (jobs[song.id]?.isActive == true) return
        progressState.update { it + (song.id to 0) }
        jobs[song.id] = scope.launch {
            try {
                val uri = Uri.parse(song.uri)
                if (!withContext(Dispatchers.IO) { isReadable(uri) }) {
                    repository.updateSong(song.id) { it.copy(problem = SongProblem.MISSING) }
                    return@launch
                }
                analysisLock.withLock {
                    val started = SystemClock.elapsedRealtime()
                    // Loading the model takes a moment: never on the main thread. On the analysis thread,
                    // the model's own threads get its background priority.
                    val tracker = withContext(SongAnalyzer.dispatcher) { beatTracker() }
                    val result = SongAnalyzer.analyze(context, uri, seedOf(song), tracker, tunings(), paused = { quiet }, gentle = { gentle }) { percent ->
                        progressState.update { if (it.containsKey(song.id)) it + (song.id to percent) else it }
                    }
                    val chart = result.chart
                    repository.saveChart(song.id, chart)
                    // Kept so the tiles can be made again with other settings in an instant (Tile Lab).
                    try {
                        repository.saveSounds(song.id, result.sounds)
                    } catch (e: Exception) {
                        Log.w(TAG, "Can't keep the sounds of ${song.title}", e)
                    }
                    val millis = SystemClock.elapsedRealtime() - started
                    repository.updateSong(song.id) {
                        it.copy(
                            chartVersion = chart.version,
                            ratings = ratingsOf(chart),
                            bpm = chart.bpm,
                            analysisMs = millis,
                            problem = null,
                            durationMs = if (it.durationMs > 0) it.durationMs else chart.durationMs.toLong(),
                            loudnessDb = result.sounds.loudnessDb,
                            peakDb = result.sounds.peakDb,
                        )
                    }
                    Log.i(TAG, "Tiles for ${song.title} made in $millis ms at ${chart.bpm} BPM, beats by ${result.beatSource}")
                }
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

    /** What the analysis heard in [song], or null when it wasn't kept (made by an older version). */
    suspend fun sounds(song: Song): SongSounds? = repository.loadSounds(song.id)

    suspend fun hasSounds(song: Song): Boolean = repository.hasSounds(song.id)

    /**
     * Makes [song]'s tiles again from what its analysis heard, with [tunings]: a fraction of a
     * second instead of a new analysis. Returns null when the sounds weren't kept.
     */
    suspend fun remake(song: Song, tunings: LevelTunings): Chart? {
        val sounds = repository.loadSounds(song.id) ?: return null
        val chart = withContext(Dispatchers.Default) {
            ChartGenerator.generate(sounds.features, sounds.grid, sounds.onsets, seedOf(song), tunings)
        }
        repository.saveChart(song.id, chart)
        repository.updateSong(song.id) { it.copy(chartVersion = chart.version, bpm = chart.bpm, problem = null, ratings = ratingsOf(chart)) }
        return chart
    }

    /** Makes every song's tiles again with [tunings]: from the kept sounds, or by a new analysis. */
    fun remakeAll(tunings: LevelTunings) {
        scope.launch {
            val songs = repository.songs.filterNotNull().first()
            for (song in songs) {
                if (song.problem != null || jobs[song.id]?.isActive == true) continue
                if (remake(song, tunings) == null) analyze(song)
            }
        }
    }

    /** Removes the song from Open Tiles; the song file itself stays on the phone (a shared song's copy goes). */
    fun remove(song: Song) {
        jobs.remove(song.id)?.cancel()
        scope.launch {
            if (song.ownCopy) {
                withContext(Dispatchers.IO) { Uri.parse(song.uri).path?.let { File(it).delete() } }
            } else if (!song.builtIn) {
                try {
                    context.contentResolver.releasePersistableUriPermission(Uri.parse(song.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: SecurityException) {
                    // There was no lasting access to release.
                }
            }
            repository.deleteFiles(song.id)
            takes.delete(song.id)
            repository.updateNow { songs -> songs.filterNot { it.id == song.id } }
        }
    }

    /** Saves a finished game; returns whether it beat the song's best on that sheet. */
    fun record(song: Song, sheet: Sheet, result: GameResult): Boolean {
        // Zen keeps no score.
        if (result.rank == null) {
            repository.updateSong(song.id) { it.copy(lastPlayedAt = System.currentTimeMillis()) }
            return false
        }
        val previous = song.best[sheet.key]?.takeIf { it.current }
        val better = previous == null || result.score > previous.score ||
            (result.score == previous.score && result.accuracy > previous.accuracy)
        repository.updateSong(song.id) {
            val best = if (better) it.best + (sheet.key to Best(result.score, result.accuracy, result.rank.label, Best.SCALE)) else it.best
            it.copy(best = best, lastPlayedAt = System.currentTimeMillis())
        }
        return better
    }

    /** Keeps a Tap Studio recording of [song]. */
    fun saveTake(song: Song, take: Take) {
        scope.launch {
            val count = takes.add(song.id, take)
            repository.updateSong(song.id) { it.copy(takes = count) }
            Log.i(TAG, "Saved a take of ${song.title}: ${take.taps.size} taps, ${take.endMs} ms")
        }
    }

    /** The song's newest Tap Studio recording, or null. */
    suspend fun latestTake(song: Song): Take? = takes.load(song.id).lastOrNull()

    fun artworkFile(song: Song): File? = if (song.hasArtwork) repository.artworkFile(song.id) else null

    /** The song's lanes are chosen with a seeded random generator, so its charts come out the same. */
    private fun seedOf(song: Song): Long = song.id.hashCode().toLong()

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

    /** Songs added before albums (round 11) get their file's album tag once, for album suggestions ("" for none). */
    private suspend fun readAlbumTags(songs: List<Song>) {
        val unread = songs.filter { !it.builtIn && it.albumTag == null && it.problem == null }
        if (unread.isEmpty()) return
        val tags = withContext(Dispatchers.IO) { unread.associate { it.id to (albumTagOf(Uri.parse(it.uri)) ?: "") } }
        repository.update { all -> all.map { song -> tags[song.id]?.takeIf { song.albumTag == null }?.let { song.copy(albumTag = it) } ?: song } }
    }

    private fun albumTagOf(uri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // Nothing to release.
            }
        }
    }

    /** Adds the songs that come with the app (round 11) that aren't in the library yet, and makes their tiles. */
    private suspend fun addStarterSongs(songs: List<Song>) {
        val now = System.currentTimeMillis()
        val added = StarterSongs.ALL.filter { entry -> songs.none { it.id == entry.id } }.mapIndexed { index, entry ->
            Song(
                id = entry.id,
                uri = entry.uri,
                title = entry.title,
                artist = entry.artist,
                durationMs = entry.durationMs,
                addedAt = now + index,
                builtIn = true,
                seedColor = entry.seedColor,
            )
        }
        if (added.isEmpty()) return
        repository.updateNow { it + added }
        added.forEach(::analyze)
    }

    private fun writeDemo(): File {
        val file = File(context.filesDir, "demo/ode-to-joy.wav")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "ode-to-joy.tmp")
            FileOutputStream(temporary).use { WavFile.write(DemoSong.render(), DemoSong.SAMPLE_RATE, it) }
            temporary.renameTo(file)
        }
        return file
    }

    private fun isReadable(uri: Uri): Boolean = try {
        val asset = StarterSongs.assetPath(uri)
        if (asset != null) {
            context.assets.openFd(asset).close()
            true
        } else if (uri.scheme == "file") {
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
        val album: String? = null,
    )

    private fun readMetadata(uri: Uri, id: String, fallbackName: String? = null): Metadata {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var picture: ByteArray? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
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
            ?: (fallbackName ?: displayName(uri))?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.untitled_song)
        return Metadata(name, artist?.trim()?.takeIf { it.isNotEmpty() }, duration, seed, hasArtwork, album?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Saves the artwork as a small square JPEG; returns a few of its pixels for its colors. */
    private fun saveArtwork(bytes: ByteArray, id: String): IntArray? {
        repository.prepareArtworkDirectory()
        return squareJpeg(bytes, repository.artworkFile(id), ARTWORK_SIZE)
    }

    /** Writes the picture in [bytes] to [target] as a square JPEG at most [size] pixels wide; returns a few of its pixels for its colors, or null. */
    private fun squareJpeg(bytes: ByteArray, target: File, size: Int): IntArray? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        if (decoded == null || decoded.width < MIN_ARTWORK_SIZE || decoded.height < MIN_ARTWORK_SIZE) {
            null
        } else {
            val side = min(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val sized = if (side > size) Bitmap.createScaledBitmap(square, size, size, true) else square
            FileOutputStream(target).use { sized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            val tiny = Bitmap.createScaledBitmap(sized, COLOR_SAMPLE_SIZE, COLOR_SAMPLE_SIZE, true)
            IntArray(COLOR_SAMPLE_SIZE * COLOR_SAMPLE_SIZE).also {
                tiny.getPixels(it, 0, COLOR_SAMPLE_SIZE, 0, 0, COLOR_SAMPLE_SIZE, COLOR_SAMPLE_SIZE)
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unusable picture", e)
        null
    }

    /** The file name the providing app gives [uri], such as "song.mp3", or null. */
    private fun displayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    } catch (e: Exception) {
        null
    }

    companion object {
        const val DEMO_ID = "demo"
        private const val EXTERNAL_STORAGE_DOCUMENTS = "com.android.externalstorage.documents"
        /** Deleted songs are looked for at most this often (on start and when the app comes back). */
        private const val CHECK_EVERY_MS = 30_000L
        private const val DEMO_SEED = 0xFFFF2BD6.toInt()
        private const val TAG = "OpenTiles"
        private const val SONGS_DIRECTORY = "songs"
        private const val ARTWORK_SIZE = 256
        /** Album covers are a little bigger: they show large in the album strip. */
        private const val COVER_SIZE = 384
        private const val MIN_ARTWORK_SIZE = 32
        private const val COLOR_SAMPLE_SIZE = 24
        private const val JPEG_QUALITY = 88
    }
}
