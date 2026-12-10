package io.github.eyalshimshi.opentiles.data

import io.github.eyalshimshi.opentiles.game.Take
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Tap Studio recordings, one file per song, oldest first, in the app's private storage. */
class TakesRepository(directory: File) {

    private val json = Json { ignoreUnknownKeys = true }
    private val takesDirectory = File(directory, "takes")
    private val serializer = ListSerializer(Take.serializer())
    private val mutex = Mutex()

    suspend fun load(songId: String): List<Take> = withContext(Dispatchers.IO) {
        mutex.withLock { read(songId) }
    }

    /** Adds [take] to the song's recordings and returns how many it has now. */
    suspend fun add(songId: String, take: Take): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val takes = read(songId) + take
            takesDirectory.mkdirs()
            val target = file(songId)
            val temporary = File(takesDirectory, target.name + ".tmp")
            temporary.writeText(json.encodeToString(serializer, takes))
            if (!temporary.renameTo(target)) {
                target.delete()
                temporary.renameTo(target)
            }
            takes.size
        }
    }

    suspend fun delete(songId: String) = withContext(Dispatchers.IO) {
        mutex.withLock { file(songId).delete() }
    }

    private fun read(songId: String): List<Take> {
        val source = file(songId)
        if (!source.exists()) return emptyList()
        return runCatching { json.decodeFromString(serializer, source.readText()) }.getOrDefault(emptyList())
    }

    private fun file(songId: String) = File(takesDirectory, "$songId.json")
}
