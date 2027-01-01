package dev.console.launcher.data

import dev.console.launcher.R

import androidx.core.content.edit
import android.content.Context
import androidx.compose.runtime.Immutable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

const val TEXT_SCALE_DEFAULT = 1.15f
const val TEXT_SCALE_MIN = 0.9f
const val TEXT_SCALE_MAX = 1.5f

const val DOCK_COLS = 4
const val ROWS_MIN = 1
const val ROWS_MAX = 5
const val MAX_TABS = 8
const val TAB_NAME_MAX = 14
/** A dock label the user sets fits one tile at the dock's single label size. */
const val LABEL_MAX = 12
// Every saved LOOK value, "ink" (Look.INK_AUTO, paper by day and night after Maghrib) included:
// a value missing here is reset to telemetry each time the layout is read back.
internal val LOOKS = setOf("telemetry", "paper", "night", "ink")
private val INK_ICON_MODES = setOf("grey", "mono", "hidden")

/** One dock tab: a name and rows × 4 pinned slots. */
@Immutable
data class Tab(
    val id: String,
    val name: String,
    val rows: Int = 2,
    val slots: List<String?> = List(rows * DOCK_COLS) { null },
) {
    val size: Int get() = rows * DOCK_COLS
}

@Immutable
data class LayoutState(
    val tabs: List<Tab> = defaultTabs(),
    val activeId: String = tabs.first().id,
    val launchCounts: Map<String, Int> = emptyMap(),
    val scratchpad: String = "",
    /** Bumped only when the scratchpad changes from outside the editor (import/restore). */
    val scratchRevision: Int = 0,
    val textScale: Float = TEXT_SCALE_DEFAULT,
    /** Boot sequence, entrance stagger, count-ups, light sweep. */
    val motion: Boolean = true,
    /** Accent colour key, see ui.theme.Accent. */
    val accent: String = "amber",
    /** "mono", "color" or "hidden". */
    val iconMode: String = "mono",
    /** "telemetry", "paper" or "night", see ui.theme.Look. */
    val look: String = "telemetry",
    /** Icons on the INK looks: "grey" (app artwork in greyscale), "mono" (ink glyphs) or "hidden". */
    val inkIconMode: String = "grey",
    /** Launch straight away when a typed query leaves exactly one app. */
    val autoLaunch: Boolean = false,
    /** Show the auto-filled FREQUENT row above the dock. */
    val frequentRow: Boolean = false,
    /** Time-decayed launch score per app key: (score, last launch millis). */
    val frecency: Map<String, Pair<Double, Long>> = emptyMap(),
    /** Home clock in 24-hour format (prayer times have their own setting). */
    val clock24h: Boolean = true,
    /** Vibration feedback on taps, launches and gestures. */
    val haptics: Boolean = true,
    /** Work out maths lines in the scratchpad (results shown, never saved into the text). */
    val scratchMath: Boolean = true,
    /** Home sections the user has hidden; keys in [HomeSection]. Content is kept, only not shown. */
    val hidden: Set<String> = emptySet(),
    /** Short dock labels the user set (RENAME LABEL), by app key; the app's own name otherwise. */
    val labels: Map<String, String> = emptyMap(),
    /**
     * Battery, free space and network show on home only when they need you (low, nearly full,
     * no internet); off shows them all the time, as before 0.1.160.
     */
    val quietStatus: Boolean = true,
    /** TELEMETRY steps its text and readouts down from Isha to Fajr (the accent stays); on by default. */
    val nightDim: Boolean = true,
    /**
     * App keys kept out of the app list, FREQUENT and the drawer's recent apps. Typing an app's
     * full name still finds it; pins in the dock stay.
     */
    val hiddenApps: Set<String> = emptySet(),
    /** The hand the phone is used with, "right" or "left": the drawer's letter rail sits on its side. */
    val hand: String = "right",
    /** App names in the drawer lean to [hand]'s side, under the thumb, instead of the reading side. */
    val thumbList: Boolean = true,
) {
    val active: Tab get() = tabs.firstOrNull { it.id == activeId } ?: tabs.first()

    fun tab(id: String): Tab? = tabs.firstOrNull { it.id == id }

    companion object {
        fun defaultTabs() = listOf(Tab("home", dev.console.launcher.i18n.tr(R.string.home)), Tab("work", dev.console.launcher.i18n.tr(R.string.work)))
    }
}

data class BackupFile(val file: File, val label: String)

/**
 * Pins, mode, launch counts and scratchpad. One JSON blob in SharedPreferences, written on
 * a single serial IO lane so writes never reorder. Layout changes also produce a timestamped
 * backup (last 10 kept, bursts coalesced into one), so a bad import or mis-tap can be undone.
 */
class LayoutStore(context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)

    /** True when this install already had a layout before this process started. */
    val hadSavedLayout: Boolean = prefs.contains(KEY)
    private val backupDir = File(context.filesDir, "backups").apply { mkdirs() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)

    /**
     * Set when the saved layout could not be read at start: the label of the backup it was
     * recovered from, or "" when no backup could be read either. Null when all was well.
     */
    var recoveredFrom: String? = null

    private val _state = MutableStateFlow(readPrefs())
    val state: StateFlow<LayoutState> = _state.asStateFlow()

    private var scratchJob: Job? = null
    private var backupJob: Job? = null
    private var countsJob: Job? = null

    // ---- Tabs -------------------------------------------------------------------------

    fun setActive(id: String) = commit(backup = false) { s -> if (s.tab(id) != null) s.copy(activeId = id) else s }

    /** Returns the new tab's id, or null when the tab limit is reached. */
    fun addTab(name: String): String? {
        if (_state.value.tabs.size >= MAX_TABS) return null
        val id = "t" + java.lang.Long.toString(System.currentTimeMillis(), 36)
        commit(backup = true) { s -> s.copy(tabs = s.tabs + Tab(id, cleanName(name)), activeId = id) }
        return id
    }

    fun renameTab(id: String, name: String) = updateTab(id) { it.copy(name = cleanName(name)) }

    /** The last remaining tab can't be deleted. */
    fun deleteTab(id: String): Boolean {
        val s0 = _state.value
        if (s0.tabs.size <= 1 || s0.tab(id) == null) return false
        commit(backup = true) { s ->
            val i = s.tabs.indexOfFirst { it.id == id }
            val rest = s.tabs.filterNot { it.id == id }
            s.copy(tabs = rest, activeId = if (s.activeId == id) rest[(i - 1).coerceAtLeast(0)].id else s.activeId)
        }
        return true
    }

    /** Puts a deleted [tab] back where it was (UNDO right after deleting it). */
    fun restoreTab(tab: Tab, index: Int) = commit(backup = true) { s ->
        if (s.tab(tab.id) != null || s.tabs.size >= MAX_TABS) s
        else s.copy(tabs = s.tabs.toMutableList().apply { add(index.coerceIn(0, size), tab) }, activeId = tab.id)
    }

    fun moveTab(id: String, delta: Int) = commit(backup = true) { s ->
        val i = s.tabs.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in s.tabs.indices) s else s.copy(tabs = s.tabs.toMutableList().apply { add(j, removeAt(i)) })
    }

    /** Growing adds empty slots; shrinking drops the last row (apps there are unpinned). */
    fun setRows(id: String, rows: Int) = updateTab(id) { t ->
        val r = rows.coerceIn(ROWS_MIN, ROWS_MAX)
        val n = r * DOCK_COLS
        t.copy(rows = r, slots = (t.slots + List(n) { null }).take(n))
    }

    private fun updateTab(id: String, f: (Tab) -> Tab) = commit(backup = true) { s ->
        s.copy(tabs = s.tabs.map { if (it.id == id) f(it) else it })
    }

    private fun cleanName(name: String) =
        name.trim().replace(Regex("\\s+"), " ").take(TAB_NAME_MAX).ifEmpty { "TAB" }.uppercase(Locale.ROOT)

    // ---- Display ----------------------------------------------------------------------

    fun setMotion(on: Boolean) = commit(backup = false) { it.copy(motion = on) }

    fun setAccent(key: String) = commit(backup = false) { it.copy(accent = key) }

    fun setLook(key: String) = commit(backup = false) { it.copy(look = key) }

    fun setInkIconMode(mode: String) = commit(backup = false) { it.copy(inkIconMode = mode) }

    fun setIconMode(mode: String) = commit(backup = false) { it.copy(iconMode = mode) }

    fun setFrequentRow(on: Boolean) = commit(backup = false) { it.copy(frequentRow = on) }

    fun setAutoLaunch(on: Boolean) = commit(backup = false) { it.copy(autoLaunch = on) }

    fun setClock24h(on: Boolean) = commit(backup = false) { it.copy(clock24h = on) }

    fun setHaptics(on: Boolean) = commit(backup = false) { it.copy(haptics = on) }

    fun setScratchMath(on: Boolean) = commit(backup = false) { it.copy(scratchMath = on) }

    fun setQuietStatus(on: Boolean) = commit(backup = false) { it.copy(quietStatus = on) }
    fun setNightDim(on: Boolean) = commit(backup = false) { it.copy(nightDim = on) }

    fun setHand(hand: String) = commit(backup = false) { it.copy(hand = if (hand == "left") "left" else "right") }

    fun setThumbList(on: Boolean) = commit(backup = false) { it.copy(thumbList = on) }

    fun setAppHidden(key: String, hide: Boolean) = commit(backup = true) {
        it.copy(hiddenApps = if (hide) it.hiddenApps + key else it.hiddenApps - key)
    }

    fun setSectionHidden(section: String, hide: Boolean) = commit(backup = true) {
        it.copy(hidden = if (hide) it.hidden + section else it.hidden - section)
    }

    fun applyPreset(p: HomePreset) = commit(backup = true) { p.applyTo(it) }

    fun setTextScale(scale: Float) = commit(backup = false) {
        it.copy(textScale = if (scale.isFinite()) scale.coerceIn(TEXT_SCALE_MIN, TEXT_SCALE_MAX) else TEXT_SCALE_DEFAULT)
    }

    // ---- Pins -------------------------------------------------------------------------

    fun assign(tabId: String, slot: Int, key: String) = updateTab(tabId) { t ->
        // An app appears at most once per tab: assigning it elsewhere moves it.
        val slots = t.slots.map { if (it == key) null else it }.toMutableList()
        if (slot in slots.indices) slots[slot] = key
        t.copy(slots = slots)
    }

    fun pinToFirstFree(tabId: String, key: String): PinResult {
        val t = _state.value.tab(tabId) ?: return PinResult.Full
        if (key in t.slots) return PinResult.AlreadyPinned
        val free = t.slots.indexOfFirst { it == null }
        if (free < 0) return PinResult.Full
        assign(tabId, free, key)
        return PinResult.Pinned
    }

    /** Fills empty slots of [tabId] in order with [keys] that aren't already pinned there. */
    fun fillEmpty(tabId: String, keys: List<String>) = updateTab(tabId) { t ->
        val queue = keys.filter { it !in t.slots }.toMutableList()
        t.copy(slots = t.slots.map { it ?: queue.removeFirstOrNull() })
    }

    /** A short dock label for [key]; blank goes back to the app's own name. */
    fun setLabel(key: String, label: String) = commit(backup = true) { s ->
        val clean = label.trim().replace(Regex("\\s+"), " ").take(LABEL_MAX)
        s.copy(labels = if (clean.isEmpty()) s.labels - key else s.labels + (key to clean))
    }

    fun unpin(tabId: String, key: String) = updateTab(tabId) { t -> t.copy(slots = t.slots.map { if (it == key) null else it }) }

    fun swap(tabId: String, from: Int, to: Int) = updateTab(tabId) { t ->
        if (from !in t.slots.indices || to !in t.slots.indices) t
        else t.copy(slots = t.slots.toMutableList().apply { val x = this[from]; this[from] = this[to]; this[to] = x })
    }

    // ---- Usage ------------------------------------------------------------------------

    /** Drops the launch counts of an uninstalled app (its pins stay, shown as empty slots). */
    fun forgetUsage(packageName: String, serial: Long) {
        val gone = { k: String -> k.startsWith("$packageName/") && k.endsWith("#$serial") }
        val before = _state.value
        if (before.launchCounts.keys.none(gone) && before.frecency.keys.none(gone)) return
        _state.update { it.copy(launchCounts = it.launchCounts.filterKeys { k -> !gone(k) }, frecency = it.frecency.filterKeys { k -> !gone(k) }) }
        countsJob?.cancel()
        countsJob = scope.launch {
            delay(1_000)
            persist(_state.value)
        }
    }

    fun recordLaunch(key: String) {
        val now = System.currentTimeMillis()
        _state.update {
            val (old, last) = it.frecency[key] ?: (0.0 to now)
            it.copy(
                launchCounts = it.launchCounts + (key to (it.launchCounts[key] ?: 0) + 1),
                frecency = it.frecency + (key to (decay(old, now - last) + 1.0 to now)),
            ).trimUsage(now)
        }
        countsJob?.cancel()
        countsJob = scope.launch {
            delay(1_000)
            persist(_state.value)
        }
    }

    // ---- Scratchpad -------------------------------------------------------------------

    /** Called on every keystroke; persisted after a short pause. */
    fun setScratchpad(text: String) {
        _state.update { it.copy(scratchpad = text) }
        scratchJob?.cancel()
        scratchJob = scope.launch {
            delay(400)
            persist(_state.value)
        }
    }

    fun replaceScratchpad(text: String) = commit(backup = false) {
        it.copy(scratchpad = text, scratchRevision = it.scratchRevision + 1)
    }

    // ---- Export / import / backups ----------------------------------------------------

    fun exportJson(): String = LayoutCodec.encode(_state.value).toString(2)

    fun importJson(text: String): Result<Unit> = runCatching { JSONObject(text) }.mapCatching { importJson(it).getOrThrow() }

    fun importJson(o: JSONObject): Result<Unit> = runCatching {
        val incoming = LayoutCodec.decode(o)
        writeBackupNow(_state.value) // so the import itself can be undone
        commit(backup = false) { incoming.copy(scratchRevision = it.scratchRevision + 1) }
    }

    fun backups(): List<BackupFile> {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return backupDir.listFiles { f -> f.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            ?.map { BackupFile(it, fmt.format(Date(it.lastModified()))) }
            .orEmpty()
    }

    suspend fun restore(backup: BackupFile): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { backup.file.readText() }
    }.mapCatching { importJson(it).getOrThrow() }

    // ---- Internals --------------------------------------------------------------------

    private inline fun commit(backup: Boolean, transform: (LayoutState) -> LayoutState) {
        val next = transform(_state.value)
        _state.value = next
        scope.launch(writer) { writePrefs(next) }
        if (backup) scheduleBackup()
    }

    /**
     * Auto-backups are coalesced: a burst of edits (swaps, row changes, renames) produces one
     * file, written [BACKUP_DEBOUNCE_MS] after the last edit with the state at that moment.
     */
    private fun scheduleBackup() {
        backupJob?.cancel()
        backupJob = scope.launch {
            delay(BACKUP_DEBOUNCE_MS)
            withContext(writer) { writeBackupNow(_state.value) }
        }
    }

    private suspend fun persist(state: LayoutState) = withContext(writer) { writePrefs(state) }

    private fun writePrefs(state: LayoutState) {
        prefs.edit { putString(KEY, LayoutCodec.encode(state).toString()) }
    }

    private fun writeBackupNow(state: LayoutState) {
        try {
            val name = "layout-" + System.currentTimeMillis() + ".json"
            File(backupDir, name).writeText(LayoutCodec.encode(state).toString(2))
            backupDir.listFiles { f -> f.name.endsWith(".json") }
                ?.sortedByDescending { it.name }
                ?.drop(MAX_BACKUPS)
                ?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }

    /**
     * The saved layout. If it can't be read (a damaged write, a bug in a new version), the raw
     * text is kept in a file that is never pruned, and the newest backup that still reads is
     * used and saved in its place; an empty layout would otherwise overwrite it on the next
     * change, and the good backups would age out one by one.
     */
    private fun readPrefs(): LayoutState {
        val raw = runCatching { prefs.getString(KEY, null) }.getOrNull() ?: return LayoutState()
        runCatching { return LayoutCodec.decode(JSONObject(raw)) }
        runCatching {
            File(backupDir.parentFile, "layout-damaged-" + System.currentTimeMillis() + ".txt").writeText(raw)
            backupDir.parentFile?.listFiles { f -> f.name.startsWith("layout-damaged-") }
                ?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
        }
        for (b in runCatching { backups() }.getOrDefault(emptyList())) {
            val state = runCatching { LayoutCodec.decode(JSONObject(b.file.readText())) }.getOrNull() ?: continue
            recoveredFrom = b.label
            runCatching { writePrefs(state) }
            return state
        }
        recoveredFrom = ""
        return LayoutState()
    }

    private companion object {
        const val KEY = "layout_v1"
        const val MAX_BACKUPS = 10
        const val BACKUP_DEBOUNCE_MS = 5_000L
    }
}

/**
 * The layout file format (SharedPreferences blob, backups, export/import). Version 2 with
 * tabs; version-1 files (fixed WORK / MACHINING|PLANT pins + "mode") still decode. Every field
 * added later is optional with a default, so older files keep loading.
 */
internal object LayoutCodec {
    fun encode(s: LayoutState) = JSONObject().apply {
        put("format", "console-layout")
        put("version", 2)
        put("active", s.activeId)
        put("tabs", JSONArray().apply {
            s.tabs.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("rows", t.rows)
                    put("slots", JSONArray().apply { t.slots.forEach { put(it ?: JSONObject.NULL) } })
                })
            }
        })
        put("launchCounts", JSONObject().apply { s.launchCounts.forEach { (k, v) -> put(k, v) } })
        put("scratchpad", s.scratchpad)
        put("textScale", s.textScale.toDouble())
        put("motion", s.motion)
        put("accent", s.accent)
        put("iconMode", s.iconMode)
        put("look", s.look)
        put("inkIconMode", s.inkIconMode)
        put("frequentRow", s.frequentRow)
        put("autoLaunch", s.autoLaunch)
        put("clock24h", s.clock24h)
        put("haptics", s.haptics)
        put("scratchMath", s.scratchMath)
        put("hidden", JSONArray().apply { s.hidden.sorted().forEach { put(it) } })
        put("labels", JSONObject().apply { s.labels.forEach { (k, v) -> put(k, v) } })
        put("quietStatus", s.quietStatus)
        put("nightDim", s.nightDim)
        put("hand", s.hand)
        put("thumbList", s.thumbList)
        put("hiddenApps", JSONArray().apply { s.hiddenApps.sorted().forEach { put(it) } })
        put("frecency", JSONObject().apply { s.frecency.forEach { (k, v) -> put(k, JSONArray().put(v.first).put(v.second)) } })
    }

    private fun slotsFrom(arr: JSONArray?, n: Int): List<String?> = List(n) { i ->
        if (arr == null || i >= arr.length() || arr.isNull(i)) null else arr.optString(i).ifEmpty { null }
    }

    fun decode(o: JSONObject): LayoutState {
        require(o.optString("format") == "console-layout") { "Not a Qasd (or Darb, Console) layout file" }
        val tabsJson = o.optJSONArray("tabs")
        val tabs: List<Tab> = if (tabsJson != null && tabsJson.length() > 0) {
            (0 until tabsJson.length()).mapNotNull { i ->
                val t = tabsJson.optJSONObject(i) ?: return@mapNotNull null
                val rows = t.optInt("rows", 2).coerceIn(ROWS_MIN, ROWS_MAX)
                Tab(
                    id = t.optString("id").ifEmpty { "t$i" },
                    name = t.optString("name").ifEmpty { "TAB" }.take(TAB_NAME_MAX),
                    rows = rows,
                    slots = slotsFrom(t.optJSONArray("slots"), rows * DOCK_COLS),
                )
            }.distinctBy { it.id }.take(MAX_TABS)
        } else {
            // v0.1.x: fixed WORK / MACHINING (earlier PLANT) pins of 8.
            val pins = o.optJSONObject("pins") ?: JSONObject()
            listOf(
                Tab("work", "WORK", 2, slotsFrom(pins.optJSONArray("WORK"), 8)),
                Tab("machining", "MACHINING", 2, slotsFrom(pins.optJSONArray("MACHINING") ?: pins.optJSONArray("PLANT"), 8)),
            )
        }.ifEmpty { LayoutState.defaultTabs() }

        val active = o.optString("active").takeIf { id -> tabs.any { it.id == id } }
            ?: when (o.optString("mode")) {
                "MACHINING", "PLANT" -> "machining"
                else -> tabs.first().id
            }.takeIf { id -> tabs.any { it.id == id } }
            ?: tabs.first().id

        val countsJson = o.optJSONObject("launchCounts") ?: JSONObject()
        val counts = buildMap {
            countsJson.keys().forEach { k -> put(k, countsJson.optInt(k)) }
        }
        return LayoutState(
            tabs = tabs,
            activeId = active,
            launchCounts = counts,
            scratchpad = o.optString("scratchpad", ""),
            textScale = o.optDouble("textScale", TEXT_SCALE_DEFAULT.toDouble()).toFloat()
                .let { if (it.isFinite()) it.coerceIn(TEXT_SCALE_MIN, TEXT_SCALE_MAX) else TEXT_SCALE_DEFAULT },
            motion = o.optBoolean("motion", true),
            accent = o.optString("accent", "amber").ifEmpty { "amber" },
            iconMode = o.optString("iconMode", "mono").ifEmpty { "mono" },
            look = o.optString("look", "telemetry").let { if (it in LOOKS) it else "telemetry" },
            inkIconMode = o.optString("inkIconMode", "grey").let { if (it in INK_ICON_MODES) it else "grey" },
            frequentRow = o.optBoolean("frequentRow", false),
            autoLaunch = o.optBoolean("autoLaunch", false),
            clock24h = o.optBoolean("clock24h", true),
            haptics = o.optBoolean("haptics", true),
            scratchMath = o.optBoolean("scratchMath", true),
            hidden = o.optJSONArray("hidden")?.let { a ->
                // "memory" was the RAM cell until 0.1.33; free space took its place.
                (0 until a.length()).mapNotNull { i -> a.optString(i).let { if (it == "memory") "storage" else it }.takeIf { k -> k in HomeSection.keys } }.toSet()
            } ?: emptySet(),
            quietStatus = o.optBoolean("quietStatus", true),
            nightDim = o.optBoolean("nightDim", true),
            hand = if (o.optString("hand") == "left") "left" else "right",
            thumbList = o.optBoolean("thumbList", true),
            hiddenApps = o.optJSONArray("hiddenApps")?.let { a ->
                (0 until a.length()).mapNotNull { i -> a.optString(i).takeIf { it.isNotBlank() } }.toSet()
            } ?: emptySet(),
            labels = buildMap {
                val l = o.optJSONObject("labels")
                l?.keys()?.forEach { k -> l.optString(k).trim().take(LABEL_MAX).takeIf { it.isNotEmpty() }?.let { put(k, it) } }
            },
            frecency = buildMap {
                val f = o.optJSONObject("frecency")
                if (f != null) {
                    // A damaged score (NaN, infinite, negative) would sort every app wrongly: skip it.
                    f.keys().forEach { k ->
                        f.optJSONArray(k)?.let { a ->
                            val score = a.optDouble(0, 0.0)
                            if (score.isFinite() && score >= 0.0) put(k, score to a.optLong(1, 0L))
                        }
                    }
                } else {
                    // Older layouts only had raw counts: start them a week old so new habits win quickly.
                    val weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                    counts.forEach { (k, n) -> put(k, n.toDouble().coerceAtMost(20.0) to weekAgo) }
                }
            },
        )
    }

}

enum class PinResult { Pinned, AlreadyPinned, Full }

/** Home-screen sections that can be hidden. [label] is a tr() key. */
enum class HomeSection(val key: String, val label: String) {
    STATUS("status", "STATUS LINE"),
    CALENDAR("calendar", "DATE & HIJRI"),
    POWER("power", "BATTERY"),
    STORAGE("storage", "FREE SPACE"),
    NETWORK("network", "NETWORK"),
    WEATHER("weather", "WEATHER"),
    SCRATCHPAD("scratchpad", "SCRATCHPAD");

    companion object {
        val keys: Set<String> = entries.map { it.key }.toSet()
    }
}

/**
 * Named bundles of the section toggles, not separate layouts: one home screen, three
 * starting points. Applying one never touches tabs, pins, scratchpad text or prayer settings.
 */
/**
 * Two home layouts. A preset sets only which home sections show; the FREQUENT row is its own
 * switch (POWER, the third preset, was everything plus that row, and went in Dec 2026).
 */
enum class HomePreset(val key: String, val label: String, val hidden: Set<String>) {
    /** Clock, date, dock and prompt; no telemetry, weather or scratchpad. */
    MINIMAL("minimal", "MINIMAL", setOf("status", "power", "storage", "network", "weather", "scratchpad")),
    /** The signature telemetry console (the default). */
    CONSOLE("console", "FULL", emptySet());

    fun applyTo(s: LayoutState): LayoutState = s.copy(hidden = hidden)

    companion object {
        /** The preset whose sections the current layout shows, or null for a custom mix. */
        fun matching(s: LayoutState): HomePreset? = entries.firstOrNull { it.hidden == s.hidden }
    }
}

/** Half-life of the FREQUENT score: a launch counts half as much after a week. */
private const val HALF_LIFE_MS = 7L * 24 * 60 * 60 * 1000

internal fun decay(score: Double, ageMs: Long): Double =
    score * Math.pow(0.5, ageMs.coerceAtLeast(0).toDouble() / HALF_LIFE_MS)

/** Apps ranked by time-decayed launches, best first. */
fun LayoutState.frequentKeys(now: Long = System.currentTimeMillis()): List<String> =
    frecency.entries.sortedByDescending { (_, v) -> decay(v.first, now - v.second) }.map { it.key }

/** The most apps whose usage is kept. Above this, the least used are dropped (often apps long uninstalled). */
internal const val MAX_USAGE = 300

/**
 * Keeps launch counts and frecency to the [max] apps with the highest time-decayed score, so
 * usage for apps that are long gone doesn't pile up in the layout file forever. Apps with a count
 * but no frecency rank last. An app paused in a work profile keeps its score as long as it is
 * among the [max] most used.
 */
internal fun LayoutState.trimUsage(now: Long, max: Int = MAX_USAGE): LayoutState {
    val keys = launchCounts.keys + frecency.keys
    if (keys.size <= max) return this
    val keep = keys
        .sortedByDescending { k -> frecency[k]?.let { decay(it.first, now - it.second) } ?: -1.0 }
        .take(max)
        .toSet()
    return copy(launchCounts = launchCounts.filterKeys { it in keep }, frecency = frecency.filterKeys { it in keep })
}
