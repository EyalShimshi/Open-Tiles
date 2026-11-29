package io.github.eyalshimshi.opentiles.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.ui.theme.Lab
import io.github.eyalshimshi.opentiles.ui.theme.songSeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A song's artwork as a squircle (corners at [cornerPercent] of its size): the picture from the
 * file's tags, or a monogram on the song's color when there is none.
 */
@Composable
fun SongArtwork(song: Song, artwork: File?, size: Dp, modifier: Modifier = Modifier, cornerPercent: Int = 28) {
    val shape = RoundedCornerShape(percent = cornerPercent)
    val bitmap by produceState<ImageBitmap?>(null, artwork) {
        value = if (artwork == null) {
            null
        } else {
            withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(artwork.path)?.asImageBitmap() }.getOrNull() }
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape),
        )
    } else {
        val seed = songSeed(song.seedColor, song.title)
        val textColor = if (Lab.luminance(seed) > 0.4) Color.Black else Color.White
        val fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }
        Box(
            modifier = modifier.size(size).clip(shape).background(Color(seed)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = monogram(song.title),
                color = textColor,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/** The first letter of the title's first one or two words. */
fun monogram(title: String): String =
    title.split(' ', '-', '_').filter { it.isNotBlank() }.take(2).mapNotNull { word ->
        word.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
    }.joinToString("").ifEmpty { "♪" }

/** [count] of three stars, filled in the primary color; read as "2 of 3 stars". */
@Composable
fun Stars(count: Int, size: Dp, description: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Row(modifier.clearAndSetSemantics { contentDescription = description }) {
        for (index in 0 until 3) {
            Icon(
                imageVector = if (index < count) AppIcons.Star else AppIcons.StarOutline,
                contentDescription = null,
                tint = if (index < count) color else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(size),
            )
        }
    }
}
