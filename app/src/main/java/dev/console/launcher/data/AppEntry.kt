package dev.console.launcher.data

import android.content.ComponentName
import android.os.UserHandle
import androidx.compose.runtime.Immutable

/**
 * One launchable activity in one user profile.
 *
 * [key] is "<package>/<class>#<userSerial>" and is what layouts persist. The user serial
 * is stable across reboots, so pins survive restarts and Secure Folder / work-profile
 * copies of the same app stay distinct.
 */
@Immutable
data class AppEntry(
    val key: String,
    val label: String,
    val packageName: String,
    val component: ComponentName,
    val user: UserHandle,
    val isOtherProfile: Boolean,
    val versionCode: Long,
    val searchKey: String,
    val initials: String,
    val section: Char,
    /** Paused by an app timer, Focus mode or an admin: shown dimmed, still listed. */
    val paused: Boolean = false,
) {
    /** Key without the user part; used to re-match pins after importing onto another phone. */
    val componentKey: String get() = key.substringBefore('#')
}

/** Fast lookups over the current app list. */
@Immutable
class AppIndex(val apps: List<AppEntry>) {
    private val byKey = apps.associateBy { it.key }
    private val byComponent = apps.groupBy { it.componentKey }.mapValues { (_, v) ->
        v.firstOrNull { !it.isOtherProfile } ?: v.first()
    }

    private val byPackage = apps.groupBy { it.packageName }

    /**
     * The app a saved key points to. An app update can rename its launcher activity; when the
     * exact one is gone and the package has a single launcher entry (in the same profile, or
     * overall), that entry is it, so the pin survives the update.
     */
    fun resolve(key: String?): AppEntry? {
        if (key == null) return null
        byKey[key]?.let { return it }
        byComponent[key.substringBefore('#')]?.let { return it }
        val pkg = key.substringBefore('/').takeIf { it.isNotEmpty() && it != key } ?: return null
        val same = byPackage[pkg] ?: return null
        val picked = samePackage(key, same.map { it.key }) ?: return null
        return byKey[picked]
    }

    companion object {
        val Empty = AppIndex(emptyList())

        /**
         * Of [candidates] (keys of one package), the one [key] must mean: the single entry in
         * the same profile, else the single entry overall, else none (ambiguous).
         */
        fun samePackage(key: String, candidates: List<String>): String? {
            val serial = key.substringAfter('#', "")
            return candidates.singleOrNull { it.substringAfter('#', "") == serial }
                ?: candidates.singleOrNull()
        }
    }
}
