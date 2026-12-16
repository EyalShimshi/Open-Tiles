package io.github.eyalshimshi.opentiles.data

import java.util.Locale

/** A folder of songs the music scanner found. */
data class SongFolder(
    /** From the top of the storage, like "Music/Rock"; "" for the top itself. */
    val path: String,
    /** Recordings, ringtones, voice messages and the like: listed last, under "Other audio", closed at first. */
    val other: Boolean,
    val songs: List<FoundSong>,
) {
    /** The folder's own name, like "Rock"; "" for the top of the storage. */
    val name: String get() = path.substringAfterLast('/')

    /** Identifies the folder: case doesn't count, as on most phone storage. */
    val key: String get() = path.lowercase(Locale.ROOT)
}

/**
 * The music scanner's folders: where each file is, and which folders hold songs and which hold other audio (call and
 * voice recordings, ringtones, voice messages, podcasts). Pure, so it's unit-tested.
 */
object MusicFolders {

    /** A song added this many days ago or less counts as just downloaded; this many are offered at once. */
    const val NEW_SONG_DAYS = 3L
    const val NEW_SONGS_SHOWN = 3
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * A file's folder from the top of its storage, like "Music/Rock": from the media store's relative path (Android
     * 10+), else from the file's path, else its folder's name ([bucket]); "" for the top.
     */
    fun folderOf(relativePath: String?, dataPath: String?, bucket: String?): String {
        if (relativePath != null) return clean(relativePath)
        if (!dataPath.isNullOrBlank() && dataPath.contains('/')) {
            return clean(dataPath.substringBeforeLast('/').replace(STORAGE_TOP, ""))
        }
        return bucket?.let(::clean).orEmpty()
    }

    /** Whether the folder at [path], or a folder it's in, looks like recordings or other audio that isn't songs. */
    fun isOtherAudio(path: String): Boolean = path.split('/').any(::isOtherFolder)

    /** [songs] by folder: song folders by name, then the other audio; songs in their own order within each folder. */
    /**
     * Songs that just came onto the phone (round 8): added in the last [NEW_SONG_DAYS] days, not in
     * [songs] yet and not put off ([dismissed], by file), not other audio; newest first, at most
     * [NEW_SONGS_SHOWN].
     */
    fun justDownloaded(found: List<FoundSong>, songs: List<Song>, dismissed: Set<String>, nowMs: Long): List<FoundSong> {
        val since = nowMs - NEW_SONG_DAYS * DAY_MS
        return found
            .filter { it.addedAtMs in since..nowMs && it.uri !in dismissed && !isOtherAudio(it.folder) && !it.isIn(songs) }
            .sortedByDescending { it.addedAtMs }
            .take(NEW_SONGS_SHOWN)
    }

    fun group(songs: List<FoundSong>): List<SongFolder> {
        val byKey = LinkedHashMap<String, MutableList<FoundSong>>()
        for (song in songs) byKey.getOrPut(song.folder.lowercase(Locale.ROOT)) { ArrayList() }.add(song)
        return byKey.values
            .map { list -> list.first().folder.let { path -> SongFolder(path, isOtherAudio(path), list) } }
            .sortedWith(
                compareBy<SongFolder> { it.other }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.path },
            )
    }

    /**
     * [folders] with only the songs a search matched ([scores], by URI: lower is better), best first, and only the
     * folders with any; song folders still before the other audio, then the best match first. All of them for no
     * search (null).
     */
    fun arrange(folders: List<SongFolder>, scores: Map<String, Int>?): List<SongFolder> {
        if (scores == null) return folders
        return folders
            .mapNotNull { folder ->
                val matching = folder.songs.filter { it.uri in scores }.sortedBy { scores.getValue(it.uri) }
                if (matching.isEmpty()) null else folder.copy(songs = matching)
            }
            .sortedWith(compareBy<SongFolder> { it.other }.thenBy { folder -> scores.getValue(folder.songs.first().uri) })
    }

    private fun clean(path: String): String = path.trim().replace(SLASHES, "/").trim('/')

    private fun isOtherFolder(name: String): Boolean {
        // "CallRecordings" is "call recordings"; "sound_recorder" is "sound recorder".
        val words = FuzzySearch.words(name.replace(CAMEL_CASE, " "))
        if (words.isEmpty()) return false
        if (words.joinToString(" ") in OTHER_FOLDERS) return true
        if (words.any { it in OTHER_WORDS }) return true
        val compact = words.joinToString("")
        return OTHER_PARTS.any { compact.contains(it) }
    }

    /** The top of a storage in a file's path: the phone's own (/storage/emulated/0), a card's (/storage/1A2B-3C4D)… */
    private val STORAGE_TOP =
        Regex("""^/(?:storage/emulated/\d+|storage/self/primary|storage/[^/]+|sdcard\d*|mnt/sdcard|mnt/media_rw/[^/]+|data/media/\d+)(?=/|$)""")
    private val SLASHES = Regex("/{2,}")
    private val CAMEL_CASE = Regex("""(?<=\p{Ll})(?=\p{Lu})""")

    private fun normalized(vararg names: String): Set<String> = names.map { FuzzySearch.normalize(it) }.toSet()

    /** Folders that are other audio by their whole name only ("Sounds", Samsung's old voice recorder folder). */
    private val OTHER_FOLDERS = normalized("sounds", "sound", "msgrec", "ספרי שמע")

    /** A word anywhere in a folder's name that makes it other audio. */
    private val OTHER_WORDS = normalized(
        "call", "calls", "callrec", "record", "recording", "recordings", "recorder", "recorders", "voice", "voices",
        "voicemail", "memo", "memos", "dictaphone", "ringtone", "ringtones", "notification", "notifications", "alarm",
        "alarms", "podcast", "podcasts", "audiobook", "audiobooks", "whatsapp", "telegram",
        "הקלטה", "הקלטות", "הקלטת", "שיחה", "שיחות", "מקליט", "רשמקול", "רינגטון", "רינגטונים", "צלצול", "צלצולים",
        "התראה", "התראות", "מעורר", "פודקאסט", "פודקאסטים", "קולית", "קוליות",
    )

    /** Parts of names written as one word ("PhoneRecord", "voicenotes", "myringtones"). */
    private val OTHER_PARTS = listOf(
        "callrec", "phonerecord", "soundrecord", "voicerecord", "audiorecord", "screenrecord", "voicenote", "voicememo",
        "voicemail", "ringtone", "whatsapp", "telegram", "podcast", "audiobook",
    )
}
