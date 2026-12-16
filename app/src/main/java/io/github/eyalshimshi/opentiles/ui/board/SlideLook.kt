package io.github.eyalshimshi.opentiles.ui.board

/**
 * How a long tile that ends in a slide is joined to its slide tile (round 10: ten to choose from
 * in Settings → Look). The long tile reaches the slide tile's bottom edge; the look is what is
 * drawn where they meet ([BoardPainter.drawSlideLink]).
 */
enum class SlideLook {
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
}
