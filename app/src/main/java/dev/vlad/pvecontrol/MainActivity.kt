package dev.vlad.pvecontrol

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vlad.pvecontrol.data.ThemeMode
import dev.vlad.pvecontrol.ui.PveApp
import dev.vlad.pvecontrol.ui.theme.DarknodeTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as PveApplication
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DarknodeTheme(darkTheme = darkTheme, accent = settings.accent) {
                PveApp(
                    profiles = app.profiles,
                    session = app.session,
                    wol = app.wol,
                    settings = app.settings,
                    shutdowns = app.shutdowns
                )
            }
        }
    }
}
