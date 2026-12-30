package io.github.eyalshimshi.opentiles.data

/**
 * An album to offer (round 11): songs in Custom songs whose files name the same album. [existing]
 * is the player's album already made from that tag (then the songs are offered a move there), or
 * null (a new album named [name], its cover from the songs' artwork).
 */
data class AlbumSuggestion(val tag: String, val name: String, val songs: List<Song>, val existing: Album?)

object AlbumSuggestions {

    /**
     * What to offer: for each album tag among the songs in Custom songs, either the player's album
     * made from it or named like it (one song is enough to offer the move), or else a new album
     * (two songs or more). Tags put off ([dismissed]) aren't offered again. Biggest first.
     */
    fun of(songs: List<Song>, albums: List<Album>, dismissed: Set<String>): List<AlbumSuggestion> {
        val loose = songs.filter { !it.builtIn && it.album == Album.CUSTOM_ID && !it.albumTag.isNullOrBlank() }
        return loose
            .groupBy { key(it.albumTag!!) }
            .filterKeys { it.isNotEmpty() && it !in dismissed }
            .mapNotNull { (tag, group) ->
                val existing = albums.firstOrNull { it.kind == AlbumKind.USER && (it.fromTag == tag || key(it.name.orEmpty()) == tag) }
                if (existing == null && group.size < MIN_SONGS) return@mapNotNull null
                AlbumSuggestion(tag, group.first().albumTag!!.trim(), group, existing)
            }
            .sortedByDescending { it.songs.size }
    }

    /** An album tag as compared: lower case, spaces made single. */
    fun key(tag: String): String = tag.trim().lowercase().replace(Regex("\\s+"), " ")

    /** A new album is offered for this many songs or more. */
    const val MIN_SONGS = 2
}
