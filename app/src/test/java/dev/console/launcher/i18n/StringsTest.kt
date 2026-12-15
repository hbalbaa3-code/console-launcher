package dev.console.launcher.i18n

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The interface's words live in res/values (English) and res/values-ar (Arabic). Every line has
 * both, nothing in the code asks for a line that isn't there, and no line is left over.
 */
class StringsTest {
    private val sources: List<File> = listOf("src/main/java", "app/src/main/java")
        .map(::File).firstOrNull { it.isDirectory }
        ?.walkTopDown()?.filter { it.extension == "kt" && it.name != "StringIds.kt" }?.toList()
        .orEmpty()
    private val code: String by lazy { sources.joinToString("\n") { it.readText() } }

    private val english = TestStrings.load("values")
    private val arabic = TestStrings.load("values-ar")
    private val notTranslated: Set<String> by lazy {
        Regex("""<string name="([^"]+)"[^>]*translatable="false"""").findAll(File(TestStrings.resDir, "values/strings.xml").readText())
            .map { it.groupValues[1] }.toSet()
    }

    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\")

    @Test
    fun everyLineHasBothLanguages() {
        assertEquals(english.strings.keys - notTranslated, arabic.strings.keys)
        assertEquals(english.plurals.keys, arabic.plurals.keys)
        val arabicForms = setOf("zero", "one", "two", "few", "many", "other")
        arabic.plurals.forEach { (name, forms) -> assertEquals("Arabic $name", arabicForms, forms.keys) }
        english.plurals.forEach { (name, forms) -> assertEquals("English $name", setOf("one", "other"), forms.keys) }
    }

    /** Each language fills in the same {0}, {1}…; a missing one would drop a number or a name. */
    @Test
    fun sameFillInsInBothLanguages() {
        val fill = Regex("""\{\d}""")
        val off = arabic.strings.filter { (name, ar) ->
            fill.findAll(ar).map { it.value }.toSortedSet() != fill.findAll(english.strings.getValue(name)).map { it.value }.toSortedSet()
        }.keys
        assertTrue("fill-ins differ: $off", off.isEmpty())
    }

    private val literal = Regex("""(?:(?<![A-Za-z_.])tr|trAs\([^,()]+,|prayerPhrase)\(\s*"((?:[^"\\$]|\\.)*)"""")

    /** A line written into the code as `tr("…")` must be a line of the files, or it stays English in Arabic. */
    @Test
    fun everyLiteralLineExists() {
        assertTrue("source files not found", sources.isNotEmpty())
        val missing = sources.flatMap { f ->
            literal.findAll(f.readText()).map { unescape(it.groupValues[1]) }
                .filter { k -> k.any { it in 'A'..'Z' || it in 'a'..'z' } && Strings.idOf(k) == null }
                .map { "${f.name}: $it" }.toList()
        }.distinct()
        assertTrue("No line in res/values for:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /** A flash is shown as given: an English literal there would stay English in Arabic. */
    @Test
    fun flashesAreTranslated() {
        val bare = Regex("""showFlash\(\s*"""")
        val found = sources.filter { bare.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("showFlash with untranslated text in: $found", found.isEmpty())
    }

    /** Lookups by English need each English line once. */
    @Test
    fun noEnglishTwiceInLookups() {
        val texts = STRING_IDS.map { Strings.text(it, false) }
        val twice = texts.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertTrue("English written twice:\n" + twice.joinToString("\n"), twice.isEmpty())
    }

    /**
     * A line no code uses is left over from text that was changed or removed. A line is used
     * when the code names it (R.string.x), or, for lines found by their English, when that
     * English (or its lower-case form) is written in the code.
     */
    @Test
    fun noLeftoverLines() {
        assertTrue("source files not found", sources.isNotEmpty())
        val literals = Regex(""""([^"\\]*+(?:\\.[^"\\]*+)*+)"""").findAll(code).joinToString("\u0000") { unescape(it.groupValues[1]) }
        val upper = literals.uppercase()
        val byEnglish = STRING_IDS.map { Strings.text(it, false) }.toSet()
        val named = Regex("""R\.string\.(\w+)""").findAll(code).map { it.groupValues[1] }.toSet()
        val namedPlurals = Regex("""R\.plurals\.(\w+)""").findAll(code).map { it.groupValues[1] }.toSet()
        val leftover = english.strings.filter { (name, en) ->
            name != "app_name" && name !in named &&
                !(en in byEnglish && (en in literals || en in code || en.uppercase() in upper || en == "AM" || en == "PM"))
        }.keys
        val leftoverPlurals = english.plurals.keys.filter { it !in namedPlurals }
        assertTrue("Lines no code uses (remove them):\n" + (leftover + leftoverPlurals).joinToString("\n"), leftover.isEmpty() && leftoverPlurals.isEmpty())
    }

    @Test
    fun arabicCountsReadLikeArabic() {
        assertEquals("دقيقة", Words.minutes(1, arabic = true))
        assertEquals("دقيقتين", Words.minutes(2, arabic = true))
        assertEquals("٥ دقائق", Words.minutes(5, arabic = true, digits = true))
        assertEquals("24 دقيقة", Words.minutes(24, arabic = true))
        assertEquals("100 دقيقة", Words.minutes(100, arabic = true))
        assertEquals("ساعة و42 دقيقة", Words.span(102, arabic = true))
        assertEquals("1 H 42 MIN", Words.span(102, arabic = false))
        assertEquals("1 DAY", Words.days(1, arabic = false))
        assertEquals("3 DAYS", Words.days(3, arabic = false))
        assertEquals("يومان", Words.days(2, arabic = true))
    }
}
