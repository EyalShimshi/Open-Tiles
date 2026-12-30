package io.github.eyalshimshi.opentiles.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.ui.components.CrashDialog
import io.github.eyalshimshi.opentiles.ui.screens.AlbumEditor
import io.github.eyalshimshi.opentiles.ui.screens.CalibrationScreen
import io.github.eyalshimshi.opentiles.ui.screens.DesignScreen
import io.github.eyalshimshi.opentiles.ui.screens.GameScreen
import io.github.eyalshimshi.opentiles.ui.screens.HomeScreen
import io.github.eyalshimshi.opentiles.ui.screens.LabScreen
import io.github.eyalshimshi.opentiles.ui.screens.ModifiersPanel
import io.github.eyalshimshi.opentiles.ui.screens.ResultsScreen
import io.github.eyalshimshi.opentiles.ui.screens.ScanScreen
import io.github.eyalshimshi.opentiles.ui.screens.SettingsScreen
import io.github.eyalshimshi.opentiles.ui.screens.SongActions
import io.github.eyalshimshi.opentiles.ui.screens.SongPanel
import io.github.eyalshimshi.opentiles.ui.screens.StudioScreen
import java.io.File

/** File types offered in the system file picker: any audio, and Ogg files some phones label differently. */
private val AUDIO_TYPES = arrayOf("audio/*", "application/ogg")

/** The permission to read the phone's music files (Android 13 split it out of storage access). */
private val READ_AUDIO = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    Manifest.permission.READ_MEDIA_AUDIO
} else {
    Manifest.permission.READ_EXTERNAL_STORAGE
}

@Composable
fun OpenTilesApp(viewModel: MainViewModel, settings: AppSettings) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val crash by viewModel.crashReport.collectAsStateWithLifecycle()
    val share by viewModel.shareFile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The system file picker needs no storage permission; access lasts until the song is removed.
    // Several songs can be picked at once.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addSongs(uris)
    }
    val pick = { picker.launch(AUDIO_TYPES) }
    // The music scanner needs to read the phone's audio files; asked only when it is opened.
    val askToRead = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.openScan() else viewModel.scanDenied()
    }
    val find = {
        if (ContextCompat.checkSelfPermission(context, READ_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            viewModel.openScan()
        } else {
            askToRead.launch(READ_AUDIO)
        }
    }
    LaunchedEffect(share) {
        val file = share ?: return@LaunchedEffect
        viewModel.shareStarted()
        shareFile(context, file)
    }
    if (settings.effects) {
        Crossfade(targetState = screen, label = "screen") { current ->
            ScreenContent(current, viewModel, settings, pick, find)
        }
    } else {
        ScreenContent(screen, viewModel, settings, pick, find)
    }
    crash?.let { CrashDialog(it, viewModel::dismissCrash) }
}

@Composable
private fun ScreenContent(screen: Screen, viewModel: MainViewModel, settings: AppSettings, pick: () -> Unit, find: () -> Unit) {
    when (screen) {
        Screen.Home -> HomeContent(viewModel, settings, find)
        Screen.Settings -> SettingsScreen(settings, viewModel, onBack = viewModel::goHome, onCalibrate = viewModel::openCalibration)
        Screen.Designs -> DesignScreen(
            settings = settings,
            onBack = viewModel::openSettings,
            onDesign = viewModel::setDesign,
            onNeonColor = viewModel::setNeonColor,
        )
        is Screen.Calibration -> CalibrationScreen(
            currentOffset = settings.offsetMs,
            output = settings.output,
            onUse = viewModel::setOffset,
            onBack = viewModel::closeCalibration,
        )
        is Screen.Game -> GameScreen(
            controller = screen.controller,
            settings = settings,
            onRestart = viewModel::playAgain,
            onExit = viewModel::leaveGame,
            onXray = viewModel::setXray,
            onSlideTutorialSeen = viewModel::slideTutorialSeen,
        )
        Screen.Scan -> {
            val scan by viewModel.scan.collectAsStateWithLifecycle()
            val songs by viewModel.songs.collectAsStateWithLifecycle()
            ScanScreen(
                state = scan,
                songs = songs.orEmpty(),
                onBack = viewModel::goHome,
                onAllow = find,
                onPick = pick,
                onAdd = viewModel::addFound,
                dismissed = settings.dismissedNewSongs,
                onDismiss = viewModel::dismissNewSong,
            )
        }
        Screen.Lab -> {
            val lab by viewModel.lab.collectAsStateWithLifecycle()
            val songs by viewModel.songs.collectAsStateWithLifecycle()
            LabScreen(
                settings = settings,
                lab = lab,
                songs = songs.orEmpty(),
                onBack = viewModel::openSettings,
                onTuning = viewModel::setTuning,
                onEveryLevel = viewModel::useTuningOnEveryLevel,
                onDifficulty = viewModel::setDifficulty,
                onChooseSong = viewModel::chooseLabSong,
                onDemo = { lab.song?.let { viewModel.play(it, demo = true) } },
                onPlay = { lab.song?.let { viewModel.play(it) } },
                onAnalyze = viewModel::analyzeLabSong,
                onApplyAll = viewModel::applyTuningToAll,
                onReset = viewModel::resetTuning,
                onShare = viewModel::shareTuning,
            )
        }
        is Screen.Studio -> StudioScreen(
            controller = screen.controller,
            settings = settings,
            onPlaySheet = { take -> viewModel.playSheet(screen.controller.song, take) },
            onRecordAgain = { viewModel.openStudio(screen.controller.song) },
            onShare = { viewModel.shareTaps(screen.controller.song) },
            onExit = viewModel::goHome,
        )
        is Screen.Results -> ResultsScreen(
            results = screen,
            artwork = viewModel.artworkFile(screen.song),
            onPlayAgain = viewModel::playAgain,
            onHome = viewModel::goHome,
            onCalibrate = viewModel::openCalibration,
        )
    }
}

/** Home: the albums and their songs, with the song panel, the modifiers and the album editor over them. */
@Composable
private fun HomeContent(viewModel: MainViewModel, settings: AppSettings, find: () -> Unit) {
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val update by viewModel.updateCard.collectAsStateWithLifecycle()
    val albumId by viewModel.album.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val openSong by viewModel.openSong.collectAsStateWithLifecycle()
    var choosingModifiers by rememberSaveable { mutableStateOf(false) }
    // The album being changed; NEW_ALBUM for one being made.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    HomeScreen(
        albums = albums,
        songs = songs,
        progress = progress,
        albumId = albumId,
        onAlbum = viewModel::chooseAlbum,
        suggestions = suggestions,
        onSuggestion = viewModel::acceptSuggestion,
        onSuggestionLater = viewModel::dismissSuggestion,
        message = message,
        onMessageShown = viewModel::messageShown,
        artworkOf = viewModel::artworkFile,
        coverOf = viewModel::coverFile,
        onFind = { album ->
            viewModel.scanInto(album)
            find()
        },
        onNewAlbum = { editing = NEW_ALBUM },
        onEditAlbum = { editing = it.id },
        onSong = viewModel::openSong,
        onSettings = viewModel::openSettings,
        update = update,
        onUpdateLater = viewModel::updateLater,
    )
    val song = openSong?.let { id -> songs?.firstOrNull { it.id == id } }
    if (song != null) {
        SongPanel(
            song = song,
            artwork = viewModel.artworkFile(song),
            busy = progress.containsKey(song.id),
            difficulty = settings.difficulty,
            onDifficulty = viewModel::setDifficulty,
            modifiers = settings.modifiers,
            advanced = settings.advanced,
            albums = albums.orEmpty(),
            factsOf = viewModel::factsOf,
            actions = SongActions(
                play = { viewModel.play(song, it) },
                modifiers = { choosingModifiers = true },
                demo = { viewModel.play(song, it, demo = true) },
                studio = { viewModel.openStudio(song) },
                playSheet = { viewModel.playSheet(song) },
                shareTaps = { viewModel.shareTaps(song) },
                remake = { viewModel.remakeTiles(song) },
                remove = { viewModel.removeSong(song) },
                move = { viewModel.moveSong(song, it) },
            ),
            onDismiss = viewModel::closeSong,
        )
    }
    if (choosingModifiers) {
        ModifiersPanel(settings.modifiers, viewModel::setModifiers, onClose = { choosingModifiers = false })
    }
    editing?.let { id ->
        val album = albums?.firstOrNull { it.id == id }
        if (id != NEW_ALBUM && album == null) return@let
        AlbumEditor(
            album = album,
            cover = album?.let(viewModel::coverFile),
            onSave = {
                viewModel.saveAlbum(it)
                editing = null
            },
            onRemove = {
                viewModel.removeAlbum(it)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** [HomeContent]'s mark for an album being made, which has no id yet. */
private const val NEW_ALBUM = "+new"

/** Offers [file] to the apps that can take it (email, chat, cloud storage, Quick Share…). */
private fun shareFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            // The chosen app may read the file, and only this file.
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_taps_title)))
    } catch (e: ActivityNotFoundException) {
        Log.w("OpenTiles", "No app can take the file", e)
    } catch (e: IllegalArgumentException) {
        Log.w("OpenTiles", "Can't share $file", e)
    }
}