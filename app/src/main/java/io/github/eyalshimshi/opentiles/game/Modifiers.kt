package io.github.eyalshimshi.opentiles.game

/**
 * A game modifier (round 11, after Beat Saber's): it changes how a level plays, and the score by
 * [scorePercent] (added up with the others, as in Beat Saber). Modifiers in the same [group] rule
 * each other out: choosing one drops the others.
 */
enum class Modifier(val scorePercent: Int, val group: Group?) {
    /** The song plays on after the health bar runs out; the score is then halved. */
    NO_FAIL(0, Group.FAILING),

    /** Piano Tiles' rule: the lowest row first, and one mistake ends the game. */
    ONE_LIFE(0, Group.FAILING),

    /** As [ONE_LIFE], with four mistakes. */
    FOUR_LIVES(0, Group.FAILING),

    /** No failing, no score, no red and no buzz on mistakes: just play. */
    ZEN(-100, Group.FAILING),

    /** The song at 0.85 times its speed (and pitch). */
    SLOWER(-30, Group.SPEED),

    /** The song at 1.2 times its speed. */
    FASTER(8, Group.SPEED),

    /** The song at 1.4 times its speed. */
    SUPER_FAST(10, Group.SPEED),

    /** Long tiles become tap tiles. */
    NO_LONG(-10, null),

    /** Slide tiles become tap tiles. */
    NO_SLIDES(-5, null),

    /** Doubles become single tiles. */
    NO_DOUBLES(-10, null),

    /** Tiles fade away before they reach the line. */
    GHOST(11, Group.VISIBILITY),

    /** Tiles show up late, halfway down the board. */
    SUDDEN(7, Group.VISIBILITY),

    /** Precision 100%: only a finger on the tile hits it, and the timing is tight. */
    STRICT(8, Group.TIMING),

    /** Precision 0%: taps near a tile, or a little early or late, still hit it. */
    RELAXED(-20, Group.TIMING),

    /** The lanes are mixed differently in every game. */
    RANDOM(0, null),

    /** Two lanes, for one hand. */
    ONE_HAND(-30, Group.LANES),

    /** Five lanes. */
    FIVE_LANES(5, Group.LANES),

    /** Six lanes. */
    SIX_LANES(10, Group.LANES),
    ;

    enum class Group { FAILING, SPEED, VISIBILITY, TIMING, LANES }
}

/** A choice of modifiers, kept between games (Settings). */
data class Modifiers(val chosen: Set<Modifier> = emptySet()) {

    operator fun contains(modifier: Modifier): Boolean = modifier in chosen

    /** [modifier] on or off; on, the others in its group go off. */
    fun toggled(modifier: Modifier): Modifiers = if (modifier in chosen) {
        Modifiers(chosen - modifier)
    } else {
        Modifiers(chosen.filter { modifier.group == null || it.group != modifier.group }.toSet() + modifier)
    }

    /** What the score is multiplied by: 1 plus the modifiers' percentages, as in Beat Saber; 0 in Zen. */
    val scoreFactor: Double
        get() = if (Modifier.ZEN in chosen) 0.0 else (1.0 + chosen.sumOf { it.scorePercent } / 100.0).coerceAtLeast(0.0)

    /** The best rank these modifiers allow: easier ones cap it (accuracy times [scoreFactor], up to 100%). */
    val maxRank: Rank? get() = if (Modifier.ZEN in chosen) null else Rank.of(scoreFactor.coerceAtMost(1.0))

    /** How fast the song plays. */
    val speed: Double
        get() = when {
            Modifier.SLOWER in chosen -> 0.85
            Modifier.FASTER in chosen -> 1.2
            Modifier.SUPER_FAST in chosen -> 1.4
            else -> 1.0
        }

    /** How many lanes the board has. */
    val lanes: Int
        get() = when {
            Modifier.ONE_HAND in chosen -> 2
            Modifier.FIVE_LANES in chosen -> 5
            Modifier.SIX_LANES in chosen -> 6
            else -> LANES
        }

    /** The precision the game is played at (0 to 100; [Timing.LAVA_ACCURACY] without a timing modifier). */
    val accuracy: Int
        get() = when {
            Modifier.STRICT in chosen -> Timing.MAX_ACCURACY
            Modifier.RELAXED in chosen -> 0
            else -> Timing.LAVA_ACCURACY
        }

    /** Lives (Piano Tiles' lowest-row rule), or 0 for the health bar or no failing at all. */
    val lives: Int
        get() = when {
            Modifier.ONE_LIFE in chosen -> 1
            Modifier.FOUR_LIVES in chosen -> 4
            else -> 0
        }

    val zen: Boolean get() = Modifier.ZEN in chosen
    val noFail: Boolean get() = Modifier.NO_FAIL in chosen

    /** As stored in the settings: the modifiers' names, comma separated. */
    fun encode(): String = chosen.sortedBy { it.ordinal }.joinToString(",") { it.name }

    companion object {
        val NONE = Modifiers()

        fun decode(text: String?): Modifiers {
            if (text.isNullOrBlank()) return NONE
            var result = NONE
            for (name in text.split(',')) {
                val modifier = Modifier.entries.firstOrNull { it.name == name.trim() } ?: continue
                if (modifier !in result) result = result.toggled(modifier)
            }
            return result
        }
    }
}
