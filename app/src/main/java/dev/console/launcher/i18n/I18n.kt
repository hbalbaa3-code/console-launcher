package dev.console.launcher.i18n

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.core.content.edit
import dev.console.launcher.R
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Interface language. The words live in res/values (English) and res/values-ar (Arabic), each
 * written in its own language; [Strings] reads them. [isArabic] is snapshot state, so
 * composables re-render when it changes.
 */
object I18n {
    /** "auto" follows the phone's language; "en" or "ar" force one. */
    var setting by mutableStateOf("auto")
        private set

    var isArabic by mutableStateOf(false)
        private set

    fun init(context: Context) {
        Strings.init(context)
        apply(context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("lang", "auto") ?: "auto")
    }

    fun set(context: Context, value: String) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit { putString("lang", value) }
        apply(value)
    }

    /** Locale for dates and times in the interface language (weekday names, AM/PM as ص/م). */
    val locale: Locale get() = if (isArabic) Locale.forLanguageTag("ar") else Locale.US

    /** Re-reads the phone's language for "auto" (the phone's language changed while running). */
    fun refresh() = apply(setting)

    private fun apply(value: String) {
        setting = value
        isArabic = when (value) {
            "ar" -> true
            "en" -> false
            else -> Locale.getDefault().language == "ar"
        }
    }
}

/** The line [id] in the interface language, with {0}, {1}… filled from [args]. */
fun tr(@StringRes id: Int, vararg args: Any?): String = fill(Strings.text(id, I18n.isArabic), args)

/**
 * A line found by its English, for labels kept in data as their English (menu and setting
 * names, stored phrases). Text with no line of its own (a number, a name) is shown as given.
 */
fun tr(key: String, vararg args: Any?): String = trAs(I18n.isArabic, key, *args)

/** [tr], but in the language given rather than the interface's (see [Script]). */
fun trAs(arabic: Boolean, @StringRes id: Int, vararg args: Any?): String = fill(Strings.text(id, arabic), args)

/** [tr] by English, in the language given. */
fun trAs(arabic: Boolean, key: String, vararg args: Any?): String =
    fill(Strings.idOf(key)?.let { Strings.text(it, arabic) } ?: key, args)

private fun fill(base: String, args: Array<out Any?>): String {
    if (args.isEmpty()) return base
    var out = base
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
    return out
}

/**
 * The prayer widget's own language, independent of the interface: "auto" (follow the
 * interface), "en" or "ar". In Arabic the prayer bar uses Arabic names, phrases (countdown,
 * "min ago", the athan notification) and Arabic-Indic digits, and runs right to left. The
 * Hijri date and the weekday follow the interface language.
 */
object Script {
    enum class Item(val key: String, val label: String) {
        PRAYER("script_prayer", "PRAYER WIDGET"),
    }

    private val values = androidx.compose.runtime.mutableStateMapOf<Item, String>()

    fun init(context: Context) {
        val p = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        Item.entries.forEach { values[it] = p.getString(it.key, "auto") ?: "auto" }
    }

    fun set(context: Context, item: Item, value: String) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit { putString(item.key, value) }
        values[item] = value
    }

    fun setting(item: Item): String = values[item] ?: "auto"

    /** Pure: "ar" → true, "en" → false, anything else follows [fallback]. */
    fun resolve(setting: String, fallback: Boolean): Boolean = when (setting) {
        "ar" -> true
        "en" -> false
        else -> fallback
    }

    val prayerArabic: Boolean get() = resolve(setting(Item.PRAYER), I18n.isArabic)
    val hijriArabic: Boolean get() = I18n.isArabic
    val dateArabic: Boolean get() = I18n.isArabic

    /** Arabic text gets Arabic-Indic digits. */
    fun arabicDigits(itemArabic: Boolean): Boolean = itemArabic

    /** Pure: 0-9 → ٠-٩ when [arabic]; everything else untouched. */
    fun digits(s: String, arabic: Boolean): String =
        if (!arabic) s else buildString(s.length) { s.forEach { c -> append(if (c in '0'..'9') '٠' + (c - '0') else c) } }

    fun prayer(p: dev.console.launcher.data.Prayer): String = trAs(prayerArabic, p.label)
    fun prayerShort(p: dev.console.launcher.data.Prayer): String = trAs(prayerArabic, p.short)

    /** A phrase about a prayer, in the prayer names' language, digits converted to match. */
    fun prayerPhrase(@StringRes id: Int, vararg args: Any?): String =
        digits(trAs(prayerArabic, id, *args), arabicDigits(prayerArabic))

    /** [prayerPhrase] for a pattern with no words of its own ("{0} · {1}"). */
    fun prayerPhrase(pattern: String, vararg args: Any?): String =
        digits(trAs(prayerArabic, pattern, *args), arabicDigits(prayerArabic))

    /** A prayer time ("14:44") in the prayer digits. */
    fun prayerTime(s: String): String = digits(s, arabicDigits(prayerArabic))
}

/**
 * Counts and lengths of time, written the way each language says them rather than one
 * pattern filled in twice (the plurals in res/values*). English labels stay in instrument
 * capitals ("24 MIN", "1 H 42 MIN"); Arabic follows number agreement: one, two, three to ten,
 * eleven and up each take their own form (دقيقة، دقيقتين، ٥ دقائق، ٢٤ دقيقة).
 */
object Words {
    /**
     * The plural form a count takes: in Arabic 1 and 2 stand alone, 3–10 take "few", 11–99
     * "many", round hundreds and 0 the singular; English has one and other. The same rules as
     * Android's (CLDR), kept here so the JVM tests read the same forms.
     */
    fun quantity(n: Int, arabic: Boolean): String = when {
        !arabic -> if (n == 1) "one" else "other"
        n == 0 -> "zero"
        n == 1 -> "one"
        n == 2 -> "two"
        n % 100 in 3..10 -> "few"
        n % 100 in 11..99 -> "many"
        else -> "other"
    }

    private fun count(@PluralsRes id: Int, n: Int, arabic: Boolean, digits: Boolean = false): String =
        Strings.plural(id, n, arabic).replace("{0}", Script.digits(n.toString(), digits))

    fun minutes(n: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String =
        count(R.plurals.minutes, n, arabic, digits)

    fun hours(n: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String =
        count(R.plurals.hours, n, arabic, digits)

    /** "1 DAY", "3 DAYS"; "يوم واحد"، "يومان"، "٣ أيام". */
    fun days(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.days, n, arabic)

    /** A length of time in minutes: "24 MIN", "1 H 42 MIN", "3 H"; "ساعة و٤٢ دقيقة". */
    fun span(totalMinutes: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String {
        val m = totalMinutes.coerceAtLeast(0)
        val h = m / 60
        val r = m % 60
        return when {
            h == 0 -> minutes(r, arabic, digits)
            r == 0 -> hours(h, arabic, digits)
            else -> trAs(arabic, R.string.span_hours_minutes, hours(h, arabic, digits), minutes(r, arabic, digits))
        }
    }

    /** "3 WIDGETS" / "٣ أدوات". */
    fun widgets(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.widgets, n, arabic)

    /** "212 APPS" / "٢١٢ تطبيقًا"-style counts of apps. */
    fun apps(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.apps, n, arabic)

    /** "2 ROWS" / "صفّان". */
    fun rows(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.rows, n, arabic)

    /** "8 SLOTS" / "٨ خانات". */
    fun slots(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.slots, n, arabic)

    /** "3 TABS" / "٣ تبويبات". */
    fun tabs(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.tabs, n, arabic)

    /** "212 SEARCHES" / "٢١٢ عملية بحث". */
    fun searches(n: Int, arabic: Boolean = I18n.isArabic): String = count(R.plurals.searches, n, arabic)
}
