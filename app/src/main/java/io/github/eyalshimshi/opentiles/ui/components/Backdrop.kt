package io.github.eyalshimshi.opentiles.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import io.github.eyalshimshi.opentiles.ui.board.BoardPainter
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign

/**
 * What lies behind every screen: the design's background color, or, for designs with a backdrop
 * (paper, frosted glass, aurora…), their board's background standing still.
 */
@Composable
fun DesignBackdrop(modifier: Modifier = Modifier) {
    val design = LocalDesign.current
    if (!design.backdrop) {
        Box(modifier.background(design.palette.background))
        return
    }
    val density = LocalDensity.current.density
    val painter = remember(design.board, density) { BoardPainter(design.board, density) }
    Canvas(modifier) {
        with(painter) { drawBackground(STILL_MS, 0f, size.height * LINE, size.height / ROWS) }
    }
}

/** The moment the backdrop shows: twinkles and drifting things stand still there. */
private const val STILL_MS = 2400.0
private const val LINE = 0.75f
private const val ROWS = 4.25f
