package io.github.eyalshimshi.opentiles.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.BuildConfig
import io.github.eyalshimshi.opentiles.R
import java.net.URLEncoder

const val REPOSITORY_URL = "https://github.com/EyalShimshi/Open-Tiles"

/** Grouped lists: items share one card with large outer corners and small corners between them. */
object GroupShapes {
    val Outer = 24.dp
    val Inner = 4.dp
    val Gap = 2.dp
}

/** A titled group of rows. */
@Composable
fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GroupShapes.Outer)),
        verticalArrangement = Arrangement.spacedBy(GroupShapes.Gap),
        content = content,
    )
}

@Composable
fun GroupCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(GroupShapes.Inner),
        color = MaterialTheme.colorScheme.surfaceContainer,
        content = content,
    )
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    GroupCard {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = if (summary != null) {
                { Text(summary) }
            } else {
                null
            },
            trailingContent = { Switch(checked = checked, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.toggleable(value = checked, onValueChange = onChange, role = Role.Switch),
        )
    }
}

@Composable
fun ClickRow(title: String, summary: String?, onClick: () -> Unit) {
    GroupCard {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = if (summary != null) {
                { Text(summary) }
            } else {
                null
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.selectable(selected = false, onClick = onClick, role = Role.Button),
        )
    }
}

/** A radio option with a one-line summary; place inside a [GroupCard] with the other options. */
@Composable
fun RadioRow(title: String, summary: String?, selected: Boolean, onSelect: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (summary != null) {
            { Text(summary) }
        } else {
            null
        },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
    )
}

/** Offers the details of the last crash, so they can be sent to the developer. */
@Composable
fun CrashDialog(report: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val error = report.substringAfter("\n\n").lineSequence().take(PREVIEW_LINES).joinToString("\n")
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AppIcons.BugReport, contentDescription = null) },
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Column {
                Text(stringResource(R.string.crash_body))
                Spacer(Modifier.height(12.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = PREVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    copyToClipboard(context, report)
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.crash_copy))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
                TextButton(
                    onClick = {
                        uriHandler.openUri(crashReportUrl(report))
                        onDismiss()
                    },
                ) {
                    Text(stringResource(R.string.crash_report))
                }
            }
        },
    )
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
