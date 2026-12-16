package io.github.eyalshimshi.opentiles

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.OpenTilesApp
import io.github.eyalshimshi.opentiles.ui.components.DesignBackdrop
import io.github.eyalshimshi.opentiles.ui.theme.LocalDesign
import io.github.eyalshimshi.opentiles.ui.theme.OpenTilesTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Android 13 and newer: may the background tile making show its progress? (Without it, the work goes on unseen.) */
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light system-bar icons over the dark launch screen, until the design says otherwise.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // The volume buttons set the media volume anywhere in the app, also when nothing plays (as in YouTube).
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (savedInstanceState == null) addSharedSong(intent)
        setContent {
            // The first time one of the player's own songs gets its tiles, asks once whether they may
            // show in a notification. Watched outside the composition: progress changes often, and
            // reading it here would redraw the whole app each time (round 10).
            LaunchedEffect(Unit) {
                combine(viewModel.progress, viewModel.songs, viewModel.settings) { making, songs, settings ->
                    settings != null && settings.tilesInBackground && !settings.notificationsAsked &&
                        making.keys.any { id -> songs.orEmpty().any { it.id == id && !it.builtIn } }
                }.distinctUntilChanged().collect { if (it) askForNotifications() }
            }
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val current = settings
            if (current != null) {
                OpenTilesTheme(current) {
                    // Light designs get dark system-bar icons, dark ones light icons.
                    val dark = LocalDesign.current.palette.dark
                    LaunchedEffect(dark) {
                        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    }
                    Box(Modifier.fillMaxSize()) {
                        DesignBackdrop(Modifier.matchParentSize())
                        OpenTilesApp(viewModel, current)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        addSharedSong(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onPause() {
        // A game never plays on while the app isn't in front.
        viewModel.onAppPaused()
        super.onPause()
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        viewModel.notificationsAsked()
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** A song shared to Open Tiles, or opened with it from a file manager or music app. */
    private fun addSharedSong(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) viewModel.addSharedSong(uri)
    }
}
