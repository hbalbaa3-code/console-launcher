package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemActionsTest {
    private fun ids(q: String) = SystemActions.match(q).map { it.id }

    @Test fun `settings by name, in English and Arabic`() {
        assertEquals("bluetooth", ids("bluetooth").first())
        assertEquals("bluetooth", ids("blue").first())
        assertEquals("bluetooth", ids("bt").first())
        assertEquals("wifi", ids("wifi").first())
        assertEquals("wifi", ids("Wi-Fi").first())
        assertEquals("display", ids("brightness").first())
        assertEquals("developer", ids("usb debugging").first())
        assertEquals("developer", ids("debugging").first()) // word prefix
        assertEquals("display", ids("سطوع").first())
        assertEquals("bluetooth", ids("بلوتوث").first())
        assertEquals("location", ids("الموقع").first())
    }

    @Test fun `short or unrelated queries offer nothing`() {
        assertTrue(ids("b").isEmpty())
        assertTrue(ids("bl").isEmpty()) // 2 letters: exact only
        assertTrue(ids("chrome").isEmpty())
        assertTrue(ids("").isEmpty())
        // "settings" itself is the Settings app; the actions offer the related screens.
        assertTrue(ids("settings").contains("console"))
    }

    @Test fun `qibla opens from English or Arabic`() {
        assertTrue(ids("qibla").contains("qibla"))
        assertTrue(ids("قبلة").contains("qibla"))
        assertTrue(ids("اتجاه القبلة").contains("qibla"))
    }

    @Test fun `ambiguous prefixes list several, capped at three`() {
        val dat = ids("dat")
        assertTrue(dat.containsAll(listOf("data", "date")))
        assertTrue(SystemActions.match("a", limit = 3).size <= 3)
    }

    @Test fun `every action has a label and keywords`() {
        SystemActions.all.forEach {
            assertTrue(it.id, it.label.isNotBlank() && it.keywords.isNotEmpty())
        }
        assertEquals(SystemActions.all.size, SystemActions.all.map { it.id }.toSet().size)
    }
}
