package dev.console.launcher.i18n

import androidx.core.content.edit
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Interface language. English strings are the keys; [ARABIC] holds the translations.
 * [lang] is snapshot state, so composables re-render when it changes.
 */
object I18n {
    /** "auto" follows the phone's language; "en" or "ar" force one. */
    var setting by mutableStateOf("auto")
        private set

    var isArabic by mutableStateOf(false)
        private set

    fun init(context: Context) {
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

/** Translate [key] (the English text) and fill {0}, {1}… with [args]. */
fun tr(key: String, vararg args: Any?): String {
    val base = if (I18n.isArabic) ARABIC[key] ?: key else key
    if (args.isEmpty()) return base
    var out = base
    args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString() ?: "") }
    return out
}

/** [tr], but in the language given rather than the interface's (see [Script]). */
fun trAs(arabic: Boolean, key: String, vararg args: Any?): String {
    val base = if (arabic) ARABIC[key] ?: key else key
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
    fun prayerPhrase(key: String, vararg args: Any?): String =
        digits(trAs(prayerArabic, key, *args), arabicDigits(prayerArabic))

    /** A prayer time ("14:44") in the prayer digits. */
    fun prayerTime(s: String): String = digits(s, arabicDigits(prayerArabic))
}

/**
 * Counts and lengths of time, written the way each language says them rather than one
 * pattern filled in twice. English labels stay in instrument capitals ("24 MIN", "1 H 42 MIN");
 * Arabic follows number agreement: one, two, three to ten, eleven and up each take their own
 * form (دقيقة، دقيقتين، ٥ دقائق، ٢٤ دقيقة).
 */
object Words {
    /**
     * Arabic counted noun. [one] and [two] stand alone (no digit), [few] follows 3–10,
     * [many] follows 11–99; round hundreds and 0 take [hundred] (the singular).
     * [digits] turns the number into Arabic-Indic digits.
     */
    fun arabicCount(n: Int, one: String, two: String, few: String, many: String, hundred: String = one, digits: Boolean = false): String {
        val num = Script.digits(n.toString(), digits)
        val tail = n % 100
        return when {
            n == 1 -> one
            n == 2 -> two
            tail in 3..10 -> "$num $few"
            tail in 11..99 -> "$num $many"
            // 100, 101, 102, 200…: the hundred governs, singular.
            else -> "$num $hundred"
        }
    }

    fun minutes(n: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String =
        if (arabic) arabicCount(n, "دقيقة", "دقيقتين", "دقائق", "دقيقة", digits = digits) else "$n MIN"

    fun hours(n: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String =
        if (arabic) arabicCount(n, "ساعة", "ساعتين", "ساعات", "ساعة", digits = digits) else "$n H"

    /** "1 DAY", "3 DAYS"; "يوم واحد"، "يومان"، "٣ أيام". */
    fun days(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "يوم واحد", "يومان", "أيام", "يومًا", "يوم") else if (n == 1) "1 DAY" else "$n DAYS"

    /** A length of time in minutes: "24 MIN", "1 H 42 MIN", "3 H"; "ساعة و٤٢ دقيقة". */
    fun span(totalMinutes: Int, arabic: Boolean = I18n.isArabic, digits: Boolean = false): String {
        val m = totalMinutes.coerceAtLeast(0)
        val h = m / 60
        val r = m % 60
        return when {
            h == 0 -> minutes(r, arabic, digits)
            r == 0 -> hours(h, arabic, digits)
            arabic -> hours(h, true, digits) + " و" + minutes(r, true, digits)
            else -> "${hours(h, false)} ${minutes(r, false)}"
        }
    }

    /** "3 WIDGETS" / "٣ أدوات". */
    fun widgets(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "أداة واحدة", "أداتان", "أدوات", "أداة", "أداة") else if (n == 1) "1 WIDGET" else "$n WIDGETS"

    /** "212 APPS" / "٢١٢ تطبيقًا"-style counts of apps. */
    fun apps(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "تطبيق واحد", "تطبيقان", "تطبيقات", "تطبيقًا", "تطبيق") else if (n == 1) "1 APP" else "$n APPS"

    /** "2 ROWS" / "صفّان". */
    fun rows(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "صفّ واحد", "صفّان", "صفوف", "صفًّا", "صفّ") else if (n == 1) "1 ROW" else "$n ROWS"

    /** "8 SLOTS" / "٨ خانات". */
    fun slots(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "خانة واحدة", "خانتان", "خانات", "خانةً", "خانة") else if (n == 1) "1 SLOT" else "$n SLOTS"

    /** "3 TABS" / "٣ تبويبات". */
    fun tabs(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "تبويب واحد", "تبويبان", "تبويبات", "تبويبًا", "تبويب") else if (n == 1) "1 TAB" else "$n TABS"

    /** "212 SEARCHES" / "٢١٢ عملية بحث". */
    fun searches(n: Int, arabic: Boolean = I18n.isArabic): String =
        if (arabic) arabicCount(n, "عملية بحث واحدة", "عمليتا بحث", "عمليات بحث", "عملية بحث", "عملية بحث") else if (n == 1) "1 SEARCH" else "$n SEARCHES"
}
