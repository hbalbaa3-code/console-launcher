package dev.console.launcher

import androidx.core.content.edit
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dev.console.launcher.data.AppRepository
import dev.console.launcher.data.IconCache
import dev.console.launcher.data.LayoutStore
import dev.console.launcher.data.PrayerStore
import dev.console.launcher.data.TelemetrySource
import dev.console.launcher.data.WidgetSlot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process-wide singletons. They live as long as the launcher process, so returning
 * home never re-queries apps or re-decodes icons.
 */
class ConsoleApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var icons: IconCache
        private set
    lateinit var apps: AppRepository
        private set
    lateinit var layout: LayoutStore
        private set
    lateinit var telemetry: TelemetrySource
        private set
    lateinit var widget: WidgetSlot
        private set
    lateinit var prayer: PrayerStore
        private set
    lateinit var weather: dev.console.launcher.data.WeatherStore
        private set
    /** Where the weather is for: its own place, separate from prayer times'. */
    lateinit var weatherPlace: dev.console.launcher.data.WeatherPlaceStore
        private set

    /** First-run setup is shown once, and never to installs that already had a layout. */
    var needsOnboarding = false
        private set

    fun finishOnboarding() {
        needsOnboarding = false
        getSharedPreferences("app", MODE_PRIVATE).edit { putBoolean("onboarded", true); remove("onboarding_step") }
    }

    /**
     * The setup step on screen, saved on every move. Making Console the home app can restart
     * the activity (or the whole process), and setup must come back where it was, not at 1.
     */
    var onboardingStep: Int
        get() = getSharedPreferences("app", MODE_PRIVATE).getInt("onboarding_step", 0)
        set(v) = getSharedPreferences("app", MODE_PRIVATE).edit { putInt("onboarding_step", v) }

    /** Setup sent the user to the system "home app" choice and hasn't seen the answer yet. */
    var homeAsked: Boolean
        get() = getSharedPreferences("app", MODE_PRIVATE).getBoolean("home_asked", false)
        set(v) = getSharedPreferences("app", MODE_PRIVATE).edit { putBoolean("home_asked", v) }

    /** The boot sequence plays once per process start (reboot, or after the OS kills us). */
    var bootShown = false

    /** False only between a reboot and the first unlock, when just the athan may run. */
    @Volatile
    var ready = false
        private set

    override fun onCreate() {
        super.onCreate()
        if (!DirectBoot.unlocked(this)) {
            // Started before the first unlock (the athan's boot receiver): the stores can't be
            // read yet. Set everything up the moment the phone is unlocked.
            ContextCompat.registerReceiver(
                this,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        runCatching { unregisterReceiver(this) }
                        ensureReady()
                    }
                },
                IntentFilter(Intent.ACTION_USER_UNLOCKED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            return
        }
        ensureReady()
    }

    /**
     * Builds the process-wide stores. Runs once, at start when the phone is unlocked, else at
     * the first unlock (and defensively from the activity and the athan receiver).
     */
    @Synchronized
    fun ensureReady() {
        if (ready || !DirectBoot.unlocked(this)) return
        dev.console.launcher.i18n.I18n.init(this)
        dev.console.launcher.i18n.Script.init(this)
        CrashLog.install(this)
        Trail.init(this)
        icons = IconCache(this)
        apps = AppRepository(this, appScope, icons)
        layout = LayoutStore(this, appScope)
        telemetry = TelemetrySource(this)
        widget = WidgetSlot(this)
        val appPrefs = getSharedPreferences("app", MODE_PRIVATE)
        if (!appPrefs.getBoolean("onboarded", false)) {
            // A saved layout without setup means an install from before setup existed. But setup
            // itself saves the layout (the LOOK step), so a setup cut short by Android closing
            // Console is told apart by its step, written when setup starts.
            if (layout.hadSavedLayout && !appPrefs.contains("onboarding_step")) {
                appPrefs.edit { putBoolean("onboarded", true) }
            } else {
                needsOnboarding = true
                if (!appPrefs.contains("onboarding_step")) appPrefs.edit { putInt("onboarding_step", 0) }
            }
        }
        val locator = dev.console.launcher.data.Locator(this)
        prayer = PrayerStore(this, locator)
        weather = dev.console.launcher.data.WeatherStore(this)
        weatherPlace = dev.console.launcher.data.WeatherPlaceStore(this, locator, prayer.config.value)
        ready = true
        appScope.launch(kotlinx.coroutines.Dispatchers.Main) { apps.uninstalled.collect { (pkg, serial) -> layout.forgetUsage(pkg, serial) } }
        appScope.launch {
            // The lock layer was removed in 0.1.33; drop its old switch so nothing refers to it.
            runCatching { deleteSharedPreferences("lock") }
            // Keep the copy the athan reads before the first unlock after a reboot, and fold
            // in anything the athan logged while the phone was still locked.
            runCatching { prayer.writeBootCopy() }
            runCatching { dev.console.launcher.athan.AthanLog.mergeLocked(this@ConsoleApp) }
            // Re-arm the next prayer alert (the alarm is lost on force-stop and some updates).
            runCatching { dev.console.launcher.athan.Athan.schedule(this@ConsoleApp, prayer.config.value) }
        }
    }
}
