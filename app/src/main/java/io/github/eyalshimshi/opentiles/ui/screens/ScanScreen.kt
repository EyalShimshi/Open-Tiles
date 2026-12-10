package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.FoundSong
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.ui.ScanState
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes

/** The music scanner: the songs on the phone, to tick and add several at once. */
@Composable
fun ScanScreen(
    state: ScanState,
    songs: List<Song>,
    onBack: () -> Unit,
    onAllow: () -> Unit,
    onAdd: (List<FoundSong>) -> Unit,
) {
    BackHandler(onBack = onBack)
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.scan_title), onBack)
        when (state) {
            ScanState.Looking -> Note(stringResource(R.string.scan_looking))
            ScanState.Denied -> Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.scan_denied), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
                Spacer(Modifier.height(16.dp))
                NeonButton(stringResource(R.string.action_allow), onAllow, Modifier.fillMaxWidth())
            }
            is ScanState.Found -> if (state.songs.isEmpty()) {
                Note(stringResource(R.string.scan_none))
            } else {
                val shown = remember(state, query) {
                    val text = query.trim()
                    state.songs.filter { text.isEmpty() || it.title.contains(text, true) || it.artist?.contains(text, true) == true }
                }
                val choosable = remember(shown, songs) { shown.filterNot { it.isIn(songs) } }
                SearchField(query) { query = it }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    if (choosable.isNotEmpty()) {
                        item(key = "all") {
                            val all = choosable.all { it.uri in selected }
                            CheckRow(
                                title = stringResource(R.string.scan_select_all),
                                summary = null,
                                checked = all,
                                enabled = true,
                                onToggle = {
                                    val uris = choosable.map { it.uri }.toSet()
                                    selected = if (all) selected - uris else selected + uris
                                },
                            )
                        }
                    }
                    items(shown, key = { it.uri }) { found ->
                        val added = found.isIn(songs)
                        CheckRow(
                            title = found.title,
                            summary = if (added) {
                                stringResource(R.string.scan_added)
                            } else {
                                listOfNotNull(found.artist, formatDuration(found.durationMs)).joinToString(" · ")
                            },
                            checked = added || found.uri in selected,
                            enabled = !added,
                            onToggle = { selected = if (found.uri in selected) selected - found.uri else selected + found.uri },
                        )
                    }
                }
                NeonButton(
                    text = stringResource(R.string.action_add_selected, selected.size),
                    onClick = { onAdd(state.songs.filter { it.uri in selected }) },
                    icon = AppIcons.Add,
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = Neon.TextMuted, modifier = Modifier.padding(16.dp))
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val accent = LocalNeon.current.accent
    val hint = stringResource(R.string.scan_search)
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Neon.Text),
        cursorBrush = SolidColor(accent),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .border(1.dp, accent.copy(alpha = 0.6f))
            .padding(12.dp),
        decorationBox = { field ->
            Box {
                if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Neon.TextMuted)
                field()
            }
        },
    )
}

/** A song (or Select all) with a sharp check square. */
@Composable
private fun CheckRow(title: String, summary: String?, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val accent = LocalNeon.current.accent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .background(Neon.Surface, NeonShapes.Panel)
            .border(1.dp, accent.copy(alpha = if (checked && enabled) 0.8f else 0.25f), NeonShapes.Panel)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!summary.isNullOrEmpty()) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Canvas(
            Modifier
                .size(22.dp)
                .border(1.5.dp, accent),
        ) {
            if (checked) {
                drawRect(accent)
                val stroke = 2.5.dp.toPx()
                drawLine(Neon.Background, Offset(size.width * 0.22f, size.height * 0.52f), Offset(size.width * 0.42f, size.height * 0.72f), stroke)
                drawLine(Neon.Background, Offset(size.width * 0.42f, size.height * 0.72f), Offset(size.width * 0.80f, size.height * 0.30f), stroke)
            }
        }
    }
}
