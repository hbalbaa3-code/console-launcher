package dev.darb.widgets.core

import android.content.Context
import android.content.SharedPreferences
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What sounds at a prayer. Saved as these words (the same as Darb's), so they never change. */
object AlertMode {
    const val OFF = "off"
    const val NOTIFY = "notify"
    const val BEEP = "beep"
    const val ATHAN = "athan"
}

val ALERT_MODES = listOf(AlertMode.OFF, AlertMode.NOTIFY, AlertMode.BEEP, AlertMode.ATHAN)

/** The prayer and place settings. One place for prayer times, the athan and the weather. */
data class PrayerConfig(
    val lat: Double = CAIRO_LAT,
    val lng: Double = CAIRO_LNG,
    val located: Boolean = false,
    /** "auto" follows the phone's own 12/24-hour setting; "24" or "12" pick one. */
    val clock: String = "auto",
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
    /** On silent or vibrate, sound alerts become a silent notification. */
    val respectSilent: Boolean = true,
    /** The place follows the phone (off: stays at [lat]/[lng]). */
    val autoLocate: Boolean = true,
    /** Place name for [lat]/[lng] from the phone's geocoder ("El Raml · Alexandria"), if known. */
    val place: String? = null,
) {
    fun alertFor(p: Prayer): String = alerts.getOrElse(p.ordinal) { AlertMode.OFF }

    val resolvedMethod: PrayerMethod
        get() = PrayerMethod.of(method) ?: PrayerMethod.forZone(ZoneId.systemDefault().id)

    val params: PrayerParams
        get() = PrayerParams(resolvedMethod, asrFactor.toDouble(), HighLatRule.of(highLat), offsets)

    fun use24h(ctx: Context): Boolean = when (clock) {
        "24" -> true
        "12" -> false
        else -> android.text.format.DateFormat.is24HourFormat(ctx)
    }

    companion object {
        const val CAIRO_LAT = 30.0444
        const val CAIRO_LNG = 31.2357
    }
}

/** Distances and limits for following the phone (the same rules as Darb). */
object Geo {
    fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

    const val MOVE_KM = 3.0
    const val NOTICE_KM = 15.0
    const val UPDATE_MOVE_KM = 1.0

    fun moved(km: Double, minKm: Double = MOVE_KM): Boolean = km >= minKm

    const val UPDATE_MAX_KNOWN_AGE_MS = 60_000L
    const val AUTO_MAX_KNOWN_AGE_MS = 10 * 60_000L
    const val FRESH_MAX_AGE_MS = 2 * 60_000L
    const val CLOCK_SKEW_MS = 60_000L

    fun newer(t: Long, savedAt: Long, now: Long): Boolean =
        t <= now + CLOCK_SKEW_MS && (savedAt > now + CLOCK_SKEW_MS || t >= savedAt)

    fun coordLabel(lat: Double, lng: Double): String =
        "%.2f°%s %.2f°%s".format(Locale.US, abs(lat), if (lat >= 0) "N" else "S", abs(lng), if (lng >= 0) "E" else "W")

    const val FALLBACK_MAX_AGE_MS = 6 * 3_600_000L
    const val FALLBACK_MAX_ACCURACY_M = 10_000f

    fun usableFallback(ageMs: Long, accuracyM: Float?): Boolean =
        ageMs in 0..FALLBACK_MAX_AGE_MS && (accuracyM == null || accuracyM <= FALLBACK_MAX_ACCURACY_M)

    fun km(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * asin(kotlin.math.sqrt(a.coerceIn(0.0, 1.0)))
    }

    private val adminWords = Regex("(?i)\\s*\\b(governorate|gouvernorat|province|state|region)\\b\\s*|^\\s*(محافظة|منطقة)\\s*")

    /**
     * "El Raml 2 · Alexandria": the most specific name and the broadest, from the geocoder's
     * fields (most specific first). Words like "Governorate" are dropped; a repeat counts once.
     */
    fun label(vararg parts: String?): String? {
        val names = parts.mapNotNull { it?.replace(adminWords, " ")?.trim()?.takeIf { n -> n.isNotEmpty() } }
            .distinctBy { it.lowercase() }
        if (names.isEmpty()) return null
        val shown = if (names.size == 1) names else listOf(names.first(), names.last())
        return shown.joinToString(" · ").take(40)
    }
}

/** Prayer settings and the one place, saved on the phone. */
class PrayerStore(context: Context, private val locator: Locator = Locator(context)) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("prayer", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(read(prefs))
    val config: StateFlow<PrayerConfig> = _config.asStateFlow()

    private val _checkedAt = MutableStateFlow(prefs.safeLong("checkedAt", 0L))
    /** When a location fix last confirmed the place (ms; 0 = never). */
    val checkedAt: StateFlow<Long> = _checkedAt.asStateFlow()

    private val lock = Any()

    fun update(f: (PrayerConfig) -> PrayerConfig) = synchronized(lock) { save(f(_config.value)) }

    /** Typed coordinates; false if out of range. They stop the place following the phone. */
    fun setCoordinates(lat: Double, lng: Double): Boolean {
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return false
        update { it.copy(lat = lat, lng = lng, located = true, autoLocate = false, place = null) }
        return true
    }

    private val tracker = PlaceTracker(
        locator, prefs, "fixAt",
        read = { _config.value.let { Spot(it.autoLocate, it.lat, it.lng, it.located, it.place) } },
        write = { lat, lng, name -> update { it.copy(lat = lat, lng = lng, located = true, place = name) } },
        label = { _config.value.place ?: Geo.coordLabel(_config.value.lat, _config.value.lng) },
        onChecked = {
            val now = System.currentTimeMillis()
            _checkedAt.value = now
            prefs.edit().putLong("checkedAt", now).apply()
        },
    )

    suspend fun autoLocate(force: Boolean = false): Moved? = tracker.autoLocate(force)

    suspend fun checkNow(): PlaceCheck = tracker.checkNow()

    fun hasLocationPermission(): Boolean = locator.hasPermission()

    suspend fun locate(): Boolean = tracker.locate()

    private fun save(c: PrayerConfig) = synchronized(lock) {
        val old = _config.value
        _config.value = c
        write(prefs.edit(), c).apply()
        runCatching { writeBootCopy(c) }
        runCatching { dev.darb.widgets.athan.Athan.schedule(appContext, c) }
        if (old != c) runCatching { dev.darb.widgets.widget.Widgets.updateAll(appContext) }
    }

    fun writeBootCopy(c: PrayerConfig = _config.value) {
        write(bootPrefs(appContext).edit(), c).apply()
    }

    companion object {
        private const val BOOT_PREFS = "prayer_boot"

        private fun bootPrefs(ctx: Context): SharedPreferences =
            DirectBoot.storage(ctx).getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE)

        /** The settings as last saved, readable while the phone is still locked after a reboot. */
        fun bootConfig(ctx: Context): PrayerConfig = read(bootPrefs(ctx))

        private fun read(prefs: SharedPreferences): PrayerConfig =
            PrayerConfig(
                lat = prefs.safeFloat("lat", PrayerConfig.CAIRO_LAT.toFloat()).toDouble().coerceIn(-90.0, 90.0),
                lng = prefs.safeFloat("lng", PrayerConfig.CAIRO_LNG.toFloat()).toDouble().coerceIn(-180.0, 180.0),
                located = prefs.safeBoolean("located", false),
                clock = prefs.safeString("clock", "auto")?.takeIf { it in setOf("auto", "24", "12") } ?: "auto",
                method = prefs.safeString("method", "auto") ?: "auto",
                asrFactor = prefs.safeInt("asr", 1).coerceIn(1, 2),
                highLat = prefs.safeString("highLat", "angle") ?: "angle",
                offsets = (prefs.safeString("offsets", null) ?: "0,0,0,0,0").split(',')
                    .map { it.trim().toIntOrNull()?.coerceIn(-30, 30) ?: 0 }.let { (it + List(5) { 0 }).take(5) },
                showHijri = prefs.safeBoolean("hijri", true),
                hijriAdjust = prefs.safeInt("hijriAdjust", 0).coerceIn(-2, 2),
                alerts = (prefs.safeString("alerts", null) ?: "off,off,off,off,off").split(',')
                    .map { it.trim().takeIf { m -> m in ALERT_MODES } ?: AlertMode.OFF }.let { (it + List(5) { AlertMode.OFF }).take(5) },
                athanName = prefs.safeString("athanName", null),
                fajrName = prefs.safeString("fajrName", null),
                respectSilent = prefs.safeBoolean("respectSilent", true),
                autoLocate = prefs.safeBoolean("autoLocate", true),
                place = prefs.safeString("place", null),
            )

        private fun write(e: SharedPreferences.Editor, c: PrayerConfig): SharedPreferences.Editor = e
            .putFloat("lat", c.lat.toFloat())
            .putFloat("lng", c.lng.toFloat())
            .putBoolean("located", c.located)
            .putString("clock", c.clock)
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
