package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.Album
import io.github.eyalshimshi.opentiles.data.AlbumKind
import io.github.eyalshimshi.opentiles.data.AlbumSuggestion
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.SongProblem
import io.github.eyalshimshi.opentiles.data.UpdateRules
import io.github.eyalshimshi.opentiles.data.album
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Home (round 11, as in Beat Saber): albums along the top, the chosen album's songs below (each
 * with its best rank), and at the bottom of every album but the built-in one, the way to add songs
 * to it. A song opens its panel ([SongPanel]): its levels, modifiers and Play.
 */
@Composable
fun HomeScreen(
    albums: List<Album>?,
    songs: List<Song>?,
    progress: Map<String, Int>,
    albumId: String,
    onAlbum: (String) -> Unit,
    suggestions: List<AlbumSuggestion>,
    onSuggestion: (AlbumSuggestion) -> Unit,
    onSuggestionLater: (AlbumSuggestion) -> Unit,
    message: Int?,
    onMessageShown: () -> Unit,
    artworkOf: (Song) -> File?,
    coverOf: (Album) -> File?,
    onFind: (Album) -> Unit,
    onNewAlbum: () -> Unit,
    onEditAlbum: (Album) -> Unit,
    onSong: (Song) -> Unit,
    onSettings: () -> Unit,
    /** A newer Open Tiles on GitHub (D-51), offered in a card; null for none. */
    update: UpdateRules.Release? = null,
    onUpdateLater: () -> Unit = {},
) {
    val all = albums.orEmpty()
    val album = all.firstOrNull { it.id == albumId } ?: all.firstOrNull() ?: Album.STARTER
    val list = songs.orEmpty().filter { it.album == album.id }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            item(key = "logo") { Logo(onSettings, Modifier.padding(horizontal = 16.dp)) }
            if (update != null) {
                item(key = "update") { Box(Modifier.padding(horizontal = 16.dp)) { UpdateCard(update, onUpdateLater) } }
            }
            item(key = "albums") {
                AlbumStrip(all, album.id, songs.orEmpty(), coverOf, onAlbum, onNewAlbum)
            }
            item(key = "album-title") {
                AlbumTitle(album, list.size, onEdit = { onEditAlbum(album) }, Modifier.padding(horizontal = 16.dp))
            }
            for (suggestion in suggestions) {
                item(key = "suggestion:" + suggestion.tag) {
                    SuggestionCard(suggestion, { onSuggestion(suggestion) }, { onSuggestionLater(suggestion) }, Modifier.padding(horizontal = 16.dp))
                }
            }
            if (songs != null && list.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(if (album.kind == AlbumKind.CUSTOM) R.string.album_empty_custom else R.string.album_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Neon.TextMuted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(list, key = { it.id }) { song ->
                SongRow(song, progress[song.id], artworkOf(song), { onSong(song) }, Modifier.padding(horizontal = 16.dp))
            }
            if (album.kind != AlbumKind.STARTER) {
                item(key = "find") {
                    NeonButton(
                        text = stringResource(R.string.action_find_songs),
                        onClick = { onFind(album) },
                        icon = AppIcons.Add,
                        filled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (message != null) {
            Toast(stringResource(message), onMessageShown, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** "OPEN TILES" in two neon colors, with the settings button. */
@Composable
private fun Logo(onSettings: () -> Unit, modifier: Modifier) {
    val neon = LocalNeon.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 14.dp, bottom = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            // The name reads left to right in Hebrew too ("OPEN TILES", not "TILES OPEN").
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row {
                    GlowText("OPEN ", style = MaterialTheme.typography.headlineMedium, color = neon.accent, maxLines = 1)
                    GlowText("TILES", style = MaterialTheme.typography.headlineMedium, color = neon.partner, maxLines = 1)
                }
            }
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .width(110.dp)
                    .height(3.dp)
                    .background(Brush.horizontalGradient(listOf(neon.accent, neon.partner))),
            )
        }
        NeonIconButton(AppIcons.Settings, stringResource(R.string.settings_title), onSettings)
    }
}

/** The albums side by side, the chosen one glowing, and a tile to make a new one. */
@Composable
private fun AlbumStrip(
    albums: List<Album>,
    chosen: String,
    songs: List<Song>,
    coverOf: (Album) -> File?,
    onAlbum: (String) -> Unit,
    onNewAlbum: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            val count = songs.count { it.album == album.id }
            val name = albumName(album)
            val description = stringResource(R.string.album_description, name, count)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(ALBUM_TILE)
                    .semantics { contentDescription = description }
                    .clickable(role = Role.Tab, onClickLabel = name) { onAlbum(album.id) },
            ) {
                AlbumCover(album, coverOf(album), ALBUM_TILE, album.id == chosen)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (album.id == chosen) Color(album.color) else Neon.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        item(key = "new") {
            val label = stringResource(R.string.album_new)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(ALBUM_TILE)
                    .clickable(role = Role.Button, onClickLabel = label, onClick = onNewAlbum),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(ALBUM_TILE)
                        .border(1.5.dp, Neon.TextMuted.copy(alpha = 0.6f), NeonShapes.Small),
                ) {
                    Text("+", style = MaterialTheme.typography.displaySmall, color = Neon.TextMuted)
                }
                Spacer(Modifier.height(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = Neon.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** An album's cover: its photo, or its emoji on its color; glowing when [chosen]. */
@Composable
internal fun AlbumCover(album: Album, cover: File?, size: Dp, chosen: Boolean = false, modifier: Modifier = Modifier) {
    val color = Color(album.color)
    val bitmap by produceState<ImageBitmap?>(null, cover, album.hasCover) {
        value = if (cover == null || !album.hasCover) {
            null
        } else {
            withContext(Dispatchers.IO) { runCatching { android.graphics.BitmapFactory.decodeFile(cover.path)?.asImageBitmap() }.getOrNull() }
        }
    }
    val framed = modifier
        .size(size)
        .then(if (chosen) Modifier.neonGlow(color, NeonShapes.Small, 1f) else Modifier)
        .border(if (chosen) 2.5.dp else 1.dp, color.copy(alpha = if (chosen) 1f else 0.5f), NeonShapes.Small)
    val image = bitmap
    if (image != null) {
        Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = framed)
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = framed.background(Brush.linearGradient(listOf(color.copy(alpha = 0.55f), Neon.Surface, color.copy(alpha = 0.25f)))),
        ) {
            Text(album.emoji ?: "\uD83C\uDFB5", fontSize = (size.value * 0.42f).sp, maxLines = 1)
        }
    }
}

/** An album's name: the player's, or the built-in albums' own in the app's language. */
@Composable
internal fun albumName(album: Album): String = album.name?.takeIf { it.isNotBlank() } ?: stringResource(
    when (album.kind) {
        AlbumKind.STARTER -> R.string.album_starter
        AlbumKind.CUSTOM -> R.string.album_custom
        AlbumKind.USER -> R.string.album_untitled
    },
)

/** The chosen album's name, how many songs it has, and (if it can be changed) the way to edit it. */
@Composable
private fun AlbumTitle(album: Album, count: Int, onEdit: () -> Unit, modifier: Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.padding(top = 10.dp)) {
        Column(Modifier.weight(1f)) {
            GlowText(albumName(album).uppercase(), style = MaterialTheme.typography.titleLarge, color = Color(album.color), maxLines = 1)
            Text(pluralStringResource(R.plurals.album_songs, count, count), style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted)
        }
        if (album.editable) {
            NeonButton(stringResource(R.string.album_edit), onEdit, filled = false, compact = true)
        }
    }
}

/** An album to make (or songs to move into one), from the songs' own tags. */
@Composable
private fun SuggestionCard(suggestion: AlbumSuggestion, onYes: () -> Unit, onLater: () -> Unit, modifier: Modifier) {
    val partner = LocalNeon.current.partner
    NeonPanel(modifier.fillMaxWidth(), color = partner, glow = true) {
        Text(stringResource(R.string.album_suggestion_title).uppercase(), style = MaterialTheme.typography.labelLarge, color = partner)
        Spacer(Modifier.height(6.dp))
        val existing = suggestion.existing
        Text(
            text = if (existing != null) {
                pluralStringResource(R.plurals.album_suggestion_move, suggestion.songs.size, suggestion.songs.size, albumName(existing))
            } else {
                pluralStringResource(R.plurals.album_suggestion_new, suggestion.songs.size, suggestion.songs.size, suggestion.name)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Neon.Text,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton(
                stringResource(if (existing != null) R.string.album_suggestion_move_action else R.string.album_suggestion_make),
                onYes,
                Modifier.weight(1f),
                color = partner,
                compact = true,
            )
            NeonButton(stringResource(R.string.scan_new_not_now), onLater, Modifier.weight(1f), filled = false, compact = true)
        }
    }
}

@Composable
private fun SongRow(song: Song, progress: Int?, artwork: File?, onClick: () -> Unit, modifier: Modifier) {
    val problem = song.problem
    val status = when {
        progress != null -> stringResource(R.string.song_making_tiles, progress)
        problem != null -> stringResource(problemText(problem))
        else -> listOfNotNull(song.artist, formatDuration(song.durationMs), bpmText(song)).joinToString(" · ")
    }
    val accent = LocalNeon.current.accent
    // The best rank on the hardest level played.
    val best = Difficulty.entries.reversed().firstNotNullOfOrNull { level -> song.best[level.name]?.takeIf { it.current }?.let { level to it } }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(Neon.Surface, NeonShapes.Panel)
            .border(1.dp, accent.copy(alpha = if (progress != null) 0.7f else 0.25f), NeonShapes.Panel)
            // Progress runs along the bottom edge, so the row keeps its height and the list doesn't jump.
            .drawWithContent {
                drawContent()
                if (progress != null) {
                    val bar = PROGRESS_BAR.toPx()
                    drawRect(accent, Offset(0f, size.height - bar), Size(size.width * progress / 100f, bar))
                }
            }
            .clickable(onClickLabel = stringResource(R.string.action_song_details), onClick = onClick)
            .padding(12.dp),
    ) {
        SongArtwork(song, artwork, 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (progress == null && problem != null) Neon.Danger else Neon.TextMuted,
            )
        }
        if (best != null) {
            val (level, score) = best
            val rank = Rank.entries.firstOrNull { it.label == score.rank }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = score.rank.orEmpty(),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = DisplayFont),
                    color = rankTint(rank),
                    maxLines = 1,
                )
                Text(stringResource(difficultyName(level)).uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.TextMuted, maxLines = 1)
            }
        }
    }
}

/** A rank's color outside the game: gold at the top, red at the bottom. */
@Composable
internal fun rankTint(rank: Rank?): Color = when (rank) {
    Rank.SSS, Rank.SS -> Neon.Gold
    Rank.S, Rank.A -> LocalNeon.current.accent
    Rank.B, Rank.C -> Neon.Text
    Rank.D, Rank.E -> Neon.Danger
    null -> Neon.TextMuted
}

/** A short message at the bottom of the screen that goes away by itself. */
@Composable
internal fun Toast(text: String, onGone: () -> Unit, modifier: Modifier) {
    LaunchedEffect(text) {
        delay(TOAST_MS)
        onGone()
    }
    NeonPanel(
        glow = true,
        raised = true,
        modifier = modifier
            .navigationBarsPadding()
            .padding(16.dp)
            .fillMaxWidth(),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
    }
}

private const val TOAST_MS = 2800L
private val ALBUM_TILE = 92.dp

fun difficultyName(difficulty: Difficulty): Int = when (difficulty) {
    Difficulty.EASY -> R.string.difficulty_easy
    Difficulty.NORMAL -> R.string.difficulty_normal
    Difficulty.HARD -> R.string.difficulty_hard
    Difficulty.HARDEST -> R.string.difficulty_hardest
}

/** The name of what a game plays: a difficulty, or "My sheet". */
fun sheetName(sheet: Sheet): Int = when (sheet) {
    is Sheet.Made -> difficultyName(sheet.difficulty)
    Sheet.Mine -> R.string.sheet_mine
}

internal fun problemText(problem: SongProblem): Int = when (problem) {
    SongProblem.MISSING -> R.string.song_problem_missing
    SongProblem.UNSUPPORTED -> R.string.song_problem_unsupported
    SongProblem.TOO_SHORT -> R.string.song_problem_too_short
}

/** Minutes and seconds, like 3:07; null when unknown. */
fun formatDuration(ms: Long): String? {
    if (ms <= 0) return null
    val seconds = ms / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

internal fun bpmText(song: Song): String? = if (song.chartVersion > 0 && song.bpm > 0) "${Math.round(song.bpm)} BPM" else null

/** The analysis progress along a song row's bottom edge. */
private val PROGRESS_BAR = 3.dp
