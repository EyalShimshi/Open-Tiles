package io.github.eyalshimshi.opentiles.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.audio.AudioOutput
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.DesignIds
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.data.UpdateRules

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

/**
 * Settings (round 11): the timing calibration on top, then the few settings most players want. The
 * Advanced switch shows the rest and the tuning tools (Tile Lab, and in a song's panel Watch demo
 * and Tap Studio).
 */
@Composable
fun SettingsScreen(settings: AppSettings, viewModel: MainViewModel, onBack: () -> Unit, onCalibrate: () -> Unit) {
    // The slide looks play on a page of their own, so this one stays still (round 10).
    var choosingLook by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    if (choosingLook) {
        BackHandler { choosingLook = false }
        SlideLookScreen(settings.slideLook, viewModel::setSlideLook) { choosingLook = false }
        return
    }
    BackHandler(onBack = onBack)
    val uriHandler = LocalUriHandler.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val recorded = songs.orEmpty().count { it.takes > 0 }
    val advanced = settings.advanced
    val background = rememberBackgroundState()
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.settings_title), onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp),
        ) {
            SettingsGroup(stringResource(R.string.settings_timing)) {
                CalibrateRow(settings, onCalibrate)
                if (advanced) {
                    RowDivider()
                    OffsetRow(settings.offsetMs, viewModel::setOffset)
                }
            }

            SettingsGroup(stringResource(R.string.settings_sound)) {
                VolumeRow(stringResource(R.string.settings_volume), settings.volume, viewModel::setVolume)
                if (viewModel.canVibrate) {
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_vibration),
                        summary = stringResource(R.string.settings_vibration_summary),
                        checked = settings.vibration,
                        onChange = viewModel::setVibration,
                    )
                }
                if (advanced) {
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_even_volume),
                        summary = stringResource(R.string.settings_even_volume_summary),
                        checked = settings.evenVolume,
                        onChange = viewModel::setEvenVolume,
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_clicks),
                        summary = stringResource(R.string.settings_clicks_summary),
                        checked = settings.clicks,
                        onChange = viewModel::setClicks,
                    )
                    if (settings.clicks) {
                        // GitHub #15: how loud the ticks are, against the song.
                        VolumeRow(stringResource(R.string.settings_tick_volume), settings.tickVolume, viewModel::setTickVolume, top = 0.dp)
                    }
                }
            }

            SettingsGroup(stringResource(R.string.settings_look)) {
                ClickRow(
                    title = stringResource(R.string.settings_design),
                    summary = stringResource(R.string.settings_design_summary, stringResource(LocalDesign.current.name), DesignIds.ALL.size - 1),
                    onClick = viewModel::openDesigns,
                )
                if (advanced) {
                    RowDivider()
                    ClickRow(
                        title = stringResource(R.string.settings_slide_look),
                        summary = stringResource(R.string.settings_slide_look_summary, stringResource(slideLookName(settings.slideLook))),
                        onClick = { choosingLook = true },
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_effects),
                        summary = stringResource(R.string.settings_effects_summary),
                        checked = settings.effects,
                        onChange = viewModel::setEffects,
                    )
                }
            }

            SettingsGroup(stringResource(R.string.settings_more)) {
                SwitchRow(
                    title = stringResource(R.string.settings_advanced),
                    summary = stringResource(R.string.settings_advanced_summary),
                    checked = advanced,
                    onChange = viewModel::setAdvanced,
                )
            }

            // GitHub #16: without notifications the tiles are made unseen, and some phones close such apps.
            if (!advanced && settings.tilesInBackground && !background.notifications) {
                SettingsGroup(stringResource(R.string.settings_making_tiles)) {
                    NotificationsOffRow()
                }
            }

            if (advanced) {
                SettingsGroup(stringResource(R.string.settings_game)) {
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
                    // GitHub #13: a pause button in reach of the thumbs.
                    SwitchRow(
                        title = stringResource(R.string.settings_pause_bottom),
                        summary = stringResource(R.string.settings_pause_bottom_summary),
                        checked = settings.pauseAtBottom,
                        onChange = viewModel::setPauseAtBottom,
                    )
                }

                SettingsGroup(stringResource(R.string.settings_making_tiles)) {
                    SwitchRow(
                        title = stringResource(R.string.settings_tiles_while_playing),
                        summary = stringResource(R.string.settings_tiles_while_playing_summary),
                        checked = settings.tilesWhilePlaying,
                        onChange = viewModel::setTilesWhilePlaying,
                    )
                    RowDivider()
                    SwitchRow(
                        title = stringResource(R.string.settings_tiles_background),
                        summary = stringResource(R.string.settings_tiles_background_summary),
                        checked = settings.tilesInBackground,
                        onChange = viewModel::setTilesInBackground,
                    )
                    if (settings.tilesInBackground) BackgroundHelpRows(background)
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

/** The calibration, first in Settings: where the sound plays now, and its offset (each output keeps its own, GitHub #11). */
@Composable
private fun CalibrateRow(settings: AppSettings, onCalibrate: () -> Unit) {
    val offset = stringResource(R.string.offset_value, if (settings.offsetMs > 0) "+${settings.offsetMs}" else settings.offsetMs.toString())
    Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.settings_calibrate_for, outputName(settings.output)), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
        Spacer(Modifier.height(2.dp))
        Text(stringResource(R.string.settings_calibrate_summary, offset), style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        Spacer(Modifier.height(12.dp))
        NeonButton(stringResource(R.string.action_calibrate), onCalibrate, Modifier.fillMaxWidth())
    }
}

/** The name of a sound output, for the player. */
@Composable
internal fun outputName(output: AudioOutput): String = when (output.kind) {
    AudioOutput.Kind.SPEAKER -> stringResource(R.string.output_speaker)
    AudioOutput.Kind.WIRED -> stringResource(R.string.output_wired)
    AudioOutput.Kind.USB -> stringResource(R.string.output_usb)
    AudioOutput.Kind.BLUETOOTH -> output.name?.let { stringResource(R.string.output_bluetooth_named, it) } ?: stringResource(R.string.output_bluetooth)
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

private const val OFFSET_STEP = 1f

@Composable
private fun VolumeRow(title: String, volume: Int, onChange: (Int) -> Unit, top: Dp = 16.dp) {
    val value = stringResource(R.string.percent, volume)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Neon.Text, modifier = Modifier.weight(1f))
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

private fun speedName(speed: TileSpeed): Int = when (speed) {
    TileSpeed.SLOWER -> R.string.speed_slower
    TileSpeed.NORMAL -> R.string.speed_normal
    TileSpeed.FASTER -> R.string.speed_faster
}

/** What Android allows Open Tiles in the background (GitHub #16). */
private class BackgroundState(val notifications: Boolean, val unrestricted: Boolean)

/** Read again each time the screen comes back, as from the system settings these rows open. */
@Composable
private fun rememberBackgroundState(): BackgroundState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(backgroundState(context)) }
    LifecycleResumeEffect(Unit) {
        state = backgroundState(context)
        onPauseOrDispose {}
    }
    return state
}

private fun backgroundState(context: Context) = BackgroundState(
    notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
    unrestricted = context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true,
)

@Composable
private fun NotificationsOffRow() {
    val context = LocalContext.current
    ClickRow(
        title = stringResource(R.string.settings_notifications_off),
        summary = stringResource(R.string.settings_notifications_off_summary),
        onClick = {
            openSystemSettings(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        },
    )
}

/** Under Keep making tiles in the background: what may stop it on this phone, and where to change it. */
@Composable
private fun BackgroundHelpRows(state: BackgroundState) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    if (!state.notifications) {
        RowDivider()
        NotificationsOffRow()
    }
    if (!state.unrestricted) {
        RowDivider()
        ClickRow(
            title = stringResource(R.string.settings_battery_optimized),
            summary = stringResource(R.string.settings_battery_optimized_summary),
            onClick = { openSystemSettings(context, appDetails(context)) },
        )
    }
    RowDivider()
    ClickRow(
        title = stringResource(R.string.settings_still_closed),
        summary = stringResource(R.string.settings_still_closed_summary),
        onClick = { uriHandler.openUri(DONT_KILL_MY_APP_URL) },
    )
}

private fun appDetails(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** Opens [intent], or the app's page in the system settings where a phone has no such screen. */
private fun openSystemSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        context.startActivity(appDetails(context))
    }
}

/** How to keep apps working in the background, phone maker by phone maker. */
private const val DONT_KILL_MY_APP_URL = "https://dontkillmyapp.com/"
