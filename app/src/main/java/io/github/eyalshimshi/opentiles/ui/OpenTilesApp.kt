package io.github.eyalshimshi.opentiles.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.ui.components.CrashDialog
import io.github.eyalshimshi.opentiles.ui.screens.CalibrationScreen
import io.github.eyalshimshi.opentiles.ui.screens.GameScreen
import io.github.eyalshimshi.opentiles.ui.screens.HomeScreen
import io.github.eyalshimshi.opentiles.ui.screens.ResultsScreen
import io.github.eyalshimshi.opentiles.ui.screens.SettingsScreen

/** File types offered in the system file picker: any audio, and Ogg files some phones label differently. */
private val AUDIO_TYPES = arrayOf("audio/*", "application/ogg")

@Composable
fun OpenTilesApp(viewModel: MainViewModel, settings: AppSettings) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val crash by viewModel.crashReport.collectAsStateWithLifecycle()
    // The system file picker needs no storage permission; access lasts until the song is removed.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.addSong(uri)
    }
    val pick = { picker.launch(AUDIO_TYPES) }
    if (settings.effects) {
        Crossfade(targetState = screen, label = "screen") { current ->
            ScreenContent(current, viewModel, settings, pick)
        }
    } else {
        ScreenContent(screen, viewModel, settings, pick)
    }
    crash?.let { CrashDialog(it, viewModel::dismissCrash) }
}

@Composable
private fun ScreenContent(screen: Screen, viewModel: MainViewModel, settings: AppSettings, pick: () -> Unit) {
    when (screen) {
        Screen.Home -> {
            val songs by viewModel.songs.collectAsStateWithLifecycle()
            val progress by viewModel.progress.collectAsStateWithLifecycle()
            val message by viewModel.message.collectAsStateWithLifecycle()
            HomeScreen(
                songs = songs,
                progress = progress,
                difficulty = settings.difficulty,
                message = message,
                onMessageShown = viewModel::messageShown,
                artworkOf = viewModel::artworkFile,
                onPick = pick,
                onPlay = { viewModel.play(it) },
                onDemo = { viewModel.play(it, demo = true) },
                onRemake = viewModel::remakeTiles,
                onRemove = viewModel::removeSong,
                onDifficulty = viewModel::setDifficulty,
                onSettings = viewModel::openSettings,
            )
        }
        Screen.Settings -> SettingsScreen(settings, viewModel, onBack = viewModel::goHome, onCalibrate = viewModel::openCalibration)
        is Screen.Calibration -> CalibrationScreen(
            currentOffset = settings.offsetMs,
            onUse = viewModel::setOffset,
            onBack = viewModel::closeCalibration,
        )
        is Screen.Game -> GameScreen(
            controller = screen.controller,
            settings = settings,
            onRestart = viewModel::playAgain,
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
