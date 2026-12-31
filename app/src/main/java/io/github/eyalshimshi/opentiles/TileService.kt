package io.github.eyalshimshi.opentiles

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.eyalshimshi.opentiles.data.SettingsRepository
import io.github.eyalshimshi.opentiles.data.Song
import io.github.eyalshimshi.opentiles.data.SongLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps Open Tiles making tiles while it is in the background (round 9): a foreground service with
 * a quiet notification of the song being made and how far it is, holding a partial wake lock so the
 * work goes on with the screen off. It runs only while tiles are being made, when Settings → *Keep
 * making tiles in the background* is on ([TileWork] starts it), and stops itself once they are done.
 */
class TileService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var watching = false
    @Volatile private var channelMade = false
    private var lockedAt = Long.MIN_VALUE / 2
    private var shownSong: String? = null
    private var shownCount = -1
    private var shownPercent = -1
    private var shownAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val library = (application as OpenTilesApplication).container.library
        // Every start asks for the foreground again, as Android requires of startForegroundService.
        if (!goForeground(notification(library.progress.value, library.songs.value)) || library.progress.value.isEmpty()) {
            stop()
            return START_NOT_STICKY
        }
        if (!running) Log.i(TAG, "Making tiles in the background: ${library.progress.value.size} songs to go")
        running = true
        if (!watching) {
            watching = true
            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
                .apply { setReferenceCounted(false) }
            // Off the main thread, and only when something shows a change (round 10: nothing may take a game's frames).
            scope.launch(Dispatchers.Default) {
                combine(library.progress, library.songs) { progress, songs -> progress to songs }.collect { (progress, songs) ->
                    if (progress.isEmpty()) {
                        withContext(Dispatchers.Main) { stop() }
                        return@collect
                    }
                    val now = SystemClock.elapsedRealtime()
                    // Renewed while songs go on, so a lock is never left behind.
                    if (now - lockedAt >= WAKE_RENEW_MS) {
                        lockedAt = now
                        wakeLock?.acquire(WAKE_MS)
                    }
                    val current = progress.maxByOrNull { it.value }
                    val percent = current?.value ?: 0
                    if (current?.key != shownSong || progress.size != shownCount || percent - shownPercent >= SHOW_STEP || now - shownAt >= SHOW_MS) {
                        shownSong = current?.key
                        shownCount = progress.size
                        shownPercent = percent
                        shownAt = now
                        show(notification(progress, songs))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 and newer end a long background job after some hours: the rest waits for the app's next start. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Android's time limit for background work ended the tile service")
        stop()
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun stop() {
        if (running) Log.i(TAG, "The tile service stopped")
        running = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * Media processing on Android 15 and newer, else data sync (each has its own six hours a day on
     * Android 15+, so one refused falls back to the other). Android's own call, not ServiceCompat's:
     * androidx.core drops types newer than it knows, so media processing reached Android as "none",
     * which it refuses, and from Android 15 the tiles were never made in the background (GitHub #16).
     */
    private fun goForeground(notification: Notification): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return try {
                startForeground(NOTIFICATION_ID, notification)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Can't keep making tiles in the background", e)
                false
            }
        }
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }
        for (type in types) {
            try {
                startForeground(NOTIFICATION_ID, notification, type)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Can't keep making tiles in the background (service type $type)", e)
            }
        }
        return false
    }

    private fun show(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
    }

    /** The song being made now (the others wait their turn), how far it is, and how many more are waiting. */
    private fun notification(progress: Map<String, Int>, songs: List<Song>?): Notification {
        if (!channelMade) {
            channelMade = true
            NotificationManagerCompat.from(this).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(getString(R.string.tiles_channel))
                    .setShowBadge(false)
                    .build(),
            )
        }
        val current = progress.maxByOrNull { it.value }
        val title = songs?.firstOrNull { it.id == current?.key }?.title
        val waiting = progress.size - 1
        val text = when {
            title == null -> getString(R.string.tiles_notification_starting)
            waiting > 0 -> resources.getQuantityString(R.plurals.tiles_notification_more, waiting, title, waiting)
            else -> title
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.tiles_notification_title))
            .setContentText(text)
            .setProgress(100, current?.value ?: 0, current == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            // Shown at once, not after Android's usual 10 seconds (GitHub #16).
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .build()
    }

    companion object {
        /** Whether the service is running now. */
        @Volatile
        var running = false
            private set

        private const val CHANNEL = "tiles"
        private const val NOTIFICATION_ID = 7
        private const val WAKE_LOCK_TAG = "OpenTiles:tiles"
        /** The wake lock lasts at most this long after it was last renewed, at most every [WAKE_RENEW_MS] (a song takes up to a few minutes). */
        private const val WAKE_MS = 10 * 60 * 1000L
        private const val WAKE_RENEW_MS = 60 * 1000L
        /** The notification shows a new percent every [SHOW_STEP] points, or after [SHOW_MS]. */
        private const val SHOW_STEP = 5
        private const val SHOW_MS = 5000L
        private const val TAG = "OpenTiles"
    }
}

/**
 * Starts [TileService] whenever tiles are being made and the player wants them made in the
 * background too; stops it when they turn that off. Android lets an app start it only while it is
 * on screen: a start refused in the background is tried again when the app comes back ([refresh]).
 */
class TileWork(private val context: Context, private val library: SongLibrary, private val settings: SettingsRepository) {

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                library.progress.map { it.isNotEmpty() }.distinctUntilChanged(),
                settings.settings.map { it.tilesInBackground }.distinctUntilChanged(),
            ) { making, wanted -> making to wanted }.collect { (making, wanted) ->
                when {
                    making && wanted -> startService()
                    !wanted && TileService.running -> context.stopService(Intent(context, TileService::class.java))
                }
            }
        }
    }

    /**
     * The app is on screen again, or leaving it (still allowed to start the service then): starts
     * the service if it should be running but isn't (GitHub #16).
     */
    fun refresh() {
        if (!TileService.running && library.progress.value.isNotEmpty() && settings.tilesInBackground()) startService()
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, TileService::class.java))
        } catch (e: Exception) {
            // In the background (Android 12 and newer); tried again on the app's return.
            Log.w("OpenTiles", "Not starting the tile service now", e)
        }
    }
}
