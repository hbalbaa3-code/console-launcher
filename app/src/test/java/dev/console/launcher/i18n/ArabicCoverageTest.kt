package dev.console.launcher.i18n

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every English line written into the code as `tr("…")` (also `trAs` and the prayer phrases)
 * has its own Arabic line, so nothing English is left on an Arabic screen. Lines built at run
 * time ("SKY_" + code) can't be checked here.
 */
class ArabicCoverageTest {
    private val sources: List<File> = listOf("src/main/java", "app/src/main/java")
        .map(::File).firstOrNull { it.isDirectory }
        ?.walkTopDown()?.filter { it.extension == "kt" && it.name != "Arabic.kt" }?.toList()
        .orEmpty()

    private val literal = Regex("""(?:(?<![A-Za-z_.])tr|trAs\([^,()]+,|prayerPhrase)\(\s*"((?:[^"\\$]|\\.)*)"""")

    private fun unescape(s: String) = s.replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\")

    @Test
    fun everyTranslatedLineHasArabic() {
        assertTrue("source files not found", sources.isNotEmpty())
        val missing = sources.flatMap { f ->
            literal.findAll(f.readText()).map { unescape(it.groupValues[1]) }
                .filter { k -> k.any { it in 'A'..'Z' || it in 'a'..'z' } && k != "SKY_" && k !in ARABIC }
                .map { "${f.name}: $it" }.toList()
        }.distinct()
        assertTrue("No Arabic for:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /** A flash is shown as given: an English literal there would stay English in Arabic. */
    @Test
    fun flashesAreTranslated() {
        val bare = Regex("""showFlash\(\s*"""")
        val found = sources.filter { bare.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("showFlash with untranslated text in: $found", found.isEmpty())
    }

    private val arabicFile: File? = listOf("src/main/java", "app/src/main/java")
        .map { File(it, "dev/console/launcher/i18n/Arabic.kt") }.firstOrNull { it.isFile }

    /** Every quoted text in the code (any string, not only tr()), unescaped. */
    private fun allLiterals(): String = sources.joinToString("\u0000") { f ->
        Regex(""""([^"\\]*+(?:\\.[^"\\]*+)*+)"""").findAll(f.readText()).joinToString("\u0000") { unescape(it.groupValues[1]) }
    }

    /**
     * An Arabic line whose English no longer appears anywhere in the code is left over from text
     * that was changed or removed: it would never be shown, and it hides which lines are live.
     * Keys built at run time are allowed: SKY_ codes, AM/PM, and a key that is part of a longer
     * stored phrase or a lower-case value shown upper-cased.
     */
    @Test
    fun noLeftoverArabicLines() {
        val code = allLiterals()
        val upper = code.uppercase()
        val leftover = ARABIC.keys.filter { k ->
            !k.startsWith("SKY_") && k != "AM" && k != "PM" && k !in code && k.uppercase() !in upper
        }
        assertTrue("Arabic lines no code uses (remove them):\n" + leftover.joinToString("\n"), leftover.isEmpty())
    }

    /** mapOf keeps only the last of two equal keys, so a second line silently replaces the first. */
    @Test
    fun noKeyTwice() {
        val file = arabicFile ?: return
        val keys = Regex("""^\s*"([^"\\]*+(?:\\.[^"\\]*+)*+)" to """, RegexOption.MULTILINE).findAll(file.readText()).map { it.groupValues[1] }.toList()
        val twice = keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertTrue("Arabic keys written twice:\n" + twice.joinToString("\n"), twice.isEmpty())
    }
}
