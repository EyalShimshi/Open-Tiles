package io.github.eyalshimshi.opentiles.ui.screens

import android.os.Build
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.data.ThemeMode
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.ClickRow
import io.github.eyalshimshi.opentiles.ui.components.GroupCard
import io.github.eyalshimshi.opentiles.ui.components.REPOSITORY_URL
import io.github.eyalshimshi.opentiles.ui.components.RadioRow
import io.github.eyalshimshi.opentiles.ui.components.SettingsGroup
import io.github.eyalshimshi.opentiles.ui.components.SwitchRow
import io.github.eyalshimshi.opentiles.ui.components.reportProblemUrl
import io.github.eyalshimshi.opentiles.ui.theme.ACCENT_PRESETS
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, viewModel: MainViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val uriHandler = LocalUriHandler.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SettingsGroup(stringResource(R.string.settings_game)) {
                GroupCard {
                    Column {
                        BoardStyle.entries.forEach { style ->
                            RadioRow(
                                title = stringResource(boardStyleName(style)),
                                summary = stringResource(boardStyleSummary(style)),
                                selected = settings.boardStyle == style,
                                onSelect = { viewModel.setBoardStyle(style) },
                            )
                        }
                    }
                }
                SpeedCard(settings.speed, viewModel::setSpeed)
                SwitchRow(
                    title = stringResource(R.string.settings_classic),
                    summary = stringResource(R.string.settings_classic_summary),
                    checked = settings.classic,
                    onChange = viewModel::setClassic,
                )
                OffsetCard(settings.offsetMs, viewModel::setOffset)
            }

            SettingsGroup(stringResource(R.string.settings_colors)) {
                ThemeModeCard(settings.themeMode, viewModel::setThemeMode)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = settings.dynamicColor,
                        onChange = viewModel::setDynamicColor,
                    )
                }
                AccentCard(
                    selected = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) null else settings.accentColor ?: ACCENT_PRESETS.first(),
                    onSelect = viewModel::setAccentColor,
                )
                SwitchRow(
                    title = stringResource(R.string.settings_pure_black),
                    summary = stringResource(R.string.settings_pure_black_summary),
                    checked = settings.pureBlack,
                    onChange = viewModel::setPureBlack,
                )
            }

            SettingsGroup(stringResource(R.string.settings_interface)) {
                SwitchRow(
                    title = stringResource(R.string.settings_animations),
                    summary = stringResource(R.string.settings_animations_summary),
                    checked = settings.animations,
                    onChange = viewModel::setAnimations,
                )
            }

            SettingsGroup(stringResource(R.string.settings_about)) {
                ClickRow(
                    title = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                    summary = stringResource(R.string.about_privacy),
                    onClick = {},
                )
                ClickRow(
                    title = stringResource(R.string.about_source),
                    summary = stringResource(R.string.about_license),
                    onClick = { uriHandler.openUri(REPOSITORY_URL) },
                )
                ClickRow(
                    title = stringResource(R.string.about_report),
                    summary = stringResource(R.string.about_report_summary),
                    onClick = { uriHandler.openUri(reportProblemUrl()) },
                )
            }
            Text(
                text = stringResource(R.string.about_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedCard(selected: TileSpeed, onSelect: (TileSpeed) -> Unit) {
    GroupCard {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_speed), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TileSpeed.entries.forEachIndexed { index, speed ->
                    SegmentedButton(
                        selected = selected == speed,
                        onClick = { onSelect(speed) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = TileSpeed.entries.size),
                    ) {
                        Text(
                            stringResource(
                                when (speed) {
                                    TileSpeed.SLOWER -> R.string.speed_slower
                                    TileSpeed.NORMAL -> R.string.speed_normal
                                    TileSpeed.FASTER -> R.string.speed_faster
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OffsetCard(offsetMs: Int, onChange: (Int) -> Unit) {
    GroupCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_offset), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.offset_value, if (offsetMs > 0) "+$offsetMs" else offsetMs.toString()),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                )
            }
            Text(
                text = stringResource(R.string.settings_offset_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = offsetMs.toFloat(),
                onValueChange = { onChange((it / OFFSET_STEP).roundToInt() * OFFSET_STEP) },
                valueRange = -MAX_OFFSET.toFloat()..MAX_OFFSET.toFloat(),
                steps = 2 * MAX_OFFSET / OFFSET_STEP - 1,
            )
        }
    }
}

private const val MAX_OFFSET = 250
private const val OFFSET_STEP = 10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeModeCard(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    GroupCard {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = selected == mode,
                        onClick = { onSelect(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                    ) {
                        Text(
                            stringResource(
                                when (mode) {
                                    ThemeMode.SYSTEM -> R.string.theme_system
                                    ThemeMode.LIGHT -> R.string.theme_light
                                    ThemeMode.DARK -> R.string.theme_dark
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** Accent color swatches; [selected] is null while wallpaper colors are in use. */
@Composable
private fun AccentCard(selected: Int?, onSelect: (Int) -> Unit) {
    GroupCard {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(
                text = stringResource(R.string.settings_accent),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                text = stringResource(R.string.settings_accent_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                ACCENT_PRESETS.forEachIndexed { index, color ->
                    AccentSwatch(
                        color = Color(color),
                        selected = selected == color,
                        label = stringResource(R.string.accent_option, index + 1),
                        onClick = { onSelect(color) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentSwatch(color: Color, selected: Boolean, label: String, onClick: () -> Unit) {
    val ring = if (selected) {
        Modifier
            .border(width = 3.dp, color = MaterialTheme.colorScheme.onSurface, shape = CircleShape)
            .padding(6.dp)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .then(ring),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(color),
        )
    }
}

private fun boardStyleName(style: BoardStyle): Int = when (style) {
    BoardStyle.CLASSIC -> R.string.board_classic
    BoardStyle.SONG -> R.string.board_song
    BoardStyle.NEON -> R.string.board_neon
}

private fun boardStyleSummary(style: BoardStyle): Int = when (style) {
    BoardStyle.CLASSIC -> R.string.board_classic_summary
    BoardStyle.SONG -> R.string.board_song_summary
    BoardStyle.NEON -> R.string.board_neon_summary
}
