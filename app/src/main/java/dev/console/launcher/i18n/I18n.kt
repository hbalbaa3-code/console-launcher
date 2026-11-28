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
