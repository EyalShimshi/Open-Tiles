package io.github.eyalshimshi.opentiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.FoundSong
import io.github.eyalshimshi.opentiles.data.FuzzySearch
import io.github.eyalshimshi.opentiles.data.MusicFolders
import io.github.eyalshimshi.opentiles.data.SearchIndex
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.SongFolder
import io.github.eyalshimshi.opentiles.ui.ScanState
import io.github.eyalshimshi.opentiles.ui.components.AppIcons
import io.github.eyalshimshi.opentiles.ui.components.NeonButton
import io.github.eyalshimshi.opentiles.ui.components.NeonTopBar
import io.github.eyalshimshi.opentiles.ui.components.SectionTitle
import io.github.eyalshimshi.opentiles.ui.components.neonGlow
import io.github.eyalshimshi.opentiles.ui.theme.LocalNeon
import io.github.eyalshimshi.opentiles.ui.theme.Neon
import io.github.eyalshimshi.opentiles.ui.theme.NeonShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The music scanner: the songs on the phone, to tick and add several at once. Songs that just came
 * onto the phone are offered on top, one by one ([MusicFolders.justDownloaded]); "Not now" puts one
 * off for good ([onDismiss], kept in [dismissed]). A song that isn't listed can be picked from the
 * files ([onPick], in the top corner, round 11); that needs no permission.
 */
@Composable
fun ScanScreen(
    state: ScanState,
    songs: List<Song>,
    onBack: () -> Unit,
    onAllow: () -> Unit,
    onPick: () -> Unit,
    onAdd: (List<FoundSong>) -> Unit,
    dismissed: Set<String> = emptySet(),
    onDismiss: (FoundSong) -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(stringResource(R.string.scan_title), onBack) {
            NeonButton(stringResource(R.string.scan_from_files), onPick, icon = AppIcons.Folder, filled = false, compact = true)
        }
        when (state) {
            ScanState.Looking -> Note(stringResource(R.string.scan_looking))
            ScanState.Denied -> Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.scan_denied), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
                Spacer(Modifier.height(16.dp))
                NeonButton(stringResource(R.string.action_allow), onAllow, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                NeonButton(stringResource(R.string.scan_from_files), onPick, Modifier.fillMaxWidth(), icon = AppIcons.Folder, filled = false)
            }
            is ScanState.Found -> if (state.songs.isEmpty()) {
                Note(stringResource(R.string.scan_none))
                NeonButton(stringResource(R.string.scan_from_files), onPick, Modifier.fillMaxWidth().padding(horizontal = 16.dp), icon = AppIcons.Folder)
            } else {
                SearchField(query) { query = it }
                FoundList(
                    found = state.songs,
                    songs = songs,
                    query = query.trim(),
                    selected = selected,
                    onSelect = { selected = it },
                    dismissed = dismissed,
                    onAddNew = { onAdd(listOf(it)) },
                    onDismiss = onDismiss,
                    modifier = Modifier.weight(1f),
                )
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

/**
 * The songs found, by folder: song folders open, then the other audio (recordings, ringtones…) closed, under its own
 * heading. A search (typos forgiven, [FuzzySearch]) shows only the matching songs, best first, in open folders.
 */
@Composable
private fun FoundList(
    found: List<FoundSong>,
    songs: List<Song>,
    query: String,
    selected: Set<String>,
    onSelect: (Set<String>) -> Unit,
    dismissed: Set<String>,
    onAddNew: (FoundSong) -> Unit,
    onDismiss: (FoundSong) -> Unit,
    modifier: Modifier,
) {
    val folders = remember(found) { MusicFolders.group(found) }
    val fresh = remember(found, songs, dismissed) { MusicFolders.justDownloaded(found, songs, dismissed, System.currentTimeMillis()) }
    val inList = remember(found, songs) { found.filter { it.isIn(songs) }.mapTo(HashSet()) { it.uri } }
    // Made searchable once, off the main thread; then searched on every key.
    val index by produceState<SearchIndex<FoundSong>?>(null, found) {
        value = withContext(Dispatchers.Default) { SearchIndex(found) { listOf(it.title, it.artist, it.album, it.fileName) } }
    }
    val scores by produceState<Map<String, Int>?>(null, index, query) {
        val search = index
        value = if (query.isEmpty() || search == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                search.search(query)?.associate { hit -> search.items[hit.position].uri to hit.score }
            }
        }
    }
    val searching = scores != null
    val shown = remember(folders, scores) { MusicFolders.arrange(folders, scores) }
    // Folders opened or closed by the player: without a search, and in this search (every folder with a match starts open).
    var toggled by remember { mutableStateOf(emptySet<String>()) }
    var toggledInSearch by remember(scores) { mutableStateOf(emptySet<String>()) }
    fun isOpen(folder: SongFolder): Boolean =
        if (searching) folder.key !in toggledInSearch else (!folder.other) != (folder.key in toggled)
    fun toggle(folder: SongFolder) {
        if (searching) toggledInSearch = toggledInSearch.toggled(folder.key) else toggled = toggled.toggled(folder.key)
    }
    // Select all: the songs in sight (in open folders), not in the list yet.
    val choosable = shown.filter(::isOpen).flatMap { it.songs }.filter { it.uri !in inList }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        if (!searching && fresh.isNotEmpty()) {
            item(key = "new") { SectionTitle(stringResource(R.string.scan_new_title)) }
            items(fresh, key = { "new:" + it.uri }) { song ->
                NewSongCard(song, onAdd = { onAddNew(song) }, onDismiss = { onDismiss(song) })
            }
        }
        if (shown.isEmpty()) {
            item(key = "none") { Note(stringResource(R.string.scan_no_matches)) }
        }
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
                        onSelect(if (all) selected - uris else selected + uris)
                    },
                )
            }
        }
        var otherHeading = false
        for (folder in shown) {
            if (folder.other && !otherHeading) {
                otherHeading = true
                item(key = "other") { SectionTitle(stringResource(R.string.scan_other_audio)) }
            }
            val open = isOpen(folder)
            item(key = "folder:${folder.key}") {
                val free = folder.songs.filter { it.uri !in inList }.map { it.uri }.toSet()
                FolderHeader(
                    folder = folder,
                    open = open,
                    checked = free.isNotEmpty() && selected.containsAll(free),
                    canSelect = free.isNotEmpty(),
                    onOpen = { toggle(folder) },
                    onSelectAll = { all -> onSelect(if (all) selected + free else selected - free) },
                )
            }
            if (open) {
                items(folder.songs, key = { it.uri }) { song ->
                    val added = song.uri in inList
                    CheckRow(
                        title = song.title,
                        summary = if (added) {
                            stringResource(R.string.scan_added)
                        } else {
                            listOfNotNull(song.artist, formatDuration(song.durationMs)).joinToString(" · ")
                        },
                        checked = added || song.uri in selected,
                        enabled = !added,
                        onToggle = { onSelect(selected.toggled(song.uri)) },
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}

private fun Set<String>.toggled(key: String): Set<String> = if (key in this) this - key else this + key

/** A folder's heading: its name and number of songs (tap to open or close it), and a check box for all its songs. */
@Composable
private fun FolderHeader(
    folder: SongFolder,
    open: Boolean,
    checked: Boolean,
    canSelect: Boolean,
    onOpen: () -> Unit,
    onSelectAll: (Boolean) -> Unit,
) {
    val accent = LocalNeon.current.accent
    val name = folder.name.ifEmpty { stringResource(R.string.scan_folder_top) }
    val count = pluralStringResource(R.plurals.scan_folder_songs, folder.songs.size, folder.songs.size)
    val state = stringResource(if (open) R.string.scan_folder_open else R.string.scan_folder_closed)
    val selectAll = stringResource(R.string.scan_folder_select_all, name)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(Neon.SurfaceHigh, NeonShapes.Panel)
            .border(1.dp, accent.copy(alpha = if (open) 0.6f else 0.3f), NeonShapes.Panel),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics { stateDescription = state }
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        ) {
            Chevron(open, accent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (folder.path.contains('/')) "$count · ${folder.path}" else count,
                    style = MaterialTheme.typography.bodySmall,
                    color = Neon.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (canSelect) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = onSelectAll)
                    .semantics { contentDescription = selectAll },
            ) {
                CheckSquare(checked, accent)
            }
            Spacer(Modifier.width(4.dp))
        }
    }
}

/** An arrow: down for an open folder, toward the text's end for a closed one. */
@Composable
private fun Chevron(open: Boolean, color: Color) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(18.dp)) {
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height
        if (open) {
            drawLine(color, Offset(w * 0.2f, h * 0.35f), Offset(w * 0.5f, h * 0.65f), stroke)
            drawLine(color, Offset(w * 0.5f, h * 0.65f), Offset(w * 0.8f, h * 0.35f), stroke)
        } else {
            val tip = if (rtl) 0.35f else 0.65f
            val back = if (rtl) 0.65f else 0.35f
            drawLine(color, Offset(w * back, h * 0.2f), Offset(w * tip, h * 0.5f), stroke)
            drawLine(color, Offset(w * tip, h * 0.5f), Offset(w * back, h * 0.8f), stroke)
        }
    }
}

/** A song that just came onto the phone, with the question: add it? */
@Composable
private fun NewSongCard(song: FoundSong, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val accent = LocalNeon.current.accent
    Column(
        Modifier
            .fillMaxWidth()
            .neonGlow(accent, NeonShapes.Panel, 0.8f)
            .background(Neon.Surface, NeonShapes.Panel)
            .border(1.5.dp, accent, NeonShapes.Panel)
            .padding(14.dp),
    ) {
        Text(song.title, style = MaterialTheme.typography.titleMedium, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val about = listOfNotNull(song.artist, formatDuration(song.durationMs)).joinToString(" · ")
        if (about.isNotEmpty()) {
            Text(about, style = MaterialTheme.typography.bodySmall, color = Neon.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.scan_new_question), style = MaterialTheme.typography.bodyLarge, color = Neon.Text)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton(stringResource(R.string.scan_new_add), onAdd, Modifier.weight(1f), icon = AppIcons.Add, compact = true)
            NeonButton(stringResource(R.string.scan_new_not_now), onDismiss, Modifier.weight(1f), filled = false, compact = true)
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
private fun CheckRow(
    title: String,
    summary: String?,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalNeon.current.accent
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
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
        CheckSquare(checked, accent)
    }
}

/** A sharp check square, filled with a tick when [checked]. */
@Composable
private fun CheckSquare(checked: Boolean, accent: Color) {
    val tick = Neon.OnAccent
    Canvas(
        Modifier
            .size(22.dp)
            .border(1.5.dp, accent),
    ) {
        if (checked) {
            drawRect(accent)
            val stroke = 2.5.dp.toPx()
            drawLine(tick, Offset(size.width * 0.22f, size.height * 0.52f), Offset(size.width * 0.42f, size.height * 0.72f), stroke)
            drawLine(tick, Offset(size.width * 0.42f, size.height * 0.72f), Offset(size.width * 0.80f, size.height * 0.30f), stroke)
        }
    }
}
