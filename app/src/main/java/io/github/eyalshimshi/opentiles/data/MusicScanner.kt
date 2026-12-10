package io.github.eyalshimshi.opentiles.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** A song file the music scanner found on the phone. */
data class FoundSong(val uri: String, val title: String, val artist: String?, val durationMs: Long) {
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

    /** Every music file the media store knows of, by title. Throws [SecurityException] without the permission. */
    suspend fun find(context: Context): List<FoundSong> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val order = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val found = ArrayList<FoundSong>()
        context.contentResolver.query(collection, projection, selection, arrayOf(MIN_DURATION_MS.toString()), order)?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val name = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, cursor.getLong(id))
                val songTitle = cursor.getString(title)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: cursor.getString(name)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                    ?: continue
                val songArtist = cursor.getString(artist)?.trim()?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
                found.add(FoundSong(uri.toString(), songTitle, songArtist, cursor.getLong(duration)))
            }
        }
        found
    }
}
