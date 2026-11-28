package dev.console.launcher.athan

import android.content.Context
import android.os.PowerManager
import androidx.core.content.edit
import dev.console.launcher.data.Prayer
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A short, local history of what the athan actually did, so a missed or late athan can be
 * explained: was it armed (exact or not), did the alarm arrive (and how late), did it play,
 * or was it skipped or refused and why. Last [MAX] events, on the phone only, never sent.
 */
object AthanLog {
    const val MAX = 40

    enum class Kind { ARMED, FIRED, PLAYED, NOTICE, SKIPPED, FAILED }

    /** [prayer] is null for events not tied to one prayer. [detail] is plain English. */
    data class Event(val at: Long, val kind: Kind, val prayer: Prayer?, val detail: String) {
        fun encode(): String = listOf(at.toString(), kind.name, prayer?.name ?: "", detail.replace('|', '/')).joinToString("|")

        companion object {
            fun decode(s: String): Event? = runCatching {
                val p = s.split('|', limit = 4)
                Event(p[0].toLong(), Kind.valueOf(p[1]), p[2].takeIf { it.isNotEmpty() }?.let(Prayer::valueOf), p.getOrElse(3) { "" })
            }.getOrNull()
        }
    }

    /** Pure: newest last, at most [max]. */
    fun appended(events: List<Event>, e: Event, max: Int = MAX): List<Event> = (events + e).takeLast(max)

    /** Pure: how late an alarm arrived, as "ON TIME" (under a minute) or "3 MIN LATE". */
    fun lateness(scheduledMs: Long, arrivedMs: Long): String {
        val min = (arrivedMs - scheduledMs) / 60_000L
        return if (min < 1) "ON TIME" else "$min MIN LATE"
    }

    private const val PREFS = "athan_log"
    private const val KEY = "events"
    private const val KEY_ARMED = "last_armed"

    fun read(ctx: Context): List<Event> = runCatching {
        val a = JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"))
        (0 until a.length()).mapNotNull { Event.decode(a.getString(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun add(ctx: Context, kind: Kind, prayer: Prayer?, detail: String) {
        runCatching {
            val list = appended(read(ctx), Event(System.currentTimeMillis(), kind, prayer, detail))
            val a = JSONArray().apply { list.forEach { put(it.encode()) } }
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, a.toString()) }
        }
    }

    /**
     * ARMED is logged only when the target changes (the alarm is re-armed every time home
     * opens; logging each would bury the useful lines).
     */
    fun armed(ctx: Context, p: Prayer, atMs: Long, exact: Boolean) {
        val key = "${p.name}@$atMs:$exact"
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_ARMED, null) == key) return
        prefs.edit { putString(KEY_ARMED, key) }
        add(ctx, Kind.ARMED, p, "FOR " + clock(atMs) + if (exact) " · EXACT" else " · INEXACT, MAY BE LATE")
    }

    fun clear(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }

    fun clock(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.US)).uppercase(Locale.US)

    /**
     * True when Android may hold back Console in the background (battery "Optimized", or
     * Samsung putting it to sleep). Unrestricted is what a dependable athan wants.
     */
    fun batteryRestricted(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) != true
}
