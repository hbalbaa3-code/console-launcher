package dev.console.launcher.data

import dev.console.launcher.i18n.Strings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** The "what it means" panels behind ATMOS readings. */
class WeatherExplainTest {
    private val clock: (LocalDateTime) -> String = { "%02d:00".format(it.hour) }
    private val alex = 31.2 to 29.95

    /** A morning in Alexandria; [hour] tweaks each of the next 24 hours. */
    private fun data(
        at: Int = 6,
        temp: Double = 16.0, feels: Double = 16.0, humidity: Int = 82, wind: Double = 5.0, from: Int = 180,
        dew: Double? = 13.0, gust: Double? = 9.0, cloud: Int? = 20, uv: Double = 0.0, dayUv: Double = 4.0,
        dust: Double? = 0.0, pm10: Double? = 27.0, pm25: Double? = 12.0, place: Pair<Double, Double> = alex,
        hour: (Int, HourPoint) -> HourPoint = { _, h -> h },
    ): WeatherData {
        val now = LocalDateTime.of(2026, 11, 24, at, 0)
        val hs = (0 until 36).map { i ->
            val t = now.plusHours(i.toLong())
            hour(i, HourPoint(t, temp + i * 0.5, 0, 1, uv = if (t.hour in 10..14) dayUv else 0.0, feels = feels + i * 0.5, wind = wind, gust = gust ?: wind, dust = dust, humidity = humidity - i, dew = dew, windFrom = from, cloud = cloud, pm10 = pm10))
        }
        return WeatherData(
            fetchedAt = 0L, temp = temp, feels = feels, humidity = humidity, windKmh = wind, windFrom = from, code = 1,
            isDay = at in 7..16, now = now, hours = hs,
            days = listOf(DayPoint(LocalDate.of(2026, 11, 24), 15.0, 23.0, 1, 10, dayUv, now.withHour(6).withMinute(35), now.withHour(16).withMinute(58))),
            dust = dust, pm10 = pm10, pm25 = pm25, dew = dew, gust = gust, cloud = cloud, lat = place.first, lng = place.second,
        ).copy(hours = hs.map { if (it.at == now) it.copy(uv = uv) else it })
    }

    private fun texts(e: Explanation) = (e.means + e.now + e.ahead + e.advice).map { it.text }

    @Test fun `bands follow the scale tops`() {
        assertEquals(0, WeatherExplain.band(1.0, listOf(2.0, 12.0)))
        assertEquals(1, WeatherExplain.band(2.0, listOf(2.0, 12.0)))
        assertEquals(2, WeatherExplain.band(50.0, listOf(2.0, 12.0)))
    }

    @Test fun `feels says why it differs from the air`() {
        val chill = WeatherExplain.explain(Gauge.FEELS, data(temp = 10.0, feels = 6.0, wind = 25.0), clock)
        assertTrue(texts(chill).any { "wind chill" in it })
        assertEquals("CHILLY", chill.scale[chill.band])
        val muggy = WeatherExplain.explain(Gauge.FEELS, data(temp = 30.0, feels = 34.0, humidity = 75), clock)
        assertTrue(texts(muggy).any { "sweat dries slowly" in it })
        val same = WeatherExplain.explain(Gauge.FEELS, data(), clock)
        assertTrue(texts(same).first { "air" in it && "Same" in it }.isNotEmpty())
    }

    @Test fun `humidity explains dew point, the overnight rise and sea air`() {
        val e = WeatherExplain.explain(Gauge.HUMIDITY, data(at = 6, humidity = 82, from = 0), clock)
        val t = texts(e)
        assertTrue(t.any { it.startsWith("Dew point {0}°: comfortable") })
        assertTrue(t.any { "cooled overnight" in it })
        assertTrue(t.any { "Mediterranean" in it })
        assertEquals("VERY HUMID", e.scale[e.band])
        // Outside Egypt there is no Mediterranean line.
        val far = WeatherExplain.explain(Gauge.HUMIDITY, data(from = 0, place = 51.5 to -0.1), clock)
        assertFalse(texts(far).any { "Mediterranean" in it })
        // Near the dew point: fog warning.
        val fog = WeatherExplain.explain(Gauge.HUMIDITY, data(temp = 14.0, dew = 13.0, humidity = 94), clock)
        assertTrue(texts(fog).any { "mist, fog or heavy dew" in it })
    }

    @Test fun `wind names the direction, the desert and the afternoon build-up`() {
        val e = WeatherExplain.explain(Gauge.WIND, data(wind = 5.0, from = 180) { i, h -> if (i == 8) h.copy(wind = 30.0, gust = 52.0) else h }, clock)
        val t = texts(e)
        assertEquals("LIGHT", e.scale[e.band])
        assertTrue(t.any { it.startsWith("From the {0}") })
        assertTrue(t.any { "south wind crosses the desert" in it })
        assertFalse(t.any { "Khamaseen" in it }) // November: not its season
        assertTrue(t.any { "early afternoon" in it }) // peak at 14:00
        assertEquals(2, e.severity) // 52 km/h gusts
        val sayFrom = e.now.first { it.text.startsWith("From the") }
        assertEquals(listOf("south", "north"), sayFrom.args)
        // Gusts no stronger than the wind aren't worth a mention.
        val steady = WeatherExplain.explain(Gauge.WIND, data(wind = 11.0, gust = 11.0), clock)
        assertFalse(texts(steady).any { "gusts" in it })
    }

    @Test fun `uv at night, the protection window and the day's peak band`() {
        val e = WeatherExplain.explain(Gauge.UV, data(at = 6, uv = 0.0, dayUv = 6.5), clock)
        val t = texts(e)
        assertTrue(t.any { "below the horizon" in it })
        assertEquals("HIGH", e.scale[e.band]) // the day's peak, not 0 now
        assertEquals("TODAY'S PEAK", e.bandOf)
        val window = e.ahead.first { it.text.startsWith("3 or more") }
        assertEquals(listOf("10:00", "15:00"), window.args)
        // Just after sunrise the sun is low, not below the horizon (whatever the day flag says).
        val dawn = WeatherExplain.explain(Gauge.UV, data(at = 6, uv = 0.1).let { it.copy(now = it.now.withMinute(50)) }, clock)
        assertTrue(texts(dawn).any { "the sun is low" in it })
    }

    @Test fun `dust peak and its share of pm10`() {
        val e = WeatherExplain.explain(Gauge.DUST, data(dust = 30.0, pm10 = 60.0) { i, h -> if (i == 10) h.copy(dust = 220.0) else h }, clock)
        val t = texts(e)
        assertTrue(t.any { it.startsWith("Peaks about") })
        assertEquals(listOf("DUSTY"), e.ahead.first { it.text.startsWith("At its worst") }.args)
        assertEquals("50", e.now.first { "part of PM10" in it.text }.args[0])
        assertTrue(t.any { "inhaler" in it })
    }

    @Test fun `pm10 against the WHO guideline, and where it comes from`() {
        val clean = WeatherExplain.explain(Gauge.PM10, data(pm10 = 27.0, dust = 0.0), clock)
        assertTrue(texts(clean).any { it.startsWith("Under the WHO") })
        assertTrue(texts(clean).any { "Almost none of it is desert dust" in it })
        val dusty = WeatherExplain.explain(Gauge.PM10, data(pm10 = 180.0, dust = 140.0), clock)
        assertEquals("4.0", dusty.now.first { "times the WHO" in it.text }.args[0])
        assertTrue(texts(dusty).any { it.startsWith("Mostly desert dust") })
        assertEquals("UNHEALTHY", dusty.scale[dusty.band])
    }

    @Test fun `every sentence and scale word has its Arabic`() {
        val cases = listOf(
            data(), data(at = 14, temp = 33.0, feels = 38.0, humidity = 25, wind = 45.0, from = 270, uv = 9.0, dayUv = 11.5, dust = 600.0, pm10 = 300.0, cloud = 90),
            data(at = 22, temp = 4.0, feels = -1.0, wind = 20.0, from = 90, dew = 3.5, humidity = 96, dust = 70.0, pm10 = 120.0),
            data(at = 12, temp = 20.0, feels = 22.0, humidity = 40, wind = 0.0, uv = 2.0, dayUv = 2.0, dust = null, pm10 = null, pm25 = null, dew = null, gust = null, cloud = null),
            data(temp = 10.0, feels = 7.0, wind = 3.0, humidity = 20),
        )
        val missing = sortedSetOf<String>()
        for (w in cases) for (g in Gauge.entries) {
            val e = WeatherExplain.explain(g, w, clock)
            (texts(e) + e.scale + listOfNotNull(e.bandOf)).filter { Strings.idOf(it) == null }.forEach { missing += it }
            (e.now + e.ahead).flatMap { it.args }.filter { it.all { c -> c.isUpperCase() || c == ' ' } && it.length > 2 }
                .filter { Strings.idOf(it) == null }.forEach { missing += it }
        }
        assertTrue("missing Arabic: $missing", missing.isEmpty())
    }

    @Test fun `parses the extra readings when the feed has them`() {
        val f = """
        {"current":{"time":"2026-11-24T06:30","temperature_2m":16,"apparent_temperature":16,"relative_humidity_2m":82,
          "is_day":0,"weather_code":1,"wind_speed_10m":5,"wind_direction_10m":180,"dew_point_2m":13.1,"wind_gusts_10m":11,"cloud_cover":25},
         "hourly":{"time":["2026-11-24T06:00","2026-11-24T07:00"],"temperature_2m":[16,17],"weather_code":[1,1],
          "relative_humidity_2m":[82,78],"dew_point_2m":[13,13.2],"wind_direction_10m":[180,200],"cloud_cover":[25,30]},
         "daily":{"time":["2026-11-24"],"weather_code":[1],"temperature_2m_max":[23],"temperature_2m_min":[15]}}
        """.trimIndent()
        val air = """{"current":{"pm10":27,"pm2_5":12.5,"dust":0},"hourly":{"time":["2026-11-24T06:00","2026-11-24T07:00"],"dust":[0,1],"pm10":[27,31]}}"""
        val w = Weather.parse(f, air, 0L)
        assertEquals(13.1, w.dew!!, 0.01)
        assertEquals(11.0, w.gust!!, 0.01)
        assertEquals(25, w.cloud)
        assertEquals(12.5, w.pm25!!, 0.01)
        assertEquals(78, w.hours[1].humidity)
        assertEquals(200, w.hours[1].windFrom)
        assertEquals(31.0, w.hours[1].pm10!!, 0.01)
        // An older cache without them still parses.
        val old = Weather.parse(f.replace(",\"dew_point_2m\":13.1", ""), null, 0L)
        assertEquals(null, old.dew)
    }

    /**
     * The heads-up (TODAY line) and the panels' "what to do" read the same rules over the same
     * hours, so they can never disagree. Checked over many random days.
     */
    @Test fun `the TODAY line and the panels always agree`() {
        val rnd = java.util.Random(7)
        repeat(300) {
            val at = rnd.nextInt(24)
            val base = 2.0 + rnd.nextDouble() * 40
            val w = data(at = at, temp = base, feels = base, humidity = 40 + rnd.nextInt(60), wind = rnd.nextDouble() * 30, dayUv = rnd.nextDouble() * 12,
                dust = rnd.nextDouble() * 200, pm10 = rnd.nextDouble() * 200) { _, h ->
                h.copy(
                    feels = base + rnd.nextGaussian() * 4, wind = rnd.nextDouble() * 35, gust = rnd.nextDouble() * 60,
                    dust = rnd.nextDouble() * if (rnd.nextInt(5) == 0) 300.0 else 50.0,
                    pm10 = rnd.nextDouble() * if (rnd.nextInt(5) == 0) 260.0 else 60.0,
                    dew = h.temp - rnd.nextDouble() * 8, humidity = 60 + rnd.nextInt(41), code = if (rnd.nextInt(40) == 0) 45 else 1,
                )
            }
            val now = w.now
            val o = Weather.outlook(w, now, clock).lines
            val head = o.map { it.text }
            fun advice(g: Gauge) = WeatherExplain.explain(g, w, clock, now).advice.map { it.text }

            assertFalse(head.any { "NOTHING TO PLAN FOR" in it })
            // Clothing: the same band both ways.
            val wear = WeatherExplain.WEAR_LINE.indexOf(head.single { it in WeatherExplain.WEAR_LINE })
            assertEquals(listOf(WeatherExplain.WEAR_SAYS[wear]), advice(Gauge.FEELS))
            // Wind, fog, sun: a heads-up line exactly when the panel has something to do.
            assertEquals("wind $head ${advice(Gauge.WIND)}", head.any { it.startsWith("WINDY") }, advice(Gauge.WIND) != listOf("Nothing to plan for."))
            assertEquals("fog $head ${advice(Gauge.HUMIDITY)}", head.any { it.startsWith("FOG") }, advice(Gauge.HUMIDITY).any { "Fog can cut visibility" in it })
            assertEquals("uv $head ${advice(Gauge.UV)}", head.any { it.startsWith("UV") }, advice(Gauge.UV) != listOf("No protection needed for normal time outdoors."))
            // Dust: a DUST line exactly when the panel's advice is at dust level or worse.
            assertEquals("dust $head ${advice(Gauge.DUST)}", head.any { it.startsWith("DUST") }, advice(Gauge.DUST).any { "inhaler handy" in it || "Limit time outdoors" in it })
        }
    }

    @Test fun `every TODAY line has its Arabic`() {
        val rnd = java.util.Random(11)
        val missing = sortedSetOf<String>()
        repeat(300) {
            val base = rnd.nextDouble() * 48 - 2
            val w = data(at = rnd.nextInt(24), temp = base, feels = base, dayUv = rnd.nextDouble() * 12) { _, h ->
                h.copy(
                    feels = base + rnd.nextGaussian() * 6, gust = rnd.nextDouble() * 80, wind = rnd.nextDouble() * 40,
                    dust = rnd.nextDouble() * 400, pm10 = rnd.nextDouble() * 300, rain = rnd.nextInt(100),
                    code = listOf(1, 45, 61, 95)[rnd.nextInt(4)], dew = h.temp - rnd.nextDouble() * 3, humidity = 90,
                )
            }
            Weather.outlook(w, w.now, clock).lines.map { it.text }.filter { Strings.idOf(it) == null }.forEach { missing += it }
        }
        assertTrue("missing Arabic: $missing", missing.isEmpty())
    }
}
