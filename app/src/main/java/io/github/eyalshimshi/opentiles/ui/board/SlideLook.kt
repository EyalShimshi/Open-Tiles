package io.github.eyalshimshi.opentiles.ui.board

/**
 * How a long tile that ends in a slide is joined to its slide tile (round 10: ten to choose from
 * in Settings → Look, and the earlier ones too). With the ten, the long tile reaches the slide
 * tile's bottom edge ([reachesSlide]); the earlier ones keep their own shape. The look is what is
 * drawn where they meet ([BoardPainter.drawSlideLink]).
 */
enum class SlideLook(val reachesSlide: Boolean = true) {
    /** A solid wedge from the long tile's top up to the slide tile's top corner. */
    RAMP,

    /** The long tile's top turns sideways into the slide tile, like an L. */
    HOOK,

    /** A thick curved pipe from the long tile's top into the slide tile's side. */
    PIPE,

    /** A solid diagonal strap from the long tile's top into the slide tile. */
    STRAP,

    /** A white arrow from the long tile's top into the slide tile. */
    ARROW,

    /** Three white chevrons at the join, lighting up in turn toward the slide tile. */
    CHEVRONS,

    /** A see-through copy of the slide tile above the long tile, with an arrow across. */
    SHADOW,

    /** A curve of diamonds from the long tile's top to the slide tile. */
    DOTS,

    /** The long tile's top sweeps sideways into the slide tile in a smooth S. */
    WAVE,

    /** A lightning bolt from the long tile's top into the slide tile. */
    ZAP,

    /** Round 8's pick: the long tile's line bends across and up into the slide tile as an arrow. */
    ELBOW(reachesSlide = false),

    /** Round 7: a slanted band with chevrons, and chevrons on the slide tile. */
    BAND(reachesSlide = false),

    /** Round 7: a bridge in the long tile's colors, and the slide tile drawn as part of it. */
    TWIN(reachesSlide = false),

    /** Round 7: chevrons marching along a curve into the slide tile, a target on it. */
    TRAIL(reachesSlide = false),

    /** Round 7: a touch point gliding over into the slide tile, again and again. */
    FINGER(reachesSlide = false),

    /** Round 9: the long tile stops early and a solid band, as wide as it, slants up into the slide tile. */
    BEND(reachesSlide = false),
}
