package dev.console.launcher.data

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reference values are published timetables (fetched 26 Oct 2026):
 * - Cairo, Egyptian General Authority of Survey, 25 Oct 2026, UTC+3 — makkahlive.net
 * - Makkah, Umm al-Qura, 25 Oct 2026 — timesprayer.com (Hijri 14 Jumada I 1448)
 * Their exact coordinates aren't published, so a ±2 minute tolerance is allowed.
 */
class PrayerTest {

    private fun params(m: PrayerMethod) = PrayerParams(m, 1.0, HighLatRule.ANGLE, List(5) { 0 })

    private fun assertNear(label: String, expected: String, actual: LocalDateTime, tolMin: Long = 2) {
        val e = LocalTime.parse(expected)
        val diff = Math.abs(Duration.between(e, actual.toLocalTime()).toMinutes())
        assertTrue("$label: expected ~$expected, got ${actual.toLocalTime()}", diff <= tolMin)
    }

    @Test fun `Cairo Egyptian method matches the published timetable`() {
        val d = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357, params(PrayerMethod.EGYPT), ZoneId.of("Africa/Cairo"))
        assertNear("Fajr", "05:36", d.times.getValue(Prayer.FAJR))
        assertNear("Sunrise", "07:04", d.sunrise)
        assertNear("Dhuhr", "12:40", d.times.getValue(Prayer.DHUHR))
        assertNear("Asr", "15:49", d.times.getValue(Prayer.ASR))
        assertNear("Maghrib", "18:14", d.times.getValue(Prayer.MAGHRIB))
        assertNear("Isha", "19:32", d.times.getValue(Prayer.ISHA))
    }

    @Test fun `Makkah Umm al-Qura matches the published timetable`() {
        val d = PrayerCalc.day(LocalDate.of(2026, 10, 25), 21.4225, 39.8262, params(PrayerMethod.UMM_AL_QURA), ZoneId.of("Asia/Riyadh"))
        assertNear("Fajr", "05:03", d.times.getValue(Prayer.FAJR))
        assertNear("Sunrise", "06:20", d.sunrise)
        assertNear("Dhuhr", "12:05", d.times.getValue(Prayer.DHUHR))
        assertNear("Asr", "15:22", d.times.getValue(Prayer.ASR))
        assertNear("Maghrib", "17:49", d.times.getValue(Prayer.MAGHRIB))
        assertNear("Isha", "19:19", d.times.getValue(Prayer.ISHA))
        // Umm al-Qura Isha is exactly Maghrib + 90 minutes.
        assertEquals(90, Duration.between(d.times.getValue(Prayer.MAGHRIB), d.times.getValue(Prayer.ISHA)).toMinutes())
    }

    @Test fun `Hanafi Asr is later than standard`() {
        val z = ZoneId.of("Africa/Cairo")
        val std = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357, params(PrayerMethod.EGYPT), z)
        val han = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357,
            PrayerParams(PrayerMethod.EGYPT, 2.0, HighLatRule.ANGLE, List(5) { 0 }), z)
        assertTrue(han.times.getValue(Prayer.ASR).isAfter(std.times.getValue(Prayer.ASR)))
    }

    @Test fun `minute offsets are applied per prayer`() {
        val z = ZoneId.of("Africa/Cairo")
        val base = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357, params(PrayerMethod.EGYPT), z)
        val adj = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357,
            PrayerParams(PrayerMethod.EGYPT, 1.0, HighLatRule.ANGLE, listOf(2, 0, 0, -3, 5)), z)
        assertEquals(2, Duration.between(base.times[Prayer.FAJR], adj.times[Prayer.FAJR]).toMinutes())
        assertEquals(0, Duration.between(base.times[Prayer.DHUHR], adj.times[Prayer.DHUHR]).toMinutes())
        assertEquals(-3, Duration.between(base.times[Prayer.MAGHRIB], adj.times[Prayer.MAGHRIB]).toMinutes())
        assertEquals(5, Duration.between(base.times[Prayer.ISHA], adj.times[Prayer.ISHA]).toMinutes())
    }

    @Test fun `times are ordered, also at high latitude in summer`() {
        for ((lat, lng, zone) in listOf(
            Triple(30.0444, 31.2357, "Africa/Cairo"),
            Triple(59.9139, 10.7522, "Europe/Oslo"), // no astronomical night in June
            Triple(51.5074, -0.1278, "Europe/London"),
        )) {
            for (date in listOf(LocalDate.of(2026, 6, 21), LocalDate.of(2026, 12, 21))) {
                for (rule in HighLatRule.entries.filter { it != HighLatRule.NONE }) {
                    val d = PrayerCalc.day(date, lat, lng, PrayerParams(PrayerMethod.MWL, 1.0, rule, List(5) { 0 }), ZoneId.of(zone))
                    val seq = listOf(d.times[Prayer.FAJR]!!, d.sunrise, d.times[Prayer.DHUHR]!!, d.times[Prayer.ASR]!!, d.times[Prayer.MAGHRIB]!!, d.times[Prayer.ISHA]!!)
                    assertEquals("$zone $date $rule out of order: $seq", seq.sorted(), seq)
                }
            }
        }
    }

    @Test fun `next prayer rolls over to tomorrow's Fajr after Isha`() {
        val z = ZoneId.of("Africa/Cairo")
        val n = PrayerCalc.next(LocalDateTime.of(2026, 10, 25, 23, 0), 30.0444, 31.2357, params(PrayerMethod.EGYPT), z)
        assertEquals(Prayer.FAJR, n.prayer)
        assertEquals(LocalDate.of(2026, 10, 26), n.at.toLocalDate())
        assertTrue(n.minutesLeft in 300..480)
    }

    @Test fun `last third is sunrise minus a third of the Maghrib-to-sunrise night`() {
        val z = ZoneId.of("Africa/Cairo")
        val p = params(PrayerMethod.EGYPT)
        val evening = LocalDateTime.of(2026, 10, 25, 21, 0)
        val today = PrayerCalc.day(LocalDate.of(2026, 10, 25), 30.0444, 31.2357, p, z)
        val tomorrow = PrayerCalc.day(LocalDate.of(2026, 10, 26), 30.0444, 31.2357, p, z)
        val night = Duration.between(today.times.getValue(Prayer.MAGHRIB), tomorrow.sunrise)
        assertEquals(tomorrow.sunrise.minus(night.dividedBy(3)), PrayerCalc.lastThird(evening, 30.0444, 31.2357, p, z))
        // Before dawn, the night in progress is used (yesterday's Maghrib → today's sunrise).
        val beforeDawn = LocalDateTime.of(2026, 10, 26, 2, 0)
        assertEquals(tomorrow.sunrise.minus(night.dividedBy(3)), PrayerCalc.lastThird(beforeDawn, 30.0444, 31.2357, p, z))
    }

    @Test fun `Hijri date for 25 Oct 2026 is 14 Jumada I 1448`() {
        assertEquals("14 JUMADA I 1448", Hijri.label(LocalDate.of(2026, 10, 25), 0))
        assertEquals("15 JUMADA I 1448", Hijri.label(LocalDate.of(2026, 10, 25), 1))
    }

    @Test fun `method by time zone`() {
        assertEquals(PrayerMethod.EGYPT, PrayerMethod.forZone("Africa/Cairo"))
        assertEquals(PrayerMethod.UMM_AL_QURA, PrayerMethod.forZone("Asia/Riyadh"))
    }

    @Test fun `just-passed prayer shows for 20 minutes`() {
        val d = LocalDate.of(2026, 10, 25)
        val times = mapOf(
            Prayer.FAJR to d.atTime(4, 30), Prayer.DHUHR to d.atTime(11, 40), Prayer.ASR to d.atTime(14, 50),
            Prayer.MAGHRIB to d.atTime(17, 15), Prayer.ISHA to d.atTime(18, 35),
        )
        assertEquals(Prayer.ASR to 7L, PrayerCalc.recent(times, d.atTime(14, 57)))
        assertEquals(Prayer.ASR to 0L, PrayerCalc.recent(times, d.atTime(14, 50)))
        assertEquals(null, PrayerCalc.recent(times, d.atTime(15, 10))) // 20 min: back to the countdown
        assertEquals(null, PrayerCalc.recent(times, d.atTime(14, 49)))
        assertEquals(null, PrayerCalc.recent(times, d.atTime(3, 0))) // before Fajr
    }

    @Test fun `maghrib holds NOW for a shorter window than the others`() {
        val d = LocalDate.of(2026, 12, 15)
        val times = mapOf(
            Prayer.FAJR to d.atTime(5, 10), Prayer.DHUHR to d.atTime(11, 50), Prayer.ASR to d.atTime(14, 40),
            Prayer.MAGHRIB to d.atTime(17, 0), Prayer.ISHA to d.atTime(18, 25),
        )
        assertTrue(PrayerCalc.nowMinutes(Prayer.MAGHRIB) < PrayerCalc.nowMinutes(Prayer.ISHA))
        // Maghrib: inside, at the edge, outside.
        assertEquals(Prayer.MAGHRIB to 0L, PrayerCalc.recent(times, d.atTime(17, 0)))
        assertEquals(Prayer.MAGHRIB to 9L, PrayerCalc.recent(times, d.atTime(17, 9, 59)))
        assertEquals(null, PrayerCalc.recent(times, d.atTime(17, 10)))
        // Isha and Fajr keep 20 minutes.
        assertEquals(Prayer.ISHA to 19L, PrayerCalc.recent(times, d.atTime(18, 44)))
        assertEquals(null, PrayerCalc.recent(times, d.atTime(18, 45)))
        assertEquals(Prayer.FAJR to 15L, PrayerCalc.recent(times, d.atTime(5, 25)))
        assertEquals(null, PrayerCalc.recent(times, d.atTime(5, 30)))
        // Every prayer has a window, none longer than the usual iqama gap.
        Prayer.entries.forEach { assertTrue(it.name, PrayerCalc.nowMinutes(it) in 5L..30L) }
    }
}
