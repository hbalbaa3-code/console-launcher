package dev.darb.widgets.athan

import dev.darb.widgets.R

import android.content.Context
import android.content.SharedPreferences
import dev.darb.widgets.core.DirectBoot
import android.os.PowerManager
import androidx.core.content.edit
import dev.darb.widgets.core.Prayer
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

    /**
     * Where the log lives: normal storage, or device-protected storage between a reboot and
     * the first unlock (normal storage can't be read then). [mergeLocked] folds the second in.
     */
    private fun prefs(ctx: Context): SharedPreferences =
        (if (DirectBoot.unlocked(ctx)) ctx else DirectBoot.storage(ctx)).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun decodeAll(json: String?): List<Event> = runCatching {
        val a = JSONArray(json ?: "[]")
        (0 until a.length()).mapNotNull { Event.decode(a.getString(it)) }
    }.getOrDefault(emptyList())

    fun read(ctx: Context): List<Event> = runCatching { decodeAll(prefs(ctx).getString(KEY, "[]")) }.getOrDefault(emptyList())

    @Synchronized
    fun add(ctx: Context, kind: Kind, prayer: Prayer?, detail: String) {
        runCatching {
            val list = appended(read(ctx), Event(System.currentTimeMillis(), kind, prayer, detail))
            val a = JSONArray().apply { list.forEach { put(it.encode()) } }
            prefs(ctx).edit { putString(KEY, a.toString()) }
        }
    }

    /** After unlock: moves what was logged while locked into the normal log, in time order. */
    @Synchronized
    fun mergeLocked(ctx: Context) {
        if (!DirectBoot.unlocked(ctx)) return
        val locked = DirectBoot.storage(ctx).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val extra = decodeAll(locked.getString(KEY, null))
        if (extra.isEmpty()) return
        val all = (read(ctx) + extra).sortedBy { it.at }.takeLast(MAX)
        val a = JSONArray().apply { all.forEach { put(it.encode()) } }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, a.toString()) }
        locked.edit { clear() }
    }

    /**
     * ARMED is logged only when the target changes (the alarm is re-armed every time home
     * opens; logging each would bury the useful lines).
     */
    fun armed(ctx: Context, p: Prayer, atMs: Long, exact: Boolean) {
        val key = "${p.name}@$atMs:$exact"
        val prefs = runCatching { prefs(ctx) }.getOrNull() ?: return
        if (prefs.getString(KEY_ARMED, null) == key) return
        prefs.edit { putString(KEY_ARMED, key) }
        // The time is kept as a number, so the log can show it in either language.
        add(ctx, Kind.ARMED, p, "FOR @$atMs" + if (exact) " · EXACT" else " · INEXACT, MAY BE LATE")
    }

    fun clear(ctx: Context) = prefs(ctx).edit { clear() }

    fun clock(ms: Long, arabic: Boolean = false): String =
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEE HH:mm", if (arabic) Locale.forLanguageTag("ar") else Locale.US))


    private val LATE = Regex("""(\d+) MIN LATE""")
    private val TOO_LATE = Regex("""TOO LATE TO PLAY \(OVER (\d+) MIN\)""")
    private val ARMED_AT = Regex("""FOR @(\d+)( · .*)?""")
    private val COULD_NOT = Regex("""COULD NOT START PLAYING \((.*)\)""")

    /**
     * [detail] (stored in English, as Darb stores it) in the app's language. Every stored
     * phrase has its own words in each language; anything unknown is shown as stored.
     */
    fun describe(w: dev.darb.widgets.core.Words, detail: String): String {
        fun stored(key: String) = dev.darb.widgets.core.WeatherText.say(w, key)
        LATE.matchEntire(detail)?.let { return w.s(R.string.al_late, w.span(it.groupValues[1].toLong())) }
        TOO_LATE.matchEntire(detail)?.let { return w.s(R.string.al_too_late, w.span(it.groupValues[1].toLong())) }
        COULD_NOT.matchEntire(detail)?.let { return w.s(R.string.al_could_not, it.groupValues[1]) }
        ARMED_AT.matchEntire(detail)?.let { m ->
            val rest = m.groupValues[2].removePrefix(" · ")
            return w.s(R.string.al_for, clock(m.groupValues[1].toLong(), w.arabic)) + if (rest.isEmpty()) "" else " · " + stored(rest)
        }
        return stored(detail)
    }

    fun kindText(k: Kind): Int = when (k) {
        Kind.ARMED -> R.string.al_kind_armed
        Kind.FIRED -> R.string.al_kind_fired
        Kind.PLAYED -> R.string.al_kind_played
        Kind.NOTICE -> R.string.al_kind_notice
        Kind.SKIPPED -> R.string.al_kind_skipped
        Kind.FAILED -> R.string.al_kind_failed
    }

    /**
     * True when Android may hold back the app in the background (battery "Optimized", or
     * Samsung putting it to sleep). Unrestricted is what a dependable athan wants.
     */
    fun batteryRestricted(ctx: Context): Boolean =
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) != true
}
