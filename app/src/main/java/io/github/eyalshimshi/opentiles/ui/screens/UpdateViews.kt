package io.github.eyalshimshi.opentiles.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.AppUpdates
import io.github.eyalshimshi.opentiles.data.UpdateRules
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.components.ClickRow
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonPanel
import io.github.eyalshimshi.opentiles.ui.components.RowDivider
import io.github.eyalshimshi.opentiles.ui.components.SwitchRow
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon

/**
 * Home's card for a newer Open Tiles (D-51): *Update* opens the new APK in the browser, which downloads it; *Later*
 * waits for the next build.
 */
@Composable
fun UpdateCard(release: UpdateRules.Release, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val color = LocalNeon.current.partner
    NeonPanel(modifier.fillMaxWidth(), color = color, glow = true) {
        Text(
            text = stringResource(R.string.update_card_title, versionLabel(release)).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = color,
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.update_card_body), style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            NeonButton(
                text = stringResource(R.string.update_now),
                onClick = { openInBrowser(context, UpdateRules.downloadUrl(release)) },
                color = color,
                modifier = Modifier.weight(1f),
            )
            NeonButton(
                text = stringResource(R.string.update_later),
                onClick = onLater,
                color = color,
                filled = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Settings → About's update rows: Check for updates (or Update to …) and the daily check's switch. */
@Composable
fun UpdateRows(settings: AppSettings, viewModel: MainViewModel) {
    val context = LocalContext.current
    val state by viewModel.updates.collectAsStateWithLifecycle()
    val release = state.available
    RowDivider()
    ClickRow(
        title = if (release == null) {
            stringResource(R.string.settings_update_check)
        } else {
            stringResource(R.string.settings_update_to, versionLabel(release))
        },
        summary = updateSummary(state),
        onClick = {
            when {
                state.checking -> Unit
                release != null -> openInBrowser(context, UpdateRules.downloadUrl(release))
                else -> viewModel.checkForUpdates()
            }
        },
    )
    RowDivider()
    SwitchRow(
        title = stringResource(R.string.settings_update_auto),
        summary = stringResource(R.string.settings_update_auto_summary),
        checked = settings.autoUpdateCheck,
        onChange = viewModel::setAutoUpdateCheck,
    )
}

/** What the Check for updates row says under its title. */
@Composable
private fun updateSummary(state: AppUpdates.State): String = when {
    state.checking -> stringResource(R.string.settings_update_checking)
    state.available != null -> stringResource(R.string.settings_update_available)
    state.checkFailed -> stringResource(R.string.settings_update_failed)
    state.checkedAt > 0L -> stringResource(R.string.settings_update_latest, checkedAgo(state.checkedAt))
    else -> stringResource(R.string.settings_update_never)
}

/** "5 minutes ago", in the phone's language; "just now" within the minute. */
@Composable
private fun checkedAgo(checkedAt: Long): String {
    val now = System.currentTimeMillis()
    return if (now - checkedAt in 0 until DateUtils.MINUTE_IN_MILLIS) {
        stringResource(R.string.update_just_now)
    } else {
        DateUtils.getRelativeTimeSpanString(checkedAt, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
}

/** A release's version as the app names its own ("0.5.123"), or its build number when the release doesn't say. */
@Composable
private fun versionLabel(release: UpdateRules.Release): String =
    release.versionName ?: stringResource(R.string.update_build_name, release.build)

/** Opens [url] in the browser (not in another app that claims GitHub links): the browser downloads the APK. */
private fun openInBrowser(context: Context, url: String) {
    val uri = url.toUri()
    val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    intent.selector = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (none: ActivityNotFoundException) {
            Log.w("OpenTiles", "No browser to open $url", none)
        }
    }
}
