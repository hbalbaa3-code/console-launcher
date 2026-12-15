package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test fun `distances`() {
        // Cairo (Tahrir) to Alexandria: about 180 km.
        assertEquals(180.0, Geo.km(30.0444, 31.2357, 31.2001, 29.9187), 8.0)
        // Across Cairo, ~20 km: a move (weather follows), not a notice by itself.
        val across = Geo.km(30.0444, 31.2357, 30.1219, 31.4056)
        assertTrue(across in 15.0..25.0)
        assertEquals(0.0, Geo.km(30.0, 31.0, 30.0, 31.0), 1e-9)
    }

    @Test fun `small moves are ignored`() {
        assertFalse(Geo.moved(0.8))
        assertFalse(Geo.moved(2.9))
        assertTrue(Geo.moved(3.0))
        assertTrue(Geo.moved(180.0))
        // [UPDATE] asks for "here": past the ~1 km weather grid counts.
        assertFalse(Geo.moved(0.8, Geo.UPDATE_MOVE_KM))
        assertTrue(Geo.moved(1.2, Geo.UPDATE_MOVE_KM))
        assertTrue(Geo.UPDATE_MAX_KNOWN_AGE_MS < Geo.AUTO_MAX_KNOWN_AGE_MS)
        // Never step back to a fix older than the saved place's (home this morning vs work now).
        val now = 10_000_000L
        assertTrue(Geo.newer(2_000L, 1_000L, now))
        assertTrue(Geo.newer(1_000L, 1_000L, now))
        assertFalse(Geo.newer(500L, 1_000L, now))
        // A wrong clock can't freeze the place: a fix "from the future" never counts...
        assertFalse(Geo.newer(now + 3_600_000L, 1_000L, now))
        // ...and a saved time in the future (the clock was ahead then) no longer blocks anything.
        assertTrue(Geo.newer(now - 60_000L, now + 300L * 24 * 3_600_000L, now))
        assertTrue(Geo.newer(now + 30_000L, 1_000L, now)) // a provider a few seconds ahead is fine
        assertTrue(Geo.FRESH_MAX_AGE_MS <= Geo.UPDATE_MAX_KNOWN_AGE_MS * 2)
    }

    @Test fun `place labels`() {
        assertEquals("NASR CITY · CAIRO", Geo.label("Nasr City", "Cairo", null, "Cairo Governorate"))
        // District only, city in the state field: both shown, "Governorate" dropped.
        assertEquals("EL RAML 2 · ALEXANDRIA", Geo.label(null, "El Raml 2", null, "Alexandria Governorate"))
        assertEquals("EL RAML 2 · ALEXANDRIA", Geo.label("El Raml 2", null, null, "Alexandria Governorate"))
        assertEquals("CAIRO", Geo.label(null, "Cairo", null, "Cairo Governorate")) // no repeats
        assertEquals("ALEXANDRIA", Geo.label(null, null, null, "Alexandria Governorate"))
        assertEquals("سموحة · الإسكندرية", Geo.label("سموحة", null, null, "محافظة الإسكندرية"))
        assertNull(Geo.label(null, null, null, null))
        assertNull(Geo.label(" ", "", null, "Governorate"))
    }

    @Test fun `config label prefers the place name, then coordinates`() {
        val c = PrayerConfig(lat = 30.0444, lng = 31.2357, located = true)
        assertEquals("30.04N 31.24E", c.placeLabel)
        assertEquals("NASR CITY · CAIRO", c.copy(place = "NASR CITY · CAIRO").placeLabel)
        assertEquals("CAIRO", PrayerConfig().placeLabel)
        assertTrue(PrayerConfig().autoLocate)
    }

    @Test fun `stale or vague fallback fixes are refused`() {
        assertTrue(Geo.usableFallback(30 * 60_000L, 1500f))
        assertTrue(Geo.usableFallback(5 * 3_600_000L, null))
        assertFalse(Geo.usableFallback(3 * 24 * 3_600_000L, 500f)) // days old
        assertFalse(Geo.usableFallback(60_000L, 25_000f)) // 25 km wide
        assertFalse(Geo.usableFallback(-5_000L, 100f)) // from the future: clock trouble
    }

    @Test fun `the weather uses the prayer place`() {
        val prayer = PrayerConfig(lat = 31.22, lng = 29.94, located = true, autoLocate = false, place = "EL RAML 2 · ALEXANDRIA")
        val w = WeatherPlace.from(prayer, checkedAt = 1234L)
        assertFalse(w.auto) // kept on one place, like prayer times
        assertTrue(WeatherPlace.from(prayer.copy(autoLocate = true)).auto)
        assertEquals(31.22, w.lat, 0.0)
        assertEquals("EL RAML 2 · ALEXANDRIA", w.placeLabel)
        assertEquals(1234L, w.checkedAt)
        assertEquals("CAIRO", WeatherPlace.from(PrayerConfig()).placeLabel)
        assertEquals("31.22N 29.94E", w.copy(place = null).placeLabel)
    }
}
