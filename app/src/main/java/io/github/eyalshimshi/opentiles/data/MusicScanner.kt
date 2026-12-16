package io.github.eyalshimshi.opentiles.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** A song file the music scanner found on the phone. */
data class FoundSong(
    val uri: String,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val album: String? = null,
    /** The file's name, without its extension. */
    val fileName: String? = null,
    /** Its folder from the top of the storage, like "Music/Rock" ([MusicFolders.folderOf]); "" for the top. */
    val folder: String = "",
    /** When it came onto the phone (downloaded or copied), ms since 1970; 0 when unknown. */
    val addedAtMs: Long = 0L,
) {
    /** Whether [songs] has it already: the same file, or the same title and length. */
    fun isIn(songs: List<Song>): Boolean = songs.any { song ->
        song.uri == uri || (song.title.equals(title, ignoreCase = true) && abs(song.durationMs - durationMs) < SAME_LENGTH_MS)
    }

    private companion object {
        const val SAME_LENGTH_MS = 1500L
    }
}

/**
 * Lists the music on the phone through Android's media store, like a music player does. Needs
 * the read-audio permission (asked only when the player opens the scanner).
 */
object MusicScanner {

    /** Songs shorter than this can't have tiles. */
    private const val MIN_DURATION_MS = 10_000L

    /** A file's full path: read only for its folder, on Android 9 and older. */
    @Suppress("DEPRECATION")
    private const val DATA = MediaStore.MediaColumns.DATA

    /** Every music file the media store knows of, by title, with its folder. Throws [SecurityException] without the permission. */
    suspend fun find(context: Context): List<FoundSong> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        // Where each file is: its path from the top of the storage (Android 10+), else the file's full path.
        val where = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
        } else {
            arrayOf(DATA)
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
        ) + where
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val order = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val found = ArrayList<FoundSong>()
        context.contentResolver.query(collection, projection, selection, arrayOf(MIN_DURATION_MS.toString()), order)?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val name = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val added = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
            val bucket = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME) else -1
            val data = cursor.getColumnIndex(DATA)
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(id))
                val fileName = cursor.getString(name)?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() }
                val songTitle = cursor.getString(title)?.trim()?.takeIf { it.isNotEmpty() } ?: fileName ?: continue
                val songArtist = cursor.getString(artist)?.trim()?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
                val songAlbum = cursor.getString(album)?.trim()?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
                val folder = MusicFolders.folderOf(
                    relativePath = if (relativePath >= 0) cursor.getString(relativePath) else null,
                    dataPath = if (data >= 0) cursor.getString(data) else null,
                    bucket = if (bucket >= 0) cursor.getString(bucket) else null,
                )
                // The media store keeps when a file was added in seconds.
                val addedAt = if (added >= 0) cursor.getLong(added) * 1000 else 0L
                found.add(FoundSong(uri.toString(), songTitle, songArtist, cursor.getLong(duration), songAlbum, fileName, folder, addedAt))
            }
        }
        found
    }
}
