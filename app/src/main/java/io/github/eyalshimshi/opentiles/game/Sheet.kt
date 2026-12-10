package io.github.eyalshimshi.opentiles.game

/** Which tiles a game plays: a level Open Tiles made, or the player's own sheet from Tap Studio. */
sealed interface Sheet {
    /** Where the sheet's best game is kept in the song's best scores. */
    val key: String

    data class Made(val difficulty: Difficulty) : Sheet {
        override val key: String get() = difficulty.name
    }

    data object Mine : Sheet {
        override val key: String = "MINE"
    }
}
