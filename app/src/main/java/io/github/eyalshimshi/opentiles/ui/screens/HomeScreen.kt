package io.github.eyalshimshi.opentiles.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.SongProblem
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.components.Stars
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    songs: List<Song>?,
    progress: Map<String, Int>,
    difficulty: Difficulty,
    message: Int?,
    onMessageShown: () -> Unit,
    artworkOf: (Song) -> File?,
    onPick: () -> Unit,
    onPlay: (Song) -> Unit,
    onRemake: (Song) -> Unit,
    onRemove: (Song) -> Unit,
    onDifficulty: (Difficulty) -> Unit,
    onSettings: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val messageText = if (message != null) stringResource(message) else null
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            onMessageShown()
        }
    }
    var details by remember { mutableStateOf<Song?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(AppIcons.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onPick,
                icon = { Icon(AppIcons.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_add_song)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = songs.orEmpty()
        LazyColumn(
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 96.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "difficulty") { DifficultyPicker(difficulty, onDifficulty) }
            if (songs != null && list.none { !it.builtIn }) {
                item(key = "invite") { InviteCard(onPick) }
            }
            item(key = "title") {
                Text(
                    text = stringResource(R.string.home_songs),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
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
    }

    details?.let { song ->
        // Show the library's latest copy (progress and best scores change while the sheet is open).
        val current = songs?.firstOrNull { it.id == song.id } ?: song
        SongSheet(
            song = current,
            artwork = artworkOf(current),
            busy = progress.containsKey(current.id),
            onPlay = {
                details = null
                onPlay(current)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DifficultyPicker(selected: Difficulty, onSelect: (Difficulty) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Difficulty.entries.forEachIndexed { index, difficulty ->
            SegmentedButton(
                selected = selected == difficulty,
                onClick = { onSelect(difficulty) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = Difficulty.entries.size),
            ) {
                Text(stringResource(difficultyName(difficulty)))
            }
        }
    }
}

@Composable
private fun InviteCard(onPick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.invite_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.invite_body), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onPick) {
                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_add_song))
            }
        }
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
        else -> listOfNotNull(song.artist, formatDuration(song.durationMs)).joinToString(" · ")
    }
    ListItem(
        headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(
                    text = status,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (progress == null && problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    )
                }
            }
        },
        leadingContent = { SongArtwork(song, artwork, 48.dp) },
        trailingContent = if (best != null) {
            { Stars(best.stars, 16.dp, stringResource(R.string.stars_description, best.stars)) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.combinedClickable(
            onClickLabel = stringResource(R.string.action_play),
            onLongClickLabel = stringResource(R.string.action_song_details),
            onLongClick = onLongClick,
            onClick = onClick,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongSheet(
    song: Song,
    artwork: File?,
    busy: Boolean,
    onPlay: () -> Unit,
    onRemake: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SongArtwork(song, artwork, 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    song.artist?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (song.chartVersion > 0) {
                Text(
                    text = stringResource(R.string.song_facts, song.bpm.toInt(), formatSeconds(song.analysisMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (difficulty in Difficulty.entries) {
                val best = song.best[difficulty.name] ?: continue
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(difficultyName(difficulty)), modifier = Modifier.weight(1f))
                    Stars(best.stars, 18.dp, stringResource(R.string.stars_description, best.stars))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.best_score, best.score), style = MaterialTheme.typography.labelLarge)
                }
            }
            Button(onClick = onPlay, enabled = !busy && song.problem == null, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_play))
            }
            FilledTonalButton(onClick = onRemake, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_remake_tiles))
            }
            if (!song.builtIn) {
                TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_remove_song), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

fun difficultyName(difficulty: Difficulty): Int = when (difficulty) {
    Difficulty.EASY -> R.string.difficulty_easy
    Difficulty.NORMAL -> R.string.difficulty_normal
    Difficulty.HARD -> R.string.difficulty_hard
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

private fun formatSeconds(ms: Long): String = String.format(Locale.ROOT, "%.1f", ms / 1000.0)
