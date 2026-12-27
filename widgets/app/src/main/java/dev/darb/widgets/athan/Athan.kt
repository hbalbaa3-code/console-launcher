package dev.darb.widgets.athan

import dev.darb.widgets.core.AlertMode
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.ui.MainActivity
import dev.darb.widgets.R
import dev.darb.widgets.core.Prayer
import dev.darb.widgets.core.PrayerCalc
import dev.darb.widgets.core.PrayerConfig
import dev.darb.widgets.core.DirectBoot
import dev.darb.widgets.core.Lang
import dev.darb.widgets.core.Words
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Prayer alerts. One exact alarm is armed at a time — the next prayer with an alert — and
 * each firing arms the following one. Sound alerts play in [AthanService] on the alarm
 * stream; Fajr uses its own recording when one has been chosen.
 */
object Athan {
    private const val TAG = "DarbWidgets/Athan"

    const val ACTION_FIRE = "dev.darb.widgets.athan.FIRE"
    const val ACTION_STOP = "dev.darb.widgets.athan.STOP"
    const val ACTION_PLAY = "dev.darb.widgets.athan.PLAY"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_MODE = "mode"
    /** Set only for previews from settings: which row started it ("regular", "fajr", "beep"). */
    const val EXTRA_TAG = "tag"
    const val EXTRA_AT = "at"
    const val EXTRA_24H = "use24h"

    const val CHANNEL_PLAYING = "athan_playing"
    const val CHANNEL_NOTICE = "prayer_notice"
    /** Same notice with no sound or vibration: in a call, or with the phone on silent. */
    const val CHANNEL_QUIET = "prayer_quiet"
    const val NOTIF_PLAYING = 21
    const val NOTIF_NOTICE = 22

    /** Firings later than this (inexact alarms, phone off) don't make a sound. */
    private const val STALE_MS = 10 * 60 * 1000L
    const val MAX_FILE_BYTES = 40L * 1024 * 1024

    private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    /** Which prayer is sounding right now (null when quiet); drives the STOP control. */
    private val _playing = MutableStateFlow<Prayer?>(null)
    val playing: StateFlow<Prayer?> = _playing.asStateFlow()
    private val _tag = MutableStateFlow<String?>(null)
    /** Which settings preview is playing, or null (nothing, or a real prayer alert). */
    val previewTag: StateFlow<String?> = _tag.asStateFlow()

    internal fun setPlaying(p: Prayer?, tag: String? = null) {
        _tag.value = if (p == null) null else tag
        _playing.value = p
    }

    /** The alert currently armed, for the settings readout. */
    private val _armed = MutableStateFlow<Pair<Prayer, LocalDateTime>?>(null)
    val armed: StateFlow<Pair<Prayer, LocalDateTime>?> = _armed.asStateFlow()

    // ---- Recordings --------------------------------------------------------------------

    /** Where the user's own recording is kept (empty or missing = the built-in one plays). */
    fun file(ctx: Context, fajr: Boolean): File = File(File(ctx.filesDir, "athan"), if (fajr) "fajr" else "athan")

    /** Where an athan comes from: the user's own file, or one built into the app. */
    sealed interface Recording {
        data class UserFile(val file: File) : Recording
        data class BuiltIn(val resId: Int) : Recording
    }

    /** How long a recorded athan takes to rise from [FADE_FLOOR] to full volume. */
    const val FADE_MS = 4_000L

    /** The share of full volume the athan starts at. */
    const val FADE_FLOOR = 0.12f

    /**
     * Player volume [elapsedMs] after the athan starts: [FADE_FLOOR] at 0, 1.0 from [FADE_MS],
     * eased (quadratic) because loudness is heard logarithmically.
     */
    fun fadeLevel(elapsedMs: Long): Float {
        val t = (elapsedMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
        return FADE_FLOOR + (1f - FADE_FLOOR) * t * t
    }

    /**
     * Which recording plays for [p]. Fajr: the user's Fajr file, else the built-in Fajr athan
     * (never the regular one: Fajr's athan has «الصلاة خير من النوم»). Other prayers: the
     * user's regular file, else the built-in regular athan. Pure, unit-tested.
     */
    fun choose(p: Prayer, userFajr: Boolean, userRegular: Boolean): String = when {
        p == Prayer.FAJR && userFajr -> "user_fajr"
        p == Prayer.FAJR -> "builtin_fajr"
        userRegular -> "user_regular"
        else -> "builtin_regular"
    }

    fun recordingFor(ctx: Context, p: Prayer): Recording {
        // The user's own files can't be read before the first unlock after a reboot.
        if (!DirectBoot.unlocked(ctx)) {
            return if (p == Prayer.FAJR) Recording.BuiltIn(R.raw.athan_fajr) else Recording.BuiltIn(R.raw.athan_regular)
        }
        val fajr = file(ctx, fajr = true).takeIf { it.length() > 0 }
        val regular = file(ctx, fajr = false).takeIf { it.length() > 0 }
        return when (choose(p, fajr != null, regular != null)) {
            "user_fajr" -> Recording.UserFile(fajr!!)
            "user_regular" -> Recording.UserFile(regular!!)
            "builtin_fajr" -> Recording.BuiltIn(R.raw.athan_fajr)
            else -> Recording.BuiltIn(R.raw.athan_regular)
        }
    }

    /** Copies a picked audio file into app storage. Returns its display name, or null on failure. */
    fun import(ctx: Context, uri: Uri, fajr: Boolean): String? = runCatching {
        val cr = ctx.contentResolver
        var name = "audio"
        var size = -1L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        if (size > MAX_FILE_BYTES) return null
        val dest = file(ctx, fajr)
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        cr.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } ?: return null
        if (tmp.length() == 0L || tmp.length() > MAX_FILE_BYTES) { tmp.delete(); return null }
        if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
        name
    }.onFailure { Log.w(TAG, "import failed", it) }.getOrNull()

    fun remove(ctx: Context, fajr: Boolean) { file(ctx, fajr).delete() }

    // ---- Scheduling ----------------------------------------------------------------------

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Next prayer with an alert after [now], looking up to three days ahead. */
    fun nextAlert(
        c: PrayerConfig,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<Prayer, LocalDateTime>? {
        if (c.alerts.all { it == AlertMode.OFF }) return null
        val after = now.plusSeconds(5)
        for (d in 0L..2L) {
            val day = PrayerCalc.day(now.toLocalDate().plusDays(d), c.lat, c.lng, c.params, zone)
            val hit = Prayer.entries
                .filter { c.alertFor(it) != AlertMode.OFF }
                .mapNotNull { p -> day.times[p]?.let { p to it } }
                .filter { it.second.isAfter(after) }
                .minByOrNull { it.second }
            if (hit != null) return hit
        }
        return null
    }

    private fun firePending(ctx: Context, p: Prayer?, atMillis: Long): PendingIntent {
        val i = Intent(ctx, AthanReceiver::class.java).setAction(ACTION_FIRE)
        if (p != null) i.putExtra(EXTRA_PRAYER, p.ordinal).putExtra(EXTRA_AT, atMillis)
        return PendingIntent.getBroadcast(ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Arms (or clears) the single alarm for the next alert. Safe to call any time. */
    fun schedule(ctx: Context, c: PrayerConfig = config(ctx)) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val next = nextAlert(c)
        if (next == null) {
            am.cancel(firePending(ctx, null, 0))
            _armed.value = null
            return
        }
        val at = next.second.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = firePending(ctx, next.first, at)
        var exact = canExact(ctx)
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (e: SecurityException) {
            exact = false
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        AthanLog.armed(ctx, next.first, at, exact)
        _armed.value = next
    }

    /** The prayer settings; before the first unlock after a reboot, their device-protected copy. */
    private fun config(ctx: Context): PrayerConfig {
        val app = ctx.applicationContext as WidgetsApp
        return if (app.ready) app.prayer.config.value else dev.darb.widgets.core.PrayerStore.bootConfig(ctx)
    }

    // ---- Firing ------------------------------------------------------------------------

    /** Called by the alarm. Decides how loud to be, then re-arms for the next prayer. */
    fun fire(ctx: Context, p: Prayer, atMillis: Long) {
        val c = config(ctx)
        val mode = c.alertFor(p)
        val now = System.currentTimeMillis()
        val stale = atMillis > 0 && now - atMillis > STALE_MS
        if (atMillis > 0) AthanLog.add(ctx, AthanLog.Kind.FIRED, p, AthanLog.lateness(atMillis, now))
        when {
            mode == AlertMode.OFF -> AthanLog.add(ctx, AthanLog.Kind.SKIPPED, p, "ALERT TURNED OFF")
            stale -> AthanLog.add(ctx, AthanLog.Kind.SKIPPED, p, "TOO LATE TO PLAY (OVER ${STALE_MS / 60_000} MIN)")
        }
        if (mode != AlertMode.OFF && !stale) alert(ctx, p, mode, c, atMillis)
        schedule(ctx, c)
        // The prayer that just came in now shows as "now" on the widgets.
        runCatching { dev.darb.widgets.widget.Widgets.updateAll(ctx) }
    }

    private fun alert(ctx: Context, p: Prayer, mode: String, c: PrayerConfig, atMillis: Long) {
        if (mode == AlertMode.NOTIFY) {
            notice(ctx, p, withSound = true, atMillis, c.use24h(ctx))
            AthanLog.add(ctx, AthanLog.Kind.NOTICE, p, "NOTIFICATION" + if (canNotify(ctx)) "" else " (BLOCKED: NOTIFICATIONS OFF)")
            return
        }
        val audio = ctx.getSystemService(AudioManager::class.java)
        val inCall = audio != null && audio.mode != AudioManager.MODE_NORMAL
        val silenced = c.respectSilent && audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
        if (inCall || silenced) {
            notice(ctx, p, withSound = false, atMillis, c.use24h(ctx))
            AthanLog.add(ctx, AthanLog.Kind.SKIPPED, p, if (inCall) "IN A CALL · SILENT NOTICE" else "PHONE ON SILENT · SILENT NOTICE")
            return
        }
        val started = runCatching {
            ctx.startForegroundService(
                Intent(ctx, AthanService::class.java).setAction(ACTION_PLAY)
                    .putExtra(EXTRA_PRAYER, p.ordinal).putExtra(EXTRA_MODE, mode)
                    .putExtra(EXTRA_AT, atMillis).putExtra(EXTRA_24H, c.use24h(ctx))
            )
        }
        // Background start refused (e.g. inexact alarm on Android 14+): at least tell them.
        if (started.isFailure) {
            Log.w(TAG, "athan service refused", started.exceptionOrNull())
            notice(ctx, p, withSound = true, atMillis, c.use24h(ctx))
            AthanLog.add(ctx, AthanLog.Kind.FAILED, p, "ANDROID REFUSED TO START PLAYBACK · NOTICE SHOWN")
        }
    }

    /** Preview from settings (always audible). */
    fun preview(ctx: Context, p: Prayer, mode: String, tag: String) {
        runCatching {
            ctx.startForegroundService(
                Intent(ctx, AthanService::class.java).setAction(ACTION_PLAY)
                    .putExtra(EXTRA_PRAYER, p.ordinal).putExtra(EXTRA_MODE, mode).putExtra(EXTRA_TAG, tag)
            )
        }
    }

    fun stop(ctx: Context) {
        runCatching { ctx.startService(Intent(ctx, AthanService::class.java).setAction(ACTION_STOP)) }
            .onFailure { ctx.stopService(Intent(ctx, AthanService::class.java)) }
    }

    // ---- Notifications -------------------------------------------------------------------

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val w = Words(Lang.context(ctx))
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PLAYING, w.s(R.string.channel_athan), NotificationManager.IMPORTANCE_HIGH).apply {
                description = w.s(R.string.channel_athan_desc)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_NOTICE, w.s(R.string.channel_prayer_time), NotificationManager.IMPORTANCE_HIGH).apply {
                description = w.s(R.string.channel_prayer_time_desc)
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_QUIET, w.s(R.string.channel_prayer_quiet), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = w.s(R.string.channel_prayer_quiet_desc)
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    /** "Asr · 15:12": the prayer and its own time (when the alarm was set for, else now). */
    fun title(ctx: Context, p: Prayer, atMillis: Long = 0L, use24h: Boolean = true): String {
        val t = java.time.Instant.ofEpochMilli(if (atMillis > 0) atMillis else System.currentTimeMillis())
            .atZone(ZoneId.systemDefault()).toLocalTime()
        val w = Words(Lang.context(ctx))
        return w.s(R.string.notice_title, w.prayer(p), w.time(t, use24h))
    }

    fun body(ctx: Context): String = Words(Lang.context(ctx)).s(R.string.notice_body)

    fun playingBody(ctx: Context): String = Words(Lang.context(ctx)).s(R.string.notice_playing)

    fun stopLabel(ctx: Context): String = Words(Lang.context(ctx)).s(R.string.stop)

    /** The notification tint: the phone's own accent colour (Material You) where it has one. */
    fun tint(ctx: Context): Int = ctx.getColor(R.color.notice_tint)

    private fun notice(ctx: Context, p: Prayer, withSound: Boolean, atMillis: Long = 0L, use24h: Boolean = true) {
        ensureChannels(ctx)
        if (!canNotify(ctx)) return
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        // A separate channel for the silent notice: setOnlyAlertOnce only quiets updates of a
        // notice already showing, so on the sound channel a "silent" notice still rang in a call.
        val n = Notification.Builder(ctx, if (withSound) CHANNEL_NOTICE else CHANNEL_QUIET)
            .setSmallIcon(R.drawable.ic_stat_prayer)
            .setContentTitle(title(ctx, p, atMillis, use24h))
            .setContentText(body(ctx))
            .setColor(tint(ctx))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(!withSound)
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(NOTIF_NOTICE, n)
    }

    // ---- Beep ----------------------------------------------------------------------------

    const val BEEP_RATE = 22050

    /** "pip · pip · peep", twice: short square-ish tones with soft edges so they don't click. */
    fun beepPcm(): ShortArray {
        val parts = ArrayList<ShortArray>()
        fun tone(hz: Double, ms: Int) {
            val n = BEEP_RATE * ms / 1000
            val edge = BEEP_RATE * 6 / 1000
            parts += ShortArray(n) { i ->
                val env = min(1.0, min(i, n - 1 - i).toDouble() / edge)
                val t = i.toDouble() / BEEP_RATE
                // Fundamental + a little third harmonic: brighter, more "terminal" than a pure sine.
                val v = sin(2 * PI * hz * t) * 0.8 + sin(2 * PI * hz * 3 * t) * 0.15
                (v * env * 0.55 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        fun gap(ms: Int) { parts += ShortArray(BEEP_RATE * ms / 1000) }
        repeat(2) {
            tone(1318.5, 110); gap(90)
            tone(1318.5, 110); gap(90)
            tone(1760.0, 260); gap(650)
        }
        val out = ShortArray(parts.sumOf { it.size })
        var o = 0
        for (p in parts) { p.copyInto(out, o); o += p.size }
        return out
    }
}
