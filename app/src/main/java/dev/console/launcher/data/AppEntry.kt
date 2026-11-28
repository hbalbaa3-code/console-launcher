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

    fun resolve(key: String?): AppEntry? {
        if (key == null) return null
        return byKey[key] ?: byComponent[key.substringBefore('#')]
    }

    companion object {
        val Empty = AppIndex(emptyList())
    }
}
