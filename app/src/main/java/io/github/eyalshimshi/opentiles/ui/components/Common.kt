package io.github.eyalshimshi.opentiles.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import java.net.URLEncoder

const val REPOSITORY_URL = "https://github.com/EyalShimshi/Open-Tiles"

/** A titled group of settings in one panel, with lines between the rows. */
@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionTitle(title)
    NeonPanel(Modifier.fillMaxWidth(), padding = 0.dp, content = content)
}

/** The line between two rows of a [SettingsGroup]. */
@Composable
fun RowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LocalNeon.current.accent.copy(alpha = 0.15f)),
    )
}

@Composable
private fun RowText(title: String, summary: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
        if (summary != null) {
            Spacer(Modifier.height(2.dp))
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = Neon.TextMuted)
        }
    }
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, interactionSource = null, indication = null, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        RowText(title, summary, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        NeonSwitch(checked)
    }
}

@Composable
fun ClickRow(title: String, summary: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        RowText(title, summary, Modifier.weight(1f))
    }
}

/** A setting chosen from a few options, shown as a [NeonChoice] under its title. */
@Composable
fun ChoiceRow(title: String, summary: String?, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        RowText(title, summary)
        Spacer(Modifier.height(12.dp))
        NeonChoice(options, selected, onSelect)
    }
}

/** Offers the details of the last crash, so they can be sent to the developer. */
@Composable
fun CrashDialog(report: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val error = report.substringAfter("\n\n").lineSequence().take(PREVIEW_LINES).joinToString("\n")
    NeonDialog(stringResource(R.string.crash_title), onDismiss) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(AppIcons.Warning, contentDescription = null, tint = Neon.Danger, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.crash_body), style = MaterialTheme.typography.bodyMedium, color = Neon.Text)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = Neon.TextMuted,
            maxLines = PREVIEW_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton(
                text = stringResource(R.string.crash_report),
                onClick = {
                    uriHandler.openUri(crashReportUrl(report))
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            NeonButton(
                text = stringResource(R.string.crash_copy),
                onClick = {
                    copyToClipboard(context, report)
                    onDismiss()
                },
                filled = false,
                modifier = Modifier.fillMaxWidth(),
            )
            NeonButton(stringResource(R.string.action_close), onDismiss, filled = false, color = Neon.TextMuted, modifier = Modifier.fillMaxWidth())
        }
    }
}

private const val PREVIEW_LINES = 4

fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), text))
    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

/** A pre-filled GitHub issue with a crash report (shortened to keep the link a safe length). */
fun crashReportUrl(report: String): String {
    val exception = report.substringAfter("\n\n").lineSequence().firstOrNull()?.trim().orEmpty()
    val title = "Crash: " + exception.ifEmpty { "unknown error" }.take(MAX_ISSUE_TITLE_CHARS)
    val body = "**What were you doing when it crashed?**\n\n\n---\n```\n" + report.take(MAX_ISSUE_REPORT_CHARS) + "\n```\n"
    return "$REPOSITORY_URL/issues/new?title=${encode(title)}&body=${encode(body)}"
}

/** A pre-filled GitHub issue for any other problem. */
fun reportProblemUrl(): String {
    val body = buildString {
        appendLine("**What happened?**")
        appendLine()
        appendLine()
        appendLine("---")
        appendLine("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
    }
    return "$REPOSITORY_URL/issues/new?title=${encode("Problem report")}&body=${encode(body)}"
}

private const val MAX_ISSUE_TITLE_CHARS = 120
private const val MAX_ISSUE_REPORT_CHARS = 3_500

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
