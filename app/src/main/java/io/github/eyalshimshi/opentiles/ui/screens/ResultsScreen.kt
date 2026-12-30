package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.game.Rank
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.ModifierIcons
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SongArtwork
import io.github.eyalshimshi.opentiles.ui.Screen
import io.github.eyalshimshi.opentiles.ui.theme.LocalEffects
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.songPalette
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ResultsScreen(
    results: Screen.Results,
    artwork: File?,
    onPlayAgain: () -> Unit,
    onHome: () -> Unit,
    onCalibrate: () -> Unit,
) {
    BackHandler(onBack = onHome)
    val song = results.song
    val result = results.result
    val palette = songPalette(song.seedColor)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        SongArtwork(song, artwork, 150.dp)
        Spacer(Modifier.height(18.dp))
        GlowText(
            text = song.title,
            style = MaterialTheme.typography.headlineSmall,
            color = Neon.Text,
            glow = palette.accent,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Text(
            text = stringResource(sheetName(results.sheet)).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = palette.accent,
        )
        Spacer(Modifier.height(18.dp))
        PoppingRank(result.rank, palette.accent)
        if (result.failedNoFail) {
            Text(stringResource(R.string.results_no_fail_failed), style = MaterialTheme.typography.bodyMedium, color = Neon.Danger, textAlign = TextAlign.Center)
        }
        if (results.newBest) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.results_new_best).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = Neon.Gold,
                modifier = Modifier
                    .border(1.5.dp, Neon.Gold)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        GlowText(
            text = result.score.toString(),
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
            color = palette.accent,
        )
        Text(stringResource(R.string.results_score).uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        if (result.modifiers.chosen.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (modifier in result.modifiers.chosen.sortedBy { it.ordinal }) {
                    Icon(ModifierIcons.of(modifier), stringResource(modifierName(modifier)), Modifier.size(18.dp), tint = Neon.TextMuted)
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.modifiers_total, (result.modifiers.scoreFactor * 100).roundToInt()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Neon.TextMuted,
                )
            }
        }
        Column(Modifier.widthIn(max = 480.dp)) {
            SettingsGroup(stringResource(R.string.results_details)) {
                StatRow(stringResource(R.string.results_accuracy), stringResource(R.string.percent_one_decimal, result.accuracy * 100))
                RowDivider()
                StatRow(stringResource(R.string.judgement_perfect), result.perfect.toString(), palette.accent)
                RowDivider()
                StatRow(stringResource(R.string.judgement_great), result.great.toString(), palette.partner)
                RowDivider()
                StatRow(stringResource(R.string.judgement_good), result.good.toString())
                RowDivider()
                StatRow(stringResource(R.string.results_missed), result.missed.toString(), if (result.missed > 0) Neon.Danger else Neon.Text)
                RowDivider()
                StatRow(stringResource(R.string.results_best_combo), result.maxCombo.toString())
            }
            val offset = result.meanOffsetMs
            if (abs(offset) >= TIMING_HINT_MS && result.perfect + result.great + result.good >= TIMING_HINT_HITS) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(if (offset > 0) R.string.results_timing_late else R.string.results_timing_early, abs(offset)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Neon.TextMuted,
                )
                Spacer(Modifier.height(8.dp))
                NeonButton(stringResource(R.string.action_calibrate), onCalibrate, Modifier.fillMaxWidth(), filled = false)
            }
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NeonButton(stringResource(R.string.action_play_again), onPlayAgain, Modifier.fillMaxWidth(), icon = AppIcons.Refresh)
                NeonButton(stringResource(R.string.action_choose_song), onHome, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
}

/** How far off taps must be on average, and over how many hits, to suggest calibrating. */
private const val TIMING_HINT_MS = 30
private const val TIMING_HINT_HITS = 20

/** The rank's letter, big and glowing, popping in (round 11: letters instead of stars, as in Beat Saber); "Zen" in Zen. */
@Composable
private fun PoppingRank(rank: Rank?, accent: Color) {
    val effects = LocalEffects.current
    val scale = remember { Animatable(if (effects) 0.2f else 1f) }
    LaunchedEffect(Unit) {
        if (effects) scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val color = when (rank) {
        Rank.SSS, Rank.SS -> Neon.Gold
        Rank.S, Rank.A -> accent
        Rank.B, Rank.C -> Neon.Text
        Rank.D, Rank.E -> Neon.Danger
        null -> Neon.TextMuted
    }
    val label = rank?.label ?: stringResource(R.string.modifier_zen)
    val description = if (rank != null) stringResource(R.string.results_rank_description, rank.label) else label
    GlowText(
        text = label,
        style = MaterialTheme.typography.displayLarge.copy(fontSize = if (rank != null) 96.sp else 48.sp),
        color = color,
        glow = color,
        modifier = Modifier
            .semantics { contentDescription = description }
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
    )
}

@Composable
private fun StatRow(label: String, value: String, color: Color = Neon.Text) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = color)
    }
}
