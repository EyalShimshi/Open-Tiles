package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.DesignIds
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.SlideStyle
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.data.UpdateRules
import io.github.eyalshimshi.opentiles.game.Timing
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.components.ChoiceRow
import io.github.eyalshimshi.opentiles.ui.components.ClickRow
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonChip
import io.github.eyalshimshi.opentiles.ui.components.NeonSlider
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.reportProblemUrl
import io.github.eyalshimshi.opentiles.ui.components.REPOSITORY_URL
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SwitchRow
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(settings: AppSettings, viewModel: MainViewModel, onBack: () -> Unit, onCalibrate: () -> Unit) {
    BackHandler(onBack = onBack)
    val uriHandler = LocalUriHandler.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val recorded = songs.orEmpty().count { it.takes > 0 }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.settings_title), onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SettingsGroup(stringResource(R.string.settings_game)) {
                SwitchRow(
                    title = stringResource(R.string.settings_classic),
                    summary = stringResource(R.string.settings_classic_summary),
                    checked = settings.classic,
                    onChange = viewModel::setClassic,
                )
                if (settings.classic) {
                    LivesRow(settings.lives, viewModel::setLives)
                }
                RowDivider()
                AccuracyRow(settings.accuracy, viewModel::setAccuracy)
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_follow_taps),
                    summary = stringResource(R.string.settings_follow_taps_summary),
                    checked = settings.followTaps,
                    onChange = viewModel::setFollowTaps,
                )
                RowDivider()
                ChoiceRow(
                    title = stringResource(R.string.settings_speed),
                    summary = stringResource(R.string.settings_speed_summary),
                    options = TileSpeed.entries.map { stringResource(speedName(it)) },
                    selected = settings.speed.ordinal,
                    onSelect = { viewModel.setSpeed(TileSpeed.entries[it]) },
                )
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_clicks),
                    summary = stringResource(R.string.settings_clicks_summary),
                    checked = settings.clicks,
                    onChange = viewModel::setClicks,
                )
            }

            SettingsGroup(stringResource(R.string.settings_sound)) {
                SwitchRow(
                    title = stringResource(R.string.settings_even_volume),
                    summary = stringResource(R.string.settings_even_volume_summary),
                    checked = settings.evenVolume,
                    onChange = viewModel::setEvenVolume,
                )
                RowDivider()
                VolumeRow(settings.volume, viewModel::setVolume)
                if (viewModel.canVibrate) {
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_vibration),
                        summary = stringResource(R.string.settings_vibration_summary),
                        checked = settings.vibration,
                        onChange = viewModel::setVibration,
                    )
                }
            }

            SettingsGroup(stringResource(R.string.settings_timing)) {
                OffsetRow(settings.offsetMs, viewModel::setOffset)
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    NeonButton(stringResource(R.string.action_calibrate), onCalibrate, Modifier.fillMaxWidth(), filled = false)
                }
            }

            SettingsGroup(stringResource(R.string.settings_look)) {
                ClickRow(
                    title = stringResource(R.string.settings_design),
                    summary = stringResource(R.string.settings_design_summary, stringResource(LocalDesign.current.name), DesignIds.ALL.size - 1),
                    onClick = viewModel::openDesigns,
                )
                RowDivider()
                SlideStyleRow(settings.slideStyle, viewModel::setSlideStyle)
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.settings_effects),
                    summary = stringResource(R.string.settings_effects_summary),
                    checked = settings.effects,
                    onChange = viewModel::setEffects,
                )
            }

            SettingsGroup(stringResource(R.string.settings_tuning)) {
                ClickRow(
                    title = stringResource(R.string.lab_title),
                    summary = stringResource(if (settings.tunings.isDefault) R.string.settings_lab_summary else R.string.settings_lab_changed),
                    onClick = viewModel::openLab,
                )
                RowDivider()
                ClickRow(
                    title = stringResource(R.string.settings_share_sheets),
                    summary = if (recorded > 0) {
                        stringResource(R.string.settings_share_sheets_summary, recorded)
                    } else {
                        stringResource(R.string.settings_share_sheets_none)
                    },
                    onClick = { if (recorded > 0) viewModel.shareTaps() },
                )
            }

            SettingsGroup(stringResource(R.string.settings_about)) {
                ClickRow(
                    title = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                    summary = stringResource(if (UpdateRules.SELF_UPDATE) R.string.about_privacy_updates else R.string.about_privacy),
                    onClick = {},
                )
                if (UpdateRules.SELF_UPDATE) UpdateRows(settings, viewModel)
                RowDivider()
                ClickRow(
                    title = stringResource(R.string.about_source),
                    summary = stringResource(R.string.about_license),
                    onClick = { uriHandler.openUri(REPOSITORY_URL) },
                )
                RowDivider()
                ClickRow(
                    title = stringResource(R.string.about_report),
                    summary = stringResource(R.string.about_report_summary),
                    onClick = { uriHandler.openUri(reportProblemUrl()) },
                )
                RowDivider()
                ClickRow(
                    title = stringResource(R.string.about_credits),
                    summary = stringResource(R.string.about_credits_summary),
                    onClick = { uriHandler.openUri("$REPOSITORY_URL#credits") },
                )
            }
            Text(
                text = stringResource(R.string.about_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = Neon.TextMuted,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun OffsetRow(offsetMs: Int, onChange: (Int) -> Unit) {
    val value = stringResource(R.string.offset_value, if (offsetMs > 0) "+$offsetMs" else offsetMs.toString())
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_offset), style = MaterialTheme.typography.bodyLarge, color = Neon.Text, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Neon.Text)
        }
        Spacer(Modifier.height(2.dp))
        Text(stringResource(R.string.settings_offset_summary), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        Spacer(Modifier.height(8.dp))
        NeonSlider(
            value = offsetMs.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = SettingsRepository.MIN_OFFSET_MS.toFloat()..SettingsRepository.MAX_OFFSET_MS.toFloat(),
            step = OFFSET_STEP,
            description = value,
        )
        Spacer(Modifier.height(10.dp))
        // Exact steps, for a value you know (GitHub #10).
        OffsetSteps(offsetMs, onChange)
    }
}

/** Buttons that move the timing offset by 10 or 1 ms. */
@Composable
internal fun OffsetSteps(offsetMs: Int, onChange: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        for (step in listOf(-10, -1, 1, 10)) {
            val label = if (step > 0) "+$step" else "\u2212${-step}"
            NeonChip(
                text = label,
                selected = false,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = label) {
                        onChange((offsetMs + step).coerceIn(SettingsRepository.MIN_OFFSET_MS, SettingsRepository.MAX_OFFSET_MS))
                    },
            )
        }
    }
}

/** How slides are drawn (round 7: several to try), with the tutorial's loop in the chosen look. */
@Composable
private fun SlideStyleRow(style: SlideStyle, onChange: (SlideStyle) -> Unit) {
    val design = LocalDesign.current
    val skin = remember(design) { design.board.forSong(null, design.neon) }
    Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.settings_slide_style), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
        Spacer(Modifier.height(2.dp))
        Text(stringResource(slideStyleSummary(style)), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        Spacer(Modifier.height(10.dp))
        for (row in SlideStyle.entries.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                for (option in row) {
                    val name = stringResource(slideStyleName(option))
                    NeonChip(
                        text = name,
                        selected = option == style,
                        modifier = Modifier
                            .weight(1f)
                            .selectable(selected = option == style, role = Role.RadioButton) { onChange(option) },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        SlidePreview(skin, style, Modifier.fillMaxWidth().height(200.dp))
    }
}

private fun slideStyleName(style: SlideStyle): Int = when (style) {
    SlideStyle.BAND -> R.string.slide_style_band
    SlideStyle.ELBOW -> R.string.slide_style_elbow
    SlideStyle.TWIN -> R.string.slide_style_twin
    SlideStyle.TRAIL -> R.string.slide_style_trail
    SlideStyle.FINGER -> R.string.slide_style_finger
}

private fun slideStyleSummary(style: SlideStyle): Int = when (style) {
    SlideStyle.BAND -> R.string.slide_style_band_summary
    SlideStyle.ELBOW -> R.string.slide_style_elbow_summary
    SlideStyle.TWIN -> R.string.slide_style_twin_summary
    SlideStyle.TRAIL -> R.string.slide_style_trail_summary
    SlideStyle.FINGER -> R.string.slide_style_finger_summary
}

private const val OFFSET_STEP = 1f

@Composable
private fun LivesRow(lives: Int, onChange: (Int) -> Unit) {
    val value = lives.toString()
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_lives), style = MaterialTheme.typography.bodyLarge, color = Neon.Text, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Neon.Text)
        }
        Spacer(Modifier.height(2.dp))
        Text(stringResource(R.string.settings_lives_summary), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        Spacer(Modifier.height(8.dp))
        NeonSlider(
            value = lives.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 1f..SettingsRepository.MAX_LIVES.toFloat(),
            step = 1f,
            description = value,
        )
    }
}

@Composable
private fun VolumeRow(volume: Int, onChange: (Int) -> Unit) {
    val value = stringResource(R.string.percent, volume)
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_volume), style = MaterialTheme.typography.bodyLarge, color = Neon.Text, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Neon.Text)
        }
        Spacer(Modifier.height(8.dp))
        NeonSlider(
            value = volume.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..SettingsRepository.MAX_VOLUME.toFloat(),
            step = VOLUME_STEP,
            description = value,
        )
    }
}

/** How exactly taps must land (GitHub #7): 0% forgiving; from 50% (the default) the floor is lava; 100% only a finger on the tile. */
@Composable
private fun AccuracyRow(accuracy: Int, onChange: (Int) -> Unit) {
    val value = stringResource(R.string.percent, accuracy)
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_accuracy), style = MaterialTheme.typography.bodyLarge, color = Neon.Text, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Neon.Text)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(
                when {
                    accuracy <= 0 -> R.string.settings_accuracy_forgiving
                    accuracy >= SettingsRepository.MAX_ACCURACY -> R.string.settings_accuracy_exact
                    accuracy >= Timing.LAVA_ACCURACY -> R.string.settings_accuracy_lava
                    else -> R.string.settings_accuracy_summary
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = Neon.TextMuted,
        )
        Spacer(Modifier.height(8.dp))
        NeonSlider(
            value = accuracy.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 0f..SettingsRepository.MAX_ACCURACY.toFloat(),
            step = ACCURACY_STEP,
            description = value,
        )
    }
}

private const val ACCURACY_STEP = 10f

private const val VOLUME_STEP = 5f

private fun speedName(speed: TileSpeed): Int = when (speed) {
    TileSpeed.SLOWER -> R.string.speed_slower
    TileSpeed.NORMAL -> R.string.speed_normal
    TileSpeed.FASTER -> R.string.speed_faster
}
