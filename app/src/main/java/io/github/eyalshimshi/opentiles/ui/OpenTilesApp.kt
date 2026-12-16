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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.ui.components.CrashDialog
import io.github.eyalshimshi.opentiles.ui.screens.CalibrationScreen
import io.github.eyalshimshi.opentiles.ui.screens.DesignScreen
import io.github.eyalshimshi.opentiles.ui.screens.GameScreen
import io.github.eyalshimshi.opentiles.ui.screens.HomeScreen
import io.github.eyalshimshi.opentiles.ui.screens.LabScreen
import io.github.eyalshimshi.opentiles.ui.screens.ResultsScreen
import io.github.eyalshimshi.opentiles.ui.screens.ScanScreen
import io.github.eyalshimshi.opentiles.ui.screens.SettingsScreen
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
        Screen.Home -> {
            val songs by viewModel.songs.collectAsStateWithLifecycle()
            val progress by viewModel.progress.collectAsStateWithLifecycle()
            val message by viewModel.message.collectAsStateWithLifecycle()
            val update by viewModel.updateCard.collectAsStateWithLifecycle()
            HomeScreen(
                songs = songs,
                progress = progress,
                difficulty = settings.difficulty,
                message = message,
                onMessageShown = viewModel::messageShown,
                artworkOf = viewModel::artworkFile,
                onPick = pick,
                onFind = find,
                onPlay = { viewModel.play(it) },
                onDemo = { viewModel.play(it, demo = true) },
                onStudio = viewModel::openStudio,
                onPlaySheet = { viewModel.playSheet(it) },
                onShareTaps = { viewModel.shareTaps(it) },
                onRemake = viewModel::remakeTiles,
                onRemove = viewModel::removeSong,
                onDifficulty = viewModel::setDifficulty,
                onSettings = viewModel::openSettings,
                offsetMs = settings.offsetMs,
                onCalibrate = viewModel::openCalibration,
                update = update,
                onUpdateLater = viewModel::updateLater,
            )
        }
        Screen.Settings -> SettingsScreen(settings, viewModel, onBack = viewModel::goHome, onCalibrate = viewModel::openCalibration)
        Screen.Designs -> DesignScreen(
            settings = settings,
            onBack = viewModel::openSettings,
            onDesign = viewModel::setDesign,
            onNeonColor = viewModel::setNeonColor,
        )
        is Screen.Calibration -> CalibrationScreen(
            currentOffset = settings.offsetMs,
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