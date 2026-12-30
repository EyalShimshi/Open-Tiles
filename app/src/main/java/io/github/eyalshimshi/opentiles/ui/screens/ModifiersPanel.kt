package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.game.Modifier as GameModifier
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.ui.components.GlowText
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.DisplayFont
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlin.math.roundToInt

/**
 * The modifiers (round 11, as in Beat Saber): the total score they make and the best rank they
 * allow on top, what the one touched last does, and a card for each with its effect on the score.
 * One of a group turns the others off. The choice is kept for the next games.
 */
@Composable
fun ModifiersPanel(modifiers: Modifiers, onChange: (Modifiers) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var touched by remember { mutableStateOf<GameModifier?>(null) }
    FullPanel {
        Column(Modifier.fillMaxSize()) {
            NeonTopBar(stringResource(R.string.modifiers_title), onClose)
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                Headline(stringResource(R.string.modifiers_total_label), stringResource(R.string.percent, (modifiers.scoreFactor * 100).roundToInt()))
                Headline(stringResource(R.string.modifiers_max_rank), modifiers.maxRank?.label ?: "–")
            }
            Text(
                text = touched?.let { stringResource(modifierDescription(it)) } ?: stringResource(R.string.modifiers_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Neon.Text,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(GameModifier.entries, key = { it.name }) { modifier ->
                    ModifierCard(modifier, modifier in modifiers) {
                        touched = modifier
                        onChange(modifiers.toggled(modifier))
                    }
                }
                item(key = "space", span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                NeonButton(stringResource(R.string.modifiers_clear), { onChange(Modifiers.NONE) }, Modifier.weight(1f), filled = false, enabled = modifiers.chosen.isNotEmpty())
                NeonButton(stringResource(R.string.modifiers_done), onClose, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Headline(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelLarge, color = Neon.TextMuted)
        GlowText(value, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = DisplayFont), color = LocalNeon.current.accent)
    }
}

/** A modifier's card: its emoji, name and what it does to the score, lit when on. */
@Composable
private fun ModifierCard(modifier: GameModifier, on: Boolean, onToggle: () -> Unit) {
    val accent = LocalNeon.current.accent
    val partner = LocalNeon.current.partner
    val percent = modifier.scorePercent
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (on) Modifier.neonGlow(accent, NeonShapes.Small, 0.8f) else Modifier)
            .background(if (on) accent.copy(alpha = 0.22f) else Neon.Surface, NeonShapes.Small)
            .border(if (on) 2.dp else 1.dp, if (on) accent else Neon.TextMuted.copy(alpha = 0.3f), NeonShapes.Small)
            .toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Text(modifierEmoji(modifier), fontSize = 26.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(modifierName(modifier)),
            style = MaterialTheme.typography.labelMedium,
            color = if (on) Neon.Text else Neon.TextMuted,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Text(
            text = when {
                modifier == GameModifier.ZEN -> stringResource(R.string.modifier_no_score)
                percent > 0 -> "+$percent%"
                percent < 0 -> "$percent%"
                else -> "±0%"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (percent > 0) partner else Neon.TextMuted,
        )
    }
}

/** A modifier's picture. */
fun modifierEmoji(modifier: GameModifier): String = when (modifier) {
    GameModifier.NO_FAIL -> "\uD83D\uDEE1\uFE0F"
    GameModifier.ONE_LIFE -> "❤️"
    GameModifier.FOUR_LIVES -> "\uD83D\uDC9E"
    GameModifier.ZEN -> "\uD83E\uDDD8"
    GameModifier.SLOWER -> "\uD83D\uDC22"
    GameModifier.FASTER -> "⏩"
    GameModifier.SUPER_FAST -> "⚡"
    GameModifier.NO_LONG -> "✂️"
    GameModifier.NO_SLIDES -> "\uD83D\uDEAB"
    GameModifier.NO_DOUBLES -> "☝️"
    GameModifier.GHOST -> "\uD83D\uDC7B"
    GameModifier.SUDDEN -> "\uD83D\uDCA5"
    GameModifier.STRICT -> "\uD83C\uDFAF"
    GameModifier.RELAXED -> "\uD83C\uDF34"
    GameModifier.RANDOM -> "\uD83C\uDFB2"
    GameModifier.ONE_HAND -> "✋"
    GameModifier.FIVE_LANES -> "5️⃣"
    GameModifier.SIX_LANES -> "6️⃣"
}

fun modifierName(modifier: GameModifier): Int = when (modifier) {
    GameModifier.NO_FAIL -> R.string.modifier_no_fail
    GameModifier.ONE_LIFE -> R.string.modifier_one_life
    GameModifier.FOUR_LIVES -> R.string.modifier_four_lives
    GameModifier.ZEN -> R.string.modifier_zen
    GameModifier.SLOWER -> R.string.modifier_slower
    GameModifier.FASTER -> R.string.modifier_faster
    GameModifier.SUPER_FAST -> R.string.modifier_super_fast
    GameModifier.NO_LONG -> R.string.modifier_no_long
    GameModifier.NO_SLIDES -> R.string.modifier_no_slides
    GameModifier.NO_DOUBLES -> R.string.modifier_no_doubles
    GameModifier.GHOST -> R.string.modifier_ghost
    GameModifier.SUDDEN -> R.string.modifier_sudden
    GameModifier.STRICT -> R.string.modifier_strict
    GameModifier.RELAXED -> R.string.modifier_relaxed
    GameModifier.RANDOM -> R.string.modifier_random
    GameModifier.ONE_HAND -> R.string.modifier_one_hand
    GameModifier.FIVE_LANES -> R.string.modifier_five_lanes
    GameModifier.SIX_LANES -> R.string.modifier_six_lanes
}

private fun modifierDescription(modifier: GameModifier): Int = when (modifier) {
    GameModifier.NO_FAIL -> R.string.modifier_no_fail_about
    GameModifier.ONE_LIFE -> R.string.modifier_one_life_about
    GameModifier.FOUR_LIVES -> R.string.modifier_four_lives_about
    GameModifier.ZEN -> R.string.modifier_zen_about
    GameModifier.SLOWER -> R.string.modifier_slower_about
    GameModifier.FASTER -> R.string.modifier_faster_about
    GameModifier.SUPER_FAST -> R.string.modifier_super_fast_about
    GameModifier.NO_LONG -> R.string.modifier_no_long_about
    GameModifier.NO_SLIDES -> R.string.modifier_no_slides_about
    GameModifier.NO_DOUBLES -> R.string.modifier_no_doubles_about
    GameModifier.GHOST -> R.string.modifier_ghost_about
    GameModifier.SUDDEN -> R.string.modifier_sudden_about
    GameModifier.STRICT -> R.string.modifier_strict_about
    GameModifier.RELAXED -> R.string.modifier_relaxed_about
    GameModifier.RANDOM -> R.string.modifier_random_about
    GameModifier.ONE_HAND -> R.string.modifier_one_hand_about
    GameModifier.FIVE_LANES -> R.string.modifier_five_lanes_about
    GameModifier.SIX_LANES -> R.string.modifier_six_lanes_about
}
