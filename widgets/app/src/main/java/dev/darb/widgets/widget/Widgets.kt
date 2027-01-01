package dev.darb.widgets.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import dev.darb.widgets.R
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.core.AlertMode
import dev.darb.widgets.core.DirectBoot
import dev.darb.widgets.core.Hijri
import dev.darb.widgets.core.HourPoint
import dev.darb.widgets.core.Lang
import dev.darb.widgets.core.OutlookLine
import dev.darb.widgets.core.Prayer
import dev.darb.widgets.core.PrayerCalc
import dev.darb.widgets.core.PrayerConfig
import dev.darb.widgets.core.Sky
import dev.darb.widgets.core.Weather
import dev.darb.widgets.core.WeatherData
import dev.darb.widgets.core.Words
import dev.darb.widgets.ui.MainActivity
import java.time.LocalDateTime
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.roundToInt

/** The prayer widget: next prayer, time left, and the day's five times when there is room. */
class PrayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.updateAll(context)

    override fun onEnabled(context: Context) = Widgets.updateAll(context)
}

/** The weather widget: now, high and low, the heads-up line and the next hours when there is room. */
class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.updateAll(context)
        WeatherJob.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.updateAll(context)

    override fun onEnabled(context: Context) {
        WeatherJob.schedule(context)
        WeatherJob.runNow(context)
    }

    override fun onDisabled(context: Context) = WeatherJob.cancel(context)
}

/** The minute tick: the countdown and "now" change by the minute while the screen is on. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Widgets.updateAll(context)
}

/** The weather widget's update button: fetch now, whatever the age of the last reading. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!DirectBoot.unlocked(context)) return
        val app = context.applicationContext
        val done = goAsync()
        // The fetch runs on its own; the broadcast is let go after a few seconds at most, so a
        // slow network never holds it past Android's limit (that would close the app).
        val work = UPDATES.launch { WeatherJob.update(app) }
        UPDATES.launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(7_000L) { work.join() }
            } finally {
                done.finish()
            }
        }
    }

    private companion object {
        val UPDATES = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    }
}

object Widgets {
    private const val ACTION_TICK = "dev.darb.widgets.TICK"
    private const val ACTION_UPDATE = "dev.darb.widgets.UPDATE"

    /**
     * The four shapes: a small square, a one-row strip, a wide card without its bottom row
     * (the five times, or the next hours), and the full wide card.
     */
    enum class Shape { SMALL, STRIP, MEDIUM, WIDE }

    /**
     * How much the widgets' text follows the phone's font size: fully up to 15% larger, no
     * further, so the biggest settings make the text larger without pushing lines out of the
     * widget's cells (One UI's own widgets don't grow past their cells either).
     */
    fun textScale(c: Context): Float = c.resources.configuration.fontScale.coerceIn(0.85f, 1.15f)

    /** How much taller a widget's lines run than at normal size: font size, and Arabic's taller lines. */
    private fun lineScale(c: Context): Float = textScale(c) * (if (Words(c).arabic) 1.1f else 1f)

    /** The size (dp) each shape needs; a widget shorter than the wide card's gets the medium one. */
    /**
     * The sizes the launcher chooses between as the widget is resized, each drawn for its own
     * height: [Tier.h] is that height at the normal font size, so each layout can fill it with
     * more of Darb's content and bigger type instead of leaving an empty band.
     */
    data class Tier(val shape: Shape, val w: Float, val h: Float)

    private val TALL = floatArrayOf(150f, 165f, 195f, 230f, 270f, 320f, 390f)

    private fun tiers(wide: Float): List<Tier> = buildList {
        add(Tier(Shape.SMALL, 100f, 100f))
        add(Tier(Shape.SMALL, 100f, 150f))
        add(Tier(Shape.SMALL, 100f, 210f))
        add(Tier(Shape.STRIP, 200f, 40f))
        add(Tier(Shape.MEDIUM, 200f, 100f))
        add(Tier(Shape.MEDIUM, 200f, 120f))
        add(Tier(Shape.WIDE, 200f, wide))
        TALL.filter { it > wide }.forEach { add(Tier(Shape.WIDE, 200f, it)) }
    }

    /** Text is big enough (font size, Arabic) that the small prayer widget drops its label. */
    private fun big(c: Context): Boolean = lineScale(c) >= 1.2f

    /** Sets a text size (sp at the normal font size) with [textScale] applied. */
    private fun RemoteViews.size(c: Context, id: Int, sp: Float) =
        setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_DIP, sp * textScale(c))

    fun prayerIds(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, PrayerWidget::class.java))

    fun weatherIds(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, WeatherWidget::class.java))

    /** True while the update button's fetch runs, so the button shows it is working. */
    @Volatile var updating = false

    /** Redraws every placed widget from the saved settings and the last weather reading. */
    fun updateAll(ctx: Context) {
        // Before the first unlock after a restart the settings can't be read; the widgets keep
        // what they last showed, and the boot-completed broadcast redraws them.
        if (!DirectBoot.unlocked(ctx)) return
        val app = ctx.applicationContext as WidgetsApp
        val mgr = AppWidgetManager.getInstance(ctx)
        val prayer = prayerIds(ctx)
        val weather = weatherIds(ctx)
        val c = Lang.context(ctx)
        val cfg = app.prayer.config.value
        val now = LocalDateTime.now()
        for (id in prayer) runCatching { mgr.updateAppWidget(id, views(c, mgr, id, 140f) { t -> prayerViews(c, cfg, now, t) }) }
        val data = app.weather.state.value.data
        for (id in weather) runCatching { mgr.updateAppWidget(id, views(c, mgr, id, 150f) { t -> weatherViews(c, cfg, data, now, t) }) }
        scheduleTick(ctx, prayer.isNotEmpty() || weather.isNotEmpty())
    }

    /** One set of views per size on Android 12+ (the launcher picks as it resizes); older: by the widget's size now. */
    private fun views(c: Context, mgr: AppWidgetManager, id: Int, wide: Float, build: (Tier) -> RemoteViews): RemoteViews {
        val f = lineScale(c).coerceAtLeast(1f)
        val all = tiers(wide)
        val key = { t: Tier -> SizeF(t.w, if (t.shape == Shape.SMALL && t.h == 100f) t.h else t.h * f) }
        return if (Build.VERSION.SDK_INT >= 31) {
            RemoteViews(all.associate { t -> key(t) to build(t) })
        } else {
            val o = mgr.getAppWidgetOptions(id)
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110).toFloat()
            val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110).toFloat()
            val fits = all.filter { t -> key(t).let { w >= it.width && h >= it.height } }
            build(fits.maxByOrNull { key(it).width * 1000 + key(it).height } ?: all.first { it.shape == Shape.STRIP })
        }
    }

    /** Text colour by Darb's level: red to take care, accent to plan for, plain otherwise. */
    private fun RemoteViews.tone(c: Context, id: Int, level: Int) {
        val res = when (level) { 2 -> R.color.w_warn; 1 -> R.color.w_accent; else -> R.color.w_text2 }
        if (Build.VERSION.SDK_INT >= 31) setColorStateList(id, "setTextColor", res) else setTextColor(id, c.getColor(res))
    }

    /** The prayer widget opens the app at its athan settings. */
    private fun openAthan(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SECTION, MainActivity.SECTION_ATHAN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The qibla on the prayer widget opens Darb's qibla compass. */
    private fun openQibla(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 3,
        Intent(ctx, dev.darb.widgets.ui.QiblaActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private var dialCache: Pair<Int, android.graphics.Bitmap>? = null

    /**
     * The widget's small qibla dial: a ring with north marked at the top and the arrow at the
     * qibla's bearing, drawn white and tinted by the widget's accent. One bitmap, shared by
     * every size of the widget.
     */
    fun qiblaDial(c: Context, bearing: Int): android.graphics.Bitmap {
        dialCache?.let { (b, bmp) -> if (b == bearing) return bmp }
        val px = (20 * c.resources.displayMetrics.density).roundToInt().coerceAtLeast(24)
        val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bmp)
        val r = px / 2f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = px * 0.07f
        paint.alpha = 150
        cv.drawCircle(r, r, r - paint.strokeWidth, paint)
        // North: a short tick at the top of the ring.
        paint.alpha = 255
        paint.strokeWidth = px * 0.09f
        cv.drawLine(r, px * 0.04f, r, px * 0.2f, paint)
        // The arrow to the qibla.
        cv.save()
        cv.rotate(bearing.toFloat(), r, r)
        paint.style = android.graphics.Paint.Style.FILL
        val tip = android.graphics.Path().apply {
            moveTo(r, px * 0.16f)
            lineTo(r - px * 0.15f, r + px * 0.05f)
            lineTo(r, r - px * 0.04f)
            lineTo(r + px * 0.15f, r + px * 0.05f)
            close()
        }
        cv.drawPath(tip, paint)
        cv.drawCircle(r, r, px * 0.07f, paint)
        cv.restore()
        dialCache = bearing to bmp
        return bmp
    }

    /** The weather widget opens up into the full weather sheet. */
    private fun openWeather(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 1,
        Intent(ctx, dev.darb.widgets.ui.WeatherActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The weather widget's own update button. */
    private fun updateWeather(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 2, Intent(ctx, UpdateReceiver::class.java).setAction(ACTION_UPDATE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** How far the time has run from the last prayer to the next one, 0..1000. */
    fun progress(cfg: PrayerConfig, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Int {
        val params = cfg.params
        val next = PrayerCalc.next(now, cfg.lat, cfg.lng, params, zone).at
        val today = PrayerCalc.day(now.toLocalDate(), cfg.lat, cfg.lng, params, zone).times
        val prev = today.values.filter { !it.isAfter(now) }.maxOrNull()
            ?: PrayerCalc.day(now.toLocalDate().minusDays(1), cfg.lat, cfg.lng, params, zone).times.getValue(Prayer.ISHA)
        val total = java.time.Duration.between(prev, next).seconds.coerceAtLeast(1)
        val done = java.time.Duration.between(prev, now).seconds.coerceIn(0, total)
        return (done * 1000 / total).toInt()
    }

    /** Arabic runs right to left on the widget even when the phone's own language doesn't. */
    private fun direction(rv: RemoteViews, w: Words) {
        rv.setInt(android.R.id.background, "setLayoutDirection", if (w.arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR)
    }

    // ---- Prayer ----------------------------------------------------------------------------

    /** What the prayer widget says right now (pure, unit-tested through [prayerState]). */
    data class PrayerState(
        val label: String,
        val name: String,
        val count: String,
        val time: String,
        val sound: Boolean,
        val notify: Boolean,
        val next: Prayer,
        val times: List<String>,
    )

    fun prayerState(w: Words, cfg: PrayerConfig, now: LocalDateTime, use24h: Boolean, zone: ZoneId = ZoneId.systemDefault()): PrayerState {
        val params = cfg.params
        val day = PrayerCalc.day(now.toLocalDate(), cfg.lat, cfg.lng, params, zone)
        val next = PrayerCalc.next(now, cfg.lat, cfg.lng, params, zone)
        val recent = PrayerCalc.recent(day.times, now)
        // After Isha the row already shows tomorrow's times, the day the next prayer is on.
        val rowDay = if (next.at.toLocalDate().isAfter(now.toLocalDate()) && recent == null)
            PrayerCalc.day(next.at.toLocalDate(), cfg.lat, cfg.lng, params, zone) else day
        val rowTimes = Prayer.entries.map { p -> w.digits(rowDay.times.getValue(p).toLocalTime().let { t -> dev.darb.widgets.core.Text.clock(t, use24h, "") }) }
        val mode = cfg.alertFor(next.prayer)
        return if (recent != null) {
            PrayerState(
                label = w.s(R.string.prayer_time_now),
                name = w.prayer(recent.first),
                count = w.s(R.string.count_now),
                time = w.s(R.string.next_in, w.prayer(next.prayer), w.span(next.minutesLeft)),
                sound = false, notify = false,
                next = recent.first,
                times = rowTimes,
            )
        } else {
            PrayerState(
                label = w.s(R.string.next_prayer),
                name = w.prayer(next.prayer),
                count = w.s(R.string.count_in, w.span(next.minutesLeft)),
                time = w.time(next.at, use24h),
                sound = mode == AlertMode.ATHAN || mode == AlertMode.BEEP,
                notify = mode == AlertMode.NOTIFY,
                next = next.prayer,
                times = rowTimes,
            )
        }
    }

    private val CELL = intArrayOf(R.id.p0, R.id.p1, R.id.p2, R.id.p3, R.id.p4)
    private val CELL_NAME = intArrayOf(R.id.p0_n, R.id.p1_n, R.id.p2_n, R.id.p3_n, R.id.p4_n)
    private val CELL_TIME = intArrayOf(R.id.p0_t, R.id.p1_t, R.id.p2_t, R.id.p3_t, R.id.p4_t)

    private val ROW = intArrayOf(R.id.p_r0, R.id.p_r1, R.id.p_r2, R.id.p_r3, R.id.p_r4, R.id.p_r5)
    private val ROW_NAME = intArrayOf(R.id.p_r0_n, R.id.p_r1_n, R.id.p_r2_n, R.id.p_r3_n, R.id.p_r4_n, R.id.p_r5_n)
    private val ROW_TIME = intArrayOf(R.id.p_r0_t, R.id.p_r1_t, R.id.p_r2_t, R.id.p_r3_t, R.id.p_r4_t, R.id.p_r5_t)

    /** From this height the day shows as a list of six (Darb's times with sunrise). */
    private const val LIST_FROM = 270f

    /** Sunrise and the last third of the night, from Darb's prayer details. */
    private fun nightLine(w: Words, cfg: PrayerConfig, now: LocalDateTime, use24h: Boolean, sunrise: Boolean): String {
        val p = cfg.params
        val third = w.s(R.string.p_last_third, w.time(PrayerCalc.lastThird(now, cfg.lat, cfg.lng, p), use24h))
        if (!sunrise) return third
        val rise = PrayerCalc.day(now.toLocalDate(), cfg.lat, cfg.lng, p, ZoneId.systemDefault()).sunrise
        return w.s(R.string.joined, w.s(R.string.p_sunrise, w.time(rise, use24h)), third)
    }

    private fun prayerViews(c: Context, cfg: PrayerConfig, now: LocalDateTime, t: Tier): RemoteViews {
        val shape = t.shape
        val w = Words(c)
        val use24h = cfg.use24h(c)
        val s = prayerState(w, cfg, now, use24h)
        val list = shape == Shape.WIDE && t.h >= LIST_FROM
        val layout = when {
            list -> R.layout.prayer_tall
            shape == Shape.SMALL -> R.layout.prayer_small
            shape == Shape.STRIP -> R.layout.prayer_strip
            shape == Shape.MEDIUM -> R.layout.prayer_medium
            else -> R.layout.prayer_wide
        }
        // Type grows with the height the widget has, so a taller widget is fuller, not emptier.
        val k = when (shape) {
            Shape.SMALL -> when { t.h >= 210f -> 1.4f; t.h >= 150f -> 1.2f; else -> 1f }
            Shape.WIDE -> if (list) (1f + (t.h - LIST_FROM) / 320f).coerceAtMost(1.3f) else (1f + (t.h - 140f) / 220f).coerceIn(1f, 1.3f)
            else -> 1f
        }.let { if (big(c)) minOf(it, 1.1f) else it }
        val kRow = minOf(k, 1.15f)
        val extra = list || (shape == Shape.WIDE && t.h >= 150f) || (shape == Shape.MEDIUM && (big(c) || t.h >= 120f))
        val rv = RemoteViews(c.packageName, layout)
        direction(rv, w)
        rv.size(c, R.id.p_label, 12f * k.coerceAtMost(1.2f))
        rv.size(c, R.id.p_name, if (shape == Shape.STRIP) 15f else 24f * k)
        rv.size(c, R.id.p_count, when (shape) { Shape.SMALL -> 14f * kRow; Shape.STRIP -> 13f; else -> 15f * kRow })
        rv.size(c, R.id.p_time, 13f * kRow)
        rv.size(c, R.id.p_hijri, 12f * k.coerceAtMost(1.2f))
        rv.size(c, R.id.p_place, 12f * k.coerceAtMost(1.2f))
        rv.setTextViewText(R.id.p_name, s.name)
        rv.setTextViewText(R.id.p_count, s.count)
        rv.setTextViewText(R.id.p_time, s.time)
        if (shape == Shape.SMALL || shape == Shape.MEDIUM) rv.setTextViewText(R.id.p_label, s.label)
        if (shape == Shape.SMALL) rv.setViewVisibility(R.id.p_head, if (big(c) && t.h < 150f) View.GONE else View.VISIBLE)
        rv.setViewVisibility(R.id.p_alert, if (s.sound || s.notify) View.VISIBLE else View.GONE)
        rv.setImageViewResource(R.id.p_alert, if (s.sound) R.drawable.ic_alert_sound else R.drawable.ic_alert_notify)
        if (shape == Shape.WIDE && !list) {
            for (i in 0 until 5) {
                rv.size(c, CELL_NAME[i], 12f * k.coerceAtMost(1.25f)); rv.size(c, CELL_TIME[i], 13f * k)
                rv.setTextViewText(CELL_NAME[i], w.prayer(Prayer.entries[i]))
                rv.setTextViewText(CELL_TIME[i], s.times[i])
                rv.setInt(CELL[i], "setBackgroundResource", if (Prayer.entries[i] == s.next) R.drawable.w_chip else R.drawable.w_none)
                val pad = (4f + 6f * (k - 1f) / 0.3f).toInt()
                rv.setViewPadding(CELL[i], 0, dp(c, pad), 0, dp(c, pad))
            }
        }
        if (list) {
            val p = cfg.params
            val nextAt = PrayerCalc.next(now, cfg.lat, cfg.lng, p, ZoneId.systemDefault()).at
            val dayOf = if (nextAt.toLocalDate().isAfter(now.toLocalDate()) && PrayerCalc.recent(PrayerCalc.day(now.toLocalDate(), cfg.lat, cfg.lng, p, ZoneId.systemDefault()).times, now) == null) nextAt.toLocalDate() else now.toLocalDate()
            val day = PrayerCalc.day(dayOf, cfg.lat, cfg.lng, p, ZoneId.systemDefault())
            val names = listOf(w.prayer(Prayer.FAJR), w.s(R.string.sunrise_name)) + Prayer.entries.drop(1).map { w.prayer(it) }
            val times = listOf(day.times.getValue(Prayer.FAJR), day.sunrise) + Prayer.entries.drop(1).map { day.times.getValue(it) }
            val nextRow = when (s.next) { Prayer.FAJR -> 0; else -> s.next.ordinal + 1 }
            for (i in 0 until 6) {
                rv.size(c, ROW_NAME[i], 15f * k); rv.size(c, ROW_TIME[i], 15f * k)
                rv.setTextViewText(ROW_NAME[i], names[i])
                rv.setTextViewText(ROW_TIME[i], w.time(times[i], use24h))
                rv.setInt(ROW[i], "setBackgroundResource", if (i == nextRow) R.drawable.w_chip else R.drawable.w_none)
            }
        }
        if (shape == Shape.WIDE || shape == Shape.MEDIUM) {
            val hijri = if (cfg.showHijri) Hijri.label(w, now.toLocalDate(), cfg.hijriAdjust) else ""
            rv.setTextViewText(R.id.p_hijri, hijri)
            rv.setViewVisibility(R.id.p_hijri, if (hijri.isEmpty()) View.GONE else View.VISIBLE)
            rv.setTextViewText(R.id.p_place, placeName(w, cfg))
            // Darb's qibla: the bearing from north for the prayer place; a tap opens its compass.
            val qibla = dev.darb.widgets.core.Qibla.bearing(cfg.lat, cfg.lng).roundToInt()
            rv.setImageViewBitmap(R.id.p_qibla_i, qiblaDial(c, qibla))
            if (Build.VERSION.SDK_INT >= 31) rv.setColorStateList(R.id.p_qibla_i, "setImageTintList", R.color.w_accent)
            else rv.setInt(R.id.p_qibla_i, "setColorFilter", c.getColor(R.color.w_accent))
            rv.size(c, R.id.p_qibla_t, 12f * kRow.coerceAtMost(1.2f))
            rv.setTextViewText(R.id.p_qibla_t, w.s(R.string.qibla_short, qibla.toString()))
            rv.setContentDescription(R.id.p_qibla, w.s(R.string.qibla_desc, qibla.toString()))
            rv.setOnClickPendingIntent(R.id.p_qibla, openQibla(c))
            rv.setViewVisibility(R.id.p_extra, if (extra) View.VISIBLE else View.GONE)
            if (shape == Shape.MEDIUM) rv.setViewVisibility(R.id.p_gap, if (extra) View.GONE else View.VISIBLE)
            if (extra) {
                rv.size(c, R.id.p_extra, 13f * kRow)
                rv.setTextViewText(R.id.p_extra, nightLine(w, cfg, now, use24h, sunrise = !list))
            }
        }
        if (shape != Shape.STRIP) rv.setProgressBar(R.id.p_prog, 1000, progress(cfg, now), false)
        // At big text the small shape keeps the time and drops the bar.
        if (shape == Shape.SMALL) rv.setViewVisibility(R.id.p_prog, if (big(c) && t.h < 150f) View.GONE else View.VISIBLE)
        rv.setContentDescription(android.R.id.background, listOf(s.label, s.name, s.count, s.time).joinToString(", "))
        rv.setOnClickPendingIntent(android.R.id.background, openAthan(c))
        return rv
    }

    private fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun placeName(w: Words, cfg: PrayerConfig): String = when {
        !cfg.located -> w.s(R.string.cairo)
        cfg.place != null -> cfg.place.substringAfterLast(" · ")
        else -> w.coords(cfg.lat, cfg.lng)
    }

    // ---- Weather ---------------------------------------------------------------------------

    fun skyText(sky: Sky): Int = when (sky) {
        Sky.CLEAR -> R.string.sky_clear
        Sky.FAIR -> R.string.sky_fair
        Sky.CLOUD -> R.string.sky_cloud
        Sky.FOG -> R.string.sky_fog
        Sky.HAZE -> R.string.sky_haze
        Sky.DUST -> R.string.sky_dust
        Sky.DRIZZLE -> R.string.sky_drizzle
        Sky.RAIN -> R.string.sky_rain
        Sky.SHOWERS -> R.string.sky_showers
        Sky.SNOW -> R.string.sky_snow
        Sky.STORM -> R.string.sky_storm
    }

    fun skyIcon(sky: Sky, day: Boolean): Int = when (sky) {
        Sky.CLEAR -> if (day) R.drawable.ic_w_clear_day else R.drawable.ic_w_clear_night
        Sky.FAIR -> if (day) R.drawable.ic_w_fair_day else R.drawable.ic_w_fair_night
        Sky.CLOUD -> R.drawable.ic_w_cloud
        Sky.FOG -> R.drawable.ic_w_fog
        Sky.HAZE -> R.drawable.ic_w_haze
        Sky.DUST -> R.drawable.ic_w_dust
        Sky.DRIZZLE -> R.drawable.ic_w_drizzle
        Sky.RAIN -> R.drawable.ic_w_rain
        Sky.SHOWERS -> if (day) R.drawable.ic_w_showers else R.drawable.ic_w_rain
        Sky.SNOW -> R.drawable.ic_w_snow
        Sky.STORM -> R.drawable.ic_w_storm
    }

    /** Darb's heads-up patterns, each with its own words here in English and Arabic. */
    private val OUTLOOK_TEXT: Map<String, Int> = mapOf(
        "AIR POOR {0}–{1} · GO EASY OUTDOORS" to R.string.air_poor,
        "AIR VERY UNHEALTHY {0}–{1} · STAY IN, MASK OUT" to R.string.air_very_unhealthy,
        "DOWN TO {0}° BY {1} · A LAYER FOR LATER" to R.string.down_to,
        "DUST {0}–{1} · MASK, SHUT WINDOWS" to R.string.dust_range,
        "DUSTY NOW · UNTIL {0} · MASK" to R.string.dusty_now,
        "FOG UNTIL {0} · DRIVE CAREFULLY" to R.string.fog_until,
        "FOG {0}–{1} · DRIVE CAREFULLY" to R.string.fog_range,
        "HAZY {0}–{1} · ASTHMA? INHALER CLOSE" to R.string.hazy,
        "RAIN NOW · CLEARS BY {0}" to R.string.rain_now,
        "RAIN ON AND OFF ALL DAY · UMBRELLA" to R.string.rain_all_day,
        "RAIN {0}–{1} · {2}% · UMBRELLA" to R.string.rain_range,
        "STORMS NOW · UNTIL {0} · STAY IN" to R.string.storms_now,
        "STORMS {0}–{1} · STAY IN" to R.string.storms_range,
        "UP TO {0}° BY {1} · A LAYER TO TAKE OFF" to R.string.up_to,
        "UV {0} AT {1} · SHADE AT MIDDAY" to R.string.uv_shade,
        "UV {0} AT {1} · SUNSCREEN, AVOID MIDDAY SUN" to R.string.uv_avoid,
        "UV {0} AT {1} · SUNSCREEN, HAT" to R.string.uv_hat,
        "WINDY FROM {0} · GUSTS {1} KM/H" to R.string.windy,
        "FEELS {0}° · COAT, COVER HANDS AND EARS" to R.string.wear0,
        "FEELS {0}° · WARM JACKET" to R.string.wear1,
        "FEELS {0}° · LIGHT JACKET OR SWEATER" to R.string.wear2,
        "FEELS {0}° · LONG SLEEVES OR A LIGHT LAYER" to R.string.wear3,
        "FEELS {0}° · T-SHIRT WEATHER" to R.string.wear4,
        "FEELS {0}° · LIGHT CLOTHES, WATER, SHADE" to R.string.wear5,
        "FEELS {0}° · AVOID THE MIDDAY SUN, WATER" to R.string.wear6,
    )

    fun outlookText(key: String): Int? = OUTLOOK_TEXT[key]

    /** Every pattern Darb's outlook can give has words here (checked by a unit test). */
    val outlookKeys: Set<String> get() = OUTLOOK_TEXT.keys

    fun lineText(w: Words, line: OutlookLine): String =
        outlookText(line.text)?.let { w.s(it, *line.args.toTypedArray()) } ?: ""

    /** Darb's outlook for the hours ahead, its times in the app's clock ("tmrw 09:00" for tomorrow). */
    fun outlook(w: Words, data: WeatherData, now: LocalDateTime, use24h: Boolean): dev.darb.widgets.core.Outlook {
        val today = now.toLocalDate()
        val clock = { t: LocalDateTime ->
            val h = w.hour(t, use24h)
            if (t.toLocalDate().isAfter(today)) w.c.getString(R.string.tomorrow_at).replace("{0}", h) else h
        }
        val end = { t: LocalDateTime -> w.hour(t, use24h) }
        return Weather.outlook(data, now, clock, end)
    }

    /** The heads-up that matters most today, as the widget shows it, and how many more wait in the sheet. */
    fun headsUp(w: Words, data: WeatherData, now: LocalDateTime, use24h: Boolean): OutlookLine? =
        Weather.homeLines(outlook(w, data, now, use24h).lines).first.firstOrNull()

    /** Daytime for an hour, from the day's sunrise and sunset (6 to 18 when they're missing). */
    fun isDay(data: WeatherData, at: LocalDateTime): Boolean {
        val d = data.days.firstOrNull { it.date == at.toLocalDate() }
        val rise = d?.sunrise ?: at.toLocalDate().atTime(6, 0)
        val set = d?.sunset ?: at.toLocalDate().atTime(18, 0)
        return !at.isBefore(rise) && at.isBefore(set)
    }

    /** The hourly strip: every second hour from the next one, six of them (12 hours). */
    fun stripHours(data: WeatherData, now: LocalDateTime): List<HourPoint> {
        val from = now.withMinute(0).withSecond(0).withNano(0).plusHours(1)
        return data.hours.filter { !it.at.isBefore(from) }.filterIndexed { i, _ -> i % 2 == 0 }.take(6)
    }

    private val H_T = intArrayOf(R.id.h0_t, R.id.h1_t, R.id.h2_t, R.id.h3_t, R.id.h4_t, R.id.h5_t)
    private val H_I = intArrayOf(R.id.h0_i, R.id.h1_i, R.id.h2_i, R.id.h3_i, R.id.h4_i, R.id.h5_i)
    private val H_V = intArrayOf(R.id.h0_v, R.id.h1_v, R.id.h2_v, R.id.h3_v, R.id.h4_v, R.id.h5_v)
    private val LINES = intArrayOf(R.id.w_line0, R.id.w_line1, R.id.w_line2, R.id.w_line3)

    private val DAY = intArrayOf(R.id.w_d0, R.id.w_d1, R.id.w_d2, R.id.w_d3, R.id.w_d4)
    private val DAY_N = intArrayOf(R.id.d0_n, R.id.d1_n, R.id.d2_n, R.id.d3_n, R.id.d4_n)
    private val DAY_I = intArrayOf(R.id.d0_i, R.id.d1_i, R.id.d2_i, R.id.d3_i, R.id.d4_i)
    private val DAY_LO = intArrayOf(R.id.d0_lo, R.id.d1_lo, R.id.d2_lo, R.id.d3_lo, R.id.d4_lo)
    private val DAY_HI = intArrayOf(R.id.d0_hi, R.id.d1_hi, R.id.d2_hi, R.id.d3_hi, R.id.d4_hi)
    private val DAY_BAR = intArrayOf(R.id.d0_bar, R.id.d1_bar, R.id.d2_bar, R.id.d3_bar, R.id.d4_bar)
    private val DAY_R = intArrayOf(R.id.d0_r, R.id.d1_r, R.id.d2_r, R.id.d3_r, R.id.d4_r)

    /**
     * What the weather widget fits at a height (dp at the normal font size): how many of
     * Darb's heads-ups, week rows and the sun line, and how much the type grows to use the
     * rest. Pure, so the robot and the tests can check that no band is left.
     */
    data class WeatherFill(val lines: Int, val days: Int, val sun: Boolean, val k: Float)

    fun weatherFill(shape: Shape, h: Float, lineCount: Int, dayCount: Int, hasSun: Boolean): WeatherFill {
        if (shape == Shape.SMALL || shape == Shape.STRIP) return WeatherFill(0, 0, false, if (shape == Shape.SMALL) (h / 100f).coerceIn(1f, 1.35f) else 1f)
        val hours = shape == Shape.WIDE
        var left = h - 24f - 44f - (if (hours) 38f else 0f)
        var lines = 0
        while (lines < minOf(lineCount, 4) && left >= 21f) { lines++; left -= 21f }
        var days = 0
        if (hours && left >= 52f) while (days < minOf(dayCount, 5) && left >= 26f) { days++; left -= 26f }
        val sun = hours && days > 0 && hasSun && left >= 23f
        if (sun) left -= 23f
        val text = 44f + (if (hours) 38f else 0f) + 16f * lines + 22f * days + (if (sun) 17f else 0f)
        val k = (1f + left.coerceAtLeast(0f) / text).coerceIn(1f, 1.3f)
        return WeatherFill(lines, days, sun, k)
    }

    private fun weatherViews(c: Context, cfg: PrayerConfig, data: WeatherData?, now: LocalDateTime, t: Tier): RemoteViews {
        val shape = t.shape
        val w = Words(c)
        val use24h = cfg.use24h(c)
        val layout = when (shape) {
            Shape.SMALL -> R.layout.weather_small
            Shape.STRIP -> R.layout.weather_strip
            Shape.MEDIUM -> R.layout.weather_medium
            Shape.WIDE -> R.layout.weather_wide
        }
        val rv = RemoteViews(c.packageName, layout)
        direction(rv, w)
        rv.setOnClickPendingIntent(android.R.id.background, openWeather(c))
        rv.setOnClickPendingIntent(R.id.w_refresh, updateWeather(c))
        val busy = updating || (c.applicationContext as WidgetsApp).weather.state.value.loading
        rv.setViewVisibility(R.id.w_refresh, if (busy) View.INVISIBLE else View.VISIBLE)
        rv.setViewVisibility(R.id.w_busy, if (busy) View.VISIBLE else View.GONE)
        val lines = data?.let { outlook(w, it, now, use24h).lines }.orEmpty()
        val fill = weatherFill(shape, t.h, lines.size, data?.days?.size ?: 0, data?.today?.sunrise != null)
        // Height grows the type; a row's width doesn't, so lines grow less, and not at big text.
        val k = if (big(c)) minOf(fill.k, 1.05f) else fill.k
        val kRow = minOf(k, 1.15f)
        rv.size(c, R.id.w_temp, if (shape == Shape.STRIP) 24f else 32f * k)
        rv.size(c, R.id.w_sky, 14f * kRow)
        rv.size(c, R.id.w_hilo, 13f * kRow)
        rv.size(c, R.id.w_place, 12f * k.coerceAtMost(1.2f))
        LINES.forEach { rv.size(c, it, 13f * kRow) }
        for (i in 0 until 6) { rv.size(c, H_T[i], 11f * kRow); rv.size(c, H_V[i], 13f * kRow) }
        if (shape == Shape.WIDE || shape == Shape.MEDIUM) rv.setTextViewText(R.id.w_place, placeName(w, cfg))
        if (data == null) {
            rv.setTextViewText(R.id.w_temp, "")
            rv.setTextViewText(R.id.w_sky, w.s(R.string.weather_waiting))
            rv.setTextViewText(R.id.w_hilo, "")
            rv.setImageViewResource(R.id.w_icon, R.drawable.ic_w_cloud)
            if (shape == Shape.WIDE || shape == Shape.MEDIUM) LINES.forEach { rv.setViewVisibility(it, View.GONE) }
            if (shape == Shape.WIDE) rv.setViewVisibility(R.id.w_hours, View.GONE)
            return rv
        }
        val sky = data.sky
        rv.setTextViewText(R.id.w_temp, w.deg(Weather.fmt(data.temp)))
        rv.setTextViewText(R.id.w_sky, w.s(skyText(sky)))
        rv.setImageViewResource(R.id.w_icon, skyIcon(sky, data.isDay))
        val today = data.today
        val hilo = today?.let { w.s(R.string.hilo, w.deg(Weather.fmt(it.max)), w.deg(Weather.fmt(it.min))) } ?: ""
        val feels = w.s(R.string.feels_short, w.deg(Weather.fmt(data.feels)))
        rv.setTextViewText(
            R.id.w_hilo,
            if (shape != Shape.STRIP || hilo.isEmpty() || big(c)) hilo.ifEmpty { feels } else w.s(R.string.joined, hilo, feels),
        )
        rv.setContentDescription(android.R.id.background, listOf(w.deg(Weather.fmt(data.temp)), w.s(skyText(sky)), hilo, feels).joinToString(", "))
        if (shape == Shape.WIDE || shape == Shape.MEDIUM) {
            // Darb's heads-ups, most important first, as many as the height holds; the rest
            // wait in the sheet ("+2 more").
            val more = lines.size - fill.lines
            // Weighted rows share any height left; the plain gap only when there are none.
            rv.setViewVisibility(R.id.w_gap, if (shape == Shape.WIDE || fill.lines > 0) View.GONE else View.VISIBLE)
            LINES.forEachIndexed { i, id ->
                val line = lines.getOrNull(i)?.takeIf { i < fill.lines }
                rv.setViewVisibility(id, if (line != null) View.VISIBLE else View.GONE)
                if (line != null) {
                    rv.tone(c, id, line.level.coerceIn(0, 2))
                    rv.setInt(id, "setMaxLines", if (fill.lines > 1) 1 else 2)
                    val last = i == fill.lines - 1
                    rv.setTextViewText(id, lineText(w, line) + if (last && more > 0) "  " + w.s(R.string.more_n, more.toString()) else "")
                }
            }
        }
        if (shape == Shape.WIDE) {
            val hours = stripHours(data, now)
            rv.setViewVisibility(R.id.w_hours, if (hours.isEmpty()) View.GONE else View.VISIBLE)
            for (i in 0 until 6) {
                val h = hours.getOrNull(i)
                rv.setTextViewText(H_T[i], h?.let { w.hour(it.at, use24h) } ?: "")
                rv.setTextViewText(H_V[i], h?.let { w.deg(Weather.fmt(it.temp)) } ?: "")
                if (h != null) rv.setImageViewResource(H_I[i], skyIcon(Weather.sky(h.code, h.dust, h.pm10), isDay(data, h.at)))
                rv.setViewVisibility(H_I[i], if (h == null) View.INVISIBLE else View.VISIBLE)
            }
            // Darb's week, as many days as fit, each bar the day's range within the week's.
            val week = data.days.take(fill.days)
            val lo = data.days.take(5).minOfOrNull { it.min } ?: 0.0
            val hi = data.days.take(5).maxOfOrNull { it.max } ?: 1.0
            val span = (hi - lo).takeIf { it > 0.5 } ?: 1.0
            val locale = w.c.resources.configuration.locales[0]
            for (i in 0 until 5) {
                val d = week.getOrNull(i)
                rv.setViewVisibility(DAY[i], if (d == null) View.GONE else View.VISIBLE)
                if (d == null) continue
                rv.size(c, DAY_N[i], 14f * kRow); rv.size(c, DAY_LO[i], 13f * kRow); rv.size(c, DAY_HI[i], 14f * kRow); rv.size(c, DAY_R[i], 12f * kRow)
                rv.setTextViewText(DAY_N[i], if (i == 0) w.s(R.string.today) else d.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale))
                rv.setImageViewResource(DAY_I[i], skyIcon(Weather.sky(d.code), true))
                rv.setTextViewText(DAY_LO[i], w.deg(Weather.fmt(d.min)))
                rv.setTextViewText(DAY_HI[i], w.deg(Weather.fmt(d.max)))
                rv.setProgressBar(DAY_BAR[i], 100, (((d.min - lo) / span) * 100).toInt().coerceIn(0, 100), false)
                rv.setInt(DAY_BAR[i], "setSecondaryProgress", (((d.max - lo) / span) * 100).toInt().coerceIn(2, 100))
                rv.setTextViewText(DAY_R[i], if (d.rain >= 10) w.digits(d.rain.toString()) + (if (w.arabic) "٪" else "%") else "")
            }
            rv.setViewVisibility(R.id.w_sun, if (fill.sun) View.VISIBLE else View.GONE)
            if (fill.sun && today?.sunrise != null && today.sunset != null) {
                val mins = Weather.minutesUntil(today.sunrise, today.sunset)
                rv.size(c, R.id.w_sun, 13f * kRow)
                rv.setTextViewText(R.id.w_sun, w.s(R.string.sun_line, w.time(today.sunrise, use24h), w.time(today.sunset, use24h), (mins / 60).toString(), "%02d".format(java.util.Locale.US, mins % 60)))
            }
        }
        return rv
    }

    // ---- Minute tick -----------------------------------------------------------------------

    /**
     * The next redraw at the start of the coming minute. Not a wake-up alarm: with the screen
     * off nothing runs, and the tick that was due comes as soon as the phone wakes.
     */
    private fun scheduleTick(ctx: Context, any: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 7, Intent(ctx, TickReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!any) { am.cancel(pi); return }
        val now = System.currentTimeMillis()
        val at = (now / 60_000L + 1) * 60_000L + 500L
        try {
            if (dev.darb.widgets.athan.Athan.canExact(ctx)) am.setExact(AlarmManager.RTC, at, pi)
            else am.setWindow(AlarmManager.RTC, at, 30_000L, pi)
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC, at, 30_000L, pi)
        }
    }

    /** Asks the home screen to add a widget (One UI shows its own "Add" sheet). */
    fun requestPin(ctx: Context, weather: Boolean): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        val cls = if (weather) WeatherWidget::class.java else PrayerWidget::class.java
        return runCatching { mgr.requestPinAppWidget(ComponentName(ctx, cls), null, null) }.getOrDefault(false)
    }
}
