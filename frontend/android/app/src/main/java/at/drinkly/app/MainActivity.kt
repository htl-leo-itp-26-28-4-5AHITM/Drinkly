package at.drinkly.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import at.drinkly.app.data.Appearance
import at.drinkly.app.ui.DrinklyApp
import at.drinkly.app.ui.DrinklyViewModel
import at.drinkly.app.ui.theme.DrinklyTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DrinklyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val appearance by viewModel.appearance.collectAsStateWithLifecycle()
            val dark = when (appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            // Status and navigation bar icons follow the app's mode, not the system's
            // (the navigation bar scrims are the defaults of enableEdgeToEdge)
            LaunchedEffect(dark) {
                if (dark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.argb(0x80, 0x1B, 0x1B, 0x1B)),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(
                            Color.argb(0xE6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1B, 0x1B, 0x1B),
                        ),
                    )
                }
            }
            DrinklyTheme(dark) {
                DrinklyApp(viewModel)
            }
        }
        if (savedInstanceState == null) handleSignInCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSignInCallback(intent)
    }

    /** The browser sign-in with Google, Discord or Facebook comes back as drinkly://auth?code=... */
    private fun handleSignInCallback(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "drinkly" && uri.host == "auth") viewModel.finishSso(uri)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}
