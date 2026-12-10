package io.github.eyalshimshi.opentiles.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.eyalshimshi.opentiles.CrashReporter
import io.github.eyalshimshi.opentiles.OpenTilesApplication
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.BoardStyle
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.game.SheetMaker
import io.github.eyalshimshi.opentiles.game.Take
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.StudioController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    /** Tap-along timing calibration; [from] is where Back goes. */
    class Calibration(val from: Screen) : Screen
    class Game(val controller: GameController) : Screen
    /** Tap Studio: the player taps their own sheet of the controller's song. */
    class Studio(val controller: StudioController) : Screen
    class Results(val song: Song, val sheet: Sheet, val result: GameResult, val newBest: Boolean) : Screen
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as OpenTilesApplication).container
    private val library = container.library

    val settings: StateFlow<AppSettings?> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val songs: StateFlow<List<Song>?> = library.songs
    val progress: StateFlow<Map<String, Int>> = library.progress

    private val screenState = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = screenState.asStateFlow()

    private val crashState = MutableStateFlow(CrashReporter.lastReport(application))
    val crashReport: StateFlow<String?> = crashState.asStateFlow()

    private val messageState = MutableStateFlow<Int?>(null)

    /** A short message (a string resource), shown once. */
    val message: StateFlow<Int?> = messageState.asStateFlow()

    private val shareState = MutableStateFlow<File?>(null)

    /** A file of Tap Studio recordings, ready to share. */
    val shareFile: StateFlow<File?> = shareState.asStateFlow()

    /** Song files picked in the app: the files stay where they are. */
    fun addSongs(uris: List<Uri>) {
        uris.forEach(library::add)
        if (uris.size > 1) show(R.string.message_adding_songs)
    }

    /** A song file shared or opened from another app: kept as a private copy, as access to it is temporary. */
    fun addSharedSong(uri: Uri) {
        goHome()
        library.addShared(uri)
        show(R.string.message_adding_shared)
    }

    fun removeSong(song: Song) = library.remove(song)

    fun remakeTiles(song: Song) = library.analyze(song)

    fun artworkFile(song: Song) = library.artworkFile(song)

    /** Plays [song] at the chosen difficulty: one tap from the list to the game. [demo] lets it play itself. */
    fun play(song: Song, demo: Boolean = false) {
        withChart(song) { chart ->
            val difficulty = settings.value?.difficulty ?: Difficulty.NORMAL
            startGame(song, chart, Sheet.Made(difficulty), chart.level(difficulty), demo)
        }
    }

    /** Plays the player's own sheet of [song]: [take], or else the newest Tap Studio recording. */
    fun playSheet(song: Song, take: Take? = null) {
        withChart(song) { chart ->
            val recording = take ?: library.latestTake(song)
            val level = recording?.let { SheetMaker.level(it.taps, BeatClock(chart.beats)) }
            if (level == null || level.tiles.isEmpty()) {
                show(R.string.message_no_sheet)
            } else {
                startGame(song, chart, Sheet.Mine, level, demo = false)
            }
        }
    }

    /** Opens Tap Studio for [song]: the player taps their own sheet. */
    fun openStudio(song: Song) {
        withChart(song) { chart ->
            val current = settings.value ?: return@withChart
            closeGame()
            val controller = StudioController(
                context = getApplication<Application>(),
                song = song,
                chart = chart,
                settings = current,
                onSave = { take -> library.saveTake(song, take) },
            )
            screenState.value = Screen.Studio(controller)
        }
    }

    fun playAgain() {
        val (song, sheet) = when (val current = screenState.value) {
            is Screen.Game -> current.controller.song to current.controller.sheet
            is Screen.Results -> current.song to current.sheet
            else -> return
        }
        // The library may have newer best scores than the screen's copy.
        val latest = songs.value?.firstOrNull { it.id == song.id } ?: song
        if (sheet is Sheet.Mine) playSheet(latest) else play(latest)
    }

    /** Makes a file of the Tap Studio recordings of [song], or of every song, to share. */
    fun shareTaps(song: Song? = null) {
        viewModelScope.launch {
            val all = songs.value.orEmpty()
            val chosen = if (song == null) all else all.filter { it.id == song.id }.ifEmpty { listOf(song) }
            val file = try {
                container.exporter.export(chosen, settings.value?.offsetMs ?: 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Can't write the taps file", e)
                show(R.string.message_export_failed)
                return@launch
            }
            if (file == null) show(R.string.message_no_sheets) else shareState.value = file
        }
    }

    fun shareStarted() {
        shareState.value = null
    }

    fun openSettings() {
        screenState.value = Screen.Settings
    }

    fun openCalibration() {
        val from = screenState.value
        closeGame()
        screenState.value = Screen.Calibration(if (from is Screen.Settings) Screen.Settings else Screen.Home)
    }

    fun closeCalibration() {
        screenState.value = (screenState.value as? Screen.Calibration)?.from ?: Screen.Home
    }

    fun goHome() {
        closeGame()
        screenState.value = Screen.Home
    }

    /** The app went to the background: never let a game or a recording run on unseen. */
    fun onAppPaused() {
        when (val current = screenState.value) {
            is Screen.Game -> current.controller.pause()
            is Screen.Studio -> current.controller.pause()
            else -> Unit
        }
    }

    fun dismissCrash() {
        CrashReporter.clear(getApplication<Application>())
        crashState.value = null
    }

    fun messageShown() {
        messageState.value = null
    }

    fun setDifficulty(value: Difficulty) = container.settings.setDifficulty(value)
    fun setNeonColor(value: NeonColor) = container.settings.setNeonColor(value)
    fun setBoardStyle(value: BoardStyle) = container.settings.setBoardStyle(value)
    fun setClassic(value: Boolean) = container.settings.setClassic(value)
    fun setSpeed(value: TileSpeed) = container.settings.setSpeed(value)
    fun setOffset(value: Int) = container.settings.setOffset(value)
    fun setEffects(value: Boolean) = container.settings.setEffects(value)
    fun setClicks(value: Boolean) = container.settings.setClicks(value)

    override fun onCleared() {
        closeGame()
    }

    /** Runs [action] with the song's chart once its tiles are made; otherwise starts making them. */
    private fun withChart(song: Song, action: suspend (Chart) -> Unit) {
        when {
            progress.value.containsKey(song.id) -> show(R.string.message_still_making)
            song.problem != null -> library.analyze(song)
            song.chartVersion == 0 -> {
                library.analyze(song)
                show(R.string.message_still_making)
            }
            else -> viewModelScope.launch {
                val chart = container.loadChart(song.id)
                if (chart == null) {
                    library.analyze(song)
                    show(R.string.message_still_making)
                } else {
                    action(chart)
                }
            }
        }
    }

    private fun startGame(song: Song, chart: Chart, sheet: Sheet, level: Level, demo: Boolean) {
        val current = settings.value ?: return
        closeGame()
        val controller = GameController(
            context = getApplication<Application>(),
            song = song,
            chart = chart,
            sheet = sheet,
            level = level,
            settings = current,
            demo = demo,
            scope = viewModelScope,
            onFinish = { result -> onFinished(song, sheet, result, demo) },
        )
        screenState.value = Screen.Game(controller)
    }

    private fun onFinished(song: Song, sheet: Sheet, result: GameResult, demo: Boolean) {
        if (demo) {
            goHome()
            return
        }
        val newBest = result.score > 0 && library.record(song, sheet, result)
        screenState.value = Screen.Results(song, sheet, result, newBest)
    }

    private fun closeGame() {
        when (val current = screenState.value) {
            is Screen.Game -> current.controller.close()
            is Screen.Studio -> current.controller.close()
            else -> Unit
        }
    }

    private fun show(@StringRes message: Int) {
        messageState.value = message
    }

    private companion object {
        const val TAG = "OpenTiles"
    }
}