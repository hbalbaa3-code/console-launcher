package dev.darb.widgets.widget

import dev.darb.widgets.core.Text
import dev.darb.widgets.core.Weather
import java.io.File
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetTextTest {
    private fun res(path: String) = listOf(File("src/main/res/$path"), File("app/src/main/res/$path"), File("widgets/app/src/main/res/$path")).first { it.exists() }.readText()

    @Test fun `every heads-up Darb's outlook can give has words here`() {
        val src = listOf(File("src/main/java/dev/darb/widgets/core/Weather.kt"), File("app/src/main/java/dev/darb/widgets/core/Weather.kt"))
            .first { it.exists() }.readText() +
            listOf(File("src/main/java/dev/darb/widgets/core/WeatherExplain.kt"), File("app/src/main/java/dev/darb/widgets/core/WeatherExplain.kt"))
                .first { it.exists() }.readText()
        val keys = (Regex("OutlookLine\\(\"([A-Z][^\"]*)\"").findAll(src) + Regex("^\\s+\"(FEELS [^\"]*)\",", RegexOption.MULTILINE).findAll(src))
            .map { it.groupValues[1] }.toSet()
        assertTrue("found ${keys.size}", keys.size >= 20)
        val missing = keys - Widgets.outlookKeys
        assertTrue("no words for: $missing", missing.isEmpty())
    }

    @Test fun `English and Arabic have the same lines`() {
        val name = Regex("<(string|plurals|string-array) name=\"([^\"]+)\"")
        val en = name.findAll(res("values/strings.xml")).map { it.groupValues[2] }.toSet()
        val ar = name.findAll(res("values-ar/strings.xml")).map { it.groupValues[2] }.toSet()
        assertEquals(en, ar)
    }

    @Test fun `English says masjid, never mosque`() {
        assertTrue(!res("values/strings.xml").contains("mosque", ignoreCase = true))
    }

    @Test fun `clock and digits`() {
        assertEquals("05:07", Text.clock(LocalTime.of(5, 7), true, ""))
        assertEquals("3:12 PM", Text.clock(LocalTime.of(15, 12), false, "PM"))
        assertEquals("12:05 م", Text.clock(LocalTime.of(12, 5), false, "م"))
        assertEquals("١٥:١٢", Text.digits("15:12", true))
        assertEquals("15:12", Text.digits("15:12", false))
        assertEquals("0", Weather.fmt(-0.3))
    }
}
