package io.github.eyalshimshi.opentiles.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.Album
import io.github.eyalshimshi.opentiles.data.AlbumKind
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonDialog
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the album editor saves: the album as changed, and a new cover photo or none. */
class AlbumEdit(val album: Album, val photo: Uri?, val removeCover: Boolean)

/**
 * Makes a new album ([album] null) or changes one (round 11): its name, its color, and an emoji or
 * a photo from the gallery as its cover. The player's own albums can be removed here (their songs
 * go back to Custom songs). The photo picker needs no permission.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumEditor(album: Album?, cover: File?, onSave: (AlbumEdit) -> Unit, onRemove: (Album) -> Unit, onDismiss: () -> Unit) {
    val start = album ?: Album(id = "", kind = AlbumKind.USER, color = ALBUM_COLORS.first(), emoji = ALBUM_EMOJIS.first())
    val builtInName = if (album != null && album.name == null) albumName(album) else ""
    var name by remember { mutableStateOf(album?.name ?: builtInName) }
    var color by remember { mutableStateOf(start.color) }
    var emoji by remember { mutableStateOf(start.emoji ?: ALBUM_EMOJIS.first()) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var removeCover by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photo = uri
            removeCover = false
        }
    }
    val hasCover = photo != null || (start.hasCover && !removeCover)
    NeonDialog(stringResource(if (album == null) R.string.album_new else R.string.album_edit), onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverPreview(start.copy(color = color, emoji = emoji, hasCover = hasCover), if (photo == null && hasCover) cover else null, photo)
            Spacer(Modifier.width(14.dp))
            NameField(name, Color(color)) { name = it.take(MAX_NAME) }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.album_color).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (choice in ALBUM_COLORS) {
                val chosen = choice == color
                val description = stringResource(R.string.album_color_choice, ALBUM_COLORS.indexOf(choice) + 1)
                Box(
                    Modifier
                        .size(34.dp)
                        .background(Color(choice), NeonShapes.Small)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) Color.White else Color.Black.copy(alpha = 0.4f), NeonShapes.Small)
                        .semantics { contentDescription = description }
                        .clickable(role = Role.RadioButton) { color = choice },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.album_cover).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (choice in ALBUM_EMOJIS) {
                val chosen = !hasCover && choice == emoji
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .background(if (chosen) Color(color).copy(alpha = 0.35f) else Neon.Surface, NeonShapes.Small)
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) Color(color) else Neon.TextMuted.copy(alpha = 0.3f), NeonShapes.Small)
                        .clickable(role = Role.RadioButton) {
                            emoji = choice
                            photo = null
                            removeCover = true
                        },
                ) {
                    Text(choice, fontSize = 20.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        NeonButton(
            stringResource(R.string.album_photo),
            { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            Modifier.fillMaxWidth(),
            filled = false,
            compact = true,
        )
        Spacer(Modifier.height(18.dp))
        NeonButton(
            text = stringResource(R.string.album_save),
            onClick = {
                val changed = start.copy(
                    name = name.trim().takeIf { it.isNotEmpty() && it != builtInName },
                    color = color,
                    emoji = emoji,
                )
                onSave(AlbumEdit(changed, photo, removeCover && photo == null))
            },
            enabled = name.isNotBlank() || album?.kind != AlbumKind.USER,
            modifier = Modifier.fillMaxWidth(),
        )
        if (album != null && album.removable) {
            Spacer(Modifier.height(10.dp))
            NeonButton(
                text = stringResource(if (confirmRemove) R.string.album_remove_sure else R.string.album_remove),
                onClick = { if (confirmRemove) onRemove(album) else confirmRemove = true },
                filled = confirmRemove,
                color = Neon.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CoverPreview(album: Album, cover: File?, photo: Uri?) {
    if (photo == null) {
        AlbumCover(album, cover, 72.dp, chosen = true)
        return
    }
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, photo) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(photo)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
                }?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    val framed = Modifier
        .size(72.dp)
        .border(2.5.dp, Color(album.color), NeonShapes.Small)
    if (image != null) {
        Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = framed)
    } else {
        Box(framed.background(Neon.Surface))
    }
}

@Composable
private fun NameField(name: String, color: Color, onChange: (String) -> Unit) {
    val hint = stringResource(R.string.album_name)
    BasicTextField(
        value = name,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = Neon.Text),
        cursorBrush = SolidColor(color),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, color.copy(alpha = 0.7f))
            .padding(12.dp)
            .semantics { contentDescription = hint },
        decorationBox = { field ->
            Box {
                if (name.isEmpty()) Text(hint, style = MaterialTheme.typography.titleMedium, color = Neon.TextMuted)
                field()
            }
        },
    )
}

private const val MAX_NAME = 40

/** The colors an album can have: the neon colors, and a few more. */
private val ALBUM_COLORS = listOf(
    0xFF00F0FF, 0xFFFF2BD6, 0xFFB6FF1A, 0xFFFF8A1F, 0xFFA36BFF, 0xFFFF2E63, 0xFFFFE14D, 0xFF3D8BFF, 0xFF2EF2A0, 0xFFFFFFFF,
).map { it.toInt() }

/** Emoji an album can wear as its cover. */
private val ALBUM_EMOJIS = listOf(
    "\uD83C\uDFB5", "\uD83C\uDFB6", "\uD83C\uDFB9", "\uD83C\uDFB8", "\uD83E\uDD41", "\uD83C\uDFBA", "\uD83C\uDFBB", "\uD83C\uDFA4",
    "\uD83C\uDFA7", "\uD83D\uDCBF", "\uD83D\uDD25", "⚡", "✨", "\uD83C\uDF1F", "\uD83D\uDC9C", "\uD83D\uDC99",
    "\uD83D\uDC9A", "\uD83D\uDDA4", "\uD83C\uDF08", "\uD83C\uDF19", "☀️", "\uD83C\uDF0A", "\uD83C\uDF34", "\uD83C\uDF38",
    "\uD83D\uDE80", "\uD83D\uDC7E", "\uD83C\uDFAE", "\uD83D\uDC51", "\uD83D\uDC8E", "\uD83E\uDD84", "\uD83D\uDC31", "\uD83D\uDC36",
    "\uD83E\uDD73", "\uD83D\uDE0E", "\uD83D\uDC83", "\uD83D\uDD7A", "\uD83C\uDF89", "\uD83C\uDFC6", "❄️", "\uD83C\uDF55",
)
