package dev.darb.widgets.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.athan.Athan
import dev.darb.widgets.core.Lang
import dev.darb.widgets.widget.WeatherJob
import dev.darb.widgets.widget.Widgets
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The app's one screen: today's times and the weather at the top, then the settings, in One
 * UI's manner (large title, rounded groups, the phone's own colours and font). The widgets
 * are the point; this is where they are set up.
 */
class MainActivity : ComponentActivity() {
    private val scope = MainScope()

    /** Bumped on every return to the screen, so permission and battery rows are read again. */
    private val resumed = mutableIntStateOf(0)

    /** Where to open: the prayer widget opens the athan settings. Bumped so the same tap scrolls again. */
    private val section = androidx.compose.runtime.mutableStateOf<Pair<String, Int>?>(null)

    private fun take(intent: Intent?) {
        val s = intent?.getStringExtra(EXTRA_SECTION) ?: return
        section.value = s to ((section.value?.second ?: 0) + 1)
        intent.removeExtra(EXTRA_SECTION)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.context(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as WidgetsApp
        if (savedInstanceState == null) take(intent)
        setContent {
            AppTheme {
                SettingsScreen(app = app, resumed = resumed.intValue, section = section.value, onLanguage = { relaunch() })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed.intValue++
        val app = application as WidgetsApp
        Athan.schedule(this)
        WeatherJob.schedule(this)
        // Opening the app is when the place may follow the phone without "All the time".
        scope.launch {
            runCatching { app.prayer.autoLocate() }
            val c = app.prayer.config.value
            runCatching { app.weather.refresh(c.lat, c.lng) }
            Widgets.updateAll(this@MainActivity)
        }
    }

    private fun relaunch() {
        Athan.ensureChannels(this)
        Widgets.updateAll(this)
        recreate()
    }

    companion object {
        const val EXTRA_SECTION = "section"
        const val SECTION_ATHAN = "athan"
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
