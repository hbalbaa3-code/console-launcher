package dev.console.launcher.data

import dev.console.launcher.R

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Prayer(val label: String, val short: String) {
    FAJR("FAJR", "FJR"),
    DHUHR("DHUHR", "DHR"),
    ASR("ASR", "ASR"),
    MAGHRIB("MAGHRIB", "MGR"),
    ISHA("ISHA", "ISH"),
}

/**
 * Calculation methods in common use. Isha is either an angle or a fixed number of minutes
 * after Maghrib ([ishaMinutes] > 0).
 */
enum class PrayerMethod(val key: String, val label: String, val fajr: Double, val isha: Double, val ishaMinutes: Int = 0) {
    MWL("mwl", "MUSLIM WORLD LEAGUE", 18.0, 17.0),
    EGYPT("egypt", "EGYPTIAN AUTHORITY", 19.5, 17.5),
    UMM_AL_QURA("ummalqura", "UMM AL-QURA, MAKKAH", 18.5, 0.0, 90),
    ISNA("isna", "ISNA, N. AMERICA", 15.0, 15.0),
    KARACHI("karachi", "KARACHI, ISLAMIC SCIENCES", 18.0, 18.0),
    DUBAI("dubai", "DUBAI (UAE)", 18.2, 18.2),
    KUWAIT("kuwait", "KUWAIT", 18.0, 17.5),
    QATAR("qatar", "QATAR", 18.0, 0.0, 90),
    SINGAPORE("singapore", "SINGAPORE / MALAYSIA", 20.0, 18.0),
    TURKEY("turkey", "TURKEY (DIYANET)", 18.0, 17.0),
    ALGERIA("algeria", "ALGERIA", 18.0, 17.0),
    MOROCCO("morocco", "MOROCCO", 19.0, 17.0),
    JORDAN("jordan", "JORDAN", 18.0, 18.0);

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
enum class HighLatRule(val key: String, val label: String) {
    ANGLE("angle", "ANGLE-BASED"),
    MIDDLE("middle", "MIDDLE OF NIGHT"),
    SEVENTH("seventh", "ONE-SEVENTH"),
    NONE("none", "NONE");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ANGLE
    }
}

@Immutable
data class PrayerParams(
    val method: PrayerMethod,
    val asrFactor: Double,
    val highLat: HighLatRule,
    val offsets: List<Int>,
)

@Immutable
data class PrayerDay(val date: LocalDate, val times: Map<Prayer, LocalDateTime>, val sunrise: LocalDateTime)

@Immutable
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

/** Hijri date (Umm al-Qura calendar, built into Java), with a ±days correction for local sighting. */
object Hijri {
    private val MONTHS = listOf(
        "MUHARRAM", "SAFAR", "RABI I", "RABI II", "JUMADA I", "JUMADA II",
        "RAJAB", "SHA'BAN", "RAMADAN", "SHAWWAL", "DHU AL-QADAH", "DHU AL-HIJJAH",
    )

    /**
     * "29 JUMADA I 1448", or in Arabic "٢٩ جمادى الأولى ١٤٤٨ هـ". [arabic] picks the month names
     * (independent of the interface language), [arabicDigits] the digits.
     */
    fun label(
        date: LocalDate,
        adjustDays: Int,
        arabic: Boolean = dev.console.launcher.i18n.I18n.isArabic,
        arabicDigits: Boolean = arabic,
    ): String = runCatching {
        val h = HijrahDate.from(date.plusDays(adjustDays.toLong()))
        val d = h.get(ChronoField.DAY_OF_MONTH)
        val m = h.get(ChronoField.MONTH_OF_YEAR)
        val y = h.get(ChronoField.YEAR)
        val text = dev.console.launcher.i18n.trAs(arabic, R.string.hijri_day_month_year, d, dev.console.launcher.i18n.trAs(arabic, MONTHS[m - 1]), y)
        dev.console.launcher.i18n.Script.digits(text, arabicDigits)
    }.getOrDefault("")
}

@Immutable
data class PrayerConfig(
    val enabled: Boolean = true,
    val lat: Double = CAIRO_LAT,
    val lng: Double = CAIRO_LNG,
    val located: Boolean = false,
    val use24h: Boolean = true,
    /** Method key, or "auto" to follow the time zone. */
    val method: String = "auto",
    /** 1 = Shafi'i, Maliki, Hanbali (standard); 2 = Hanafi. */
    val asrFactor: Int = 1,
    val highLat: String = "angle",
    /** Minutes added to Fajr, Dhuhr, Asr, Maghrib, Isha. */
    val offsets: List<Int> = List(5) { 0 },
    val showHijri: Boolean = true,
    val hijriAdjust: Int = 0,
    /** Alert per prayer, Fajr..Isha: "off", "notify", "beep" or "athan". */
    val alerts: List<String> = List(5) { AlertMode.OFF },
    /** Display names of the imported recordings; the files live in filesDir/athan/. */
    val athanName: String? = null,
    val fajrName: String? = null,
    /** On silent/vibrate, sound alerts become a notification only. */
    val respectSilent: Boolean = true,
    /**
     * AUTO: the location follows the phone (checked while home is on screen), for prayer
     * times and the weather. Off = FIXED at [lat]/[lng] (typed coordinates turn it off).
     */
    val autoLocate: Boolean = true,
    /** Place name for [lat]/[lng] from the phone's geocoder ("NASR CITY · CAIRO"), if known. */
    val place: String? = null,
) {
    fun alertFor(p: Prayer): String = alerts.getOrElse(p.ordinal) { AlertMode.OFF }

    val resolvedMethod: PrayerMethod
        get() = PrayerMethod.of(method) ?: PrayerMethod.forZone(ZoneId.systemDefault().id)

    val params: PrayerParams
        get() = PrayerParams(resolvedMethod, asrFactor.toDouble(), HighLatRule.of(highLat), offsets)

    val placeLabel: String
        get() = Geo.placeLabel(located, place, lat, lng)

    val coordLabel: String
        get() = Geo.coordLabel(lat, lng)

    companion object {
        const val CAIRO_LAT = 30.0444
        const val CAIRO_LNG = 31.2357
    }
}

/** What sounds at a prayer. Saved as these words, so they never change. */
object AlertMode {
    const val OFF = "off"
    const val NOTIFY = "notify"
    const val BEEP = "beep"
    const val ATHAN = "athan"
}

val ALERT_MODES = listOf(AlertMode.OFF, AlertMode.NOTIFY, AlertMode.BEEP, AlertMode.ATHAN)

/** Distances and place labels for AUTO location (pure, unit-tested). */
object Geo {
    /** Two decimals, about a kilometre: what is sent off the phone (place names, weather). */
    fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

    /** Moves shorter than this are GPS-less noise or a walk down the street: ignored. */
    const val MOVE_KM = 3.0
    /** A move this long gets a "LOCATION · …" notice even inside one named place. */
    const val NOTICE_KM = 15.0

    /** On [UPDATE] the user asked for "here": any move past the weather grid (~1 km) counts. */
    const val UPDATE_MOVE_KM = 1.0

    fun moved(km: Double, minKm: Double = MOVE_KM): Boolean = km >= minKm

    /** Newest last-known fix taken as "now" on [UPDATE]; older ones wait for a fresh fix. */
    const val UPDATE_MAX_KNOWN_AGE_MS = 60_000L
    const val AUTO_MAX_KNOWN_AGE_MS = 10 * 60_000L
    /** On [UPDATE] a provider's answer older than this is a cached old place, not "now". */
    const val FRESH_MAX_AGE_MS = 2 * 60_000L

    /** Clocks of the phone and a location provider may differ by this much. */
    const val CLOCK_SKEW_MS = 60_000L

    /**
     * A fix taken at [t] is news against the saved place's fix at [savedAt], judged at [now]
     * (equal is fine). A fix "from the future" (a wrong clock) never counts, and a saved time in
     * the future (the clock was ahead when it was saved) no longer blocks anything.
     */
    fun newer(t: Long, savedAt: Long, now: Long): Boolean =
        t <= now + CLOCK_SKEW_MS && (savedAt > now + CLOCK_SKEW_MS || t >= savedAt)

    /** How a saved place is named: its place name, else its coordinates; Cairo before any. */
    fun placeLabel(located: Boolean, place: String?, lat: Double, lng: Double): String =
        if (!located) dev.console.launcher.i18n.tr(R.string.cairo) else place ?: coordLabel(lat, lng)

    fun coordLabel(lat: Double, lng: Double): String =
        "%.2f%s %.2f%s".format(Locale.US, abs(lat), if (lat >= 0) "N" else "S", abs(lng), if (lng >= 0) "E" else "W")

    /** Oldest last-known fix still taken when a fresh one can't be had. */
    const val FALLBACK_MAX_AGE_MS = 6 * 3_600_000L
    /** Coarse fixes are ~1–3 km; worse than this can't place you in the right city. */
    const val FALLBACK_MAX_ACCURACY_M = 10_000f

    /** A last-known fix [ageMs] old, accurate to [accuracyM] metres (null = unknown), is usable. */
    fun usableFallback(ageMs: Long, accuracyM: Float?): Boolean =
        ageMs in 0..FALLBACK_MAX_AGE_MS && (accuracyM == null || accuracyM <= FALLBACK_MAX_ACCURACY_M)

    /** Great-circle distance in km. */
    fun km(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * asin(kotlin.math.sqrt(a.coerceIn(0.0, 1.0)))
    }

    private val adminWords = Regex("(?i)\\s*\\b(governorate|gouvernorat|province|state|region)\\b\\s*|^\\s*(محافظة|منطقة)\\s*")

    /**
     * "EL RAML 2 · ALEXANDRIA": the most specific name and the broadest one, from the
     * geocoder's fields (most specific first). "Governorate" and the like are dropped, and a
     * name that repeats ("Cairo", "Cairo Governorate") counts once. Null if there's nothing.
     */
    fun label(vararg parts: String?): String? {
        val names = parts.mapNotNull { it?.replace(adminWords, " ")?.trim()?.takeIf { n -> n.isNotEmpty() } }
            .distinctBy { it.lowercase() }
        if (names.isEmpty()) return null
        val shown = if (names.size == 1) names else listOf(names.first(), names.last())
        return shown.joinToString(" · ").uppercase().take(40)
    }
}

/** Prayer settings + one-shot coarse location fix. */
class PrayerStore(context: Context, private val locator: Locator = Locator(context)) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("prayer", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(read(prefs))
    val config: StateFlow<PrayerConfig> = _config.asStateFlow()

    private val _checkedAt = MutableStateFlow(prefs.safeLong("checkedAt", 0L))
    /** When a location fix last confirmed the place (ms; 0 = never), for the weather sheet. */
    val checkedAt: StateFlow<Long> = _checkedAt.asStateFlow()

    /**
     * Read, change and save as one step: the location check (background) and a settings tap
     * (main thread) can both change the config, and neither may undo the other's change.
     */
    private val lock = Any()

    fun update(f: (PrayerConfig) -> PrayerConfig) = synchronized(lock) { save(f(_config.value)) }

    fun setEnabled(on: Boolean) = update { it.copy(enabled = on) }

    fun set24h(on: Boolean) = update { it.copy(use24h = on) }

    /** Manual coordinates; returns false if out of range. */
    fun setCoordinates(lat: Double, lng: Double): Boolean {
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return false
        // Typed coordinates are a deliberate choice: stop following the phone.
        update { it.copy(lat = lat, lng = lng, located = true, autoLocate = false, place = null) }
        return true
    }

    fun setAutoLocate(on: Boolean) = update { it.copy(autoLocate = on) }

    /** The one place: prayer times, the athan and the weather all use it. */
    private val tracker = PlaceTracker(
        locator, prefs, "fixAt",
        read = { _config.value.let { Spot(it.autoLocate, it.lat, it.lng, it.located, it.place) } },
        write = { lat, lng, name -> update { it.copy(lat = lat, lng = lng, located = true, place = name) } },
        label = { _config.value.placeLabel },
        onChecked = {
            val now = System.currentTimeMillis()
            _checkedAt.value = now
            prefs.edit().putLong("checkedAt", now).apply()
        },
    )

    /**
     * AUTO mode: one coarse fix (the phone's network location, no GPS), rate-limited unless
     * [force]. Moves under [Geo.MOVE_KM] are ignored so prayer times don't wobble; a real move
     * saves the new place (re-arming the athan) and is returned.
     */
    suspend fun autoLocate(force: Boolean = false): Moved? = tracker.autoLocate(force)

    /** [UPDATE] on the weather: where the phone is right now (a fresh fix). */
    suspend fun checkNow(): PlaceCheck = tracker.checkNow()

    fun hasLocationPermission(): Boolean = locator.hasPermission()

    /** [LOCATE]: one fix now, saved with its place name. Returns true if found. */
    suspend fun locate(): Boolean = tracker.locate()

    private fun save(c: PrayerConfig) = synchronized(lock) {
        _config.value = c
        write(prefs.edit(), c).apply()
        runCatching { writeBootCopy(c) }
        // Times, method or alert choices may have changed: re-arm the next alert.
        runCatching { dev.console.launcher.athan.Athan.schedule(appContext, c) }
    }

    /** After an import wrote the settings file: read it again (and re-arm the athan). */
    fun reload() {
        val c = read(prefs)
        // A recording that didn't come with the import (too big for the file) isn't there.
        save(
            c.copy(
                athanName = c.athanName.takeIf { dev.console.launcher.athan.Athan.file(appContext, fajr = false).length() > 0 },
                fajrName = c.fajrName.takeIf { dev.console.launcher.athan.Athan.file(appContext, fajr = true).length() > 0 },
            )
        )
    }

    /** Copies the settings to device-protected storage, for the athan before the first unlock. */
    fun writeBootCopy(c: PrayerConfig = _config.value) {
        write(bootPrefs(appContext).edit(), c).apply()
    }

    companion object {
        private const val BOOT_PREFS = "prayer_boot"

        private fun bootPrefs(ctx: Context): SharedPreferences =
            dev.console.launcher.DirectBoot.storage(ctx).getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)

        /** The settings as last saved, readable while the phone is still locked after a reboot. */
        fun bootConfig(ctx: Context): PrayerConfig = read(bootPrefs(ctx))

        private fun read(prefs: SharedPreferences): PrayerConfig =
            PrayerConfig(
                enabled = prefs.safeBoolean("enabled", true),
                lat = prefs.safeFloat("lat", PrayerConfig.CAIRO_LAT.toFloat()).toDouble().coerceIn(-90.0, 90.0),
                lng = prefs.safeFloat("lng", PrayerConfig.CAIRO_LNG.toFloat()).toDouble().coerceIn(-180.0, 180.0),
                located = prefs.safeBoolean("located", false),
                use24h = prefs.safeBoolean("use24h", true),
                method = prefs.safeString("method", "auto") ?: "auto",
                asrFactor = prefs.safeInt("asr", 1).coerceIn(1, 2),
                highLat = prefs.safeString("highLat", "angle") ?: "angle",
                offsets = (prefs.safeString("offsets", null) ?: "0,0,0,0,0").split(',')
                    .map { it.trim().toIntOrNull() ?: 0 }.let { (it + List(5) { 0 }).take(5) },
                showHijri = prefs.safeBoolean("hijri", true),
                hijriAdjust = prefs.safeInt("hijriAdjust", 0),
                alerts = (prefs.safeString("alerts", null) ?: "off,off,off,off,off").split(',')
                    .map { it.trim().takeIf { m -> m in ALERT_MODES } ?: AlertMode.OFF }.let { (it + List(5) { AlertMode.OFF }).take(5) },
                athanName = prefs.safeString("athanName", null),
                fajrName = prefs.safeString("fajrName", null),
                respectSilent = prefs.safeBoolean("respectSilent", true),
                autoLocate = prefs.safeBoolean("autoLocate", true),
                place = prefs.safeString("place", null),
            )

        private fun write(e: SharedPreferences.Editor, c: PrayerConfig): SharedPreferences.Editor = e
            .putBoolean("enabled", c.enabled)
            .putFloat("lat", c.lat.toFloat())
            .putFloat("lng", c.lng.toFloat())
            .putBoolean("located", c.located)
            .putBoolean("use24h", c.use24h)
            .putString("method", c.method)
            .putInt("asr", c.asrFactor)
            .putString("highLat", c.highLat)
            .putString("offsets", c.offsets.joinToString(","))
            .putBoolean("hijri", c.showHijri)
            .putInt("hijriAdjust", c.hijriAdjust)
            .putString("alerts", c.alerts.joinToString(","))
            .putString("athanName", c.athanName)
            .putString("fajrName", c.fajrName)
            .putBoolean("respectSilent", c.respectSilent)
            .putBoolean("autoLocate", c.autoLocate)
            .putString("place", c.place)
    }
}
