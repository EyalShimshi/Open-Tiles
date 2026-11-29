package io.github.eyalshimshi.opentiles

import android.app.Application
import io.github.eyalshimshi.opentiles.data.LibraryRepository
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.SongLibrary
import io.github.eyalshimshi.opentiles.data.openTilesPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The app's long-lived objects, created once (no dependency-injection framework). */
class AppContainer(application: Application) {
    /** Work that outlives screens: making tiles, saving the library. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(application.openTilesPreferences())
    private val repository = LibraryRepository(application.filesDir, scope)
    val library = SongLibrary(application, repository, scope)

    suspend fun loadChart(songId: String) = repository.loadChart(songId)
}

class OpenTilesApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        container = AppContainer(this)
        container.library.start()
    }
}
