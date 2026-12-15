package dev.console.launcher.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/** Where the interface's words come from: the app's resources, or (in JVM tests) the same files. */
interface StringSource {
    fun text(@StringRes id: Int, arabic: Boolean): String
    fun plural(@PluralsRes id: Int, n: Int, arabic: Boolean): String
}

/**
 * The interface's words, read from res/values (English) and res/values-ar (Arabic) in the
 * language asked for, whatever the phone's own language is: Console's language setting and the
 * prayer widget's language are its own.
 */
object Strings {
    @Volatile private var source: StringSource? = null
    @Volatile private var byEnglish: Map<String, Int>? = null

    fun init(context: Context) {
        source = ResourceStrings(context.applicationContext ?: context)
        byEnglish = null
    }

    /** JVM unit tests have no app resources: they read the same files through TestStrings. */
    private fun src(): StringSource = source ?: synchronized(this) {
        source ?: runCatching {
            Class.forName("dev.console.launcher.i18n.TestStrings").getDeclaredConstructor().newInstance() as StringSource
        }.getOrElse { throw IllegalStateException("Strings used before I18n.init", it) }.also { source = it }
    }

    fun text(@StringRes id: Int, arabic: Boolean): String = src().text(id, arabic)

    fun plural(@PluralsRes id: Int, n: Int, arabic: Boolean): String = src().plural(id, n, arabic)

    /** The line whose English is [english], for labels kept in data as their English. */
    fun idOf(english: String): Int? {
        val map = byEnglish ?: synchronized(this) {
            byEnglish ?: STRING_IDS.associateBy { src().text(it, false) }.also { byEnglish = it }
        }
        return map[english]
    }
}

private class ResourceStrings(context: Context) : StringSource {
    private fun resources(context: Context, locale: Locale): Resources =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) }).resources

    private val english = resources(context, Locale.ENGLISH)
    private val arabic = resources(context, Locale.forLanguageTag("ar"))

    override fun text(id: Int, arabic: Boolean): String = (if (arabic) this.arabic else english).getString(id)

    override fun plural(id: Int, n: Int, arabic: Boolean): String = (if (arabic) this.arabic else english).getQuantityString(id, n)
}
