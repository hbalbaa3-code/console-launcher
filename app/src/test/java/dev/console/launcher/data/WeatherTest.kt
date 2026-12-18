package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private fun forecast(code: Int = 0, temp: Double = 24.4, max: Double = 31.0, rainAt15: Int = 0): String {
        val hours = (0 until 48).map { i -> "\"2026-11-09T%02d:00\"".format(i % 24).let { t -> if (i < 24) t else t.replace("11-09", "11-10") } }
        val temps = (0 until 48).joinToString(",") { (18 + (it % 24) / 2).toString() }
        val rain = (0 until 48).joinToString(",") { if (it == 15) rainAt15.toString() else "0" }
        val codes = (0 until 48).joinToString(",") { code.toString() }
        val uv = (0 until 48).joinToString(",") { if (it in 10..14) "8.4" else "1.0" }
        return """
        {"current":{"time":"2026-11-09T05:30","temperature_2m":$temp,"apparent_temperature":26.1,
          "relative_humidity_2m":45,"is_day":1,"weather_code":$code,"wind_speed_10m":12.3,"wind_direction_10m":200},
         "hourly":{"time":[${hours.joinToString(",")}],"temperature_2m":[$temps],
          "precipitation_probability":[$rain],"weather_code":[$codes],"uv_index":[$uv]},
         "daily":{"time":["2026-11-08","2026-11-09","2026-11-10"],"weather_code":[1,$code,3],
          "temperature_2m_max":[30,$max,29],"temperature_2m_min":[18,19,17],
          "precipitation_probability_max":[0,10,40],"uv_index_max":[7,8.4,6],
          "sunrise":["2026-11-08T06:11","2026-11-09T06:12","2026-11-10T06:13"],
          "sunset":["2026-11-08T17:05","2026-11-09T17:04","2026-11-10T17:04"]}}
        """.trimIndent()
    }

    @Test fun `parses current, the next 24 hours from now, and days from today`() {
        val w = Weather.parse(forecast(), """{"current":{"time":"2026-11-09T05:00","pm10":40.0,"dust":12.0}}""", 1000L)
        assertEquals(24.4, w.temp, 0.001)
        assertEquals(45, w.humidity)
        assertEquals(200, w.windFrom)
        assertEquals(36, w.hours.size) // enough for tonight & tomorrow
        assertEquals(5, w.hours.first().at.hour) // starts at the current hour
        assertEquals("2026-11-09", w.days.first().date.toString()) // yesterday dropped
        assertEquals(12.0, w.dust!!, 0.001)
        assertEquals(Sky.CLEAR, w.sky)
        assertEquals("06:12", w.today!!.sunrise!!.toLocalTime().toString())
    }

    @Test fun `hours and sun times come in the phone's time when the place is in another zone`() {
        // The place is Dubai (UTC+4); the phone is on Cairo time (UTC+2).
        val dubai = forecast().replaceFirst("{", "{\"utc_offset_seconds\":14400,")
        val w = Weather.parse(dubai, null, 0L, phoneZone = java.time.ZoneId.of("Africa/Cairo"))
        assertEquals("2026-11-09T03:30", w.now.toString())
        assertEquals(3, w.hours.first().at.hour)
        assertEquals("04:12", w.today!!.sunrise!!.toLocalTime().toString())
        assertEquals("2026-11-09", w.days.first().date.toString()) // still the place's own days
        // Same zone: nothing moves.
        val same = Weather.parse(dubai, null, 0L, phoneZone = java.time.ZoneOffset.ofHours(4))
        assertEquals("2026-11-09T05:30", same.now.toString())
        assertEquals("06:12", same.today!!.sunrise!!.toLocalTime().toString())
    }

    @Test fun `air quality is optional`() {
        val w = Weather.parse(forecast(), null, 0L)
        assertNull(w.dust)
        val bad = Weather.parse(forecast(), "not json", 0L)
        assertNull(bad.dust)
    }

    @Test fun `sky words, with dust and haze winning on dry days`() {
        assertEquals(Sky.CLEAR, Weather.sky(0))
        assertEquals(Sky.FAIR, Weather.sky(2))
        assertEquals(Sky.FOG, Weather.sky(45))
        assertEquals(Sky.RAIN, Weather.sky(63))
        assertEquals(Sky.SHOWERS, Weather.sky(81))
        assertEquals(Sky.STORM, Weather.sky(95))
        assertEquals(Sky.DUST, Weather.sky(0, dust = 200.0))
        assertEquals(Sky.HAZE, Weather.sky(1, dust = 80.0))
        assertEquals(Sky.HAZE, Weather.sky(1, pm10 = 180.0))
        assertEquals(Sky.RAIN, Weather.sky(63, dust = 300.0)) // rain is rain
    }

    // ---- Outlook: built from hand-made hours so each rule is tested on its own ----------

    private val day = java.time.LocalDate.of(2026, 11, 9)

    private fun hours(from: Int = 0, count: Int = 36, f: (Int, HourPoint) -> HourPoint = { _, h -> h }): List<HourPoint> =
        (0 until count).map { i ->
            val at = day.atStartOfDay().plusHours((from + i).toLong())
            f(at.hour, HourPoint(at = at, temp = 24.0, rain = 0, code = 1, uv = 3.0, feels = 24.0, wind = 10.0, gust = 15.0))
        }

    private fun data(hs: List<HourPoint>) = WeatherData(
        fetchedAt = 0L, temp = hs.first().temp, feels = hs.first().feels, humidity = 50, windKmh = 10.0, windFrom = 0,
        code = hs.first().code, isDay = true, now = hs.first().at, hours = hs, days = emptyList(),
    )

    private fun texts(o: Outlook) = o.lines.map { it.text }

    @Test fun `a quiet day still says what to wear`() {
        val o = Weather.outlook(data(hours(from = 7) { _, h -> h.copy(uv = 1.0) }), day.atTime(7, 15))
        assertEquals("TODAY", o.title)
        assertEquals(listOf("FEELS {0}° · T-SHIRT WEATHER"), texts(o)) // never "nothing to plan for"
        assertEquals(listOf("24"), o.lines.single().args)
        assertEquals(0, o.lines.single().level)
    }

    @Test fun `rain later in the day gives its hours and an umbrella`() {
        val hs = hours(from = 7) { hr, h -> if (hr in 14..15) h.copy(rain = 70, code = 61) else h }
        val line = Weather.outlook(data(hs), day.atTime(7, 15)).lines.first()
        assertEquals("RAIN {0}–{1} · {2}% · UMBRELLA", line.text)
        assertEquals(listOf("14:00", "16:00", "70"), line.args)
    }

    @Test fun `rain now says when it clears, and one dry hour doesn't split a shower`() {
        val hs = hours(from = 9) { hr, h -> if (hr in setOf(9, 10, 12)) h.copy(rain = 80, code = 63) else h }
        val line = Weather.outlook(data(hs), day.atTime(9, 5)).lines.first()
        assertEquals("RAIN NOW · CLEARS BY {0}", line.text)
        assertEquals(listOf("13:00"), line.args)
    }

    @Test fun `storms are severe and come first`() {
        val hs = hours(from = 7) { hr, h -> if (hr == 16) h.copy(code = 95, rain = 60) else if (hr in 10..14) h.copy(feels = 41.0, temp = 40.0) else h }
        val o = Weather.outlook(data(hs), day.atTime(7, 0))
        assertEquals("STORMS {0}–{1} · STAY IN", o.lines.first().text)
        assertEquals(2, o.lines.first().level)
        assertTrue(texts(o).contains("FEELS {0}° · AVOID THE MIDDAY SUN, WATER"))
    }

    @Test fun `what to wear goes by feels-like and ignores the small hours`() {
        fun lines(hs: List<HourPoint>, at: java.time.LocalDateTime) = Weather.outlook(data(hs), at).lines
        val cool = lines(hours(from = 7) { hr, h -> if (hr >= 19) h.copy(feels = 15.0) else h }, day.atTime(7, 0))
        val wear = cool.first { it.text.startsWith("FEELS") }
        assertEquals("FEELS {0}° · LIGHT JACKET OR SWEATER", wear.text) // dress for the coldest
        assertEquals(listOf("15–24"), wear.args)
        assertEquals(1, wear.level)
        val later = cool.first { it.text.startsWith("DOWN TO") } // a 9° swing: a layer for later
        assertEquals(listOf("15", "19:00"), later.args)
        val coat = lines(hours(from = 7) { hr, h -> if (hr >= 20) h.copy(feels = 3.0) else h }, day.atTime(7, 0))
        assertEquals("FEELS {0}° · COAT, COVER HANDS AND EARS", coat.first { it.text.startsWith("FEELS") }.text)
        // 3 a.m. cold doesn't count for a morning plan
        val night = lines(hours(from = 0) { hr, h -> if (hr in 1..5) h.copy(feels = 3.0) else h }, day.atTime(0, 30))
        assertEquals("FEELS {0}° · T-SHIRT WEATHER", night.first { it.text.startsWith("FEELS") }.text)
        // A warm morning that cools: long sleeves, and the layer later.
        val evening = lines(hours(from = 7) { hr, h -> if (hr >= 20) h.copy(feels = 18.0) else h.copy(feels = 27.0) }, day.atTime(7, 0))
        assertEquals("FEELS {0}° · LONG SLEEVES OR A LIGHT LAYER", evening.first { it.text.startsWith("FEELS") }.text)
        assertTrue(evening.any { it.text == "DOWN TO {0}° BY {1} · A LAYER FOR LATER" })
    }

    @Test fun `evening looks at tonight and tomorrow`() {
        val hs = hours(from = 18) { _, h -> if (h.at.toLocalDate() == day.plusDays(1) && h.at.hour == 8) h.copy(rain = 60, code = 61) else h }
        val clock: (java.time.LocalDateTime) -> String = { t -> (if (t.toLocalDate() != day) "TMRW " else "") + "%02d:00".format(t.hour) }
        val o = Weather.outlook(data(hs), day.atTime(18, 30), clock, endClock = { "%02d:00".format(it.hour) })
        assertEquals("TONIGHT & TOMORROW", o.title)
        assertEquals(listOf("TMRW 08:00", "09:00", "60"), o.lines.first().args)
    }

    @Test fun `dust, wind, fog and strong sun`() {
        val hs = hours(from = 6) { hr, h ->
            when (hr) {
                6, 7 -> h.copy(code = 45)
                in 12..13 -> h.copy(dust = 220.0, uv = 9.4)
                17 -> h.copy(gust = 55.0)
                else -> h
            }
        }
        val o = texts(Weather.outlook(data(hs), day.atTime(6, 10)))
        assertTrue(o.contains("DUST {0}–{1} · MASK, SHUT WINDOWS"))
        assertTrue(o.contains("WINDY FROM {0} · GUSTS {1} KM/H"))
        assertTrue(o.contains("FOG UNTIL {0} · DRIVE CAREFULLY"))
        assertTrue(o.contains("UV {0} AT {1} · SUNSCREEN, AVOID MIDDAY SUN"))
    }

    @Test fun `forecast dust is matched to its hour`() {
        val air = """{"current":{"dust":10.0},"hourly":{"time":["2026-11-09T05:00","2026-11-09T06:00"],"dust":[12.0,180.0]}}"""
        val w = Weather.parse(forecast(), air, 0L)
        assertEquals(180.0, w.hours[1].dust!!, 0.001)
    }

    @Test fun `refresh every 30 minutes, labels and compass`() {
        val w = Weather.parse(forecast(), null, 0L)
        assertFalse(Weather.isDue(w, 29 * 60_000L))
        assertTrue(Weather.isDue(w, 30 * 60_000L))
        assertTrue(Weather.isDue(null, 0L))
        assertEquals("JUST NOW" to emptyList<String>(), Weather.ageLabel(0, arabic = false))
        assertEquals("{0} AGO" to listOf("12 MIN"), Weather.ageLabel(12, arabic = false))
        assertEquals("{0} AGO" to listOf("2 H"), Weather.ageLabel(130, arabic = false))
        assertEquals("{0} AGO" to listOf("3 دقائق"), Weather.ageLabel(3, arabic = true))
        assertEquals("N", Weather.compass(0))
        assertEquals("NE", Weather.compass(40))
        assertEquals("SW", Weather.compass(225))
        assertEquals("N", Weather.compass(350))
        assertEquals("30.04", Weather.roundCoord(30.0444))
        assertEquals("0", Weather.fmt(-0.3))
    }

    @Test fun `a cache only counts for the place it was fetched for`() {
        val here = Weather.parse(forecast(), null, 0L, lat = 31.20, lng = 29.92) // Alexandria
        val tenMin = 10 * 60_000L
        assertFalse(Weather.isDueFor(here, tenMin, 31.21, 29.93)) // same place, fresh
        assertTrue(Weather.isDueFor(here, tenMin, 30.04, 31.24)) // Cairo: refetch at once
        assertTrue(Weather.isDueFor(here, 31 * 60_000L, 31.20, 29.92)) // old
        val legacy = Weather.parse(forecast(), null, 0L) // cache from before coordinates were saved
        assertTrue(Weather.isDueFor(legacy, tenMin, 31.20, 29.92))
        assertTrue(Weather.isDueFor(null, 0L, 31.20, 29.92))
    }

    @Test fun homeShowsOneLineAndCountsTheRest() {
        val red = OutlookLine("STORMS NOW · UNTIL {0} · STAY IN", listOf("16:00"), 2)
        val amber = OutlookLine("UV {0} AT {1} · SUNSCREEN, HAT", listOf("7", "12:00"), 1)
        val green = OutlookLine("UV {0} AT {1} · SHADE AT MIDDAY", listOf("4", "12:00"), 0)
        assertEquals(listOf(amber) to 1, Weather.homeLines(listOf(amber, green)))
        assertEquals(listOf(red) to 2, Weather.homeLines(listOf(red, amber, green)))
        assertEquals(listOf(green) to 0, Weather.homeLines(listOf(green)))
        assertEquals(emptyList<OutlookLine>() to 0, Weather.homeLines(emptyList()))
    }

    @Test fun homeNeverLeavesARedLineBehind() {
        val red1 = OutlookLine("STORMS NOW · UNTIL {0} · STAY IN", listOf("16:00"), 2)
        val red2 = OutlookLine("AIR VERY UNHEALTHY {0} · {1} · STAY IN, MASK OUT", listOf("210", "x"), 2)
        val amber = OutlookLine("UV {0} AT {1} · SUNSCREEN, HAT", listOf("7", "12:00"), 1)
        val (shown, others) = Weather.homeLines(listOf(red1, red2, amber))
        assertEquals(listOf(red1, red2), shown)
        assertEquals(1, others)
    }
}
