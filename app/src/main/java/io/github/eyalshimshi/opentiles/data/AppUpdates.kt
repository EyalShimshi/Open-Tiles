package io.github.eyalshimshi.opentiles.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.eyalshimshi.opentiles.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Open Tiles' own updates (D-51): at most once a day, as the app comes to the screen, GitHub's list of releases says
 * whether a newer build is out, and Home and Settings → About offer it. *Update* opens the new APK in the browser,
 * which downloads it; Android's installer then installs it only over an app signed with the same key. Open Tiles itself
 * never downloads or installs apps, and doesn't ask for the permission to: an app that does is what Play Protect takes
 * for malware that drops other apps. The request carries nothing about the player or the phone.
 */
class AppUpdates(
    context: Context,
    private val scope: CoroutineScope,
    /** Settings → About → "Check for updates automatically": off, Open Tiles never goes online by itself. */
    private val autoCheck: () -> Boolean,
) {
    data class State(
        /** A newer release, when one is known. */
        val available: UpdateRules.Release? = null,
        /** Asking GitHub now. */
        val checking: Boolean = false,
        /** When GitHub last answered; 0 before the first time. */
        val checkedAt: Long = 0L,
        /** The last check got no answer (offline, or GitHub's limit of 60 an hour). */
        val checkFailed: Boolean = false,
        /** Home's card was put off for this build ("Later"); Settings → About still offers it. */
        val laterBuild: Int = 0,
    ) {
        /** Home shows its card: a newer build that wasn't put off. */
        val showCard: Boolean get() = available != null && available.build != laterBuild
    }

    private val prefs = context.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /** The app's version code: the build number of the release it was installed from. */
    val versionCode: Long = BuildConfig.VERSION_CODE.toLong()

    private val _state = MutableStateFlow(restore())
    val state: StateFlow<State> = _state.asStateFlow()

    private val checkLock = Mutex()

    private fun restore(): State {
        val build = prefs.getInt(KEY_BUILD, 0)
        val release = if (build > versionCode) {
            UpdateRules.Release(
                build = build,
                versionName = prefs.getString(KEY_NAME, null),
                apkUrl = prefs.getString(KEY_URL, null).orEmpty(),
                apkBytes = prefs.getLong(KEY_BYTES, 0L),
                pageUrl = prefs.getString(KEY_PAGE, null).orEmpty(),
            ).takeIf { UpdateRules.isOurDownload(it.apkUrl) && it.apkBytes in 1..UpdateRules.MAX_APK_BYTES }
        } else {
            null
        }
        return State(available = release, checkedAt = prefs.getLong(KEY_CHECKED, 0L), laterBuild = prefs.getInt(KEY_LATER, 0))
    }

    private fun persist(release: UpdateRules.Release?, checkedAt: Long) {
        prefs.edit {
            putLong(KEY_CHECKED, checkedAt)
            remove(KEY_FAILED)
            if (release == null) {
                listOf(KEY_BUILD, KEY_NAME, KEY_URL, KEY_BYTES, KEY_PAGE).forEach { remove(it) }
            } else {
                putInt(KEY_BUILD, release.build)
                putString(KEY_NAME, release.versionName)
                putString(KEY_URL, release.apkUrl)
                putLong(KEY_BYTES, release.apkBytes)
                putString(KEY_PAGE, release.pageUrl)
            }
        }
    }

    /**
     * Asks GitHub when a day went by since its last answer (and an hour since a check that got none), unless automatic
     * checks are off. Called as the app comes to the screen; runs in the app's scope.
     */
    fun checkIfDue() {
        if (UpdateRules.SELF_UPDATE && autoCheck()) scope.launch { check(onlyIfDue = true) }
    }

    /** Asks GitHub now (Settings → About → Check for updates); leaving the page doesn't stop it. */
    fun checkNow() {
        if (UpdateRules.SELF_UPDATE) scope.launch { check(onlyIfDue = false) }
    }

    /** Home's card waits for the next build. */
    fun later() {
        val build = _state.value.available?.build ?: return
        prefs.edit { putInt(KEY_LATER, build) }
        _state.update { it.copy(laterBuild = build) }
    }

    /** Asks GitHub for its newest release, one check at a time; false when it didn't answer (or wasn't due). */
    private suspend fun check(onlyIfDue: Boolean): Boolean = checkLock.withLock {
        val now = System.currentTimeMillis()
        if (onlyIfDue && !UpdateRules.dueForCheck(_state.value.checkedAt, now, prefs.getLong(KEY_FAILED, 0L))) return@withLock false
        _state.update { it.copy(checking = true) }
        try {
            val json = withContext(Dispatchers.IO) { fetch() }
            if (json == null) {
                prefs.edit { putLong(KEY_FAILED, System.currentTimeMillis()) }
                _state.update { it.copy(checkFailed = true) }
                return@withLock false
            }
            val available = withContext(Dispatchers.Default) {
                UpdateRules.newest(json)?.takeIf { UpdateRules.isNewer(it, versionCode) }
            }
            val checkedAt = System.currentTimeMillis()
            persist(available, checkedAt)
            _state.update { it.copy(available = available, checkedAt = checkedAt, checkFailed = false) }
            true
        } finally {
            // Also when the check is cut short: the row never stays on "Checking…".
            _state.update { it.copy(checking = false) }
        }
    }

    /**
     * GitHub's list of releases, or null when it didn't answer. Only the app's name and version go with the request
     * (not Android's default user agent, which names the phone's model).
     */
    private fun fetch(): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(UpdateRules.RELEASES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "OpenTiles/${BuildConfig.VERSION_NAME}")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.i(TAG, "GitHub answered ${connection.responseCode} to the update check")
                return null
            }
            connection.inputStream.use { readAtMost(it, UpdateRules.MAX_RESPONSE_BYTES) }?.toString(Charsets.UTF_8)
        } catch (e: Exception) {
            // Offline, a timeout, or anything else: never a crash, just no answer.
            Log.i(TAG, "No answer to the update check: $e")
            null
        } finally {
            connection?.disconnect()
        }
    }

    /** The whole stream, or null when it's longer than [limit] bytes. */
    private fun readAtMost(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return out.toByteArray()
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
    }

    private companion object {
        const val TAG = "OpenTiles"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 20_000
        const val KEY_CHECKED = "checkedAt"
        const val KEY_FAILED = "failedAt"
        const val KEY_BUILD = "build"
        const val KEY_NAME = "versionName"
        const val KEY_URL = "apkUrl"
        const val KEY_BYTES = "apkBytes"
        const val KEY_PAGE = "pageUrl"
        const val KEY_LATER = "laterBuild"
    }
}
