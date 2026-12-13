package io.github.eyalshimshi.opentiles.data

/**
 * The designs' ids, as kept in the settings. The looks themselves are in `ui.theme.Designs`; this
 * list lives here so the settings can check a stored id without knowing what a design looks like.
 */
object DesignIds {
    const val NEON = "neon"
    const val ALBUM_ART = "album_art"
    const val CLASSIC = "classic"
    const val LASER = "laser"
    const val ICE = "ice"
    const val SYNTHWAVE = "synthwave"
    const val VAPORWAVE = "vaporwave"
    const val NIGHT_DRIVE = "night_drive"
    const val ARCADE = "arcade"
    const val HANDHELD = "handheld"
    const val GRAND_PIANO = "grand_piano"
    const val IVORY = "ivory"
    const val MONO = "mono"
    const val SWISS = "swiss"
    const val FLAT = "flat"
    const val PAPER = "paper"
    const val DAYLIGHT = "daylight"
    const val GILDED = "gilded"
    const val VELVET = "velvet"
    const val FOREST = "forest"
    const val OCEAN = "ocean"
    const val PASTEL = "pastel"
    const val TERMINAL = "terminal"
    const val AMBER = "amber"
    const val GLASS = "glass"
    const val AURORA = "aurora"
    const val BUBBLEGUM = "bubblegum"
    const val SODA = "soda"
    const val COMIC = "comic"
    const val POP_ART = "pop_art"

    /** Every design, in the gallery's order. */
    val ALL: List<String> = listOf(
        NEON, ALBUM_ART, LASER, ICE,
        SYNTHWAVE, VAPORWAVE, NIGHT_DRIVE,
        ARCADE, HANDHELD,
        CLASSIC, GRAND_PIANO, IVORY,
        MONO, SWISS, FLAT,
        PAPER, DAYLIGHT,
        GILDED, VELVET,
        FOREST, OCEAN, PASTEL,
        TERMINAL, AMBER,
        GLASS, AURORA,
        BUBBLEGUM, SODA,
        COMIC, POP_ART,
    )

    /** The designs that look like the boards there were before designs (Settings → Board). */
    val BOARDS: List<String> = listOf(NEON, CLASSIC, ALBUM_ART)

    /**
     * The design to use: the stored one if it still exists (else Neon), or, before a design was ever
     * chosen, the one that looks like the board picked in an older version ([legacyBoardStyle], the
     * old "board_style" setting: NEON, CLASSIC or SONG), so nobody's look changes on updating.
     */
    fun resolve(stored: String?, legacyBoardStyle: String?): String = when {
        stored != null -> stored.takeIf { it in ALL } ?: NEON
        legacyBoardStyle == "CLASSIC" -> CLASSIC
        legacyBoardStyle == "SONG" -> ALBUM_ART
        else -> NEON
    }
}
