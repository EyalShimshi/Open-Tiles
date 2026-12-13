package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.SongProblem
import io.github.eyalshimshi.opentiles.data.UpdateRules
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChoice
import io.github.eyalshimshi.opentiles.ui.components.NeonDialog
import io.github.eyalshimshi.opentiles.ui.components.NeonIconButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.SectionTitle
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.components.Stars
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@Composable
fun HomeScreen(
    songs: List<Song>?,
    progress: Map<String, Int>,
    difficulty: Difficulty,
    message: Int?,
    onMessageShown: () -> Unit,
    artworkOf: (Song) -> File?,
    onPick: () -> Unit,
    onFind: () -> Unit,
    onPlay: (Song) -> Unit,
    onDemo: (Song) -> Unit,
    onStudio: (Song) -> Unit,
    onPlaySheet: (Song) -> Unit,
    onShareTaps: (Song) -> Unit,
    onRemake: (Song) -> Unit,
    onRemove: (Song) -> Unit,
    onDifficulty: (Difficulty) -> Unit,
    onSettings: () -> Unit,
    /** The timing offset now (ms), shown on the calibration button. */
    offsetMs: Int = 0,
    /** Opens the timing calibration (round 6: on the home screen, it matters that much). */
    onCalibrate: () -> Unit = {},
    /** A newer Open Tiles on GitHub (D-51), offered in a card; null for none. */
    update: UpdateRules.Release? = null,
    onUpdateLater: () -> Unit = {},
) {
    var details by remember { mutableStateOf<Song?>(null) }
    val list = songs.orEmpty()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            item(key = "logo") { Logo(onSettings) }
            if (update != null) {
                item(key = "update") { UpdateCard(update, onUpdateLater) }
            }
            item(key = "difficulty") {
                NeonChoice(
                    options = Difficulty.entries.map { stringResource(difficultyName(it)) },
                    selected = difficulty.ordinal,
                    onSelect = { onDifficulty(Difficulty.entries[it]) },
                )
            }
            item(key = "add") {
                NeonButton(
                    text = stringResource(R.string.action_add_song),
                    onClick = onPick,
                    icon = AppIcons.Add,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }
            item(key = "find") {
                NeonButton(
                    text = stringResource(R.string.action_find_songs),
                    onClick = onFind,
                    filled = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "calibrate") {
                NeonButton(
                    text = stringResource(R.string.action_calibrate_now, stringResource(R.string.offset_value, signedMs(offsetMs))),
                    onClick = onCalibrate,
                    filled = false,
                    color = LocalNeon.current.partner,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (songs != null && list.none { !it.builtIn }) {
                item(key = "invite") { InviteCard() }
            }
            item(key = "title") { SectionTitle(stringResource(R.string.home_songs)) }
            items(list, key = { it.id }) { song ->
                SongRow(
                    song = song,
                    progress = progress[song.id],
                    difficulty = difficulty,
                    artwork = artworkOf(song),
                    onClick = { onPlay(song) },
                    onLongClick = { details = song },
                )
            }
        }
        if (message != null) {
            Toast(stringResource(message), onMessageShown, Modifier.align(Alignment.BottomCenter))
        }
    }

    details?.let { song ->
        // Show the library's latest copy (progress and best scores change while the dialog is open).
        val current = songs?.firstOrNull { it.id == song.id } ?: song
        SongDialog(
            song = current,
            artwork = artworkOf(current),
            busy = progress.containsKey(current.id),
            onPlay = {
                details = null
                onPlay(current)
            },
            onDemo = {
                details = null
                onDemo(current)
            },
            onStudio = {
                details = null
                onStudio(current)
            },
            onPlaySheet = {
                details = null
                onPlaySheet(current)
            },
            onShare = {
                details = null
                onShareTaps(current)
            },
            onRemake = {
                details = null
                onRemake(current)
            },
            onRemove = {
                details = null
                onRemove(current)
            },
            onDismiss = { details = null },
        )
    }
}

/** "OPEN TILES" in two neon colors, with the settings button. */
@Composable
private fun Logo(onSettings: () -> Unit) {
    val neon = LocalNeon.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 18.dp, bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            // The name reads left to right in Hebrew too ("OPEN TILES", not "TILES OPEN").
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row {
                    GlowText("OPEN ", style = MaterialTheme.typography.headlineLarge, color = neon.accent, maxLines = 1)
                    GlowText("TILES", style = MaterialTheme.typography.headlineLarge, color = neon.partner, maxLines = 1)
                }
            }
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .width(120.dp)
                    .height(3.dp)
                    .background(Brush.horizontalGradient(listOf(neon.accent, neon.partner))),
            )
        }
        NeonIconButton(AppIcons.Settings, stringResource(R.string.settings_title), onSettings)
    }
}

@Composable
private fun InviteCard() {
    NeonPanel(Modifier.fillMaxWidth(), color = LocalNeon.current.partner) {
        Text(stringResource(R.string.invite_title).uppercase(), style = MaterialTheme.typography.labelLarge, color = LocalNeon.current.partner)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.invite_body), style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(
    song: Song,
    progress: Int?,
    difficulty: Difficulty,
    artwork: File?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val best = song.best[difficulty.name]
    val problem = song.problem
    val status = when {
        progress != null -> stringResource(R.string.song_making_tiles, progress)
        problem != null -> stringResource(problemText(problem))
        else -> listOfNotNull(song.artist, formatDuration(song.durationMs), bpmText(song)).joinToString(" · ")
    }
    val accent = LocalNeon.current.accent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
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
            .combinedClickable(
                onClickLabel = stringResource(R.string.action_play),
                onLongClickLabel = stringResource(R.string.action_song_details),
                onLongClick = onLongClick,
                onClick = onClick,
            )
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
            Spacer(Modifier.width(8.dp))
            Stars(best.stars, 16.dp, stringResource(R.string.stars_description, best.stars))
        }
    }
}

@Composable
private fun SongDialog(
    song: Song,
    artwork: File?,
    busy: Boolean,
    onPlay: () -> Unit,
    onDemo: () -> Unit,
    onStudio: () -> Unit,
    onPlaySheet: () -> Unit,
    onShare: () -> Unit,
    onRemake: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeonDialog(song.title, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SongArtwork(song, artwork, 72.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                song.artist?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = Neon.Text, maxLines = 2) }
                if (song.chartVersion > 0) {
                    Text(
                        text = stringResource(R.string.song_facts, Math.round(song.bpm).toInt(), formatSeconds(song.analysisMs)),
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.TextMuted,
                    )
                }
                if (song.takes > 0) {
                    Text(
                        text = stringResource(R.string.song_takes, song.takes),
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.TextMuted,
                    )
                }
            }
        }
        for (sheet in Difficulty.entries.map { Sheet.Made(it) } + Sheet.Mine) {
            val best = song.best[sheet.key]
            // How hard the level plays, the same measure on every song (SPEC-04 §7.7).
            val rating = (sheet as? Sheet.Made)?.let { song.ratings[it.difficulty.name] }
            if (best == null && rating == null) continue
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(sheetName(sheet)).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.Text)
                    if (rating != null) {
                        Text(
                            text = stringResource(R.string.level_rating, difficultyMeter(rating.stars), rating.perSecond),
                            style = MaterialTheme.typography.bodySmall,
                            color = Neon.TextMuted,
                        )
                    }
                }
                if (best != null) {
                    Stars(best.stars, 16.dp, stringResource(R.string.stars_description, best.stars))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.best_score, best.score), style = MaterialTheme.typography.labelLarge, color = LocalNeon.current.accent)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val ready = !busy && song.problem == null && song.chartVersion > 0
            NeonButton(stringResource(R.string.action_play), onPlay, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow, enabled = ready)
            NeonButton(stringResource(R.string.action_demo), onDemo, Modifier.fillMaxWidth(), icon = AppIcons.Watch, filled = false, enabled = ready)
            NeonButton(stringResource(R.string.action_studio), onStudio, Modifier.fillMaxWidth(), icon = AppIcons.Record, filled = false, color = LocalNeon.current.partner, enabled = ready)
            if (song.takes > 0) {
                NeonButton(stringResource(R.string.action_play_mine), onPlaySheet, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow, filled = false, color = LocalNeon.current.partner, enabled = ready)
                NeonButton(stringResource(R.string.action_share_taps), onShare, Modifier.fillMaxWidth(), icon = AppIcons.Share, filled = false, color = LocalNeon.current.partner)
            }
            NeonButton(stringResource(R.string.action_remake_tiles), onRemake, Modifier.fillMaxWidth(), icon = AppIcons.Refresh, filled = false, enabled = !busy)
            if (!song.builtIn) {
                NeonButton(stringResource(R.string.action_remove_song), onRemove, Modifier.fillMaxWidth(), icon = AppIcons.Close, filled = false, color = Neon.Danger)
            }
        }
    }
}

/** A short message at the bottom of the screen that goes away by itself. */
@Composable
private fun Toast(text: String, onGone: () -> Unit, modifier: Modifier) {
    LaunchedEffect(text) {
        delay(TOAST_MS)
        onGone()
    }
    NeonPanel(
        glow = true,
        modifier = modifier
            .navigationBarsPadding()
            .padding(16.dp)
            .fillMaxWidth(),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
    }
}

private const val TOAST_MS = 2800L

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

private fun problemText(problem: SongProblem): Int = when (problem) {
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

/** Five squares for 0 to 5 stars of difficulty, a half-filled one for a half. */
fun difficultyMeter(stars: Double): String {
    val whole = stars.toInt().coerceIn(0, 5)
    val half = whole < 5 && stars - whole >= 0.5
    return "■".repeat(whole) + (if (half) "◧" else "") + "□".repeat(5 - whole - (if (half) 1 else 0))
}

private fun bpmText(song: Song): String? = if (song.chartVersion > 0 && song.bpm > 0) "${Math.round(song.bpm)} BPM" else null

private fun formatSeconds(ms: Long): String = String.format(Locale.ROOT, "%.1f", ms / 1000.0)

/** The analysis progress along a song row's bottom edge. */
private val PROGRESS_BAR = 3.dp

/** [ms] with its sign: +20, 0, -94. */
private fun signedMs(ms: Int): String = if (ms > 0) "+$ms" else ms.toString()
