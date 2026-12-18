package dev.console.launcher

import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.console.launcher.ui.ActivityActions
import dev.console.launcher.ui.HomeScreen
import dev.console.launcher.ui.LauncherViewModel
import dev.console.launcher.ui.LocalActions
import dev.console.launcher.ui.theme.ConsoleTheme

class MainActivity : ComponentActivity(), ActivityActions {

    private val vm: LauncherViewModel by viewModels()
    private val slot get() = (application as ConsoleApp).widget

    /** Widget id between allocation and the end of bind/configure. */
    private var pendingWidget = -1
    private var orphansChecked = false

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!vm.isDefaultHome()) {
            // Dialog declined, or the system auto-declined after repeated asks: go to the settings page.
            openDefaultAppsSettings()
        } else {
            vm.showFlash(dev.console.launcher.i18n.tr(R.string.console_is_now_the_home_app))
        }
    }

    private val bindRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingWidget
        if (result.resultCode == RESULT_OK && id > 0) configureOrCommit(id) else cancelWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The process may have started before the first unlock (for the athan); set up now.
        (application as ConsoleApp).ensureReady()
        super.onCreate(savedInstanceState)
        lastLocale = resources.configuration.locales[0]
        // Window colour and system-bar icons for the chosen look, before the first frame.
        // The INK page used to be PAPER all day; it now turns over at Maghrib. Move a saved
        // PAPER choice to the day/night page once (NIGHT and TELEMETRY are left alone).
        val app = getSharedPreferences("app", MODE_PRIVATE)
        if (!app.getBoolean("inkAutoMigrated", false)) {
            app.edit().putBoolean("inkAutoMigrated", true).apply()
            if (vm.layout.value.look == dev.console.launcher.ui.theme.Look.PAPER.key) vm.setLook(dev.console.launcher.ui.theme.Look.INK_AUTO)
        }
        applyLook(drawnLook(vm.layout.value.look, vm.prayer.value))
        pendingWidget = savedInstanceState?.getInt(STATE_PENDING_WIDGET, -1) ?: -1
        val icons = (application as dev.console.launcher.ConsoleApp).icons
        // Set before the first frame (outside composition), then follow the setting.
        dev.console.launcher.ui.IconLook.apply(vm.layout.value, icons)
        dev.console.launcher.ui.UiPrefs.apply(vm.layout.value)
        setContent {
            val layout by vm.layout.collectAsStateWithLifecycle()
            val prayerCfg by vm.prayer.collectAsStateWithLifecycle()
            // INK day/night: the look drawn now, re-checked at the next sunrise/Maghrib (and on
            // every return to home, since the activity restarts this effect).
            var look by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(drawnLook(layout.look, prayerCfg)) }
            androidx.lifecycle.compose.LifecycleResumeEffect(layout.look, prayerCfg) {
                val job = lifecycleScope.launch {
                    while (true) {
                        look = drawnLook(layout.look, prayerCfg)
                        if (layout.look != dev.console.launcher.ui.theme.Look.INK_AUTO) break
                        val wait = java.time.Duration.between(java.time.LocalDateTime.now(), nextTurn(prayerCfg)).toMillis()
                        kotlinx.coroutines.delay(wait.coerceIn(30_000L, 3_600_000L))
                    }
                }
                onPauseOrDispose { job.cancel() }
            }
            // TELEMETRY dims from Isha to Fajr, re-checked at the next of the two.
            var nightDim by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(ishaNight(prayerCfg)) }
            androidx.lifecycle.compose.LifecycleResumeEffect(prayerCfg) {
                val job = lifecycleScope.launch {
                    while (true) {
                        nightDim = ishaNight(prayerCfg)
                        val wait = java.time.Duration.between(java.time.LocalDateTime.now(), nextIshaTurn(prayerCfg)).toMillis()
                        kotlinx.coroutines.delay(wait.coerceIn(30_000L, 3_600_000L))
                    }
                }
                onPauseOrDispose { job.cancel() }
            }
            androidx.compose.runtime.LaunchedEffect(layout.iconMode, layout.inkIconMode, layout.look) {
                dev.console.launcher.ui.IconLook.apply(layout, icons)
            }
            androidx.compose.runtime.LaunchedEffect(look) { applyLook(look) }
            androidx.compose.runtime.LaunchedEffect(layout.clock24h, layout.haptics) {
                dev.console.launcher.ui.UiPrefs.apply(layout)
            }
            ConsoleTheme(textScale = layout.textScale, accent = layout.accent, look = look, nightDim = dev.console.launcher.ui.theme.Palette.forceNight ?: (layout.nightDim && nightDim)) {
                CompositionLocalProvider(LocalActions provides this) {
                    // Phones keep their full width. A tablet or an unfolded phone (where
                    // Android 16 ignores the portrait lock) gets a phone-wide column in the
                    // middle instead of rows stretched across the whole screen.
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().background(dev.console.launcher.ui.theme.Palette.Canvas),
                        contentAlignment = androidx.compose.ui.Alignment.TopCenter,
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxHeight().widthIn(max = MAX_CONTENT_WIDTH).fillMaxWidth(),
                        ) { HomeScreen(vm) }
                    }
                }
            }
        }
    }

    private fun sunTimes(cfg: dev.console.launcher.data.PrayerConfig, date: java.time.LocalDate) =
        dev.console.launcher.data.PrayerCalc.day(date, cfg.lat, cfg.lng, cfg.params).let { it.sunrise to it.times.getValue(dev.console.launcher.data.Prayer.MAGHRIB) }

    private fun fajrIsha(cfg: dev.console.launcher.data.PrayerConfig, date: java.time.LocalDate) =
        dev.console.launcher.data.PrayerCalc.day(date, cfg.lat, cfg.lng, cfg.params).times.let {
            it.getValue(dev.console.launcher.data.Prayer.FAJR) to it.getValue(dev.console.launcher.data.Prayer.ISHA)
        }

    /** True from Isha until Fajr, when TELEMETRY dims. */
    private fun ishaNight(cfg: dev.console.launcher.data.PrayerConfig): Boolean = runCatching {
        val now = java.time.LocalDateTime.now()
        val (fajr, isha) = fajrIsha(cfg, now.toLocalDate())
        now.isBefore(fajr) || !now.isBefore(isha)
    }.getOrElse { java.time.LocalTime.now().let { it.hour >= 20 || it.hour < 5 } }

    private fun nextIshaTurn(cfg: dev.console.launcher.data.PrayerConfig): java.time.LocalDateTime = runCatching {
        val now = java.time.LocalDateTime.now()
        val (fajr, isha) = fajrIsha(cfg, now.toLocalDate())
        when {
            now.isBefore(fajr) -> fajr
            now.isBefore(isha) -> isha
            else -> fajrIsha(cfg, now.toLocalDate().plusDays(1)).first
        }
    }.getOrElse { java.time.LocalDateTime.now().plusMinutes(15) }

    /** The look to draw right now ("ink" → paper or night by the sun at the prayer location). */
    private fun drawnLook(key: String, cfg: dev.console.launcher.data.PrayerConfig): String {
        if (key != dev.console.launcher.ui.theme.Look.INK_AUTO) return key
        val night = runCatching {
            val (rise, set) = sunTimes(cfg, java.time.LocalDate.now())
            dev.console.launcher.ui.theme.Look.isNight(java.time.LocalDateTime.now(), rise, set)
        }.getOrElse { java.time.LocalTime.now().let { it.hour >= 18 || it.hour < 6 } }
        return dev.console.launcher.ui.theme.Look.resolve(key, night)
    }

    private fun nextTurn(cfg: dev.console.launcher.data.PrayerConfig): java.time.LocalDateTime = runCatching {
        val today = java.time.LocalDate.now()
        val (rise, set) = sunTimes(cfg, today)
        dev.console.launcher.ui.theme.Look.nextTurn(java.time.LocalDateTime.now(), rise, set, sunTimes(cfg, today.plusDays(1)).first)
    }.getOrElse { java.time.LocalDateTime.now().plusMinutes(15) }

    /** INK · PAPER is a light page with dark status/navigation icons; the other looks are black. */
    private fun applyLook(look: String) {
        val paper = look == dev.console.launcher.ui.theme.Look.PAPER.key
        val style = if (paper) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (paper) 0xFFF3F1EA.toInt() else Color.BLACK))
    }

    /**
     * The activity handles locale changes itself (configChanges), so nothing is recreated: a
     * new phone language has to reach "auto" and the app names (which are localised) by hand.
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        val before = lastLocale
        super.onConfigurationChanged(newConfig)
        val now = newConfig.locales[0]
        if (now != null && now != lastLocale) {
            lastLocale = now
            dev.console.launcher.i18n.I18n.refresh()
            (application as ConsoleApp).apps.requestRefresh()
            Trail.log("locale ${before?.toLanguageTag()} -> ${now.toLanguageTag()}")
        }
    }

    private var lastLocale: java.util.Locale? = null

    override fun onStart() {
        Trail.log("home shown")
        super.onStart()
        runCatching { slot.host.startListening() }
        // Re-arm the next prayer alert every time home comes back: covers a revoked/regranted
        // exact-alarm permission and OEM battery managers dropping alarms. One alarm, cheap.
        // Off the main thread: it reads the athan log's preferences.
        val ctx = applicationContext
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { dev.console.launcher.athan.Athan.schedule(ctx) }
        }
        // Widget ids left behind by an add that never finished (process killed mid-setup).
        if (!orphansChecked && pendingWidget <= 0) {
            orphansChecked = true
            runCatching { slot.releaseOrphans() }
        }
        vm.onEnterHome()
    }

    /** Whatever took us off screen, come back to the dock, not a half-typed search. */
    override fun onStop() {
        Trail.log("home hidden")
        super.onStop()
        runCatching { slot.host.stopListening() }
        if (!isChangingConfigurations) vm.onLeftHome()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PENDING_WIDGET, pendingWidget)
    }

    /** singleTask: pressing Home while we're already in front lands here, not in onCreate. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            vm.onHomeIntent()
        }
    }

    // ---- Default home -----------------------------------------------------------------

    override fun requestDefaultHome() {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            try {
                roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            } catch (_: Exception) {
            }
        }
        openDefaultAppsSettings()
    }

    private fun openDefaultAppsSettings() {
        vm.showFlash(dev.console.launcher.i18n.tr(R.string.pick_console_under_home_app), holdMs = 6_000)
        val attempts = listOf(
            Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            Settings.ACTION_HOME_SETTINGS,
            Settings.ACTION_SETTINGS,
        )
        for (action in attempts) {
            try {
                startActivity(Intent(action))
                return
            } catch (_: Exception) {
            }
        }
    }

    // ---- Widgets ----------------------------------------------------------------------

    override fun addWidget(info: AppWidgetProviderInfo) {
        val id = slot.allocate()
        pendingWidget = id
        if (slot.bindIfAllowed(id, info)) {
            configureOrCommit(id)
        } else {
            // System "Allow Console to create widgets?" dialog.
            bindRequest.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, slot.profileOf(info))
            )
        }
    }

    private fun configureOrCommit(id: Int) {
        val info = slot.info(id) ?: return cancelWidget(failed = true)
        if (slot.needsConfigure(info)) {
            try {
                slot.host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE, null)
                return
            } catch (_: Exception) {
                // No usable setup screen; show the widget with its defaults.
            }
        }
        finishWidget(id)
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CONFIGURE) {
            val id = pendingWidget
            if (resultCode == RESULT_OK && id > 0) finishWidget(id) else cancelWidget()
        }
    }

    private fun finishWidget(id: Int) {
        slot.commit(id)
        pendingWidget = -1
        vm.closeWidgetPicker()
        vm.closeSettings()
        vm.showFlash(dev.console.launcher.i18n.tr(R.string.widget_online))
    }

    /** [failed]: the widget couldn't be set up. Otherwise the user backed out on purpose. */
    private fun cancelWidget(failed: Boolean = false) {
        if (pendingWidget > 0) slot.discard(pendingWidget)
        pendingWidget = -1
        if (failed) vm.showFlash(dev.console.launcher.i18n.tr(R.string.widget_not_added), alert = true) else vm.showFlash(dev.console.launcher.i18n.tr(R.string.widget_cancelled))
    }

    private companion object {
        const val REQ_CONFIGURE = 4242
        const val STATE_PENDING_WIDGET = "pending_widget"

        /** Widest the launcher draws: wider than any phone, so phones are untouched. */
        val MAX_CONTENT_WIDTH = 600.dp
    }
}
