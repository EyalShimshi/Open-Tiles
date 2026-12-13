package io.github.eyalshimshi.opentiles

import io.github.eyalshimshi.opentiles.data.FoundSong
import io.github.eyalshimshi.opentiles.data.MusicFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicFoldersTest {

    @Test
    fun folderFromTheRelativePathTheFilePathOrTheBucket() {
        assertEquals("Music/Rock", MusicFolders.folderOf("Music/Rock/", null, "Rock"))
        assertEquals("", MusicFolders.folderOf("", null, null))
        assertEquals("Music", MusicFolders.folderOf(null, "/storage/emulated/0/Music/song.mp3", null))
        assertEquals("Music/Albums", MusicFolders.folderOf(null, "/storage/1A2B-3C4D/Music/Albums/song.mp3", null))
        assertEquals("Download", MusicFolders.folderOf(null, "/sdcard/Download/song.mp3", null))
        assertEquals("", MusicFolders.folderOf(null, "/storage/emulated/0/song.mp3", null))
        assertEquals("WhatsApp Audio", MusicFolders.folderOf(null, null, "WhatsApp Audio"))
        assertEquals("", MusicFolders.folderOf(null, null, null))
    }

    @Test
    fun recordingsAndOtherAudioAreToldFromMusic() {
        val other = listOf(
            "Recordings/Call",
            "Recordings/Voice Recorder",
            "Call",
            "CallRecordings",
            "Sounds",
            "Voice Recorder",
            "MIUI/sound_recorder/call_rec",
            "Record/PhoneRecord",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202401",
            "Telegram/Telegram Audio",
            "Notifications",
            "Ringtones",
            "Alarms",
            "Podcasts",
            "Audiobooks",
            "Android/media/com.google.android.apps.recorder",
            "הקלטות שיחה",
            "רינגטונים",
        )
        other.forEach { assertTrue(it, MusicFolders.isOtherAudio(it)) }
        val music = listOf("", "Music", "Music/Rock", "Download", "Music/Sounds of Summer", "Music/XL Records", "מוזיקה/ישראלי", "Bluetooth")
        music.forEach { assertFalse(it, MusicFolders.isOtherAudio(it)) }
    }

    private fun song(title: String, folder: String, uri: String = "content://media/$folder/$title") =
        FoundSong(uri = uri, title = title, artist = null, durationMs = 180_000, folder = folder)

    @Test
    fun songFoldersByNameThenTheOtherAudio() {
        val songs = listOf(
            song("A call", "Recordings/Call"),
            song("Hey Jude", "Music/Beatles"),
            song("Imagine", "Music"),
            song("Let It Be", "music/beatles"),
            song("Ding", "Ringtones"),
            song("Yesterday", "Music/Beatles"),
        )
        val folders = MusicFolders.group(songs)
        assertEquals(listOf("Music/Beatles", "Music", "Recordings/Call", "Ringtones"), folders.map { it.path })
        assertEquals(listOf(false, false, true, true), folders.map { it.other })
        // Case doesn't split a folder; songs keep their order.
        assertEquals(listOf("Hey Jude", "Let It Be", "Yesterday"), folders.first().songs.map { it.title })
        assertEquals("Beatles", folders.first().name)
    }

    @Test
    fun aSearchKeepsOnlyMatchingSongsBestFirst() {
        val folders = MusicFolders.group(
            listOf(
                song("Love call", "Recordings/Call", uri = "1"),
                song("All you need is love", "Music/Beatles", uri = "2"),
                song("Help", "Music/Beatles", uri = "3"),
                song("Love me do", "Music/Beatles", uri = "4"),
                song("Lovely", "Music", uri = "5"),
            ),
        )
        assertEquals(folders, MusicFolders.arrange(folders, null))
        val found = MusicFolders.arrange(folders, mapOf("1" to 0, "2" to 200, "4" to 0, "5" to 100))
        // The other audio stays last even with the best match; the folder with the best match comes first.
        assertEquals(listOf("Music/Beatles", "Music", "Recordings/Call"), found.map { it.path })
        assertEquals(listOf("Love me do", "All you need is love"), found.first().songs.map { it.title })
        assertTrue(MusicFolders.arrange(folders, emptyMap()).isEmpty())
    }
}
