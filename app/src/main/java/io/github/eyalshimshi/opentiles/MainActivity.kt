package io.github.eyalshimshi.opentiles

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.opentiles.ui.MainViewModel
import io.github.eyalshimshi.opentiles.ui.OpenTilesApp
import io.github.eyalshimshi.opentiles.ui.theme.OpenTilesTheme
import io.github.eyalshimshi.opentiles.ui.theme.isDarkTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val current = settings
            if (current != null) {
                OpenTilesTheme(current) {
                    val dark = isDarkTheme(current)
                    DisposableEffect(dark) {
                        val transparent = android.graphics.Color.TRANSPARENT
                        val style = if (dark) {
                            SystemBarStyle.dark(transparent)
                        } else {
                            SystemBarStyle.light(transparent, transparent)
                        }
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                        onDispose { }
                    }
                    Surface(color = MaterialTheme.colorScheme.background) {
                        OpenTilesApp(viewModel, current)
                    }
                }
            }
        }
    }

    override fun onPause() {
        // A game never plays on while the app isn't in front.
        viewModel.onAppPaused()
        super.onPause()
    }
}
