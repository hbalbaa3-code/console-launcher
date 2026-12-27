package dev.darb.widgets.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

// Prayer times, worked out on the phone: the same maths as Darb (dev.console.launcher.data.Prayer),
// copied so both apps give the same minute. Names and words live in the string resources.

enum class Prayer { FAJR, DHUHR, ASR, MAGHRIB, ISHA }

/**
 * Calculation methods in common use. Isha is either an angle or a fixed number of minutes
 * after Maghrib ([ishaMinutes] > 0).
 */
enum class PrayerMethod(val key: String, val fajr: Double, val isha: Double, val ishaMinutes: Int = 0) {
    MWL("mwl", 18.0, 17.0),
    EGYPT("egypt", 19.5, 17.5),
    UMM_AL_QURA("ummalqura", 18.5, 0.0, 90),
    ISNA("isna", 15.0, 15.0),
    KARACHI("karachi", 18.0, 18.0),
    DUBAI("dubai", 18.2, 18.2),
    KUWAIT("kuwait", 18.0, 17.5),
    QATAR("qatar", 18.0, 0.0, 90),
    SINGAPORE("singapore", 20.0, 18.0),
    TURKEY("turkey", 18.0, 17.0),
    ALGERIA("algeria", 18.0, 17.0),
    MOROCCO("morocco", 19.0, 17.0),
    JORDAN("jordan", 18.0, 18.0);

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key }

        /** Best guess from the phone's time zone; Muslim World League elsewhere. */
        fun forZone(zone: String): PrayerMethod = when {
            zone == "Africa/Cairo" || zone == "Africa/Khartoum" -> EGYPT
            zone in setOf("Asia/Riyadh", "Asia/Aden") -> UMM_AL_QURA
            zone == "Asia/Dubai" || zone == "Asia/Muscat" -> DUBAI
            zone == "Asia/Kuwait" || zone == "Asia/Baghdad" || zone == "Asia/Bahrain" -> KUWAIT
            zone == "Asia/Qatar" -> QATAR
            zone == "Asia/Amman" || zone == "Asia/Damascus" || zone == "Asia/Beirut" || zone == "Asia/Gaza" || zone == "Asia/Hebron" -> JORDAN
            zone in setOf("Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka", "Asia/Kabul") -> KARACHI
            zone in setOf("Asia/Singapore", "Asia/Kuala_Lumpur", "Asia/Jakarta", "Asia/Makassar", "Asia/Brunei") -> SINGAPORE
            zone == "Europe/Istanbul" || zone == "Asia/Istanbul" -> TURKEY
            zone == "Africa/Algiers" || zone == "Africa/Tunis" -> ALGERIA
            zone == "Africa/Casablanca" -> MOROCCO
            zone.startsWith("America/") || zone.startsWith("Canada/") || zone.startsWith("US/") -> ISNA
            else -> MWL
        }
    }
}

/** What to do where twilight never ends (high latitudes in summer). */
enum class HighLatRule(val key: String) {
    ANGLE("angle"),
    MIDDLE("middle"),
    SEVENTH("seventh"),
    NONE("none");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ANGLE
    }
}

data class PrayerParams(
    val method: PrayerMethod,
    val asrFactor: Double,
    val highLat: HighLatRule,
    val offsets: List<Int>,
)

data class PrayerDay(val date: LocalDate, val times: Map<Prayer, LocalDateTime>, val sunrise: LocalDateTime)

data class NextPrayer(val prayer: Prayer, val at: LocalDateTime, val minutesLeft: Long)

/**
 * Prayer times computed on the phone, no network. Algorithm after praytimes.org
 * (Hamid Zarrabi-Zadeh): solar position, angle-based Fajr/Isha, shadow-ratio Asr, and
 * night-portion fallbacks for high latitudes.
 */
object PrayerCalc {
    private const val RISE_SET_ANGLE = 0.833

    fun day(date: LocalDate, lat: Double, lng: Double, p: PrayerParams, zone: ZoneId = ZoneId.systemDefault()): PrayerDay {
        val tz = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val jDate = julian(date.year, date.monthValue, date.dayOfMonth) - lng / (15.0 * 24.0)

        fun sunPosition(jd: Double): Pair<Double, Double> {
            val d = jd - 2451545.0
            val g = fixAngle(357.529 + 0.98560028 * d)
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = fixAngle(q + 1.915 * dSin(g) + 0.020 * dSin(2 * g))
            val e = 23.439 - 0.00000036 * d
            val ra = dAtan2(dCos(e) * dSin(l), dCos(l)) / 15.0
            val eqt = q / 15.0 - fixHour(ra)
            val decl = dAsin(dSin(e) * dSin(l))
            return decl to eqt
        }

        fun midDay(t: Double): Double = fixHour(12 - sunPosition(jDate + t).second)

        /** NaN when the sun never reaches that angle that day. */
        fun sunAngleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sunPosition(jDate + t).first
            val noon = midDay(t)
            val x = (-dSin(angle) - dSin(decl) * dSin(lat)) / (dCos(decl) * dCos(lat))
            if (x < -1.0 || x > 1.0) return Double.NaN
            val tt = dAcos(x) / 15.0
            return noon + if (ccw) -tt else tt
        }

        fun asrTime(t: Double): Double {
            val decl = sunPosition(jDate + t).first
            val angle = -dAtan(1.0 / (p.asrFactor + dTan(abs(lat - decl))))
            return sunAngleTime(angle, t, ccw = false)
        }

        var fajr = sunAngleTime(p.method.fajr, 5 / 24.0, ccw = true)
        val sunrise = sunAngleTime(RISE_SET_ANGLE, 6 / 24.0, ccw = true)
        val dhuhr = midDay(12 / 24.0)
        val asr = asrTime(13 / 24.0)
        val maghrib = sunAngleTime(RISE_SET_ANGLE, 18 / 24.0, ccw = false)
        var isha = if (p.method.ishaMinutes > 0) maghrib + p.method.ishaMinutes / 60.0
        else sunAngleTime(p.method.isha, 18 / 24.0, ccw = false)

        // High latitudes: cap how far Fajr/Isha may sit from sunrise/sunset.
        if (p.highLat != HighLatRule.NONE && !sunrise.isNaN() && !maghrib.isNaN()) {
            val night = fixHour(sunrise - maghrib)
            fun portion(angle: Double) = night * when (p.highLat) {
                HighLatRule.MIDDLE -> 0.5
                HighLatRule.SEVENTH -> 1.0 / 7.0
                else -> angle / 60.0
            }
            val fajrMax = portion(p.method.fajr)
            if (fajr.isNaN() || fixHour(sunrise - fajr) > fajrMax) fajr = sunrise - fajrMax
            if (p.method.ishaMinutes == 0) {
                val ishaMax = portion(p.method.isha)
                if (isha.isNaN() || fixHour(isha - maghrib) > ishaMax) isha = maghrib + ishaMax
            }
        }

        val shift = tz - lng / 15.0
        fun at(hours: Double, extraMin: Int = 0): LocalDateTime {
            val h = if (hours.isNaN()) dhuhr else hours
            val minutes = floor((h + shift) * 60.0 + 0.5).toLong() + extraMin
            return date.atStartOfDay().plusMinutes(minutes)
        }
        val o = p.offsets
        return PrayerDay(
            date = date,
            times = mapOf(
                Prayer.FAJR to at(fajr, o.getOrElse(0) { 0 }),
                Prayer.DHUHR to at(dhuhr, o.getOrElse(1) { 0 }),
                Prayer.ASR to at(asr, o.getOrElse(2) { 0 }),
                Prayer.MAGHRIB to at(maghrib, o.getOrElse(3) { 0 }),
                Prayer.ISHA to at(isha, o.getOrElse(4) { 0 }),
            ),
            sunrise = at(sunrise),
        )
    }

    /**
     * Start of the last third of the current (or coming) night, taking the night as
     * Maghrib → sunrise: sunrise − (sunrise − Maghrib) / 3.
     */
    fun lastThird(now: LocalDateTime, lat: Double, lng: Double, p: PrayerParams, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime {
        val date = now.toLocalDate()
        val today = day(date, lat, lng, p, zone)
        val (dusk, dawn) = if (now.isBefore(today.sunrise)) {
            day(date.minusDays(1), lat, lng, p, zone).times.getValue(Prayer.MAGHRIB) to today.sunrise
        } else {
            today.times.getValue(Prayer.MAGHRIB) to day(date.plusDays(1), lat, lng, p, zone).sunrise
        }
        return dawn.minus(java.time.Duration.between(dusk, dawn).dividedBy(3))
    }

    /**
     * How long home holds "MAGHRIB · NOW" after a prayer comes in: about the usual gap to the
     * iqama. Maghrib's iqama comes soonest (a few minutes after the athan), so its window is
     * shorter. The one place to change them.
     */
    val NOW_MINUTES: Map<Prayer, Long> = mapOf(
        Prayer.FAJR to 20L,
        Prayer.DHUHR to 20L,
        Prayer.ASR to 20L,
        Prayer.MAGHRIB to 10L,
        Prayer.ISHA to 20L,
    )

    fun nowMinutes(p: Prayer): Long = NOW_MINUTES[p] ?: 20L

    /**
     * The prayer whose time came in less than its [nowMinutes] ago, with the minutes since, or
     * null. [times] is one day's times; a time exactly now counts as 0 minutes ago.
     */
    fun recent(times: Map<Prayer, LocalDateTime>, now: LocalDateTime): Pair<Prayer, Long>? =
        times.entries
            .filter { !it.value.isAfter(now) }
            .maxByOrNull { it.value }
            ?.let { it.key to java.time.Duration.between(it.value, now).toMinutes() }
            ?.takeIf { it.second < nowMinutes(it.first) }

    fun next(now: LocalDateTime, lat: Double, lng: Double, p: PrayerParams, zone: ZoneId = ZoneId.systemDefault()): NextPrayer {
        val today = day(now.toLocalDate(), lat, lng, p, zone)
        val upcoming = today.times.entries.firstOrNull { it.value.isAfter(now) }
            ?: day(now.toLocalDate().plusDays(1), lat, lng, p, zone).times.entries.first()
        val minutes = java.time.Duration.between(now.withSecond(0).withNano(0), upcoming.value).toMinutes()
        return NextPrayer(upcoming.key, upcoming.value, minutes)
    }

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun rad(d: Double) = d * Math.PI / 180.0
    private fun deg(r: Double) = r * 180.0 / Math.PI
    private fun dSin(d: Double) = sin(rad(d))
    private fun dCos(d: Double) = cos(rad(d))
    private fun dTan(d: Double) = tan(rad(d))
    private fun dAsin(x: Double) = deg(asin(x))
    private fun dAcos(x: Double) = deg(acos(x))
    private fun dAtan(x: Double) = deg(atan(x))
    private fun dAtan2(y: Double, x: Double) = deg(atan2(y, x))
    private fun fixAngle(a: Double) = a - 360.0 * floor(a / 360.0)
    private fun fixHour(a: Double) = a - 24.0 * floor(a / 24.0)
}

