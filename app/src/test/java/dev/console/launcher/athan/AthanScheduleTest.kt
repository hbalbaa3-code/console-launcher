package dev.console.launcher.athan

import dev.console.launcher.data.Prayer
import dev.console.launcher.data.PrayerConfig
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which alert gets armed next. Delivery and audio need a phone; this covers the decision. */
class AthanScheduleTest {
    private val cairo = ZoneId.of("Africa/Cairo")

    private fun cfg(vararg modes: String) = PrayerConfig(
        lat = 30.0444, lng = 31.2357, located = true, method = "egypt", alerts = modes.toList(),
    )

    @Test fun `all off arms nothing`() {
        assertNull(Athan.nextAlert(cfg("off", "off", "off", "off", "off"), LocalDateTime.of(2026, 10, 25, 9, 0), cairo))
    }

    @Test fun `picks the next prayer that has an alert, skipping OFF ones`() {
        // 09:00: Dhuhr is OFF, Asr is the next with an alert.
        val n = Athan.nextAlert(cfg("athan", "off", "beep", "notify", "off"), LocalDateTime.of(2026, 10, 25, 9, 0), cairo)!!
        assertEquals(Prayer.ASR, n.first)
        assertEquals(LocalDate.of(2026, 10, 25), n.second.toLocalDate())
    }

    @Test fun `after the last alert of the day it rolls to tomorrow`() {
        val n = Athan.nextAlert(cfg("athan", "off", "off", "off", "off"), LocalDateTime.of(2026, 10, 25, 9, 0), cairo)!!
        assertEquals(Prayer.FAJR, n.first)
        assertEquals(LocalDate.of(2026, 10, 26), n.second.toLocalDate())
    }

    @Test fun `firing exactly at prayer time arms the following one, not the same one again`() {
        val c = cfg("athan", "athan", "athan", "athan", "athan")
        val asr = Athan.nextAlert(c, LocalDateTime.of(2026, 10, 25, 13, 0), cairo)!!
        assertEquals(Prayer.ASR, asr.first)
        val after = Athan.nextAlert(c, asr.second, cairo)!!
        assertEquals(Prayer.MAGHRIB, after.first)
    }

    @Test fun `old or short alert lists are read safely`() {
        val c = PrayerConfig(lat = 30.0444, lng = 31.2357, method = "egypt", alerts = listOf("athan"))
        assertEquals("athan", c.alertFor(Prayer.FAJR))
        assertEquals("off", c.alertFor(Prayer.ISHA))
    }
}

class AthanRecordingChoiceTest {
    @Test fun `Fajr never falls back to the regular athan`() {
        assertEquals("builtin_fajr", Athan.choose(Prayer.FAJR, userFajr = false, userRegular = true))
        assertEquals("user_fajr", Athan.choose(Prayer.FAJR, userFajr = true, userRegular = true))
        assertEquals("builtin_fajr", Athan.choose(Prayer.FAJR, userFajr = false, userRegular = false))
    }

    @Test fun `other prayers use the user's regular file, else the built-in one`() {
        for (p in listOf(Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)) {
            assertEquals("builtin_regular", Athan.choose(p, userFajr = true, userRegular = false))
            assertEquals("user_regular", Athan.choose(p, userFajr = false, userRegular = true))
        }
    }

    @Test fun `athan fades in over four seconds`() {
        assertEquals(Athan.FADE_FLOOR, Athan.fadeLevel(0), 0.001f)
        assertEquals(1f, Athan.fadeLevel(Athan.FADE_MS), 0.001f)
        assertEquals(1f, Athan.fadeLevel(60_000), 0.001f)
        val half = Athan.fadeLevel(Athan.FADE_MS / 2)
        org.junit.Assert.assertTrue("eased: quieter than linear at half time", half < (Athan.FADE_FLOOR + 1f) / 2)
        org.junit.Assert.assertTrue(Athan.fadeLevel(1000) < Athan.fadeLevel(2000))
    }
}
