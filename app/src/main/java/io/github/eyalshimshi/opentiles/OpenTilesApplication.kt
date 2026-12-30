package io.github.eyalshimshi.opentiles

import android.app.Application
import android.util.Log
import io.github.eyalshimshi.opentiles.analysis.BeatThisModel
import io.github.eyalshimshi.opentiles.analysis.BeatTracking
import io.github.eyalshimshi.opentiles.audio.AudioOutputs
import io.github.eyalshimshi.opentiles.data.AppUpdates
import io.github.eyalshimshi.opentiles.data.LibraryRepository
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.SongLibrary
import io.github.eyalshimshi.opentiles.data.TakesRepository
import io.github.eyalshimshi.opentiles.data.TapExporter
import io.github.eyalshimshi.opentiles.data.openTilesPreferences
import io.github.eyalshimshi.opentiles.play.Haptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The app's long-lived objects, created once (no dependency-injection framework). */
class AppContainer(private val application: Application) {
    /** Work that outlives screens: making tiles, saving the library. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** The sound output in use, for its own timing offset (GitHub #11). */
    val audioOutputs = AudioOutputs(application)
    val settings = SettingsRepository(application.openTilesPreferences(), audioOutputs.output)
    private val repository = LibraryRepository(application.filesDir, scope)
    private val takes = TakesRepository(application.filesDir)

    /** Beat This!, loaded the first time a song is analyzed; null if it can't run here. */
    private val beatModel: BeatTracking? by lazy { loadBeatModel() }

    val library = SongLibrary(
        context = application,
        repository = repository,
        takes = takes,
        scope = scope,
        beatTracker = { beatModel },
        tunings = { settings.currentTunings() },
    )

    /** Tiles go on being made while the app is in the background ([TileService], round 9). */
    val tileWork = TileWork(application, library, settings)

    /** Tap Studio recordings as a file to share, for tuning the tile maker. */
    val exporter = TapExporter(application, repository, takes)

    /** The phone's vibrator, for a tap you can feel on every tile hit; set up the first time it's needed. */
    val haptics by lazy { Haptics(application) }

    /** Open Tiles' own updates from GitHub (D-51): a daily check that can be turned off; nothing is installed by the app. */
    val updates = AppUpdates(application, scope, autoCheck = { settings.autoUpdateCheck() })

    suspend fun loadChart(songId: String) = repository.loadChart(songId)

    private fun loadBeatModel(): BeatTracking? = try {
        val bytes = application.assets.open(BEAT_MODEL_ASSET).use { it.readBytes() }
        // Leave cores for the screen and the game (round 6: analyses made everything stutter).
        val threads = (Runtime.getRuntime().availableProcessors() - SPARE_CORES).coerceIn(1, MAX_THREADS)
        BeatThisModel(bytes, threads).also { Log.i(TAG, "Beat model loaded (${bytes.size / 1024} KB, $threads threads)") }
    } catch (e: Throwable) {
        // A missing model (a build without it) or a phone ONNX Runtime can't run on: use the built-in tracker.
        Log.w(TAG, "No beat model; using the built-in beat tracker", e)
        null
    }

    private companion object {
        const val BEAT_MODEL_ASSET = "beat_this_small0.onnx"
        const val MAX_THREADS = 4
        const val SPARE_CORES = 2
        const val TAG = "OpenTiles"
    }
}

class OpenTilesApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        container = AppContainer(this)
        container.tileWork.start(container.scope)
        container.library.start()
    }
}
