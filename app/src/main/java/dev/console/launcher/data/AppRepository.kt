package dev.console.launcher.data

import androidx.core.net.toUri
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import java.text.Collator
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Source of truth for installed apps, built on LauncherApps so it covers every user
 * profile (main, work profile, Samsung Secure Folder) and gets install/remove/update
 * callbacks without polling.
 */
class AppRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val icons: IconCache,
) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val userManager = appContext.getSystemService(UserManager::class.java)
    private val pm = appContext.packageManager
    private val selfPackage = appContext.packageName

    private val _index = MutableStateFlow(AppIndex.Empty)
    val index: StateFlow<AppIndex> = _index.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val infos = ConcurrentHashMap<String, LauncherActivityInfo>()
    private val loadMutex = Mutex()
    private var pendingRefresh: Job? = null

    /**
     * Apps uninstalled while Console runs (package, profile serial), so their launch counts can
     * go too. Not sent for updates: Android reports those as a change.
     */
    val uninstalled = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, Long>>(extraBufferCapacity = 16)

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            runCatching { userManager.getSerialNumberForUser(user) }.getOrNull()?.let { uninstalled.tryEmit(packageName to it) }
            changed(packageName, user)
        }
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName, user)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName, user)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            scope.launch(Dispatchers.IO) { packageNames.forEach { icons.invalidatePackage(it) } }
            requestRefresh()
        }
        // An app timer running out or Focus mode starting: redraw the app dimmed (and back).
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) = requestRefresh()
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) = requestRefresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            scope.launch(Dispatchers.IO) { packageNames.forEach { icons.invalidatePackage(it) } }
            requestRefresh()
        }
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) { load() }
    }

    private val pendingPackages = LinkedHashSet<Pair<String, UserHandle>>()
    /** Wakes the one diff worker; conflated, so a burst of changes is one wake-up. */
    private val diffSignal = Channel<Unit>(Channel.CONFLATED)

    init {
        // One worker applies package changes in order. Changes are never cancelled part-way
        // (that used to drop a batch during Play Store burst updates): new ones queue up in
        // [pendingPackages] and are picked up on the next pass.
        scope.launch(Dispatchers.IO) {
            for (signal in diffSignal) {
                delay(150)
                val batch = synchronized(pendingPackages) { pendingPackages.toList().also { pendingPackages.clear() } }
                if (batch.isEmpty()) continue
                try {
                    applyDiff(batch)
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    Log.w(TAG, "Package diff failed; doing a full reload", t)
                    load()
                }
            }
        }
        // A work profile paused or resumed: its apps come and go as a whole.
        val profiles = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
        }
        ContextCompat.registerReceiver(
            appContext,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = requestRefresh()
            },
            profiles,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /**
     * One package was added, removed or updated: re-query just that package and splice its
     * entries into the sorted list. Bursts (Play Store batch updates) are coalesced.
     */
    private fun changed(packageName: String, user: UserHandle) {
        synchronized(pendingPackages) { pendingPackages += packageName to user }
        // Icon files are deleted off the main thread (this callback runs on it).
        scope.launch(Dispatchers.IO) { icons.invalidatePackage(packageName) }
        diffSignal.trySend(Unit)
    }

    /**
     * The app list is built off the main thread but handed to the UI on it, so a package
     * change never lands in the middle of a frame (found by the CI robot's journeys).
     */
    private suspend inline fun publish(crossinline set: () -> Unit) = withContext(Dispatchers.Main.immediate) { set() }

    private suspend fun applyDiff(batch: List<Pair<String, UserHandle>>) = loadMutex.withLock {
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val myUser = Process.myUserHandle()
        val list = ArrayList(_index.value.apps)
        val added = ArrayList<AppEntry>()
        for ((pkg, user) in batch) {
            list.removeAll { it.packageName == pkg && it.user == user }
            infos.keys.removeAll { it.startsWith("$pkg/") && infos[it]?.user == user }
            if (pkg == selfPackage) continue
            val serial = userManager.getSerialNumberForUser(user)
            val activities = runCatching { launcherApps.getActivityList(pkg, user) }.getOrDefault(emptyList())
            for (info in activities) {
                val entry = entryFor(info, user, serial, myUser)
                infos[entry.key] = info
                list.add(entry)
                added += entry
            }
        }
        // Full stable sort with a fresh collator: deterministic ties and correct after a
        // locale change. A few hundred labels sort in well under a millisecond.
        list.sortWith(compareBy<AppEntry, String>(collator) { it.label }.thenBy { it.key })
        publish { _index.value = AppIndex(list) }
        Log.d(TAG, "Diff ${batch.size} package(s): ${added.size} entries, ${list.size} total")
        icons.prefetch(added) { infos[it.key] }
    }

    private fun entryFor(info: LauncherActivityInfo, user: UserHandle, serial: Long, myUser: UserHandle): AppEntry {
        val component = info.componentName
        val label = info.label?.toString()?.trim().orEmpty().ifEmpty { component.packageName }
        val normalized = Search.normalize(label)
        return AppEntry(
            key = "${component.flattenToShortString()}#$serial",
            label = label,
            packageName = component.packageName,
            component = component,
            user = user,
            isOtherProfile = user != myUser,
            versionCode = versionCodeOf(component.packageName, user == myUser),
            searchKey = normalized,
            initials = Search.initials(label, normalized),
            section = Search.section(label),
            paused = runCatching { info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED != 0 }.getOrDefault(false),
        )
    }

    /** Coalesces bursts of package events (e.g. Play Store batch updates) into one reload. */
    fun requestRefresh() {
        pendingRefresh?.cancel()
        pendingRefresh = scope.launch(Dispatchers.IO) {
            delay(250)
            load()
        }
    }

    private suspend fun load() = loadMutex.withLock {
        val started = System.nanoTime()
        val myUser = Process.myUserHandle()
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        val fresh = HashMap<String, LauncherActivityInfo>()
        val entries = ArrayList<AppEntry>()

        for (user in userManager.userProfiles) {
            val list = try {
                launcherApps.getActivityList(null, user)
            } catch (t: Throwable) {
                // Paused work profile or locked Secure Folder.
                emptyList()
            }
            val serial = userManager.getSerialNumberForUser(user)
            for (info in list) {
                if (info.componentName.packageName == selfPackage) continue
                val entry = entryFor(info, user, serial, myUser)
                fresh[entry.key] = info
                entries += entry
            }
        }

        entries.sortWith(compareBy<AppEntry, String>(collator) { it.label }.thenBy { it.key })
        infos.keys.retainAll(fresh.keys)
        infos.putAll(fresh)
        publish {
            _index.value = AppIndex(entries)
            _loaded.value = true
        }
        Log.d(TAG, "Indexed ${entries.size} apps in ${(System.nanoTime() - started) / 1_000_000}ms")

        // Warm the icon cache for everything, off the main thread, so the drawer never
        // shows blank squares on first open.
        withContext(Dispatchers.IO) { runCatching { icons.pruneOldRenders() } }
        icons.prefetch(entries) { infos[it.key] }
    }

    private fun versionCodeOf(packageName: String, mainUser: Boolean): Long =
        if (!mainUser) 0L else try {
            pm.getPackageInfo(packageName, 0).longVersionCode
        } catch (e: PackageManager.NameNotFoundException) {
            0L
        }

    /**
     * The phone's own dialer, messages, browser, camera, gallery and settings, in that order,
     * as app keys from the current index. Used to give a fresh install a useful first tab.
     */
    fun essentials(): List<String> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
            Intent(Intent.ACTION_VIEW, ("https://example.com").toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY),
            Intent(android.provider.Settings.ACTION_SETTINGS),
        )
        val apps = index.value.apps.filter { !it.isOtherProfile }
        return intents.mapNotNull { intent ->
            val pkg = runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }.getOrNull()
                ?: return@mapNotNull null
            apps.firstOrNull { it.packageName == pkg }?.key
        }.distinct()
    }

    // The default home app may turn its user's work profile back on without MODIFY_QUIET_MODE.
    @android.annotation.SuppressLint("MissingPermission")
    private fun resumeProfile(user: UserHandle): Boolean =
        runCatching { userManager.requestQuietModeEnabled(false, user); true }.getOrDefault(false)

    fun infoFor(app: AppEntry): LauncherActivityInfo? = infos[app.key]

    /**
     * Why [app] can't open right now, for the prompt, or null when nothing is known: its work
     * profile is paused, or the app is paused (an app timer, Digital Wellbeing or an admin).
     */
    fun whyNotOpen(app: AppEntry): String? {
        if (app.isOtherProfile && runCatching { userManager.isQuietModeEnabled(app.user) }.getOrDefault(false)) {
            return "WORK APPS PAUSED"
        }
        val flags = runCatching { launcherApps.getApplicationInfo(app.packageName, 0, app.user)?.flags ?: 0 }.getOrDefault(0)
        return if (flags and android.content.pm.ApplicationInfo.FLAG_SUSPENDED != 0) "APP PAUSED · APP TIMER OR FOCUS MODE" else null
    }

    fun launch(app: AppEntry, sourceBounds: Rect?, options: Bundle?): Boolean {
        // Work apps paused: ask Android to turn them back on (it asks the user to confirm),
        // instead of failing. Allowed because Console is the home app.
        if (app.isOtherProfile && runCatching { userManager.isQuietModeEnabled(app.user) }.getOrDefault(false)) {
            return resumeProfile(app.user)
        }
        return try {
            launcherApps.startMainActivity(app.component, app.user, sourceBounds, options)
            true
        } catch (e: ActivityNotFoundException) {
            requestRefresh()
            false
        } catch (e: SecurityException) {
            false
        }
    }

    /**
     * The app's own long-press shortcuts (manifest first, then dynamic, by rank), at most
     * [limit]. Empty unless Console is the default home app — Android only lets the current
     * launcher read them.
     */
    fun shortcuts(app: AppEntry, limit: Int = 4): List<android.content.pm.ShortcutInfo> {
        if (!runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val query = LauncherApps.ShortcutQuery()
            .setPackage(app.packageName)
            .setActivity(app.component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        val found = runCatching { launcherApps.getShortcuts(query, app.user) }.getOrNull().orEmpty()
            .filter { it.isEnabled && !it.shortLabel.isNullOrBlank() }
        return found
            .sortedWith(compareBy<android.content.pm.ShortcutInfo>({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .take(limit)
    }

    fun startShortcut(shortcut: android.content.pm.ShortcutInfo, sourceBounds: Rect?, options: Bundle?): Boolean = try {
        launcherApps.startShortcut(shortcut, sourceBounds, options)
        true
    } catch (_: Exception) {
        false
    }

    fun openAppInfo(app: AppEntry, sourceBounds: Rect?) {
        try {
            launcherApps.startAppDetailsActivity(app.component, app.user, sourceBounds, null)
        } catch (_: Exception) {
        }
    }

    fun uninstall(app: AppEntry) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
            .putExtra(Intent.EXTRA_USER, app.user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            appContext.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAG = "Console/Apps"
    }
}
