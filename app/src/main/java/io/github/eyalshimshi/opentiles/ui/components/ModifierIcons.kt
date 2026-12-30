package io.github.eyalshimshi.opentiles.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.game.Modifier

/**
 * The modifiers' pictures (round 11, after Beat Saber's): line drawings with sharp corners, in one
 * color (tinted where they are shown), on a 24-unit grid. The "No" modifiers strike their tile
 * through; the lane modifiers show a board with that many lanes.
 */
object ModifierIcons {
    private val icons: Map<Modifier, ImageVector> by lazy { Modifier.entries.associateWith(::draw) }

    fun of(modifier: Modifier): ImageVector = icons.getValue(modifier)

    private fun draw(modifier: Modifier): ImageVector = Drawing(modifier.name).apply {
        when (modifier) {
            Modifier.NO_FAIL -> {
                line("M12 2.5 L19.5 5.5 V12.5 L12 21.5 L4.5 12.5 V5.5 Z")
                line("M8.3 12 L11 14.7 L15.8 9.4")
            }
            Modifier.ONE_LIFE -> fill(heart(12f, 12.5f, 1f))
            Modifier.FOUR_LIVES -> {
                for (x in listOf(6.8f, 17.2f)) for (y in listOf(7f, 17.2f)) fill(heart(x, y, 0.5f))
            }
            Modifier.ZEN -> {
                fill("M12 2 L15.3 10.5 L12 17 L8.7 10.5 Z")
                fill("M1.8 7.5 L9.7 11.6 L11.3 17 L4.6 15.2 Z")
                fill("M22.2 7.5 L14.3 11.6 L12.7 17 L19.4 15.2 Z")
                line("M3 20.5 H21")
            }
            Modifier.SLOWER -> line("M9 5.5 L15.5 12 L9 18.5")
            Modifier.FASTER -> line("M5 5.5 L11.5 12 L5 18.5 M12.5 5.5 L19 12 L12.5 18.5")
            Modifier.SUPER_FAST -> line("M2.5 5.5 L9 12 L2.5 18.5 M8.75 5.5 L15.25 12 L8.75 18.5 M15 5.5 L21.5 12 L15 18.5")
            Modifier.NO_LONG -> {
                line("M9 2.5 H15 V21.5 H9 Z")
                strike()
            }
            Modifier.NO_SLIDES -> {
                line("M6.5 20.5 V11 H16.5")
                line("M13 7.5 L16.5 11 L13 14.5")
                strike()
            }
            Modifier.NO_DOUBLES -> {
                line("M3 7 H9.5 V17 H3 Z M14.5 7 H21 V17 H14.5 Z")
                strike()
            }
            // A tile of its corners and dashes: there, and not quite.
            Modifier.GHOST -> line(
                "M7.5 3.5 H3.5 V7.5 M16.5 3.5 H20.5 V7.5 M20.5 16.5 V20.5 H16.5 M7.5 20.5 H3.5 V16.5 " +
                    "M10.5 3.5 H13.5 M10.5 20.5 H13.5 M3.5 10.5 V13.5 M20.5 10.5 V13.5",
            )
            // Nothing above the line; the tile shows up below it.
            Modifier.SUDDEN -> {
                line("M2 10 H22")
                line("M8 3 V4.5 M16 3 V4.5 M8 6.5 V7.5 M16 6.5 V7.5")
                fill("M7.5 12 H16.5 V21.5 H7.5 Z")
            }
            Modifier.STRICT -> {
                line("M5.5 5.5 H18.5 V18.5 H5.5 Z")
                line("M12 1.5 V5.5 M12 18.5 V22.5 M1.5 12 H5.5 M18.5 12 H22.5")
                fill("M10 10 H14 V14 H10 Z")
            }
            // A wide window around the tile's time.
            Modifier.RELAXED -> {
                line("M2.5 12 H21.5")
                line("M6 8.5 L2.5 12 L6 15.5 M18 8.5 L21.5 12 L18 15.5")
                fill("M10 8 H14 V16 H10 Z")
            }
            Modifier.RANDOM -> {
                line("M2.5 7 H7.5 L16.5 17 H21 M2.5 17 H7.5 L16.5 7 H21")
                line("M18.2 4.2 L21 7 L18.2 9.8 M18.2 14.2 L21 17 L18.2 19.8")
            }
            Modifier.ONE_HAND -> board(2, listOf(Triple(0, 12.5f, 19f), Triple(1, 5f, 11.5f)))
            Modifier.FIVE_LANES -> board(5, listOf(Triple(0, 13.5f, 19.5f), Triple(2, 8f, 14f), Triple(3, 14.5f, 20f), Triple(4, 4.5f, 10f)))
            Modifier.SIX_LANES -> board(6, listOf(Triple(0, 13f, 19f), Triple(2, 7.5f, 13.5f), Triple(3, 14.5f, 20f), Triple(5, 4.5f, 10f)))
        }
    }.build()

    /** An angular heart around ([x], [y]), [scale] times 17 units wide. */
    private fun heart(x: Float, y: Float, scale: Float): String {
        val points = listOf(0f to 8.5f, -8.5f to 0f, -8.5f to -4.5f, -4.5f to -8.5f, 0f to -4f, 4.5f to -8.5f, 8.5f to -4.5f, 8.5f to 0f)
        return points.mapIndexed { index, (dx, dy) -> (if (index == 0) "M" else "L") + "${x + dx * scale} ${y + dy * scale}" }.joinToString(" ") + " Z"
    }

    /** A board of [lanes] lanes in a frame, thin lines between them, with tiles: (lane, top, bottom). */
    private fun Drawing.board(lanes: Int, tiles: List<Triple<Int, Float, Float>>) {
        val left = 2.5f
        val width = 19f / lanes
        line("M2.5 2.5 H21.5 V21.5 H2.5 Z")
        thin((1 until lanes).joinToString(" ") { "M${left + it * width} 2.5 V21.5" })
        for ((lane, top, bottom) in tiles) {
            val x = left + lane * width + LANE_GAP
            fill("M$x $top H${x + width - 2 * LANE_GAP} V$bottom H$x Z")
        }
    }

    /** The "No" modifiers' stroke through their picture. */
    private fun Drawing.strike() = line("M3.5 3.5 L20.5 20.5")

    private const val STROKE = 1.7f
    private const val THIN_STROKE = 0.7f
    private const val LANE_GAP = 0.75f

    /** A picture made of lines (sharp, square ends), thin lines and filled shapes. */
    private class Drawing(private val name: String) {
        private val lines = StringBuilder()
        private val thinLines = StringBuilder()
        private val fills = StringBuilder()

        fun line(path: String) {
            lines.append(path).append(' ')
        }

        fun thin(path: String) {
            thinLines.append(path).append(' ')
        }

        fun fill(path: String) {
            fills.append(path).append(' ')
        }

        fun build(): ImageVector {
            val builder = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            if (fills.isNotEmpty()) {
                builder.addPath(pathData = nodes(fills), pathFillType = PathFillType.NonZero, fill = SolidColor(Color.Black))
            }
            for ((paths, width) in listOf(thinLines to THIN_STROKE, lines to STROKE)) {
                if (paths.isEmpty()) continue
                builder.addPath(
                    pathData = nodes(paths),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Square,
                    strokeLineJoin = StrokeJoin.Miter,
                )
            }
            return builder.build()
        }

        private fun nodes(path: CharSequence) = PathParser().parsePathString(path.toString()).toNodes()
    }
}
