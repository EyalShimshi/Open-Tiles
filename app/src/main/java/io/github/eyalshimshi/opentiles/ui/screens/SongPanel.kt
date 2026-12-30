package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.Album
import io.github.eyalshimshi.opentiles.data.AlbumKind
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.StarterSongs
import io.github.eyalshimshi.opentiles.data.album
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.LevelFacts
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChoice
import io.github.eyalshimshi.opentiles.ui.components.NeonDialog
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** What the song panel can do with its song. */
class SongActions(
    val play: (Difficulty) -> Unit,
    val modifiers: () -> Unit,
    val demo: (Difficulty) -> Unit,
    val studio: () -> Unit,
    val playSheet: () -> Unit,
    val shareTaps: () -> Unit,
    val remake: () -> Unit,
    val remove: () -> Unit,
    val move: (String) -> Unit,
)

/**
 * A song's panel (round 11, as in Beat Saber's song view): its artwork and facts, a tab per level
 * with how many tiles it has, how many a second, long tiles and slides, the best game on it,
 * the modifiers chosen and Play. Advanced mode adds the tuning tools (Watch demo, Tap Studio,
 * remake). The song can move to another album or be removed.
 */
@Composable
fun SongPanel(
    song: Song,
    artwork: File?,
    busy: Boolean,
    difficulty: Difficulty,
    onDifficulty: (Difficulty) -> Unit,
    modifiers: Modifiers,
    advanced: Boolean,
    albums: List<Album>,
    factsOf: suspend (Song) -> Map<Difficulty, LevelFacts>?,
    actions: SongActions,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    var moving by remember { mutableStateOf(false) }
    val facts by produceState<Map<Difficulty, LevelFacts>?>(null, song.id, song.chartVersion, busy) {
        value = if (busy || song.chartVersion == 0) null else factsOf(song)
    }
    val ready = !busy && song.problem == null && song.chartVersion > 0
    PanelScrim(onDismiss) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .background(Neon.Background)
                .border(1.5.dp, LocalNeon.current.accent.copy(alpha = 0.8f), NeonShapes.Panel)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SongArtwork(song, artwork, 84.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    GlowText(song.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                    song.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(
                        text = listOfNotNull(formatDuration(song.durationMs), bpmText(song)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.TextMuted,
                    )
                    // The songs that come with the app credit their makers (CC BY).
                    StarterSongs.creditOf(song.id)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted) }
                }
            }
            Spacer(Modifier.height(16.dp))
            NeonChoice(
                options = Difficulty.entries.map { stringResource(difficultyName(it)) },
                selected = difficulty.ordinal,
                onSelect = { onDifficulty(Difficulty.entries[it]) },
            )
            Spacer(Modifier.height(12.dp))
            FactsRow(facts?.get(difficulty), busy)
            Spacer(Modifier.height(12.dp))
            BestLine(song, difficulty)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NeonButton(
                    text = modifiersLabel(modifiers),
                    onClick = actions.modifiers,
                    filled = false,
                    color = LocalNeon.current.partner,
                    modifier = Modifier.weight(1f),
                )
                NeonButton(
                    text = stringResource(R.string.action_play),
                    onClick = { actions.play(difficulty) },
                    icon = AppIcons.PlayArrow,
                    enabled = ready,
                    modifier = Modifier.weight(1.2f),
                )
            }
            if (advanced) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.panel_tools).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonButton(stringResource(R.string.action_demo), { actions.demo(difficulty) }, Modifier.fillMaxWidth(), icon = AppIcons.Watch, filled = false, enabled = ready, compact = true)
                    NeonButton(stringResource(R.string.action_studio), actions.studio, Modifier.fillMaxWidth(), icon = AppIcons.Record, filled = false, color = LocalNeon.current.partner, enabled = ready, compact = true)
                    if (song.takes > 0) {
                        NeonButton(stringResource(R.string.action_play_mine), actions.playSheet, Modifier.fillMaxWidth(), icon = AppIcons.PlayArrow, filled = false, color = LocalNeon.current.partner, enabled = ready, compact = true)
                        NeonButton(stringResource(R.string.action_share_taps), actions.shareTaps, Modifier.fillMaxWidth(), icon = AppIcons.Share, filled = false, color = LocalNeon.current.partner, compact = true)
                    }
                    NeonButton(stringResource(R.string.action_remake_tiles), actions.remake, Modifier.fillMaxWidth(), icon = AppIcons.Refresh, filled = false, enabled = !busy, compact = true)
                }
            }
            if (!song.builtIn) {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NeonButton(stringResource(R.string.panel_move), { moving = true }, Modifier.weight(1f), filled = false, compact = true)
                    NeonButton(stringResource(R.string.action_remove_song), actions.remove, Modifier.weight(1f), filled = false, color = Neon.Danger, compact = true)
                }
            }
        }
    }
    if (moving) {
        NeonDialog(stringResource(R.string.panel_move), onDismiss = { moving = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (album in albums.filter { it.kind != AlbumKind.STARTER }) {
                    val here = album.id == song.album
                    NeonButton(
                        text = albumName(album),
                        onClick = {
                            moving = false
                            if (!here) actions.move(album.id)
                        },
                        filled = here,
                        color = Color(album.color),
                        modifier = Modifier.fillMaxWidth(),
                        compact = true,
                    )
                }
            }
        }
    }
}

/** The modifiers button's label: how many are on and what they make of the score. */
@Composable
internal fun modifiersLabel(modifiers: Modifiers): String = if (modifiers.chosen.isEmpty()) {
    stringResource(R.string.modifiers_title)
} else {
    stringResource(R.string.modifiers_button, modifiers.chosen.size, (modifiers.scoreFactor * 100).roundToInt())
}

/** The level's tiles, tiles a second, long tiles and slides. */
@Composable
private fun FactsRow(facts: LevelFacts?, busy: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Fact(stringResource(R.string.fact_tiles), facts?.tiles?.toString(), Modifier.weight(1f))
        Fact(stringResource(R.string.fact_per_second), facts?.perSecond?.let { String.format(Locale.ROOT, "%.1f", it) }, Modifier.weight(1f))
        Fact(stringResource(R.string.fact_long), facts?.holds?.toString(), Modifier.weight(1f))
        Fact(stringResource(R.string.fact_slides), facts?.slides?.toString(), Modifier.weight(1f))
    }
    if (busy) {
        Text(stringResource(R.string.message_still_making), style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Fact(label: String, value: String?, modifier: Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(Neon.Surface, NeonShapes.Small)
            .border(1.dp, Neon.TextMuted.copy(alpha = 0.25f), NeonShapes.Small)
            .padding(vertical = 8.dp),
    ) {
        Text(value ?: "–", style = MaterialTheme.typography.titleLarge.copy(fontFamily = DisplayFont, fontFeatureSettings = "tnum"), color = Neon.Text, maxLines = 1)
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.TextMuted, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** The best game on this level: its rank and score, or that it wasn't played yet. */
@Composable
private fun BestLine(song: Song, difficulty: Difficulty) {
    val best = song.best[difficulty.name]?.takeIf { it.current }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.panel_best).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        Spacer(Modifier.width(12.dp))
        if (best == null) {
            Text(stringResource(R.string.panel_not_played), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        } else {
            val rank = Rank.entries.firstOrNull { it.label == best.rank }
            Text(best.rank.orEmpty(), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = DisplayFont), color = rankTint(rank))
            Spacer(Modifier.width(12.dp))
            Text(
                text = String.format(LocalConfiguration.current.locales[0], "%,d", best.score) + "  ·  " + stringResource(R.string.percent_one_decimal, best.accuracy * 100),
                style = MaterialTheme.typography.bodyMedium,
                color = Neon.Text,
            )
        }
    }
}

/** A dark scrim over the screen; tapping it closes the panel on it. */
@Composable
internal fun PanelScrim(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        content = content,
    )
}

/** A panel that fills the screen, for the modifiers. */
@Composable
internal fun FullPanel(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .fillMaxHeight()
            .background(Neon.Background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        content = content,
    )
}
