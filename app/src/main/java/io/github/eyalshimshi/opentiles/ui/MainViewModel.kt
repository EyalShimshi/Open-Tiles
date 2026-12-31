package io.github.eyalshimshi.opentiles.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.eyalshimshi.opentiles.analysis.ChartTuning
import io.github.eyalshimshi.opentiles.analysis.LevelTunings
import io.github.eyalshimshi.opentiles.CrashReporter
import io.github.eyalshimshi.opentiles.data.Album
import io.github.eyalshimshi.opentiles.data.AlbumKind
import io.github.eyalshimshi.opentiles.data.AlbumSuggestion
import io.github.eyalshimshi.opentiles.data.AlbumSuggestions
import io.github.eyalshimshi.opentiles.data.AppSettings
import io.github.eyalshimshi.opentiles.data.AppUpdates
import io.github.eyalshimshi.opentiles.data.FoundSong
import io.github.eyalshimshi.opentiles.data.MusicScanner
import io.github.eyalshimshi.opentiles.data.NeonColor
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.TileSpeed
import io.github.eyalshimshi.opentiles.data.UpdateRules
import io.github.eyalshimshi.opentiles.game.BeatClock
import io.github.eyalshimshi.opentiles.game.Chart
import io.github.eyalshimshi.opentiles.game.Difficulty
import io.github.eyalshimshi.opentiles.game.factsOf
import io.github.eyalshimshi.opentiles.game.GameResult
import io.github.eyalshimshi.opentiles.game.Level
import io.github.eyalshimshi.opentiles.game.LevelFacts
import io.github.eyalshimshi.opentiles.game.Modifiers
import io.github.eyalshimshi.opentiles.game.Sheet
import io.github.eyalshimshi.opentiles.game.SheetMaker
import io.github.eyalshimshi.opentiles.game.Take
import io.github.eyalshimshi.opentiles.OpenTilesApplication
import io.github.eyalshimshi.opentiles.play.GameController
import io.github.eyalshimshi.opentiles.play.StudioController
import io.github.eyalshimshi.opentiles.play.Xray
import io.github.eyalshimshi.opentiles.R
import io.github.eyalshimshi.opentiles.ui.board.SlideLook
import io.github.eyalshimshi.opentiles.ui.screens.AlbumEdit
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    /** Tap-along timing calibration; [from] is where Back goes. */
    class Calibration(val from: Screen) : Screen
    class Game(val controller: GameController) : Screen
    /** Tap Studio: the player taps their own sheet of the controller's song. */
    class Studio(val controller: StudioController) : Screen
    class Results(val song: Song, val sheet: Sheet, val result: GameResult, val newBest: Boolean) : Screen
    /** Tile Lab: the tile maker's tuning, tried out on one song. */
    data object Lab : Screen
    /** The music scanner: songs on the phone, to add several at once. */
    data object Scan : Screen
    /** The design gallery (Settings → Design). */
    data object Designs : Screen
}

/** What the music scanner found. */
sealed interface ScanState {
    data object Looking : ScanState
    /** Without the read-audio permission. */
    data object Denied : ScanState
    data class Found(val songs: List<FoundSong>) : ScanState
}

/** One level of Tile Lab's song: how busy it came out. */
data class LevelStats(val tiles: Int, val perSecond: Double, val holds: Int, val doubles: Int, val tileBeats: Double)

/** Tile Lab's song and what its levels look like with the current tuning. */
data class LabState(
    val song: Song? = null,
    /** The song's analysis was kept, so it can be remade in an instant. */
    val canRemake: Boolean = false,
    val stats: Map<Difficulty, LevelStats> = emptyMap(),
    val busy: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as OpenTilesApplication).container
    private val library = container.library

    val settings: StateFlow<AppSettings?> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val songs: StateFlow<List<Song>?> = library.songs
    val progress: StateFlow<Map<String, Int>> = library.progress

    /** The albums (round 11), the built-in ones first. */
    val albums: StateFlow<List<Album>?> = library.albums

    private val albumState = MutableStateFlow(Album.STARTER_ID)

    /** The album shown on Home. */
    val album: StateFlow<String> = albumState.asStateFlow()

    /** Albums to offer from the songs' own tags (round 11). */
    val suggestions: StateFlow<List<AlbumSuggestion>> = combine(library.songs, library.albums, settings) { songs, albums, current ->
        if (songs == null || albums == null) emptyList() else AlbumSuggestions.of(songs, albums, current?.dismissedAlbumTags.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Where songs found in the music scanner, or picked there from the files, go. */
    private var scanAlbum: String = Album.CUSTOM_ID

    private val openSongState = MutableStateFlow<String?>(null)

    /** The song whose panel is open on Home, if any; it stays open through a game, as in Beat Saber. */
    val openSong: StateFlow<String?> = openSongState.asStateFlow()

    fun chooseAlbum(id: String) {
        albumState.value = id
    }

    fun openSong(song: Song) {
        openSongState.value = song.id
    }

    fun closeSong() {
        openSongState.value = null
    }

    /** Saves the album editor's work: a new album (no id yet) or changes to one. */
    fun saveAlbum(edit: AlbumEdit) {
        val album = edit.album
        if (album.id.isEmpty()) {
            albumState.value = library.createAlbum(album.name.orEmpty(), album.color, album.emoji, coverUri = edit.photo)
        } else {
            library.updateAlbum(album, edit.photo, edit.removeCover)
        }
    }

    fun removeAlbum(album: Album) {
        library.removeAlbum(album)
        if (albumState.value == album.id) albumState.value = Album.CUSTOM_ID
    }

    fun moveSong(song: Song, albumId: String) = library.moveSongs(listOf(song.id), albumId)

    /** Makes the album offered (or moves its songs into the one there is). */
    fun acceptSuggestion(suggestion: AlbumSuggestion) {
        val ids = suggestion.songs.map { it.id }
        val existing = suggestion.existing
        albumState.value = if (existing != null) {
            library.moveSongs(ids, existing.id)
            existing.id
        } else {
            val colors = NeonColor.entries
            library.createAlbum(
                name = suggestion.name,
                color = colors[Math.floorMod(suggestion.tag.hashCode(), colors.size)].argb,
                emoji = null,
                coverFromSong = suggestion.songs.firstOrNull { it.hasArtwork }?.id,
                songIds = ids,
                fromTag = suggestion.tag,
            )
        }
    }

    fun dismissSuggestion(suggestion: AlbumSuggestion) = container.settings.dismissAlbumTag(suggestion.tag)

    fun coverFile(album: Album): File? = if (album.hasCover) library.coverFile(album.id) else null

    /** What each level of [song] holds, for its panel; null while its tiles aren't made. */
    suspend fun factsOf(song: Song): Map<Difficulty, LevelFacts>? {
        val chart = container.loadChart(song.id) ?: return null
        return withContext(Dispatchers.Default) { Difficulty.entries.associateWith { factsOf(chart.level(it), chart.beats) } }
    }

    private val screenState = MutableStateFlow<Screen>(Screen.Home)
    val screen: StateFlow<Screen> = screenState.asStateFlow()

    /** Whether Open Tiles is on screen. */
    private val foreground = MutableStateFlow(true)

    init {
        // Analyses wait while Tap Studio or the calibration is on screen, so their timing stays exact,
        // and during games too if the player wants them as smooth as can be (round 9); else, during a
        // game they go on gently (round 10). In the background nothing waits.
        viewModelScope.launch {
            combine(screenState, foreground, settings) { screen, visible, current ->
                val game = visible && screen is Screen.Game
                val quiet = visible && (screen is Screen.Studio || screen is Screen.Calibration || (game && current?.tilesWhilePlaying == false))
                quiet to (game && !quiet)
            }.collect { (quiet, gentle) ->
                library.quiet = quiet
                library.gentle = gentle
            }
        }
    }

    private val crashState = MutableStateFlow(CrashReporter.lastReport(application))
    val crashReport: StateFlow<String?> = crashState.asStateFlow()

    private val messageState = MutableStateFlow<Int?>(null)

    /** A short message (a string resource), shown once. */
    val message: StateFlow<Int?> = messageState.asStateFlow()

    private val shareState = MutableStateFlow<File?>(null)

    /** A file of Tap Studio recordings, ready to share. */
    val shareFile: StateFlow<File?> = shareState.asStateFlow()

    private val scanState = MutableStateFlow<ScanState>(ScanState.Looking)
    val scan: StateFlow<ScanState> = scanState.asStateFlow()

    private val labState = MutableStateFlow(LabState())
    val lab: StateFlow<LabState> = labState.asStateFlow()
    private var labJob: Job? = null

    /** Open Tiles' own updates (D-51): what the last check found. */
    val updates: StateFlow<AppUpdates.State> = container.updates.state

    /** Home's update card: a newer build, unless it was put off ("Later") or automatic checks are off. */
    val updateCard: StateFlow<UpdateRules.Release?> = combine(container.updates.state, settings) { state, current ->
        state.available?.takeIf { UpdateRules.SELF_UPDATE && state.showCard && current?.autoUpdateCheck != false }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Where a Watch demo returns to (Tile Lab, or home). */
    private var demoReturn: Screen = Screen.Home

    /** Song files picked in the app (in the music scanner, round 11): the files stay where they are; they go to the scanner's album. */
    fun addSongs(uris: List<Uri>) {
        val target = scanAlbum
        uris.forEach { library.add(it, target) }
        if (uris.isNotEmpty()) albumState.value = target
        if (uris.size > 1) show(R.string.message_adding_songs)
        if (screenState.value == Screen.Scan) goHome()
    }

    /** Which album the music scanner adds to: the one it was opened from. */
    fun scanInto(album: Album) {
        scanAlbum = if (album.kind == AlbumKind.STARTER) Album.CUSTOM_ID else album.id
    }

    /** Opens the music scanner (the read-audio permission was just granted, or was already). */
    fun openScan() {
        screenState.value = Screen.Scan
        scanState.value = ScanState.Looking
        viewModelScope.launch {
            scanState.value = try {
                ScanState.Found(MusicScanner.find(getApplication<Application>()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                ScanState.Denied
            } catch (e: Exception) {
                Log.w(TAG, "Can't list the music on this phone", e)
                ScanState.Found(emptyList())
            }
        }
    }

    /** The player didn't allow reading the phone's music. */
    fun scanDenied() {
        screenState.value = Screen.Scan
        scanState.value = ScanState.Denied
    }

    /** Adds the songs picked in the music scanner and goes back to the list. */
    fun addFound(songs: List<FoundSong>) {
        goHome()
        addSongs(songs.map { Uri.parse(it.uri) })
    }

    /** A song file shared or opened from another app: kept as a private copy, as access to it is temporary. */
    fun addSharedSong(uri: Uri) {
        goHome()
        library.addShared(uri)
        show(R.string.message_adding_shared)
    }

    fun removeSong(song: Song) {
        if (openSongState.value == song.id) openSongState.value = null
        library.remove(song)
    }

    fun remakeTiles(song: Song) = library.analyze(song)

    fun artworkFile(song: Song) = library.artworkFile(song)

    /** Plays [song] at [difficulty] (the one last chosen by default, which it becomes) with the modifiers chosen. [demo] lets it play itself. */
    fun play(song: Song, difficulty: Difficulty? = null, demo: Boolean = false) {
        demoReturn = if (screenState.value == Screen.Lab) Screen.Lab else Screen.Home
        val level = difficulty ?: settings.value?.difficulty ?: Difficulty.NORMAL
        if (difficulty != null) container.settings.setDifficulty(difficulty)
        withChart(song) { chart ->
            startGame(song, chart, Sheet.Made(level), chart.level(level), demo)
        }
    }

    fun setModifiers(value: Modifiers) = container.settings.setModifiers(value)
    fun setAdvanced(value: Boolean) = container.settings.setAdvanced(value)
    fun setTickVolume(value: Int) = container.settings.setTickVolume(value)
    fun setPauseAtBottom(value: Boolean) = container.settings.setPauseAtBottom(value)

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
        if (sheet is Sheet.Mine) playSheet(latest) else play(latest, (sheet as? Sheet.Made)?.difficulty)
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

    fun openDesigns() {
        screenState.value = Screen.Designs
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

    /** Leaves a game: back to Tile Lab if a demo was started there, else home. */
    fun leaveGame() {
        closeGame()
        screenState.value = demoReturn
        demoReturn = Screen.Home
    }

    /** Opens Tile Lab with the song it had, or the latest played song that is ready. */
    fun openLab() {
        screenState.value = Screen.Lab
        val ready = songs.value.orEmpty().filter { it.problem == null && it.chartVersion > 0 }
        val current = labState.value.song?.let { chosen -> ready.firstOrNull { it.id == chosen.id } }
        chooseLabSong(current ?: ready.maxByOrNull { it.lastPlayedAt } ?: ready.firstOrNull())
    }

    fun chooseLabSong(song: Song?) {
        labState.value = LabState(song = song)
        refreshLab(remake = false)
    }

    /**
     * Keeps [value] as the tuning of the level Tile Lab shows (GitHub #9) and remakes Tile Lab's
     * song with it (after a short pause while sliding).
     */
    fun setTuning(value: ChartTuning) {
        val tunings = container.settings.currentTunings().with(labDifficulty(), value.limited())
        container.settings.setTunings(tunings)
        refreshLab(remake = true, tunings = tunings)
    }

    /** The shown level's tuning back to the defaults. */
    fun resetTuning() = setTuning(ChartTuning())

    /** Every level gets the tuning of the level Tile Lab shows. */
    fun useTuningOnEveryLevel() {
        val tunings = LevelTunings.all(container.settings.currentTunings()[labDifficulty()])
        container.settings.setTunings(tunings)
        refreshLab(remake = true, tunings = tunings)
    }

    /** The level Tile Lab shows and tunes: the one chosen to play. */
    private fun labDifficulty(): Difficulty = settings.value?.difficulty ?: Difficulty.NORMAL

    /** Remakes every song's tiles with the current tunings. */
    fun applyTuningToAll() {
        library.remakeAll(container.settings.currentTunings())
        show(R.string.message_remaking_all)
    }

    /** Tile Lab's song, analyzed again (its sounds weren't kept by an older version). */
    fun analyzeLabSong() {
        labState.value.song?.let(library::analyze)
        show(R.string.message_still_making)
    }

    /** Makes a file of the tuning, to share. */
    fun shareTuning() {
        viewModelScope.launch {
            try {
                shareState.value = container.exporter.exportTuning(container.settings.currentTunings())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Can't write the tuning file", e)
                show(R.string.message_export_failed)
            }
        }
    }

    private fun refreshLab(remake: Boolean, tunings: LevelTunings = container.settings.currentTunings()) {
        val song = labState.value.song ?: return
        labJob?.cancel()
        labJob = viewModelScope.launch {
            if (remake) delay(LAB_PAUSE_MS)
            labState.value = labState.value.copy(busy = true)
            val chart = (if (remake) library.remake(song, tunings) else null) ?: container.loadChart(song.id)
            val canRemake = library.hasSounds(song)
            val stats = chart?.let { made -> Difficulty.entries.associateWith { statsOf(made, it) } }.orEmpty()
            labState.value = LabState(song = song, canRemake = canRemake, stats = stats, busy = false)
        }
    }

    private fun statsOf(chart: Chart, difficulty: Difficulty): LevelStats {
        val level = chart.level(difficulty)
        val seconds = (chart.durationMs / 1000.0).coerceAtLeast(1.0)
        val rows = level.tiles.groupBy { it.beat }
        return LevelStats(
            tiles = level.tiles.size,
            perSecond = level.tiles.size / seconds,
            holds = level.tiles.count { it.isHold },
            doubles = rows.count { it.value.size > 1 },
            tileBeats = level.tileBeats,
        )
    }

    /** The app came back: songs may have been deleted from the phone meanwhile, and a day may have gone by since the update check. */
    fun onAppResumed() {
        foreground.value = true
        library.removeDeleted()
        container.updates.checkIfDue()
        container.tileWork.refresh()
    }

    /** The app went to the background: never let a game or a recording run on unseen. */
    fun onAppPaused() {
        foreground.value = false
        container.tileWork.refresh()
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
    fun setDesign(id: String) = container.settings.setDesign(id)

    fun setSpeed(value: TileSpeed) = container.settings.setSpeed(value)
    fun setOffset(value: Int) = container.settings.setOffset(value)
    fun setEffects(value: Boolean) = container.settings.setEffects(value)
    fun setClicks(value: Boolean) = container.settings.setClicks(value)
    fun setEvenVolume(value: Boolean) = container.settings.setEvenVolume(value)
    fun setVolume(value: Int) = container.settings.setVolume(value)
    fun setXray(value: Boolean) = container.settings.setXray(value)


    fun setFollowTaps(value: Boolean) = container.settings.setFollowTaps(value)

    fun slideTutorialSeen() = container.settings.setSlideTutorialSeen()

    fun dismissNewSong(song: FoundSong) = container.settings.dismissNewSong(song.uri)

    fun setTilesWhilePlaying(value: Boolean) = container.settings.setTilesWhilePlaying(value)

    fun setTilesInBackground(value: Boolean) = container.settings.setTilesInBackground(value)

    fun notificationsAsked() = container.settings.setNotificationsAsked()

    fun setSlideLook(look: SlideLook) = container.settings.setSlideLook(look)
    fun setVibration(value: Boolean) = container.settings.setVibration(value)

    fun setAutoUpdateCheck(value: Boolean) {
        container.settings.setAutoUpdateCheck(value)
        if (value) container.updates.checkIfDue()
    }

    /** Settings → About → Check for updates: asks GitHub now. */
    fun checkForUpdates() = container.updates.checkNow()

    /** Home's update card waits for the next build. */
    fun updateLater() = container.updates.later()

    /** Whether the phone can vibrate: Settings offers Vibrate on hits only then. */
    val canVibrate: Boolean get() = container.haptics.available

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
        // Played again from the pause or failure panel, the new game starts where the old one left the line.
        val learned = (screenState.value as? Screen.Game)?.controller?.learnedLine
        closeGame()
        val saved = settings.value ?: return
        val current = if (learned != null) saved.copy(linePosition = learned) else saved
        val controller = GameController(
            context = getApplication<Application>(),
            song = song,
            chart = chart,
            sheet = sheet,
            level = level,
            settings = current,
            demo = demo,
            // The player's own sheet is played as recorded.
            chosen = if (sheet is Sheet.Made) current.modifiers else Modifiers.NONE,
            haptics = container.haptics,
            scope = viewModelScope,
            onFinish = { result -> onFinished(song, sheet, result, demo) },
        )
        screenState.value = Screen.Game(controller)
        if (demo) {
            // X-ray: what the analysis heard, drawn over the board.
            viewModelScope.launch {
                val sounds = library.sounds(song) ?: return@launch
                controller.xray = withContext(Dispatchers.Default) { controller.xrayOf(sounds) }
            }
        }
    }

    private fun onFinished(song: Song, sheet: Sheet, result: GameResult, demo: Boolean) {
        (screenState.value as? Screen.Game)?.let { keepLine(it.controller) }
        if (demo) {
            leaveGame()
            return
        }
        val newBest = result.score > 0 && library.record(song, sheet, result)
        screenState.value = Screen.Results(song, sheet, result, newBest)
    }

    /** The next game starts with the line where this one left it (round 7). */
    private fun keepLine(controller: GameController) {
        controller.learnedLine?.let { container.settings.setLinePosition(it) }
    }

    private fun closeGame() {
        when (val current = screenState.value) {
            is Screen.Game -> {
                keepLine(current.controller)
                current.controller.close()
            }
            is Screen.Studio -> current.controller.close()
            else -> Unit
        }
    }

    private fun show(@StringRes message: Int) {
        messageState.value = message
    }

    private companion object {
        const val TAG = "OpenTiles"
        /** Tile Lab waits this long after a slider stops before remaking its song. */
        const val LAB_PAUSE_MS = 250L
    }
}