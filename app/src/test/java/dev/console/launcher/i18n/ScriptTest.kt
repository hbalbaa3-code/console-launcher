package dev.console.launcher.i18n

import dev.console.launcher.data.Hijri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

class ScriptTest {
    @Test fun `each item follows its own setting, auto follows the interface`() {
        assertTrue(Script.resolve("ar", fallback = false))
        assertFalse(Script.resolve("en", fallback = true))
        assertTrue(Script.resolve("auto", fallback = true))
        assertFalse(Script.resolve("auto", fallback = false))
    }

    @Test fun `arabic-indic digits`() {
        assertEquals("١٤:٤٤", Script.digits("14:44", true))
        assertEquals("14:44", Script.digits("14:44", false))
        assertEquals("الظهر بعد ٠٤:٤٨", Script.digits(trAs(true, "{0} IN {1}", trAs(true, "DHUHR"), "04:48"), true))
    }

    @Test fun `phrases in the item's language, whatever the interface`() {
        assertEquals("الفجر", trAs(true, "FAJR"))
        assertEquals("FAJR", trAs(false, "FAJR"))
        assertEquals("DHUHR IN 04:48", trAs(false, "{0} IN {1}", "DHUHR", "04:48"))
    }

    @Test fun `hijri date in arabic with arabic-indic digits, or english`() {
        val day = LocalDate.of(2026, 11, 9)
        val h = HijrahDate.from(day)
        val d = h.get(ChronoField.DAY_OF_MONTH)
        val y = h.get(ChronoField.YEAR)
        val ar = Hijri.label(day, 0, arabic = true, arabicDigits = true)
        assertEquals(Script.digits("$d", true), ar.substringBefore(' '))
        assertTrue(ar.endsWith(Script.digits("$y", true) + " هـ"))
        assertTrue("month in Arabic: $ar", ar.any { it in '؀'..'ۿ' && it !in '٠'..'٩' })
        val mixed = Hijri.label(day, 0, arabic = true, arabicDigits = false)
        assertTrue(mixed.startsWith("$d ") && mixed.endsWith("$y هـ"))
        val en = Hijri.label(day, 0, arabic = false, arabicDigits = false)
        assertEquals("$d", en.substringBefore(' '))
        assertTrue(en.endsWith(" $y"))
        assertFalse(en.any { it in '؀'..'ۿ' })
    }
}
