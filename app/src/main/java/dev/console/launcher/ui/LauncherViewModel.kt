package dev.console.launcher.ui

import dev.console.launcher.data.safeBoolean
import android.app.Application
import android.app.role.RoleManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.console.launcher.ConsoleApp
import dev.console.launcher.data.AppEntry
import dev.console.launcher.data.AppIndex
import dev.console.launcher.data.BackupFile
import dev.console.launcher.data.BatteryReading
import dev.console.launcher.data.Command
import dev.console.launcher.data.Commands
import dev.console.launcher.data.IconCache
import dev.console.launcher.data.LayoutState
import dev.console.launcher.data.StorageReading
import dev.console.launcher.data.MAX_TABS
import dev.console.launcher.data.Tab
import dev.console.launcher.data.NetReading
import dev.console.launcher.data.PinResult
import dev.console.launcher.data.PrayerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.console.launcher.i18n.tr

@Immutable
data class PickTarget(val tabId: String, val slot: Int)

/** Which tab dialog is open: rename an existing tab, or name a new one. */
@Immutable
data class TabEdit(val tabId: String?, val initial: String)

/**
 * A status message in the console bar. [alert] marks a problem (shown as a ▲ tag), anything
 * else is done (shown with ✓). [undo], when set, puts [UNDO] in the bar while it shows.
 */
@Immutable
data class Flash(
    val text: String,
    val alert: Boolean,
    val id: Long = System.nanoTime(),
    val undo: (() -> Unit)? = null,
    /** Neither done nor failed: a state the bar is in (moving a tile, locating). */
    val neutral: Boolean = false,
)

/** Things only the Activity can do (system dialogs with results). */
interface ActivityActions {
    fun requestDefaultHome()
    fun addWidget(info: AppWidgetProviderInfo)
}

val LocalActions = staticCompositionLocalOf<ActivityActions> { error("ActivityActions missing") }

/** What icon composables need: a synchronous cache peek and an off-thread load. */
interface IconSource {
    fun peek(app: AppEntry): IconCache.Icon?
    suspend fun load(app: AppEntry): IconCache.Icon?
}

class LauncherViewModel(application: Application) : AndroidViewModel(application), IconSource {
    private val console = application as ConsoleApp
    private val repo = console.apps
    private val store = console.layout
    val icons: IconCache = console.icons

    val index: StateFlow<AppIndex> = repo.index
    val loaded: StateFlow<Boolean> = repo.loaded
    val layout: StateFlow<LayoutState> = store.state

    val battery: StateFlow<BatteryReading?> =
        console.telemetry.battery().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val network: StateFlow<NetReading?> =
        console.telemetry.network().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val storage: StateFlow<StorageReading?> =
        // Stops the instant home is hidden, so every return reads fresh numbers.
        console.telemetry.storage().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    var drawerOpen by mutableStateOf(false)
        private set

    // ---- ATMOS ----------------------------------------------------------------------------

    val weather: StateFlow<dev.console.launcher.data.WeatherState> = console.weather.state

    /** [SYS] groups left open, kept while the process lives. */
    var sysGroups: Set<String>? = null

    /** Which home panel is opened over the others: "weather", "scratch" or null. */
    var expanded by mutableStateOf<String?>(null)
        private set

    fun expand(panel: String?) {
        dev.console.launcher.Trail.log("panel: " + (panel ?: "closed"))
        expanded = if (expanded == panel) null else panel
    }

    private val weatherOn get() = "weather" !in layout.value.hidden

    /** Weather + AUTO location ([AtmosCoordinator]). */
    private val atmos = AtmosCoordinator(console.weather, console.weatherPlace, console.prayer, viewModelScope, { weatherOn }) { text, alert, hold ->
        showFlash(text, alert = alert, holdMs = hold)
    }

    /** While home is in view (see [AtmosCoordinator.loop]). */
    suspend fun weatherLoop() = atmos.loop()

    /** [UPDATE]: fetch now, whatever the age. */
    fun refreshWeather() = atmos.refreshNow()

    var query by mutableStateOf("")
        private set
    var pickTarget by mutableStateOf<PickTarget?>(null)
        private set
    var moveFrom by mutableStateOf<Int?>(null)
        private set
    var settingsOpen by mutableStateOf(false)
        private set
    var widgetPickerOpen by mutableStateOf(false)
        private set
    var qiblaOpen by mutableStateOf(false)
        private set
    var tabEdit by mutableStateOf<TabEdit?>(null)
        private set
    /** Which place the coordinate prompt sets: "prayer" or "weather"; null = closed. */
    var coordPrompt by mutableStateOf<String?>(null)
        private set
    var onboarding by mutableStateOf(console.needsOnboarding)
        private set
    var flash by mutableStateOf<Flash?>(null)
        private set

    val prayer: StateFlow<PrayerConfig> = console.prayer.config

    /** Where the weather is for (its own place; see [dev.console.launcher.data.WeatherPlaceStore]). */
    val weatherPlace: StateFlow<dev.console.launcher.data.WeatherPlace> = console.weatherPlace.config

    /** True until the cold-start boot sequence has played. */
    var bootPending by mutableStateOf(false)
        private set

    /** Incremented each time home comes into view; drives the entrance animation. */
    var entries by mutableIntStateOf(0)
        private set

    init {
        if (!console.bootShown) {
            console.bootShown = true
            // Not over first-run setup: the readout would cover the welcome screen and eat
            // the first tap on BEGIN (found by the CI robot).
            bootPending = layout.value.motion && !console.needsOnboarding && !systemAnimationsOff(getApplication())
        }
    }

    fun finishBoot() {
        bootPending = false
        entries++
    }

    fun onEnterHome() {
        if (!bootPending) entries++
    }

    /** Incremented on Home press; the UI uses it to drop focus and reset scroll. */
    var homeResets by mutableIntStateOf(0)
        private set

    private var flashJob: Job? = null

    // ---- Navigation -------------------------------------------------------------------

    fun openDrawer(pick: PickTarget? = null) {
        dev.console.launcher.Trail.log(if (pick != null) "drawer opened to pick an app" else "search opened")
        moveFrom = null
        expanded = null
        pickTarget = pick
        query = ""
        drawerOpen = true
    }

    fun closeDrawer() {
        dev.console.launcher.Trail.log("search closed")
        drawerOpen = false
        pickTarget = null
        query = ""
    }

    fun updateQuery(q: String) {
        query = q
    }

    /**
     * Calls [number] straight away when [direct] (CALL_PHONE granted), otherwise opens the
     * dialer with it filled in. Emergency numbers always go through the dialer (Android rule).
     */
    fun placeCall(number: String, direct: Boolean): Boolean {
        // Not written to the trail: SEND REPORT would then carry when you made calls.
        val ctx = getApplication<Application>()
        val n = dev.console.launcher.data.Calls.dialable(number)
        if (n.isEmpty()) return false
        val uri = Uri.fromParts("tel", n, null)
        val ok = (direct && runCatching {
            ctx.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess) || runCatching {
            ctx.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) closeDrawerSoon() else showFlash(tr("NO PHONE APP"), alert = true)
        return ok
    }

    /** After handing off to another screen: close once the transition has covered us. */
    fun closeDrawerSoon() {
        viewModelScope.launch {
            delay(400)
            closeDrawer()
        }
    }

    fun openSettings() {
        dev.console.launcher.Trail.log("settings opened")
        closeDrawer()
        expanded = null
        settingsOpen = true
    }

    /** [SYS] opened at one row: its group open, the row scrolled to and lit ([SettingsJump]). */
    fun openSettingsAt(group: String, row: String) {
        sysGroups = setOf(group)
        SettingsJump.target = row
        openSettings()
    }

    fun closeSettings() {
        dev.console.launcher.Trail.log("settings closed")
        settingsOpen = false
    }

    fun openWidgetPicker() {
        closeDrawer()
        widgetPickerOpen = true
    }

    fun closeWidgetPicker() {
        widgetPickerOpen = false
    }

    /** The qibla compass: a full screen over home, opened from search. */
    fun openQibla() {
        dev.console.launcher.Trail.log("qibla opened")
        closeDrawer()
        qiblaOpen = true
    }

    fun closeQibla() {
        qiblaOpen = false
    }

    /** Back never leaves the launcher; it only unwinds overlays. */
    fun onBack() {
        when {
            coordPrompt != null -> coordPrompt = null
            expanded != null -> expanded = null
            tabEdit != null -> tabEdit = null
            widgetPickerOpen -> widgetPickerOpen = false
            qiblaOpen -> qiblaOpen = false
            settingsOpen -> settingsOpen = false
            drawerOpen -> closeDrawer()
            moveFrom != null -> moveFrom = null
        }
    }

    /** Left the screen (app launched, recents, file picker): drop transient state only. */
    fun onLeftHome() {
        closeDrawer()
        moveFrom = null
        expanded = null
    }

    fun onHomeIntent() {
        dev.console.launcher.Trail.log("home button")
        closeDrawer()
        expanded = null
        settingsOpen = false
        widgetPickerOpen = false
        qiblaOpen = false
        moveFrom = null
        homeResets++
    }

    // ---- Dock -------------------------------------------------------------------------

    fun selectTab(id: String) {
        moveFrom = null
        store.setActive(id)
    }

    /** Swipe across the dock: next/previous tab, wrapping. */
    fun stepTab(step: Int) {
        val s = layout.value
        val i = s.tabs.indexOfFirst { it.id == s.activeId }
        selectTab(s.tabs[(i + step + s.tabs.size) % s.tabs.size].id)
    }

    fun dockFor(state: LayoutState, index: AppIndex): List<AppEntry?> =
        state.active.slots.map { index.resolve(it) }

    // ---- Tab editing ------------------------------------------------------------------

    fun beginNewTab() {
        if (layout.value.tabs.size >= MAX_TABS) {
            showFlash(tr("TAB LIMIT ({0})", MAX_TABS), alert = true)
            return
        }
        tabEdit = TabEdit(null, "")
    }

    fun beginRename(tab: Tab) {
        tabEdit = TabEdit(tab.id, tab.name)
    }

    fun cancelTabEdit() {
        tabEdit = null
    }

    fun commitTabEdit(name: String) {
        val e = tabEdit ?: return
        tabEdit = null
        if (e.tabId == null) {
            if (store.addTab(name) != null) showFlash(tr("TAB ADDED · {0}", name.trim().uppercase()))
        } else {
            store.renameTab(e.tabId, name)
        }
    }

    fun deleteTab(tab: Tab) {
        val index = layout.value.tabs.indexOfFirst { it.id == tab.id }
        val kept = layout.value.tab(tab.id) ?: tab
        if (store.deleteTab(tab.id)) {
            showFlash(tr("DELETED THE {0} TAB", tab.name), undo = {
                store.restoreTab(kept, index)
                showFlash(tr("{0} IS BACK", kept.name))
            })
        } else {
            showFlash(tr("THE LAST TAB CAN'T BE DELETED"), alert = true)
        }
    }

    fun moveTab(tab: Tab, delta: Int) = store.moveTab(tab.id, delta)

    fun setRows(tab: Tab, rows: Int) {
        dev.console.launcher.Trail.log("dock rows → $rows")
        if (rows < tab.rows && tab.slots.drop(rows * dev.console.launcher.data.DOCK_COLS).any { it != null }) {
            showFlash(tr("LAST ROW CLEARED · APPS UNPINNED"))
        }
        store.setRows(tab.id, rows)
    }

    fun startMove(slot: Int) {
        dev.console.launcher.Trail.log("move started (slot ${slot + 1})")
        moveFrom = slot
        showFlash(tr("MOVING {0} · TAP A SLOT", slotNo(slot)), alert = false, holdMs = 60_000, neutral = true)
    }

    fun completeMove(target: Int) {
        dev.console.launcher.Trail.log("move completed (slot ${target + 1})")
        val from = moveFrom ?: return
        moveFrom = null
        flash = null
        if (from != target) store.swap(layout.value.activeId, from, target)
    }

    fun cancelMove() {
        moveFrom = null
        flash = null
    }

    fun assignPicked(app: AppEntry) {
        dev.console.launcher.Trail.log("app assigned to a slot")
        val target = pickTarget ?: return
        store.assign(target.tabId, target.slot, app.key)
        closeDrawer()
        showFlash(tabName(target.tabId) + "/" + slotNo(target.slot) + " ← " + app.label.uppercase())
    }

    /** Returns true when the app was pinned. */
    fun pin(tab: Tab, app: AppEntry): Boolean = when (store.pinToFirstFree(tab.id, app.key)) {
        PinResult.Pinned -> { showFlash(tr("PINNED → {0}", tab.name)); true }
        PinResult.AlreadyPinned -> { showFlash(tr("ALREADY IN {0}", tab.name)); false }
        PinResult.Full -> { showFlash(tr("{0} FULL — ADD A ROW", tab.name), alert = true); false }
    }

    fun unpin(tab: Tab, app: AppEntry) {
        val slot = layout.value.tab(tab.id)?.slots?.indexOf(app.key) ?: -1
        store.unpin(tab.id, app.key)
        showFlash(tr("REMOVED FROM {0}", tab.name), undo = {
            if (slot >= 0 && layout.value.tab(tab.id)?.slots?.getOrNull(slot) == null) store.assign(tab.id, slot, app.key)
            else store.pinToFirstFree(tab.id, app.key)
            showFlash(tr("BACK IN {0}", tab.name))
        })
    }

    /** RENAME LABEL: a short name for [app] on the dock; blank goes back to its own name. */
    fun setLabel(app: AppEntry, label: String) {
        store.setLabel(app.key, label)
        labelEdit = null
    }

    /** The app whose dock label is being renamed, or null. */
    var labelEdit by mutableStateOf<AppEntry?>(null)

    /** The label the dock shows for [app]: the one the user set, or the app's own name. */
    fun labelFor(app: AppEntry): String = layout.value.labels[app.key] ?: app.label

    fun isHidden(app: AppEntry): Boolean = app.key in layout.value.hiddenApps

    /** Keeps [app] out of the list (or brings it back); hiding can be undone from the flash. */
    fun setAppHidden(app: AppEntry, hide: Boolean) {
        store.setAppHidden(app.key, hide)
        val name = labelFor(app).uppercase()
        if (hide) showFlash(tr("{0} HIDDEN · TYPE ITS FULL NAME TO OPEN IT", name), undo = {
            store.setAppHidden(app.key, false)
            showFlash(tr("{0} BACK IN THE LIST", name))
        })
        else showFlash(tr("{0} BACK IN THE LIST", name))
    }

    /** Brings back a hidden app by its saved key (SETTINGS → HIDDEN APPS), even if it is gone. */
    fun unhideKey(key: String) = store.setAppHidden(key, false)

    fun pinnedTabIds(app: AppEntry): Set<String> =
        layout.value.tabs.filter { app.key in it.slots }.map { it.id }.toSet()

    private fun tabName(id: String) = layout.value.tab(id)?.name ?: tr("TAB")

    override fun peek(app: AppEntry): IconCache.Icon? = icons.peek(app)

    override suspend fun load(app: AppEntry): IconCache.Icon? = icons.load(app, repo.infoFor(app))

    // ---- Apps -------------------------------------------------------------------------

    fun launch(app: AppEntry, bounds: Rect?, options: Bundle?): Boolean {
        dev.console.launcher.Trail.log("app launched")
        val ok = repo.launch(app, bounds, options)
        if (ok) {
            store.recordLaunch(app.key)
            if (drawerOpen) {
                // Close after the launch animation has covered the drawer.
                viewModelScope.launch {
                    delay(400)
                    closeDrawer()
                }
            }
        } else {
            val why = runCatching { repo.whyNotOpen(app) }.getOrNull()
            showFlash(if (why != null) tr(why) + " · " + app.label.uppercase() else tr("LAUNCH FAILED: {0}", app.label.uppercase()), alert = true)
        }
        return ok
    }

    fun appInfo(app: AppEntry, bounds: Rect?) = repo.openAppInfo(app, bounds)

    suspend fun shortcuts(app: AppEntry): List<android.content.pm.ShortcutInfo> =
        withContext(Dispatchers.IO) { repo.shortcuts(app) }

    fun launchShortcut(shortcut: android.content.pm.ShortcutInfo, bounds: Rect?, options: Bundle?): Boolean {
        val ok = repo.startShortcut(shortcut, bounds, options)
        if (ok) {
            if (drawerOpen) viewModelScope.launch { delay(400); closeDrawer() }
        } else {
            showFlash(tr("SHORTCUT UNAVAILABLE"), alert = true)
        }
        return ok
    }

    fun setAutoLaunch(on: Boolean) = store.setAutoLaunch(on)

    fun setClock24h(on: Boolean) = store.setClock24h(on)

    fun setHaptics(on: Boolean) = store.setHaptics(on)

    fun setScratchMath(on: Boolean) = store.setScratchMath(on)

    fun setQuietStatus(on: Boolean) = store.setQuietStatus(on)

    fun setHand(hand: String) = store.setHand(hand)

    fun setThumbList(on: Boolean) = store.setThumbList(on)

    fun setSectionHidden(section: dev.console.launcher.data.HomeSection, hide: Boolean) = store.setSectionHidden(section.key, hide)

    fun applyPreset(p: dev.console.launcher.data.HomePreset) = store.applyPreset(p)


    fun uninstall(app: AppEntry) = repo.uninstall(app)

    // ---- Scratchpad -------------------------------------------------------------------

    fun setScratchpad(text: String) = store.setScratchpad(text)

    fun replaceScratchpad(text: String) = store.replaceScratchpad(text)

    // ---- Prompt commands (= :c :w :t) ---------------------------------------------------

    /** Runs a prompt command. Returns false when there was nothing to do (e.g. empty text). */
    fun runCommand(cmd: Command): Boolean {
        dev.console.launcher.Trail.log("command: " + cmd::class.simpleName)
        val ctx = getApplication<Application>()
        return when (cmd) {
            is Command.Calc -> {
                val v = cmd.copy ?: return false
                val clip = ctx.getSystemService(android.content.ClipboardManager::class.java) ?: return false
                clip.setPrimaryClip(android.content.ClipData.newPlainText("Console", v))
                showFlash(tr("COPIED {0}", v))
                true
            }
            is Command.Web -> {
                if (cmd.query.isBlank()) return false
                val search = Intent(Intent.ACTION_WEB_SEARCH)
                    .putExtra(android.app.SearchManager.QUERY, cmd.query)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(cmd.query)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val ok = runCatching { ctx.startActivity(search) }.isSuccess || runCatching { ctx.startActivity(view) }.isSuccess
                if (ok) {
                    viewModelScope.launch {
                        delay(400)
                        closeDrawer()
                    }
                } else {
                    showFlash(tr("NO BROWSER"), alert = true)
                }
                ok
            }
            is Command.Note -> {
                if (cmd.text.isBlank()) return false
                val stamp = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US))
                val line = "[$stamp] ${cmd.text}"
                val old = layout.value.scratchpad.trimEnd('\n')
                store.replaceScratchpad(if (old.isEmpty()) line else old + "\n" + line)
                query = ":t "
                showFlash(tr("LOGGED TO SCRATCHPAD"))
                true
            }
            is Command.Help -> false
            is Command.Call -> false // the drawer places calls (it owns the permission prompts)
            is Command.Timer -> {
                val seconds = cmd.seconds ?: run {
                    showFlash(tr("TIMER · TYPE MINUTES, 1 TO 1440"), alert = true)
                    return false
                }
                val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                    .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                val ends = java.time.LocalTime.now().plusSeconds(seconds.toLong())
                clockIntent(intent, tr("TIMER SET · {0} · ENDS {1}", Commands.timerWords(seconds), Commands.alarmText(ends, layout.value.clock24h)))
            }
            is Command.Alarm -> {
                val at = cmd.time ?: run {
                    showFlash(tr("ALARM · TYPE A TIME LIKE 7:30 AM"), alert = true)
                    return false
                }
                val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                    .putExtra(android.provider.AlarmClock.EXTRA_HOUR, at.hour)
                    .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, at.minute)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                val (h, m) = Commands.untilAlarm(java.time.LocalTime.now(), at)
                clockIntent(intent, tr("ALARM SET · {0} · RINGS IN {1}", Commands.alarmText(at, layout.value.clock24h), dev.console.launcher.i18n.Words.span(h * 60 + m)))
            }
        }
    }

    /**
     * Hands a timer or alarm to the phone's Clock app, which owns it from then on (it rings,
     * snoozes and lists it, and survives a restart). Says so in the prompt, or that no clock
     * app took it.
     */
    private fun clockIntent(intent: Intent, done: String): Boolean {
        val ctx = getApplication<Application>()
        val ok = runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { dev.console.launcher.Trail.log("clock: " + it::class.simpleName) }
            .isSuccess
        if (ok) {
            showFlash(done)
            query = ""
            viewModelScope.launch {
                delay(400)
                closeDrawer()
            }
        } else {
            showFlash(tr("NO CLOCK APP COULD SET IT"), alert = true)
        }
        return ok
    }

    // ---- Settings ---------------------------------------------------------------------

    /** The plain-text report behind [SYS] → DIAGNOSTICS → SEND REPORT. */
    fun bugReport(): String = runCatching {
        dev.console.launcher.Report.build(getApplication<Application>(), layout.value, prayer.value, weather.value, isDefaultHome(), weatherPlace.value)
    }.getOrElse { "Report failed: " + it }

    fun isDefaultHome(): Boolean {
        val ctx = getApplication<Application>()
        val rm = ctx.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = ctx.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == ctx.packageName
    }

    fun setTextScale(scale: Float) {
        dev.console.launcher.Trail.log("text size → $scale")
        store.setTextScale(scale)
    }

    fun setMotion(on: Boolean) = store.setMotion(on)

    fun setAccent(key: String) = store.setAccent(key)

    fun setLook(key: String) {
        dev.console.launcher.Trail.log("look → $key")
        store.setLook(key)
    }

    fun setInkIconMode(mode: String) = store.setInkIconMode(mode)

    fun setIconMode(mode: String) = store.setIconMode(mode)

    fun setFrequentRow(on: Boolean) = store.setFrequentRow(on)

    fun setPrayerEnabled(on: Boolean) = console.prayer.setEnabled(on)

    fun setPrayer24h(on: Boolean) = console.prayer.set24h(on)

    fun updatePrayer(f: (PrayerConfig) -> PrayerConfig) = console.prayer.update(f)

    // ---- Athan ---------------------------------------------------------------------------

    fun setAlert(p: dev.console.launcher.data.Prayer, mode: String) =
        updatePrayer { c -> c.copy(alerts = c.alerts.mapIndexed { i, m -> if (i == p.ordinal) mode else m }) }

    fun importAthan(uri: Uri, fajr: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { dev.console.launcher.athan.Athan.import(ctx, uri, fajr) }
            if (name == null) {
                showFlash(tr("COULDN'T READ THAT FILE (MAX 40 MB)"), alert = true)
            } else {
                updatePrayer { if (fajr) it.copy(fajrName = name) else it.copy(athanName = name) }
                showFlash(tr("SAVED · {0}", name.uppercase()))
            }
        }
    }

    fun removeAthan(fajr: Boolean) {
        dev.console.launcher.athan.Athan.remove(getApplication(), fajr)
        updatePrayer { if (fajr) it.copy(fajrName = null) else it.copy(athanName = null) }
    }

    fun previewAthan(p: dev.console.launcher.data.Prayer, mode: String, tag: String) =
        dev.console.launcher.athan.Athan.preview(getApplication(), p, mode, tag)

    fun stopAthan() = dev.console.launcher.athan.Athan.stop(getApplication())

    /** Ends first-run setup and gives the first tab the phone's essentials if it's empty. */
    /** Setup's current step; survives the restart that becoming the home app can cause. */
    var onboardingStep by mutableIntStateOf(console.onboardingStep.coerceIn(0, 4))
        private set

    fun updateOnboardingStep(step: Int) {
        dev.console.launcher.Trail.log("setup step ${step + 1}")
        onboardingStep = step
        console.onboardingStep = step
    }

    /** Persisted: the restart after the home-app choice must still know we asked. */
    var homeAsked: Boolean
        get() = console.homeAsked
        set(v) { console.homeAsked = v }

    fun finishOnboarding() {
        dev.console.launcher.Trail.log("setup finished")
        onboarding = false
        console.finishOnboarding()
        viewModelScope.launch {
            repo.loaded.first { it }
            val first = layout.value.tabs.first()
            if (first.slots.all { it == null }) store.fillEmpty(first.id, withContext(Dispatchers.IO) { repo.essentials() })
        }
        longPressTipOnce()
    }

    /** The phone's own essentials, which fill an empty first tab once setup ends (for the setup preview). */
    suspend fun essentialKeys(): List<String> {
        repo.loaded.first { it }
        return withContext(Dispatchers.IO) { repo.essentials() }
    }

    /** Most extras live behind a long-press, which nothing on screen shows: say so once. */
    private fun longPressTipOnce() {
        val prefs = getApplication<Application>().getSharedPreferences("hints", android.content.Context.MODE_PRIVATE)
        if (prefs.safeBoolean("long_press", false)) return
        viewModelScope.launch {
            delay(2_500) // after home has drawn and settled
            if (onboarding || prefs.safeBoolean("long_press", false)) return@launch
            prefs.edit().putBoolean("long_press", true).apply()
            showFlash(tr("Tip: long-press an app or a tab for more. Every gesture is listed in [SYS] → GENERAL."), neutral = true, holdMs = 7_000)
        }
    }

    fun openCoordPrompt() {
        coordPrompt = "prayer"
    }

    fun openWeatherCoordPrompt() {
        coordPrompt = "weather"
    }

    fun closeCoordPrompt() {
        coordPrompt = null
    }

    /** "30.04, 31.24" or "30.04 31.24", for the place the prompt was opened for. */
    fun submitCoordinates(text: String) {
        val nums = Regex("-?\\d+(?:[.,]\\d+)?").findAll(text.replace("،", ","))
            .map { it.value.replace(',', '.').toDouble() }.toList()
        val forWeather = coordPrompt == "weather"
        val ok = nums.size == 2 && if (forWeather) console.weatherPlace.setCoordinates(nums[0], nums[1]) else console.prayer.setCoordinates(nums[0], nums[1])
        if (ok) {
            coordPrompt = null
            showFlash(
                if (forWeather) tr("WEATHER LOCATION SET · {0}", weatherPlace.value.placeLabel)
                else tr("PRAYER LOCATION SET · {0}", prayer.value.placeLabel),
            )
        } else {
            showFlash(tr("ENTER LATITUDE, LONGITUDE · e.g. 30.04, 31.24"), alert = true)
        }
    }

    fun hasLocationPermission(): Boolean = console.prayer.hasLocationPermission()

    /** Prayer times: AUTO on follows the phone (checked now); off keeps the current place. */
    fun setAutoLocate(on: Boolean) {
        console.prayer.setAutoLocate(on)
        dev.console.launcher.Trail.log("prayer place: " + if (on) "auto" else "kept")
        if (on) {
            viewModelScope.launch {
                console.prayer.autoLocate(force = true)
                showFlash(tr("LOCATION · AUTO · {0}", prayer.value.placeLabel))
            }
        } else {
            showFlash(tr("PRAYER TIMES STAY ON {0} · [AUTO] TO FOLLOW YOU AGAIN", prayer.value.placeLabel), holdMs = 4_000)
        }
    }

    /** The weather: AUTO on follows the phone (checked and fetched now); off keeps this place. */
    fun setWeatherAuto(on: Boolean) {
        console.weatherPlace.setAuto(on)
        dev.console.launcher.Trail.log("weather place: " + if (on) "auto" else "kept")
        if (on) atmos.refreshNow()
        else showFlash(tr("WEATHER STAYS ON {0} · [AUTO] TO FOLLOW YOU AGAIN", weatherPlace.value.placeLabel), holdMs = 4_000)
    }

    fun locate() {
        showFlash(tr("LOCATING…"), holdMs = 20_000, neutral = true)
        viewModelScope.launch {
            val ok = console.prayer.locate()
            showFlash(if (ok) tr("PRAYER LOCATION SET · {0}", prayer.value.placeLabel) else tr("NO LOCATION FIX — USING {0}", prayer.value.placeLabel), alert = !ok)
        }
    }

    fun exportTo(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) {
                runCatching {
                    // The layout, plus prayer and weather settings and the athan recordings.
                    val layout = org.json.JSONObject(store.exportJson())
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use {
                        dev.console.launcher.data.SettingsBackup.export(ctx, layout, it)
                    }
                }.getOrNull()
            }
            showFlash(
                when {
                    done == null -> tr("EXPORT FAILED")
                    done.skipped > 0 -> tr("EXPORTED · LAYOUT, PRAYER · ATHAN TOO BIG, LEFT OUT")
                    done.athan > 0 -> tr("EXPORTED · LAYOUT, PRAYER, ATHAN")
                    else -> tr("EXPORTED · LAYOUT, PRAYER")
                },
                alert = done == null || done.skipped > 0,
            )
        }
    }

    fun importFrom(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            // Parsed once, and only if the file is a sensible size: a wrong pick (a video, a
            // disk image) must not run the phone out of memory.
            val json = withContext(Dispatchers.IO) {
                runCatching {
                    val size = ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    require(size <= dev.console.launcher.data.SettingsBackup.MAX_IMPORT_BYTES)
                    val limit = dev.console.launcher.data.SettingsBackup.MAX_IMPORT_BYTES
                    val text = ctx.contentResolver.openInputStream(uri)!!.use { input ->
                        val buf = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            buf.write(chunk, 0, n)
                            require(buf.size() <= limit) // a provider that gave no size
                        }
                        buf.toString(Charsets.UTF_8.name())
                    }
                    org.json.JSONObject(text)
                }.getOrNull()
            }
            val ok = json != null && withContext(Dispatchers.IO) { store.importJson(json).isSuccess }
            // Files from 0.1.105 on also carry prayer and weather settings and the athan files.
            val settings = if (ok) withContext(Dispatchers.IO) {
                runCatching {
                    json!!.optJSONObject(dev.console.launcher.data.SettingsBackup.KEY)?.let {
                        dev.console.launcher.data.SettingsBackup.restore(ctx, it)
                        true
                    } ?: false
                }.getOrDefault(false)
            } else false
            if (settings) {
                console.prayer.reload()
                console.weatherPlace.reload()
            }
            showFlash(
                when {
                    !ok -> tr("IMPORT FAILED: NOT A CONSOLE LAYOUT")
                    settings -> tr("IMPORTED · LAYOUT, PRAYER, ATHAN")
                    else -> tr("LAYOUT IMPORTED")
                },
                alert = !ok,
            )
        }
    }

    suspend fun backups(): List<BackupFile> = withContext(Dispatchers.IO) { store.backups() }

    fun restore(backup: BackupFile) {
        viewModelScope.launch {
            val ok = store.restore(backup).isSuccess
            showFlash(if (ok) tr("RESTORED {0}", backup.label) else tr("RESTORE FAILED"), alert = !ok)
        }
    }

    fun rebuildIcons() {
        viewModelScope.launch(Dispatchers.IO) {
            icons.clearAll()
            repo.requestRefresh()
        }
        showFlash(tr("ICON CACHE REBUILDING"))
    }

    suspend fun iconCacheBytes(): Long = withContext(Dispatchers.IO) { icons.diskBytes() }

    suspend fun iconCacheCount(): Int = withContext(Dispatchers.IO) { icons.diskCount() }

    private fun slotNo(slot: Int) = (slot + 1).toString().padStart(2, '0')

    // ---- Status line ------------------------------------------------------------------

    /**
     * Shows [text] in the console bar. It stays long enough to read: 2.5 s for a short line,
     * up to 6 s for a long one, and 6 s whenever it offers [undo].
     */
    fun showFlash(text: String, alert: Boolean = false, holdMs: Long? = null, undo: (() -> Unit)? = null, neutral: Boolean = false) {
        if (alert) dev.console.launcher.Trail.log("alert shown: " + text.substringBefore(":")) // no app names
        val f = Flash(text, alert, undo = undo, neutral = neutral)
        flash = f
        flashJob?.cancel()
        val hold = holdMs ?: if (undo != null) 6_000L else (1_500L + text.length * 60L).coerceIn(2_500L, 6_000L)
        flashJob = viewModelScope.launch {
            delay(hold)
            if (flash?.id == f.id) flash = null
        }
    }

    // Last in the class on purpose: init blocks run in source order, and showFlash needs every
    // property above to exist (a property used before its initializer ran is how build-115 broke).
    init {
        when (val from = store.recoveredFrom) {
            null -> Unit
            "" -> showFlash(tr("LAYOUT COULD NOT BE READ · STARTED FRESH"), alert = true, holdMs = 8_000)
            else -> showFlash(tr("LAYOUT RECOVERED FROM BACKUP · {0}", from), alert = true, holdMs = 8_000)
        }
        store.recoveredFrom = null // said once
        if (!onboarding) longPressTipOnce()
    }
}
