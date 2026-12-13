package io.github.eyalshimshi.opentiles.ui.board

import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.roundToInt

/** Small repeating pictures a skin draws with: each made once, the first time it's needed. */
internal class BoardTextures(private val skin: BoardSkin, private val density: Float) {

    /** Fine dark lines across, like an old screen. */
    val scanlines: ShaderBrush by lazy {
        val step = max(3, (3f * density).roundToInt())
        val line = max(1, density.roundToInt())
        repeating(1, step) { canvas, paint ->
            paint.color = Color.Black.copy(alpha = 0.45f)
            canvas.drawRect(0f, 0f, 1f, line.toFloat(), paint)
        }
    }

    /** Paper's grain. */
    val grain: ShaderBrush by lazy {
        val side = 96
        repeating(side, side) { canvas, paint ->
            for (dot in 0 until 1100) {
                paint.color = Color(0xFF6E5A3A).copy(alpha = 0.04f + 0.1f * noise(dot * 17 + 3))
                val x = (noise(dot * 3 + 1) * side).toInt().toFloat()
                val y = (noise(dot * 5 + 2) * side).toInt().toFloat()
                canvas.drawRect(x, y, x + 1f, y + 1f, paint)
            }
        }
    }

    /** Printed dots in the pattern color, in staggered rows. */
    val halftone: ShaderBrush by lazy { dots(skin.pattern, cellDp = 18f, radiusDp = 5f) }

    /** Small printed dots in the second pattern color (comic boards). */
    val halftone2: ShaderBrush by lazy { dots(skin.pattern2, cellDp = 9f, radiusDp = 2f) }

    /** Fine black dots, for comic tiles. */
    val tileDots: ShaderBrush by lazy { dots(Color.Black, cellDp = 6f, radiusDp = 1.4f) }

    /** Diagonal pen strokes, for inked tiles. */
    val hatch: ShaderBrush by lazy {
        val side = max(8, (9f * density).roundToInt())
        repeating(side, side) { canvas, paint ->
            paint.color = Color.White.copy(alpha = 0.22f)
            paint.strokeWidth = max(1f, density)
            canvas.drawLine(Offset(0f, side.toFloat()), Offset(side.toFloat(), 0f), paint)
            canvas.drawLine(Offset(-1f, 1f), Offset(1f, -1f), paint)
            canvas.drawLine(Offset(side - 1f, side + 1f), Offset(side + 1f, side - 1f), paint)
        }
    }

    /** A handheld screen's pixel grid. */
    val lcd: ShaderBrush by lazy {
        val cell = max(3, (3f * density).roundToInt())
        repeating(cell, cell) { canvas, paint ->
            paint.color = skin.pattern.copy(alpha = 0.09f)
            canvas.drawRect(0f, 0f, cell.toFloat(), 1f, paint)
            canvas.drawRect(0f, 0f, 1f, cell.toFloat(), paint)
        }
    }

    /** Glyphs of falling code, white, side by side: [GLYPHS] cells of [glyphWidth] by [glyphHeight]. */
    val glyphs: ImageBitmap by lazy {
        val image = ImageBitmap(glyphWidth * GLYPHS.length, glyphHeight)
        val canvas = Canvas(image)
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = Color.White.toArgb()
            textSize = glyphHeight * 0.82f
            typeface = Typeface.MONOSPACE
            textAlign = android.graphics.Paint.Align.CENTER
        }
        for (index in GLYPHS.indices) {
            canvas.nativeCanvas.drawText(GLYPHS, index, index + 1, glyphWidth * (index + 0.5f), glyphHeight * 0.8f, paint)
        }
        image
    }

    val glyphWidth = max(6, (11f * density).roundToInt())
    val glyphHeight = max(8, (14f * density).roundToInt())

    private fun dots(color: Color, cellDp: Float, radiusDp: Float): ShaderBrush {
        val cell = max(4, (cellDp * density).roundToInt())
        val radius = radiusDp * density
        return repeating(cell, cell * 2) { canvas, paint ->
            paint.color = color
            canvas.drawCircle(Offset(cell / 2f, cell / 2f), radius, paint)
            canvas.drawCircle(Offset(0f, cell * 1.5f), radius, paint)
            canvas.drawCircle(Offset(cell.toFloat(), cell * 1.5f), radius, paint)
        }
    }

    private fun repeating(width: Int, height: Int, draw: (Canvas, Paint) -> Unit): ShaderBrush {
        val image = ImageBitmap(width, height)
        val paint = Paint().apply { isAntiAlias = true }
        draw(Canvas(image), paint)
        return ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
    }

    companion object {
        const val GLYPHS = "01アイウエオカキクケコサシ7Z"
    }
}

