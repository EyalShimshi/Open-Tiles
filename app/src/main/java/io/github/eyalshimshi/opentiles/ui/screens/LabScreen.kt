package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.analysis.ChartTuning
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.ui.LabState
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.ClickRow
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChoice
import io.github.eyalshimshi.opentiles.ui.components.NeonDialog
import io.github.eyalshimshi.opentiles.ui.components.NeonSlider
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SwitchRow
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Tile Lab: every rule of the tile maker on a slider, for each level on its own (GitHub #9). One
 * song is remade as the sliders move (from what its analysis heard, in a fraction of a second),
 * with how busy the level came out; Watch demo plays it. Apply to all songs when it feels right.
 */
@Composable
fun LabScreen(
    settings: AppSettings,
    lab: LabState,
    songs: List<Song>,
    onBack: () -> Unit,
    onTuning: (ChartTuning) -> Unit,
    onEveryLevel: () -> Unit,
    onDifficulty: (Difficulty) -> Unit,
    onChooseSong: (Song) -> Unit,
    onDemo: () -> Unit,
    onPlay: () -> Unit,
    onAnalyze: () -> Unit,
    onApplyAll: () -> Unit,
    onReset: () -> Unit,
    onShare: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val tunings = settings.tunings
    val tuning = tunings[settings.difficulty]
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.lab_title), onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(stringResource(R.string.lab_intro), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)

            SettingsGroup(stringResource(R.string.lab_preview)) {
                ClickRow(
                    title = lab.song?.title ?: stringResource(R.string.lab_no_song),
                    summary = stringResource(R.string.lab_change_song),
                    onClick = { choosing = true },
                )
                RowDivider()
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NeonChoice(
                        options = Difficulty.entries.map { stringResource(difficultyName(it)) },
                        selected = settings.difficulty.ordinal,
                        onSelect = { onDifficulty(Difficulty.entries[it]) },
                    )
                    Text(
                        stringResource(R.string.lab_level_note, stringResource(difficultyName(settings.difficulty))),
                        style = MaterialTheme.typography.bodySmall,
                        color = Neon.TextMuted,
                    )
                    val stats = lab.stats[settings.difficulty]
                    Text(
                        text = when {
                            lab.song == null -> stringResource(R.string.lab_no_song_body)
                            lab.busy -> stringResource(R.string.lab_making)
                            stats == null -> stringResource(R.string.lab_no_tiles)
                            else -> stringResource(
                                R.string.lab_stats,
                                stats.tiles,
                                String.format(Locale.ROOT, "%.1f", stats.perSecond),
                                stats.holds,
                                stats.doubles,
                                rowText(stats.tileBeats),
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Neon.Text,
                    )
                    if (lab.song != null && !lab.busy && !lab.canRemake) {
                        Text(stringResource(R.string.lab_no_sounds), style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted)
                        NeonButton(stringResource(R.string.action_remake_tiles), onAnalyze, Modifier.fillMaxWidth(), icon = AppIcons.Refresh, filled = false)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NeonButton(stringResource(R.string.action_demo), onDemo, Modifier.weight(1f), icon = AppIcons.Watch, enabled = lab.song != null && !lab.busy)
                        NeonButton(stringResource(R.string.action_play), onPlay, Modifier.weight(1f), icon = AppIcons.PlayArrow, filled = false, enabled = lab.song != null && !lab.busy)
                    }
                }
            }

            SettingsGroup(stringResource(R.string.lab_follow)) {
                LabSlider(R.string.lab_melody, R.string.lab_melody_summary, tuning.melody, 0f..2f, 0.1f, number(tuning.melody)) { onTuning(tuning.copy(melody = it)) }
                RowDivider()
                LabSlider(R.string.lab_sensitivity, R.string.lab_sensitivity_summary, tuning.sensitivity, 0.25f..3f, 0.05f, factor(tuning.sensitivity)) { onTuning(tuning.copy(sensitivity = it)) }
                RowDivider()
                LabSlider(R.string.lab_off_beats, R.string.lab_off_beats_summary, tuning.offBeats, 0.25f..3f, 0.05f, factor(tuning.offBeats)) { onTuning(tuning.copy(offBeats = it)) }
                RowDivider()
                LabSlider(R.string.lab_repeat_bars, R.string.lab_repeat_bars_summary, tuning.repeatBars, 0f..0.95f, 0.05f, percent(tuning.repeatBars)) { onTuning(tuning.copy(repeatBars = it)) }
                RowDivider()
                SwitchRow(stringResource(R.string.lab_pulse), stringResource(R.string.lab_pulse_summary), tuning.pulse) { onTuning(tuning.copy(pulse = it)) }
            }

            SettingsGroup(stringResource(R.string.lab_how_many)) {
                LabSlider(R.string.lab_density, R.string.lab_density_summary, tuning.density, 0.3f..2f, 0.05f, factor(tuning.density)) { onTuning(tuning.copy(density = it)) }
                RowDivider()
                val speedOff = tuning.maxSpeed <= 0.0
                LabSlider(
                    R.string.lab_max_speed,
                    R.string.lab_max_speed_summary,
                    if (speedOff) ChartTuning.MAX_SPEED_OFF else tuning.maxSpeed,
                    ChartTuning.MIN_MAX_SPEED.toFloat()..ChartTuning.MAX_SPEED_OFF.toFloat(),
                    0.25f,
                    if (speedOff) stringResource(R.string.lab_max_speed_off) else stringResource(R.string.lab_per_second, number(tuning.maxSpeed)),
                ) { onTuning(tuning.copy(maxSpeed = if (it >= ChartTuning.MAX_SPEED_OFF - 0.01) 0.0 else it)) }
                RowDivider()
                LabSlider(R.string.lab_contrast, R.string.lab_contrast_summary, tuning.contrast, 0f..2f, 0.1f, factor(tuning.contrast)) { onTuning(tuning.copy(contrast = it)) }
                RowDivider()
                LabSlider(R.string.lab_row_length, R.string.lab_row_length_summary, tuning.rowLength, 0.5f..2f, 0.05f, factor(tuning.rowLength)) { onTuning(tuning.copy(rowLength = it)) }
                RowDivider()
                LabSlider(R.string.lab_speed_changes, R.string.lab_speed_changes_summary, tuning.speedChanges, 0f..2f, 0.1f, factor(tuning.speedChanges)) { onTuning(tuning.copy(speedChanges = it)) }
                RowDivider()
                LabSlider(R.string.lab_song_shape, R.string.lab_song_shape_summary, tuning.songShape, 0f..2f, 0.1f, factor(tuning.songShape)) { onTuning(tuning.copy(songShape = it)) }
                RowDivider()
                SwitchRow(stringResource(R.string.lab_even_levels), stringResource(R.string.lab_even_levels_summary), tuning.evenLevels) { onTuning(tuning.copy(evenLevels = it)) }
            }

            SettingsGroup(stringResource(R.string.lab_long_and_doubles)) {
                LabSlider(R.string.lab_holds, R.string.lab_holds_summary, tuning.holds, 0f..3f, 0.1f, factor(tuning.holds)) { onTuning(tuning.copy(holds = it)) }
                RowDivider()
                LabSlider(R.string.lab_hold_fade, R.string.lab_hold_fade_summary, tuning.holdFade, 2f..20f, 1f, stringResource(R.string.lab_db, tuning.holdFade.roundToInt())) { onTuning(tuning.copy(holdFade = it)) }
                RowDivider()
                LabSlider(R.string.lab_doubles, R.string.lab_doubles_summary, tuning.doubles, 0f..4f, 0.1f, factor(tuning.doubles)) { onTuning(tuning.copy(doubles = it)) }
                RowDivider()
                SwitchRow(stringResource(R.string.lab_slides), stringResource(R.string.lab_slides_summary), tuning.slides) { onTuning(tuning.copy(slides = it)) }
            }

            SettingsGroup(stringResource(R.string.lab_lanes)) {
                LabSlider(R.string.lab_lane_melody, R.string.lab_lane_melody_summary, tuning.laneMelody, 0f..2f, 0.1f, factor(tuning.laneMelody)) { onTuning(tuning.copy(laneMelody = it)) }
                RowDivider()
                LabSlider(R.string.lab_jumps, R.string.lab_jumps_summary, tuning.jumps, 0f..3f, 0.1f, factor(tuning.jumps)) { onTuning(tuning.copy(jumps = it)) }
                RowDivider()
                LabSlider(R.string.lab_variety, R.string.lab_variety_summary, tuning.variety, 0f..1.5f, 0.05f, number(tuning.variety)) { onTuning(tuning.copy(variety = it)) }
                RowDivider()
                SwitchRow(stringResource(R.string.lab_alternate), stringResource(R.string.lab_alternate_summary), tuning.alternate) { onTuning(tuning.copy(alternate = it)) }
            }

            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NeonButton(stringResource(R.string.action_apply_all), onApplyAll, Modifier.fillMaxWidth(), icon = AppIcons.Refresh)
                NeonButton(stringResource(R.string.action_every_level), onEveryLevel, Modifier.fillMaxWidth(), filled = false, enabled = !tunings.isUniform)
                NeonButton(stringResource(R.string.action_reset_tuning), onReset, Modifier.fillMaxWidth(), filled = false, enabled = !tuning.isDefault)
                NeonButton(stringResource(R.string.action_share_tuning), onShare, Modifier.fillMaxWidth(), icon = AppIcons.Share, filled = false, color = LocalNeon.current.partner)
            }
            Text(
                text = stringResource(
                    when {
                        tunings.isDefault -> R.string.lab_defaults
                        tuning.isDefault -> R.string.lab_level_default_others
                        else -> R.string.lab_changed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Neon.TextMuted,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (choosing) {
        NeonDialog(stringResource(R.string.lab_choose_song), onDismiss = { choosing = false }) {
            val ready = songs.filter { it.problem == null && it.chartVersion > 0 }
            if (ready.isEmpty()) {
                Text(stringResource(R.string.lab_no_song_body), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
            }
            for (song in ready) {
                ClickRow(
                    title = song.title,
                    summary = song.artist,
                    onClick = {
                        choosing = false
                        onChooseSong(song)
                    },
                )
            }
        }
    }
}

/** A slider with its name, value and what it does. */
@Composable
private fun LabSlider(
    title: Int,
    summary: Int,
    value: Double,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    valueText: String,
    onChange: (Double) -> Unit,
) {
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.bodyLarge,
                color = Neon.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(valueText, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Neon.Text)
        }
        Spacer(Modifier.height(2.dp))
        Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        Spacer(Modifier.height(8.dp))
        NeonSlider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toDouble()) },
            valueRange = range,
            step = step,
            description = valueText,
        )
    }
}

private fun number(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

private fun factor(value: Double): String = String.format(Locale.ROOT, "×%.2f", value)

private fun percent(value: Double): String = "${(value * 100).roundToInt()}%"

/** A row length in beats, as a fraction: 1, ½, ⅓, ¼… */
private fun rowText(beats: Double): String = when {
    beats >= 1.5 -> String.format(Locale.ROOT, "%.0f", beats)
    beats >= 0.75 -> "1"
    beats >= 0.45 -> "½"
    beats >= 0.3 -> "⅓"
    else -> "¼"
}
