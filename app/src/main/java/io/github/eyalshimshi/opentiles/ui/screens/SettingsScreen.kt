package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.components.ChoiceRow
import io.github.eyalshimshi.opentiles.ui.components.ClickRow
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonSlider
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.REPOSITORY_URL
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SwitchRow
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.components.reportProblemUrl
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
                ChoiceRow(
                    title = stringResource(R.string.settings_board),
                    summary = stringResource(boardStyleSummary(settings.boardStyle)),
                    options = BoardStyle.entries.map { stringResource(boardStyleName(it)) },
                    selected = settings.boardStyle.ordinal,
                    onSelect = { viewModel.setBoardStyle(BoardStyle.entries[it]) },
                )
                RowDivider()
                ColorRow(settings.neonColor, viewModel::setNeonColor)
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
                    summary = stringResource(if (settings.tuning.isDefault) R.string.settings_lab_summary else R.string.settings_lab_changed),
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
                    summary = stringResource(R.string.about_privacy),
                    onClick = {},
                )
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
    }
}

private const val OFFSET_STEP = 5f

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

private const val VOLUME_STEP = 5f

/** The neon color swatches: sharp squares, the chosen one glowing. */
@Composable
private fun ColorRow(selected: NeonColor, onSelect: (NeonColor) -> Unit) {
    Column(Modifier.padding(vertical = 16.dp)) {
        Text(
            text = stringResource(R.string.settings_neon_color),
            style = MaterialTheme.typography.bodyLarge,
            color = Neon.Text,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            NeonColor.entries.forEachIndexed { index, color ->
                val tint = Color(color.argb)
                val chosen = color == selected
                val label = stringResource(R.string.color_option, index + 1)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .neonGlow(if (chosen) tint else Color.Transparent)
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) Color.White else tint.copy(alpha = 0.6f))
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(color) })
                        .semantics { contentDescription = label }
                        .padding(if (chosen) 6.dp else 4.dp)
                        .background(tint),
                ) {}
            }
        }
    }
}

private fun speedName(speed: TileSpeed): Int = when (speed) {
    TileSpeed.SLOWER -> R.string.speed_slower
    TileSpeed.NORMAL -> R.string.speed_normal
    TileSpeed.FASTER -> R.string.speed_faster
}

private fun boardStyleName(style: BoardStyle): Int = when (style) {
    BoardStyle.NEON -> R.string.board_neon
    BoardStyle.CLASSIC -> R.string.board_classic
    BoardStyle.SONG -> R.string.board_song
}

private fun boardStyleSummary(style: BoardStyle): Int = when (style) {
    BoardStyle.NEON -> R.string.board_neon_summary
    BoardStyle.CLASSIC -> R.string.board_classic_summary
    BoardStyle.SONG -> R.string.board_song_summary
}
