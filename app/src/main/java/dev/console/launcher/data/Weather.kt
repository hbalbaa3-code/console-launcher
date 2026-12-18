package dev.console.launcher.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/**
 * ATMOS: weather from Open-Meteo (free, no account, no key). The only thing Console ever sends
 * over the network is a forecast request for the prayer location, rounded to ~1 km.
 * Refreshed every [Weather.REFRESH_MINUTES] while home is in view, or on [UPDATE].
 */

/** What the panel shows as a word and draws as a glyph. */
enum class Sky(val code: String) {
    CLEAR("CLEAR"), FAIR("FAIR"), CLOUD("CLOUD"), FOG("FOG"), HAZE("HAZE"), DUST("DUST"),
    DRIZZLE("DRIZZLE"), RAIN("RAIN"), SHOWERS("SHOWERS"), SNOW("SNOW"), STORM("STORM");
}

@Immutable
data class HourPoint(
    val at: LocalDateTime,
    val temp: Double,
    val rain: Int,
    val code: Int,
    val uv: Double,
    /** Feels-like: what clothing advice goes by. */
    val feels: Double = temp,
    val wind: Double = 0.0,
    val gust: Double = 0.0,
    /** Forecast dust near the ground, µg/m³, from the air-quality feed (null if missing). */
    val dust: Double? = null,
    val humidity: Int? = null,
    /** Dew point, °C: the temperature at which this air would turn to dew. */
    val dew: Double? = null,
    /** Degrees the wind blows FROM, 0 = north. */
    val windFrom: Int? = null,
    /** Cloud cover, %. */
    val cloud: Int? = null,
    val pm10: Double? = null,
)

/**
 * One heads-up line, e.g. "RAIN {0}–{1} · TAKE AN UMBRELLA". [text] is a tr() pattern;
 * [args] fill it (times already formatted). [level]: 2 severe (red), 1 plan for it (amber),
 * 0 nothing to plan for.
 */
@Immutable
data class OutlookLine(val text: String, val args: List<String> = emptyList(), val level: Int = 1)

/** [title] is "TODAY", "REST OF TODAY" or "TONIGHT & TOMORROW". */
@Immutable
data class Outlook(val title: String, val lines: List<OutlookLine>)

@Immutable
data class DayPoint(
    val date: LocalDate,
    val min: Double,
    val max: Double,
    val code: Int,
    val rain: Int,
    val uv: Double,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
)

@Immutable
data class WeatherData(
    /** When the reading was fetched, epoch ms. */
    val fetchedAt: Long,
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val windKmh: Double,
    /** Degrees the wind blows FROM, 0 = north. */
    val windFrom: Int,
    val code: Int,
    val isDay: Boolean,
    val now: LocalDateTime,
    val hours: List<HourPoint>,
    val days: List<DayPoint>,
    /** Saharan dust near the ground, µg/m³; null if the air-quality feed didn't answer. */
    val dust: Double? = null,
    val pm10: Double? = null,
    /** The finer part of PM10 (mostly smoke and exhaust), µg/m³. */
    val pm25: Double? = null,
    /** Dew point now, °C. */
    val dew: Double? = null,
    val gust: Double? = null,
    /** Cloud cover now, %. */
    val cloud: Int? = null,
    /** Where this reading is for (the request's coordinates); NaN for a cache from before 0.1.51. */
    val lat: Double = Double.NaN,
    val lng: Double = Double.NaN,
) {
    /** UV for the current hour (Open-Meteo has no "current" UV). */
    val uv: Double get() = hours.firstOrNull()?.uv ?: 0.0
    val today: DayPoint? get() = days.firstOrNull()
    val sky: Sky get() = Weather.sky(code, dust, pm10)
}

/** What the store holds: the last good reading (also shown when stale) and the fetch state. */
@Immutable
data class WeatherState(
    val data: WeatherData? = null,
    val loading: Boolean = false,
    /** Last attempt failed: "OFFLINE", "SERVER" — the old reading stays on screen. */
    val error: String? = null,
)

object Weather {
    const val REFRESH_MINUTES = 30L
    /** Older than this and the panel says STALE. */
    const val STALE_MINUTES = 90L

    /** WMO weather code → word; dust and haze win on dry days. */
    fun sky(code: Int, dust: Double? = null, pm10: Double? = null): Sky {
        val dry = code in 0..3
        if (dry && (dust ?: 0.0) >= 150.0) return Sky.DUST
        if (dry && ((pm10 ?: 0.0) >= 150.0 || (dust ?: 0.0) >= 60.0)) return Sky.HAZE
        return when (code) {
            0 -> Sky.CLEAR
            1, 2 -> Sky.FAIR
            3 -> Sky.CLOUD
            45, 48 -> Sky.FOG
            in 51..57 -> Sky.DRIZZLE
            in 61..67 -> Sky.RAIN
            in 80..82 -> Sky.SHOWERS
            in 71..77, 85, 86 -> Sky.SNOW
            in 95..99 -> Sky.STORM
            else -> Sky.CLOUD
        }
    }

    /** "N", "NE" … for the direction the wind comes from. */
    fun compass(deg: Int): String {
        val names = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return names[(((deg % 360) + 360) % 360 + 22) / 45 % 8]
    }

    /** "north", "north-east" … the same direction as a word, for sentences. */
    fun compassWord(deg: Int): String {
        val names = arrayOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
        return names[(((deg % 360) + 360) % 360 + 22) / 45 % 8]
    }

    private val WET = (51..67) + (80..82) + (95..99)
    private val STORMY = 95..99

    /**
     * The hours the heads-up plans for: before 17:00 the rest of today (to 23:00), from 17:00
     * tonight and tomorrow until 21:00. The panels' "what to do" reads the same hours.
     */
    fun window(w: WeatherData, now: LocalDateTime): List<HourPoint> {
        val hourNow = now.withMinute(0).withSecond(0).withNano(0)
        val end = if (now.hour >= 17) now.toLocalDate().plusDays(1).atTime(21, 0) else now.toLocalDate().atTime(23, 0)
        return w.hours.filter { !it.at.isBefore(hourNow) && !it.at.isAfter(end) }
    }

    /**
     * The home card's share of the outlook: the most important line, or every red line when
     * there are several (a red line is never left to the sheet), and how many others wait in
     * the full weather sheet. [lines] come sorted, most important first, as [outlook] gives them.
     */
    fun homeLines(lines: List<OutlookLine>): Pair<List<OutlookLine>, Int> {
        if (lines.isEmpty()) return emptyList<OutlookLine>() to 0
        val red = lines.filter { it.level >= 2 }
        val shown = if (red.size > 1) red else listOf(lines.maxBy { it.level })
        return shown to (lines.size - shown.size)
    }

    /**
     * What's coming, in plain words, for planning the day. Before 17:00 it covers the rest of
     * today; from 17:00, tonight and tomorrow until 21:00. [clock] formats a time (the caller
     * adds "TMRW" for tomorrow and follows the 12/24 h setting). Most important first.
     */
    fun outlook(
        w: WeatherData,
        now: LocalDateTime,
        clock: (LocalDateTime) -> String = { "%02d:00".format(Locale.US, it.hour) },
        /** For the end of a range ("–16:00"): the time only, the start already says the day. */
        endClock: (LocalDateTime) -> String = clock,
    ): Outlook {
        val hourNow = now.withMinute(0).withSecond(0).withNano(0)
        val evening = now.hour >= 17
        val win = window(w, now)
        val title = when {
            evening -> "TONIGHT & TOMORROW"
            now.hour < 12 -> "TODAY"
            else -> "REST OF TODAY"
        }
        if (win.isEmpty()) return Outlook(title, emptyList())
        // Hours someone is up and about: clothing advice ignores 00:00–05:59.
        val awake = WeatherExplain.awake(win)
        val out = ArrayList<OutlookLine>()
        fun t(h: HourPoint) = clock(h.at)
        fun until(h: HourPoint) = endClock(h.at.plusHours(1))

        // Rain and storms: each run of wet hours (a one-hour gap doesn't split a run).
        runs(win) { it.code in WET || it.rain >= 50 }.take(2).forEach { run ->
            val first = run.first()
            val last = run.last()
            val storm = run.any { it.code in STORMY }
            val p = run.maxOf { it.rain }
            val toEnd = last.at == win.last().at
            out += when {
                storm && first.at == hourNow -> OutlookLine("STORMS NOW · UNTIL {0} · STAY IN", listOf(until(last)), 2)
                storm -> OutlookLine("STORMS {0}–{1} · STAY IN", listOf(t(first), until(last)), 2)
                first.at == hourNow && toEnd -> OutlookLine("RAIN ON AND OFF ALL DAY · UMBRELLA", emptyList(), 1)
                first.at == hourNow -> OutlookLine("RAIN NOW · CLEARS BY {0}", listOf(until(last)), 1)
                else -> OutlookLine("RAIN {0}–{1} · {2}% · UMBRELLA", listOf(t(first), until(last), p.toString()), 1)
            }
        }

        // Dust (khamsin days): forecast hours at or above 150 µg/m³.
        runs(win) { (it.dust ?: 0.0) >= 150.0 }.firstOrNull()?.let { run ->
            val peak = run.maxOf { it.dust ?: 0.0 }
            out += if (run.first().at == hourNow) {
                OutlookLine("DUSTY NOW · UNTIL {0} · MASK", listOf(until(run.last())), if (peak >= 300) 2 else 1)
            } else {
                OutlookLine("DUST {0}–{1} · MASK, SHUT WINDOWS", listOf(t(run.first()), until(run.last())), if (peak >= 300) 2 else 1)
            }
        }

        // Haze (below dust level): worth knowing with asthma or allergies.
        if (out.none { it.text.startsWith("DUST") }) {
            runs(win) { WeatherExplain.dustBand(it.dust ?: 0.0) == 2 }.firstOrNull()?.let { run ->
                out += OutlookLine("HAZY {0}–{1} · ASTHMA? INHALER CLOSE", listOf(t(run.first()), until(run.last())), 0)
            }
        }

        // Air (PM10, mostly local pollution): poor or worse, unless the dust line covers it.
        if (out.none { it.text.startsWith("DUST") }) {
            runs(win) { WeatherExplain.pm10Band(it.pm10 ?: 0.0) >= 2 }.firstOrNull()?.let { run ->
                val worst = run.maxOf { it.pm10 ?: 0.0 }
                out += if (WeatherExplain.pm10Band(worst) >= 4) {
                    OutlookLine("AIR VERY UNHEALTHY {0}–{1} · STAY IN, MASK OUT", listOf(t(run.first()), until(run.last())), 2)
                } else {
                    OutlookLine("AIR POOR {0}–{1} · GO EASY OUTDOORS", listOf(t(run.first()), until(run.last())), 1)
                }
            }
        }

        // What to wear, every day, by feels-like over the waking hours (the FEELS panel's
        // "what to do" is the same rule), and a layer when the day swings a lot.
        val coldest = awake.minBy { it.feels }
        val hottest = awake.maxBy { it.feels }
        val lo = coldest.feels
        val hi = hottest.feels
        val wear = WeatherExplain.wearBand(lo, hi)
        val range = if (fmt(lo) == fmt(hi)) fmt(lo) else fmt(lo) + "–" + fmt(hi)
        out += OutlookLine(
            WeatherExplain.WEAR_LINE[wear], listOf(range),
            when { wear == 6 && hi >= 44.0 -> 2; wear <= 2 || wear >= 5 -> 1; else -> 0 },
        )
        if (hi - lo >= WeatherExplain.SWING && wear < 5) {
            out += if (coldest.at.isAfter(hottest.at)) {
                OutlookLine("DOWN TO {0}° BY {1} · A LAYER FOR LATER", listOf(fmt(lo), t(coldest)), 0)
            } else {
                OutlookLine("UP TO {0}° BY {1} · A LAYER TO TAKE OFF", listOf(fmt(hi), t(hottest)), 0)
            }
        }

        // Wind: sustained FRESH (29+) or gusts 35+; severe from gusts of 50 (as the WIND panel).
        win.firstOrNull { it.wind >= WeatherExplain.WIND_WATCH || it.gust >= WeatherExplain.GUST_WATCH }?.let { h ->
            val g = win.maxOf { maxOf(it.gust, it.wind) }
            out += OutlookLine("WINDY FROM {0} · GUSTS {1} KM/H", listOf(t(h), fmt(g)), if (g >= WeatherExplain.GUST_SEVERE) 2 else 1)
        }

        // Fog or mist: forecast as fog, or air at its dew point (as the HUMIDITY panel).
        runs(win, WeatherExplain::foggy).firstOrNull()?.let { run ->
            out += if (run.first().at == hourNow) {
                OutlookLine("FOG UNTIL {0} · DRIVE CAREFULLY", listOf(until(run.last())), 1)
            } else {
                OutlookLine("FOG {0}–{1} · DRIVE CAREFULLY", listOf(t(run.first()), until(run.last())), 1)
            }
        }

        // Sun: from UV 3 (moderate), as the UV panel.
        awake.maxByOrNull { it.uv }?.let { h ->
            when (WeatherExplain.uvBand(h.uv)) {
                0 -> {}
                1 -> out += OutlookLine("UV {0} AT {1} · SHADE AT MIDDAY", listOf(fmt(h.uv), t(h)), 0)
                2 -> out += OutlookLine("UV {0} AT {1} · SUNSCREEN, HAT", listOf(fmt(h.uv), t(h)), 1)
                else -> out += OutlookLine("UV {0} AT {1} · SUNSCREEN, AVOID MIDDAY SUN", listOf(fmt(h.uv), t(h)), 1)
            }
        }

        return Outlook(title, out.sortedByDescending { it.level })
    }

    /** Consecutive runs of hours matching [wet], bridging a single dry hour. */
    private fun runs(hours: List<HourPoint>, wet: (HourPoint) -> Boolean): List<List<HourPoint>> {
        val out = ArrayList<List<HourPoint>>()
        var cur = ArrayList<HourPoint>()
        var gap = 0
        for (h in hours) {
            if (wet(h)) {
                cur += h
                gap = 0
            } else if (cur.isNotEmpty()) {
                gap++
                if (gap > 1) {
                    out += cur
                    cur = ArrayList()
                    gap = 0
                }
            }
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /** Whole degrees, "-0" shown as "0". */
    fun fmt(v: Double): String = Math.round(v).toInt().let { if (it == 0) "0" else it.toString() }

    fun ageMinutes(w: WeatherData, nowMs: Long): Long = ((nowMs - w.fetchedAt) / 60_000L).coerceAtLeast(0)

    fun isDue(w: WeatherData?, nowMs: Long): Boolean = w == null || ageMinutes(w, nowMs) >= REFRESH_MINUTES

    /**
     * Due for this place: no reading, 30 minutes old, or a reading for somewhere else (3 km or
     * more away, or of unknown origin). A cache is only valid for the place it was fetched for.
     */
    fun isDueFor(w: WeatherData?, nowMs: Long, lat: Double, lng: Double): Boolean =
        isDue(w, nowMs) || w!!.lat.isNaN() || w.lng.isNaN() || Geo.moved(Geo.km(w.lat, w.lng, lat, lng))

    /** Rounded to two decimals (~1 km): enough for a forecast, no more than that is sent. */
    fun roundCoord(v: Double): String = "%.2f".format(Locale.US, v)

    fun forecastUrl(lat: Double, lng: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${roundCoord(lat)}&longitude=${roundCoord(lng)}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m,wind_direction_10m," +
            "dew_point_2m,wind_gusts_10m,cloud_cover" +
            "&hourly=temperature_2m,apparent_temperature,precipitation_probability,weather_code,uv_index,wind_speed_10m,wind_gusts_10m," +
            "relative_humidity_2m,dew_point_2m,wind_direction_10m,cloud_cover" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,uv_index_max,sunrise,sunset" +
            "&timezone=auto&forecast_days=6&wind_speed_unit=kmh"

    fun airUrl(lat: Double, lng: Double): String =
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${roundCoord(lat)}&longitude=${roundCoord(lng)}" +
            "&current=pm10,pm2_5,dust&hourly=dust,pm10&forecast_days=3&timezone=auto"

    /**
     * Parses Open-Meteo's forecast (and optional air-quality) JSON. Hours start at the current
     * hour and run 36 ahead (enough for "tonight & tomorrow"); days start today. Throws on a
     * malformed forecast.
     */
    fun parse(
        forecast: String,
        air: String?,
        fetchedAt: Long,
        lat: Double = Double.NaN,
        lng: Double = Double.NaN,
        phoneZone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): WeatherData {
        val f = JSONObject(forecast)
        val c = f.getJSONObject("current")
        // Open-Meteo gives hours in the weather place's own time. Everything else on home (the
        // clock, prayer times) is in the phone's time, so the hours, sunrise and sunset are
        // moved to it; the days stay the place's own days.
        val placeOffset = if (f.has("utc_offset_seconds")) java.time.ZoneOffset.ofTotalSeconds(f.optInt("utc_offset_seconds", 0)) else null
        fun local(t: LocalDateTime): LocalDateTime =
            if (placeOffset == null) t else t.toInstant(placeOffset).atZone(phoneZone).toLocalDateTime()
        val placeNow = LocalDateTime.parse(c.getString("time"))
        val now = local(placeNow)
        val h = f.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        val hourStart = now.withMinute(0).withSecond(0).withNano(0)
        val airJson = air?.let { runCatching { JSONObject(it) }.getOrNull() }
        // Forecast dust by hour, matched on the same local time strings.
        val dustAt = HashMap<String, Double>()
        val pm10At = HashMap<String, Double>()
        airJson?.optJSONObject("hourly")?.let { ah ->
            val t = ah.optJSONArray("time")
            for ((name, into) in listOf("dust" to dustAt, "pm10" to pm10At)) {
                val d = ah.optJSONArray(name)
                if (t != null && d != null) for (i in 0 until minOf(t.length(), d.length())) {
                    val v = d.optDouble(i, Double.NaN)
                    if (!v.isNaN()) into[t.getString(i)] = v
                }
            }
        }
        val hours = ArrayList<HourPoint>()
        for (i in 0 until ht.length()) {
            val at = local(LocalDateTime.parse(ht.getString(i)))
            if (at.isBefore(hourStart)) continue
            if (hours.size >= 36) break
            val temp = h.getJSONArray("temperature_2m").optDouble(i, Double.NaN)
            fun opt(name: String, def: Double) = h.optJSONArray(name)?.optDouble(i, def)?.takeUnless { it.isNaN() } ?: def
            hours += HourPoint(
                at = at,
                temp = temp,
                rain = h.optJSONArray("precipitation_probability")?.optInt(i, 0) ?: 0,
                code = h.getJSONArray("weather_code").optInt(i, 0),
                uv = opt("uv_index", 0.0),
                feels = opt("apparent_temperature", temp),
                wind = opt("wind_speed_10m", 0.0),
                gust = opt("wind_gusts_10m", 0.0),
                dust = dustAt[ht.getString(i)],
                humidity = optInt(h, "relative_humidity_2m", i),
                dew = optNum(h, "dew_point_2m", i),
                windFrom = optInt(h, "wind_direction_10m", i),
                cloud = optInt(h, "cloud_cover", i),
                pm10 = pm10At[ht.getString(i)],
            )
        }
        val d = f.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val days = (0 until dt.length()).map { i ->
            DayPoint(
                date = LocalDate.parse(dt.getString(i)),
                min = d.getJSONArray("temperature_2m_min").optDouble(i, Double.NaN),
                max = d.getJSONArray("temperature_2m_max").optDouble(i, Double.NaN),
                code = d.getJSONArray("weather_code").optInt(i, 0),
                rain = d.optJSONArray("precipitation_probability_max")?.optInt(i, 0) ?: 0,
                uv = d.optJSONArray("uv_index_max")?.optDouble(i, 0.0)?.takeUnless { it.isNaN() } ?: 0.0,
                sunrise = d.optJSONArray("sunrise")?.optString(i)?.takeIf { it.isNotEmpty() }?.let { local(LocalDateTime.parse(it)) },
                sunset = d.optJSONArray("sunset")?.optString(i)?.takeIf { it.isNotEmpty() }?.let { local(LocalDateTime.parse(it)) },
            )
        }.filter { !it.date.isBefore(placeNow.toLocalDate()) }
        val aq = airJson?.optJSONObject("current")
        return WeatherData(
            fetchedAt = fetchedAt,
            temp = c.getDouble("temperature_2m"),
            feels = c.optDouble("apparent_temperature", c.getDouble("temperature_2m")),
            humidity = c.optInt("relative_humidity_2m", 0),
            windKmh = c.optDouble("wind_speed_10m", 0.0),
            windFrom = c.optInt("wind_direction_10m", 0),
            code = c.optInt("weather_code", 0),
            isDay = c.optInt("is_day", 1) == 1,
            now = now,
            hours = hours.filter { !it.temp.isNaN() },
            days = days,
            dust = aq?.optDouble("dust", Double.NaN)?.takeUnless { it.isNaN() },
            pm10 = aq?.optDouble("pm10", Double.NaN)?.takeUnless { it.isNaN() },
            pm25 = aq?.optDouble("pm2_5", Double.NaN)?.takeUnless { it.isNaN() },
            dew = c.optDouble("dew_point_2m", Double.NaN).takeUnless { it.isNaN() },
            gust = c.optDouble("wind_gusts_10m", Double.NaN).takeUnless { it.isNaN() },
            cloud = c.optInt("cloud_cover", -1).takeIf { it >= 0 },
            lat = lat,
            lng = lng,
        )
    }

    /** A value from an hourly array, or null when the field or the value is missing. */
    private fun optNum(h: JSONObject, name: String, i: Int): Double? =
        h.optJSONArray(name)?.optDouble(i, Double.NaN)?.takeUnless { it.isNaN() }

    private fun optInt(h: JSONObject, name: String, i: Int): Int? = optNum(h, name, i)?.let { Math.round(it).toInt() }

    /** Minutes since a reading, as the header says it. */
    fun ageLabel(minutes: Long, arabic: Boolean = dev.console.launcher.i18n.I18n.isArabic): Pair<String, List<String>> = when {
        minutes < 1 -> "JUST NOW" to emptyList()
        minutes < 60 -> "{0} AGO" to listOf(dev.console.launcher.i18n.Words.minutes(minutes.toInt(), arabic))
        else -> "{0} AGO" to listOf(dev.console.launcher.i18n.Words.hours((minutes / 60).toInt(), arabic))
    }

    fun minutesUntil(from: LocalDateTime, to: LocalDateTime): Long = Duration.between(from, to).toMinutes()
}

/**
 * Holds the last reading (also on disk, so a restart shows it at once) and fetches on demand.
 * One fetch at a time; a failed fetch keeps the old reading and says why.
 */
class WeatherStore(context: Context) {
    private val ctx = context.applicationContext
    private val cache = File(ctx.filesDir, "weather.json")
    private val _state = MutableStateFlow(WeatherState())
    val state: StateFlow<WeatherState> = _state.asStateFlow()
    private val lock = Mutex()

    /**
     * The saved reading is read and parsed on its own thread, not during the app's start on
     * the main thread. [refresh] waits for it, so it never fetches just because the cache
     * wasn't read yet.
     */
    private val cacheRead = kotlinx.coroutines.CompletableDeferred<Unit>()

    init {
        Thread({
            val saved = readCache()
            _state.value.let { if (it.data == null && saved != null) _state.compareAndSet(it, it.copy(data = saved)) }
            cacheRead.complete(Unit)
        }, "weather-cache").start()
    }

    private fun readCache(): WeatherData? = runCatching {
        if (!cache.exists()) return null
        val o = JSONObject(cache.readText())
        Weather.parse(
            o.getString("forecast"), o.optString("air").ifEmpty { null }, o.getLong("fetchedAt"),
            o.optDouble("lat", Double.NaN), o.optDouble("lng", Double.NaN),
        )
    }.getOrNull()

    /**
     * Fetches unless there is a reading for this place younger than the refresh interval (or
     * [force]). A reading for another place is never kept just because it's recent.
     */
    suspend fun refresh(lat: Double, lng: Double, force: Boolean = false) {
        cacheRead.await()
        if (!force && !Weather.isDueFor(_state.value.data, System.currentTimeMillis(), lat, lng)) return
        lock.withLock {
            if (!force && !Weather.isDueFor(_state.value.data, System.currentTimeMillis(), lat, lng)) return
            _state.value = _state.value.copy(loading = true)
            try {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val forecast = get(Weather.forecastUrl(lat, lng))
                        val air = runCatching { get(Weather.airUrl(lat, lng)) }.getOrNull()
                        val now = System.currentTimeMillis()
                        val data = Weather.parse(forecast, air, now, lat, lng)
                        runCatching {
                            // Written beside the cache and renamed over it, so a crash mid-write
                            // never leaves half a file.
                            val tmp = java.io.File(cache.parentFile, cache.name + ".tmp")
                            tmp.writeText(
                                JSONObject().put("forecast", forecast).put("air", air ?: "").put("fetchedAt", now)
                                    .put("lat", lat).put("lng", lng).toString(),
                            )
                            if (!tmp.renameTo(cache)) { cache.delete(); tmp.renameTo(cache) }
                        }
                        data
                    }
                }
                val failure = result.exceptionOrNull()
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                _state.value = result.fold(
                    onSuccess = { WeatherState(data = it) },
                    onFailure = { e ->
                        _state.value.copy(loading = false, error = if (e is java.io.IOException && e !is HttpError) "OFFLINE" else "SERVER")
                    },
                )
            } finally {
                // Cancelled (home left mid-fetch): the old reading stays, without a spinner stuck on.
                if (_state.value.loading) _state.value = _state.value.copy(loading = false)
            }
        }
    }

    private class HttpError(code: Int) : java.io.IOException("HTTP $code")

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("User-Agent", "ConsoleLauncher")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code !in 200..299) throw HttpError(code)
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
