package io.github.eyalshimshi.opentiles.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The icons Open Tiles uses, all with sharp corners: Material Icons in their "Sharp" style (by
 * Google, Apache License 2.0), defined here so the large icon library isn't needed, and a few
 * drawn from their geometry.
 */
object AppIcons {
    val Add: ImageVector by lazy { icon("Add", "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z") }
    val Close: ImageVector by lazy {
        icon("Close", "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z")
    }
    val Pause: ImageVector by lazy { icon("Pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z") }
    val PlayArrow: ImageVector by lazy { icon("PlayArrow", "M8 5v14l11-7z") }
    val Refresh: ImageVector by lazy {
        icon(
            "Refresh",
            "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08" +
                "c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z",
        )
    }
    val Warning: ImageVector by lazy { icon("Warning", "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z") }
    val Info: ImageVector by lazy { icon("Info", "M3 3h18v18H3V3zm8 4v2h2V7h-2zm0 4v6h2v-6h-2z", evenOdd = true) }

    /** Sending a file out of the app: an arrow up out of a tray (Material "File upload"). */
    val Share: ImageVector by lazy { icon("Share", "M5 20h14v-2H5v2zM5 10h4v6h6v-6h4l-7-7-7 7z") }

    // Auto-mirrored (flipped in right-to-left languages such as Hebrew)
    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z", autoMirror = true)
    }

    val Settings: ImageVector by lazy { gear() }
    val Watch: ImageVector by lazy { eye() }
    val Star: ImageVector by lazy { star(filled = true) }
    val StarOutline: ImageVector by lazy { star(filled = false) }

    /** Recording: a sharp-edged dot (an octagon). */
    val Record: ImageVector by lazy { polygons("Record", listOf((0 until 8).map { point(8f, 22.5 + it * 45.0) })) }
}

private fun icon(name: String, path: String, autoMirror: Boolean = false, evenOdd: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        fill = SolidColor(Color.Black),
    ).build()

/** Points around (12, 12) at [radius] and [degrees] (0 is up, clockwise). */
private fun point(radius: Float, degrees: Double): Pair<Float, Float> {
    val angle = Math.toRadians(degrees - 90.0)
    return Pair(12f + radius * cos(angle).toFloat(), 12f + radius * sin(angle).toFloat())
}

/** A gear with eight flat teeth and a diamond hole. */
private fun gear(): ImageVector {
    val outline = ArrayList<Pair<Float, Float>>()
    for (tooth in 0 until 8) {
        val center = tooth * 45.0
        outline.add(point(7.4f, center - 17.0))
        outline.add(point(10.4f, center - 9.0))
        outline.add(point(10.4f, center + 9.0))
        outline.add(point(7.4f, center + 17.0))
    }
    val hole = listOf(point(3.6f, 0.0), point(3.6f, 90.0), point(3.6f, 180.0), point(3.6f, 270.0))
    return polygons("Settings", listOf(outline, hole))
}

/** An eye of straight lines with a diamond pupil. */
private fun eye(): ImageVector {
    val outer = listOf(1f to 12f, 7f to 5.5f, 17f to 5.5f, 23f to 12f, 17f to 18.5f, 7f to 18.5f)
    val inner = listOf(3.8f to 12f, 8f to 7.6f, 16f to 7.6f, 20.2f to 12f, 16f to 16.4f, 8f to 16.4f)
    val pupil = listOf(12f to 8.4f, 15.6f to 12f, 12f to 15.6f, 8.4f to 12f)
    return polygons("Watch", listOf(outer, inner, pupil))
}

/** Filled polygons; where they overlap, they cut holes into each other (even-odd). */
private fun polygons(name: String, shapes: List<List<Pair<Float, Float>>>): ImageVector {
    val path = PathData {
        for (shape in shapes) {
            moveTo(shape[0].first, shape[0].second)
            for (point in shape.drop(1)) lineTo(point.first, point.second)
            close()
        }
    }
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(pathData = path, pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()
}

/** A five-pointed star, filled or outlined, in a 24-unit box. */
private fun star(filled: Boolean): ImageVector {
    val points = (0 until 10).map { index ->
        val radius = if (index % 2 == 0) 9.5f else 4f
        val angle = -PI / 2 + index * PI / 5
        Pair(12f + radius * cos(angle).toFloat(), 12.6f + radius * sin(angle).toFloat())
    }
    val path = PathData {
        moveTo(points[0].first, points[0].second)
        for (point in points.drop(1)) lineTo(point.first, point.second)
        close()
    }
    return ImageVector.Builder(
        name = if (filled) "Star" else "StarOutline",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = path,
        fill = if (filled) SolidColor(Color.Black) else null,
        stroke = if (filled) null else SolidColor(Color.Black),
        strokeLineWidth = if (filled) 0f else 1.6f,
        strokeLineJoin = StrokeJoin.Miter,
    ).build()
}
