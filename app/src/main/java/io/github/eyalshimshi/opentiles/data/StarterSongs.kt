package io.github.eyalshimshi.opentiles.data

import android.net.Uri

/**
 * The songs that come with Open Tiles (round 11), with Ode to Joy in the starter album. They are
 * free to share (Creative Commons Attribution 4.0, or public domain), credited in About, in the
 * README and in assets/licenses/songs.md. They are played straight from the app's assets.
 */
object StarterSongs {
    class Entry(val id: String, val file: String, val title: String, val artist: String, val durationMs: Long, val seedColor: Int, val credit: String) {
        val uri: String get() = "$SCHEME:///$FOLDER/$file"
    }

    /** The scheme of a song in the app's assets: asset:///songs/name.mp3. */
    const val SCHEME = "asset"
    private const val FOLDER = "songs"

    val ALL = listOf(
        Entry("starter-01", "01-valse-gymnopedie.mp3", "Valse Gymnopedie", "Kevin MacLeod", 191_760, 0xFF3D8BFF.toInt(), "Kevin MacLeod (incompetech.com) · CC BY 4.0"),
        Entry("starter-02", "02-twelve-mornings.mp3", "12 Mornings", "Jason Shaw", 153_390, 0xFFFFE14D.toInt(), "Jason Shaw (audionautix.com) · CC BY 4.0"),
        Entry("starter-03", "03-feels-good-to-be.mp3", "Feels Good To Be", "Jason Shaw", 170_970, 0xFFB6FF1A.toInt(), "Jason Shaw (audionautix.com) · CC BY 4.0"),
        Entry("starter-04", "04-dead-drop.mp3", "Dead Drop", "Kevin MacLeod", 142_710, 0xFFFF2E63.toInt(), "Kevin MacLeod (incompetech.com) · CC BY 4.0"),
        Entry("starter-05", "05-maple-leaf-rag.mp3", "Maple Leaf Rag", "Scott Joplin", 147_960, 0xFFFF8A1F.toInt(), "Scott Joplin, played by Pracchia-78 (Wikimedia Commons) · public domain"),
        Entry("starter-06", "06-voxel-revolution.mp3", "Voxel Revolution", "Kevin MacLeod", 129_910, 0xFFA36BFF.toInt(), "Kevin MacLeod (incompetech.com) · CC BY 4.0"),
        Entry("starter-07", "07-code-blue.mp3", "Code Blue", "Jason Shaw", 142_730, 0xFF00F0FF.toInt(), "Jason Shaw (audionautix.com) · CC BY 4.0"),
        Entry("starter-08", "08-transition.mp3", "Transition", "Jason Shaw", 114_360, 0xFFFF2BD6.toInt(), "Jason Shaw (audionautix.com) · CC BY 4.0"),
        Entry("starter-09", "09-chibi-ninja.mp3", "Chibi Ninja", "Eric Skiff", 123_350, 0xFF00FF9C.toInt(), "Eric Skiff (ericskiff.com/music) · CC BY 4.0"),
    )

    /** Who made the song that came with the app, and its license; null for other songs. */
    fun creditOf(songId: String): String? = ALL.firstOrNull { it.id == songId }?.credit

    /** The path inside the app's assets of a song at [uri], or null if it isn't one of them. */
    fun assetPath(uri: Uri): String? =
        if (uri.scheme == SCHEME) uri.path?.trimStart('/')?.takeIf { it.isNotEmpty() } else null
}
