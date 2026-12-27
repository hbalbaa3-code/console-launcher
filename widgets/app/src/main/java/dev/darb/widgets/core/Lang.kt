package dev.darb.widgets.core

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import dev.darb.widgets.R
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/**
 * The app's language: the phone's ("auto"), or English or Arabic whatever the phone uses. Every
 * word comes from res/values (English) or res/values-ar (Arabic), each written in its own
 * language. Widgets and notifications are built through [context], so they follow it too.
 */
object Lang {
    private const val PREFS = "app"
    private const val KEY = "lang"

    fun setting(ctx: Context): String =
        runCatching { ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "auto") }
            .getOrNull()?.takeIf { it in setOf("auto", "en", "ar") } ?: "auto"

    fun set(ctx: Context, value: String) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value).apply()
    }

    /** The phone's own language, not the app's override. */
    private fun systemLocale(): Locale = android.content.res.Resources.getSystem().configuration.locales[0] ?: Locale.getDefault()

    fun locale(ctx: Context): Locale = when (setting(ctx)) {
        "ar" -> Locale.forLanguageTag("ar")
        "en" -> Locale.forLanguageTag("en")
        else -> systemLocale()
    }

    fun isArabic(ctx: Context): Boolean = locale(ctx).language == "ar"

    /** [ctx] with the app's language (and its writing direction) applied. */
    fun context(ctx: Context): Context {
        val base = ctx
        val loc = locale(base)
        if (base.resources.configuration.locales[0] == loc) return base
        val conf = Configuration(base.resources.configuration).apply { setLocale(loc); setLayoutDirection(loc) }
        return base.createConfigurationContext(conf)
    }
}

/**
 * Words and numbers in the app's language: Arabic text gets Arabic-Indic digits, English text
 * Western ones. [c] must already be a [Lang.context].
 */
class Words(val c: Context) {
    val arabic: Boolean = c.resources.configuration.locales[0]?.language == "ar"

    fun s(@StringRes id: Int, vararg args: Any?): String = digits(fill(c.getString(id), args))

    fun plural(@PluralsRes id: Int, n: Int): String = c.resources.getQuantityString(id, n).replace("{0}", digits(n.toString()))

    /**
     * A temperature, "16°" / «١٦°»: kept left to right inside Arabic text, so the degree sign
     * stays after the number instead of jumping to its other side.
     */
    fun deg(v: String): String = digits("\u2066$v°\u2069")

    /** "31.20° N, 29.92° E" / «٣١٫٢٠° شمالًا، ٢٩٫٩٢° شرقًا». */
    fun coords(lat: Double, lng: Double): String {
        fun n(v: Double) = "%.2f".format(Locale.US, kotlin.math.abs(v)).let { if (arabic) it.replace('.', '٫') else it }
        return s(
            R.string.coords,
            s(if (lat >= 0) R.string.lat_n else R.string.lat_s, n(lat)),
            s(if (lng >= 0) R.string.lng_e else R.string.lng_w, n(lng)),
        )
    }

    /** 0-9 → ٠-٩ in Arabic. */
    fun digits(s: String): String = Text.digits(s, arabic)

    fun prayer(p: Prayer): String = s(
        when (p) {
            Prayer.FAJR -> R.string.fajr
            Prayer.DHUHR -> R.string.dhuhr
            Prayer.ASR -> R.string.asr
            Prayer.MAGHRIB -> R.string.maghrib
            Prayer.ISHA -> R.string.isha
        },
    )

    /** "24 min", "1 hr 12 min", "3 hr"; «٢٤ دقيقة»، «ساعة و١٢ دقيقة». */
    fun span(totalMinutes: Long): String {
        val m = totalMinutes.coerceAtLeast(0).toInt()
        val h = m / 60
        val r = m % 60
        return when {
            h == 0 -> plural(R.plurals.minutes, r)
            r == 0 -> plural(R.plurals.hours, h)
            else -> s(R.string.span_hours_minutes, plural(R.plurals.hours, h), plural(R.plurals.minutes, r))
        }
    }

    /** "15:12", or "3:12 PM" / «٣:١٢ م» on the 12-hour clock. */
    fun time(t: LocalTime, use24h: Boolean): String = digits(Text.clock(t, use24h, if (use24h) "" else s(if (t.hour < 12) R.string.am else R.string.pm)))

    fun time(t: LocalDateTime, use24h: Boolean): String = time(t.toLocalTime(), use24h)

    /** The hour alone, for the hourly strip: "15:00" or "3 PM" / «٣ م». */
    fun hour(t: LocalDateTime, use24h: Boolean): String = digits(
        if (use24h) "%02d:00".format(Locale.US, t.hour)
        else {
            val h = t.hour % 12
            (if (h == 0) 12 else h).toString() + " " + c.getString(if (t.hour < 12) R.string.am else R.string.pm)
        },
    )

    /** Fills {0}, {1}… (the way Darb's words are written), digits left for [s] to convert. */
    fun fill(base: String, args: Array<out Any?>): String {
        var out = base
        args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
        return out
    }
}

/** Pure text helpers (unit-tested). */
object Text {
    fun digits(s: String, arabic: Boolean): String =
        if (!arabic) s else buildString(s.length) { s.forEach { ch -> append(if (ch in '0'..'9') '٠' + (ch - '0') else ch) } }

    /** "15:12" (24-hour) or "3:12 PM" (12-hour, with the language's [ampm] word). */
    fun clock(t: LocalTime, use24h: Boolean, ampm: String): String =
        if (use24h) "%02d:%02d".format(Locale.US, t.hour, t.minute)
        else {
            val h = t.hour % 12
            "${if (h == 0) 12 else h}:%02d %s".format(Locale.US, t.minute, ampm).trim()
        }
}
