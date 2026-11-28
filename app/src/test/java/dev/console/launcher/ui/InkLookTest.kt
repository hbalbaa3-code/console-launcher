package dev.console.launcher.ui

import dev.console.launcher.ui.theme.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class InkLookTest {
    private val d = LocalDate.of(2026, 11, 10)
    private val rise = d.atTime(6, 14)
    private val maghrib = d.atTime(17, 4)
    private val tomorrowRise = d.plusDays(1).atTime(6, 15)

    @Test fun `ink turns over at maghrib and back at sunrise`() {
        assertTrue(Look.isNight(d.atTime(19, 14), rise, maghrib)) // the 7:14 pm report
        assertTrue(Look.isNight(d.atTime(17, 4), rise, maghrib))
        assertFalse(Look.isNight(d.atTime(17, 3), rise, maghrib))
        assertTrue(Look.isNight(d.atTime(5, 0), rise, maghrib))
        assertFalse(Look.isNight(d.atTime(6, 14), rise, maghrib))
        assertEquals("night", Look.resolve(Look.INK_AUTO, night = true))
        assertEquals("paper", Look.resolve(Look.INK_AUTO, night = false))
        assertEquals("paper", Look.resolve("paper", night = true)) // fixed choices stay fixed
        assertEquals("telemetry", Look.resolve("telemetry", night = true))
        assertTrue(Look.of(Look.INK_AUTO).ink)
    }

    @Test fun `next turn`() {
        assertEquals(rise, Look.nextTurn(d.atTime(4, 0), rise, maghrib, tomorrowRise))
        assertEquals(maghrib, Look.nextTurn(d.atTime(12, 0), rise, maghrib, tomorrowRise))
        assertEquals(tomorrowRise, Look.nextTurn(d.atTime(19, 14), rise, maghrib, tomorrowRise))
    }
}
