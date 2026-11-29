package io.github.eyalshimshi.opentiles.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.artworkPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A song's artwork as a sharp square with a neon edge: the picture from the file's tags, or its
 * monogram on the song's color when there is none.
 */
@Composable
fun SongArtwork(song: Song, artwork: File?, size: Dp, modifier: Modifier = Modifier) {
    val palette = artworkPalette(song.seedColor, LocalNeon.current)
    val bitmap by produceState<ImageBitmap?>(null, artwork) {
        value = if (artwork == null) {
            null
        } else {
            withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(artwork.path)?.asImageBitmap() }.getOrNull() }
        }
    }
    val image = bitmap
    val framed = modifier
        .size(size)
        .border(if (size >= 96.dp) 2.dp else 1.dp, palette.accent.copy(alpha = 0.8f))
    if (image != null) {
        Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = framed)
    } else {
        val fontSize = with(LocalDensity.current) { (size * 0.38f).toSp() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = framed.background(Brush.linearGradient(listOf(palette.accent.copy(alpha = 0.45f), Neon.Surface, palette.partner.copy(alpha = 0.35f)))),
        ) {
            Text(text = monogram(song.title), color = Neon.Text, fontSize = fontSize, fontFamily = DisplayFont, maxLines = 1)
        }
    }
}

/** The first letter of the title's first one or two words. */
fun monogram(title: String): String =
    title.split(' ', '-', '_').filter { it.isNotBlank() }.take(2).mapNotNull { word ->
        word.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    }.joinToString("").ifEmpty { "♪" }

/** [count] of three stars in glowing gold; read as "2 of 3 stars". */
@Composable
fun Stars(count: Int, size: Dp, description: String, modifier: Modifier = Modifier, color: Color = Neon.Gold) {
    Row(modifier.clearAndSetSemantics { contentDescription = description }) {
        for (index in 0 until 3) {
            Icon(
                imageVector = if (index < count) AppIcons.Star else AppIcons.StarOutline,
                contentDescription = null,
                tint = if (index < count) color else Neon.TextMuted.copy(alpha = 0.5f),
                modifier = Modifier.size(size),
            )
        }
    }
}
