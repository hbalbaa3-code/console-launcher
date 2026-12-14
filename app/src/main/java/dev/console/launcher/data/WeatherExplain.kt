package dev.console.launcher.data

import androidx.compose.runtime.Immutable
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a reading in the ATMOS sheet means, in plain words: tap FEELS, HUMIDITY, WIND, UV, DUST
 * or PM10 and this says what the number is, where it sits on its scale, why it is what it is
 * right now, what it will do over the next hours, and what to do about it.
 *
 * Pure (no Android): every sentence is a tr() pattern with its [Says.args], so it is tested on
 * the JVM and translated like the rest of the UI.
 */
enum class Gauge { FEELS, HUMIDITY, WIND, UV, DUST, PM10 }

/** One sentence: a tr() pattern and the values that fill its {0}, {1}… */
@Immutable
data class Says(val text: String, val args: List<String> = emptyList())

@Immutable
data class Explanation(
    val gauge: Gauge,
    /** The band names of this gauge's scale, low to high (tr keys). */
    val scale: List<String>,
    /** Which band the reading is in. */
    val band: Int,
    /** 0 nothing to worry about, 1 worth planning for, 2 take care. */
    val severity: Int,
    /** "TODAY'S PEAK" for UV (the scale shows the day's top), else null (the reading now). */
    val bandOf: String?,
    val means: List<Says>,
    val now: List<Says>,
    val ahead: List<Says>,
    val advice: List<Says>,
)

object WeatherExplain {
    /** Hours looked ahead for "NEXT 12 HOURS"; dust and PM10 look a day ahead. */
    const val AHEAD = 12

    /** Roughly Egypt: wind-direction causes are explained with its sea and deserts. */
    fun inEgypt(lat: Double, lng: Double): Boolean = lat in 22.0..31.8 && lng in 24.5..37.0

    /** Which band [v] falls in, given the band tops ([tops] has one fewer entry than bands). */
    fun band(v: Double, tops: List<Double>): Int = tops.indexOfFirst { v < it }.let { if (it < 0) tops.size else it }

    /**
     * [now] is the clock the TODAY line uses: "what to do" reads the same hours it does, so the
     * two always agree (see [Weather.outlook]).
     */
    fun explain(g: Gauge, w: WeatherData, clock: (LocalDateTime) -> String, now: LocalDateTime = w.now): Explanation = when (g) {
        Gauge.FEELS -> feels(w, clock, now)
        Gauge.HUMIDITY -> humidity(w, clock, now)
        Gauge.WIND -> wind(w, clock, now)
        Gauge.UV -> uv(w, clock, now)
        Gauge.DUST -> dust(w, clock, now)
        Gauge.PM10 -> pm10(w, clock, now)
    }

    // ---- Advice shared with the TODAY line ---------------------------------------------
    // Weather.outlook and the panels' "what to do" read these, over the same hours, so the
    // heads-up never says "nothing to plan for" while a panel says "take a jacket".

    /** Hours someone is up and about (00:00–05:59 left out) in the TODAY line's window. */
    fun awake(win: List<HourPoint>): List<HourPoint> = win.filter { it.at.hour >= 6 }.ifEmpty { win }

    /** What to wear for a day that feels [lo]–[hi]°: dress for its coldest, unless it gets hot. */
    fun wearBand(lo: Double, hi: Double): Int {
        val top = band(hi, FEELS_TOPS)
        return if (top >= 5) top else band(lo, FEELS_TOPS)
    }

    /** The TODAY line's clothing words, by [wearBand]; {0} is the feels range. */
    val WEAR_LINE = listOf(
        "FEELS {0}° · COAT, COVER HANDS AND EARS",
        "FEELS {0}° · WARM JACKET",
        "FEELS {0}° · LIGHT JACKET OR SWEATER",
        "FEELS {0}° · LONG SLEEVES OR A LIGHT LAYER",
        "FEELS {0}° · T-SHIRT WEATHER",
        "FEELS {0}° · LIGHT CLOTHES, WATER, SHADE",
        "FEELS {0}° · AVOID THE MIDDAY SUN, WATER",
    )

    /** The same advice as a sentence, for the FEELS panel. */
    val WEAR_SAYS = listOf(
        "Coat, and cover your hands and ears.",
        "A warm jacket.",
        "A light jacket or a sweater.",
        "Long sleeves or a light layer.",
        "T-shirt weather.",
        "Light clothes, water with you, shade at midday.",
        "Stay out of the sun from late morning to late afternoon, and drink water often.",
    )

    /** A feels-like swing this big over the day is worth a layer to take off or put on. */
    const val SWING = 6.0

    /** Mist or fog: forecast as fog, or air within 1.5° of its dew point and nearly saturated. */
    fun foggy(h: HourPoint): Boolean =
        h.code == 45 || h.code == 48 || (h.dew != null && h.temp - h.dew <= 1.5 && (h.humidity ?: 0) >= 90)

    /** Wind worth planning for: sustained FRESH or gusts this strong; severe from [GUST_SEVERE]. */
    const val WIND_WATCH = 29.0
    const val GUST_WATCH = 35.0
    const val GUST_SEVERE = 50.0

    fun uvBand(v: Double): Int = band(v, UV_TOPS)
    fun dustBand(v: Double): Int = band(v, DUST_TOPS)
    fun pm10Band(v: Double): Int = band(v, PM10_TOPS)

    private fun n(v: Double) = Weather.fmt(v)
    private fun pct(v: Int) = v.toString()
    private fun egypt(w: WeatherData) = !w.lat.isNaN() && inEgypt(w.lat, w.lng)

    /** Where the wind comes from, in the four directions that matter for causes. */
    enum class Quarter { NORTH, EAST, SOUTH, WEST }

    fun quarter(deg: Int): Quarter = when ((((deg % 360) + 360) % 360)) {
        in 0 until 45, in 315..359 -> Quarter.NORTH
        in 45 until 135 -> Quarter.EAST
        in 135 until 225 -> Quarter.SOUTH
        else -> Quarter.WEST
    }

    private fun next(w: WeatherData, hours: Int = AHEAD) = w.hours.take(hours)

    // ---- FEELS ---------------------------------------------------------------------------

    val FEELS_SCALE = listOf("COLD", "CHILLY", "COOL", "MILD", "WARM", "HOT", "VERY HOT")
    private val FEELS_TOPS = listOf(5.0, 12.0, 18.0, 24.0, 29.0, 35.0)

    private fun feels(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        val b = band(w.feels, FEELS_TOPS)
        val diff = (w.feels - w.temp).roundToInt()
        val now = buildList {
            when {
                abs(diff) < 1 -> add(Says("Same as the air ({0}°): the wind is light and the humidity makes little difference at this temperature.", listOf(n(w.temp))))
                diff < 0 && w.windKmh >= 8 -> add(Says("{0}° colder than the air ({1}°): the {2} km/h wind carries heat away from your skin (wind chill).", listOf(abs(diff).toString(), n(w.temp), n(w.windKmh))))
                diff < 0 -> add(Says("{0}° colder than the air ({1}°): at {2}% humidity the air is dry enough for skin to lose heat easily.", listOf(abs(diff).toString(), n(w.temp), pct(w.humidity))))
                w.humidity >= 60 -> add(Says("{0}° warmer than the air ({1}°): at {2}% humidity sweat dries slowly, so the body holds on to its heat.", listOf(diff.toString(), n(w.temp), pct(w.humidity))))
                else -> add(Says("{0}° warmer than the air ({1}°): with only {2} km/h of wind, the air next to your skin stays warm.", listOf(diff.toString(), n(w.temp), n(w.windKmh))))
            }
        }
        val h = next(w)
        val ahead = buildList {
            val lo = h.minByOrNull { it.feels }
            val hi = h.maxByOrNull { it.feels }
            if (lo != null && hi != null && hi.feels - lo.feels >= 1) {
                add(Says("Feels lowest {0}° around {1}, highest {2}° around {3}.", listOf(n(lo.feels), clock(lo.at), n(hi.feels), clock(hi.at))))
                if (hi.feels - lo.feels >= 6) add(Says("A {0}° swing: wear a layer you can take off or put on.", listOf(n(hi.feels - lo.feels))))
            } else if (lo != null) {
                add(Says("Stays about the same, near {0}°.", listOf(n(lo.feels))))
            }
        }
        // Dress for the day ahead, exactly as the TODAY line says it.
        val day = awake(win)
        val advice = if (day.isEmpty()) listOf(Says(WEAR_SAYS[b])) else listOf(Says(WEAR_SAYS[wearBand(day.minOf { it.feels }, day.maxOf { it.feels })]))
        return Explanation(
            Gauge.FEELS, FEELS_SCALE, b, severity = if (b == 0 || b == 6) 2 else if (b == 1 || b == 5) 1 else 0, bandOf = null,
            means = listOf(Says("How warm it feels on your skin: the air temperature corrected for wind and humidity. Dress by this number, not by the thermometer.")),
            now = now, ahead = ahead, advice = advice,
        )
    }

    // ---- HUMIDITY ------------------------------------------------------------------------

    val HUMIDITY_SCALE = listOf("DRY", "COMFORTABLE", "HUMID", "VERY HUMID", "DAMP")
    private val HUMIDITY_TOPS = listOf(30.0, 50.0, 70.0, 85.0)

    private fun humidity(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        val b = band(w.humidity.toDouble(), HUMIDITY_TOPS)
        val hour = w.now.hour
        val h = next(w)
        val now = buildList {
            w.dew?.let { d ->
                add(
                    Says(
                        when {
                            d < 10 -> "Dew point {0}°: dry, crisp air."
                            d < 16 -> "Dew point {0}°: comfortable."
                            d < 20 -> "Dew point {0}°: a bit sticky."
                            d < 24 -> "Dew point {0}°: muggy and heavy."
                            else -> "Dew point {0}°: oppressive."
                        },
                        listOf(n(d)),
                    ),
                )
                add(Says("The dew point is the temperature this air would have to cool to before dew forms. It shows how much moisture is really in the air, and it barely changes between morning and afternoon."))
            }
            if (hour in 0..10 && w.humidity >= 65) {
                add(Says("It reads high now because the air cooled overnight: cool air holds less vapour, so the same moisture shows as a higher percentage."))
            } else if (hour in 11..17 && w.humidity < 60) {
                add(Says("It reads lowest in the afternoon: warm air can hold more vapour, so the same moisture shows as a lower percentage."))
            }
            val spread = w.dew?.let { w.temp - it }
            if (spread != null && spread <= 1.5 && w.humidity >= 90) {
                add(Says("The air is only {0}° above its dew point: mist, fog or heavy dew are likely.", listOf(n(spread))))
            }
            if (egypt(w)) when (quarter(w.windFrom)) {
                Quarter.NORTH -> add(Says("The wind is from the north, off the Mediterranean, bringing moist sea air."))
                Quarter.SOUTH, Quarter.WEST -> if (w.humidity < 50) add(Says("The wind is from the desert, so the air is dry."))
                Quarter.EAST -> {}
            }
        }
        val ahead = buildList {
            val withH = h.filter { it.humidity != null }
            val lo = withH.minByOrNull { it.humidity!! }
            val hi = withH.maxByOrNull { it.humidity!! }
            if (lo != null && hi != null && hi.humidity!! - lo.humidity!! >= 5) {
                add(Says("Lowest about {0}% around {1}, highest about {2}% around {3}.", listOf(pct(lo.humidity), clock(lo.at), pct(hi.humidity), clock(hi.at))))
            } else if (lo != null) {
                add(Says("Stays near {0}%.", listOf(pct(lo.humidity!!))))
            }
            val fog = win.firstOrNull { p -> foggy(p) && p.at.isAfter(w.now) }
            if (fog != null && !(w.dew != null && w.temp - w.dew <= 1.5 && w.humidity >= 90)) add(Says("Fog or mist possible around {0}.", listOf(clock(fog.at))))
        }
        val advice = buildList {
            // Same rule as the TODAY line's fog warning.
            if (win.any(::foggy)) add(Says("Fog can cut visibility on the road, especially early in the morning."))
            if (w.humidity < 30) add(Says("Dry air dries out skin, lips and eyes faster: drink water."))
            if (w.humidity >= 70 && w.temp >= 26) add(Says("Sticky heat: sweat doesn't dry, so the heat is harder to take."))
            if (isEmpty()) add(Says("Nothing to plan for."))
        }
        return Explanation(
            Gauge.HUMIDITY, HUMIDITY_SCALE, b, severity = if (b == 0 || b == 4) 1 else 0, bandOf = null,
            means = listOf(Says("How much water vapour the air holds, compared with the most it could hold at this temperature. At 100% the air is full: dew, mist or fog form.")),
            now = now, ahead = ahead, advice = advice,
        )
    }

    // ---- WIND ----------------------------------------------------------------------------

    val WIND_SCALE = listOf("CALM", "LIGHT", "GENTLE", "MODERATE", "FRESH", "STRONG", "GALE")
    private val WIND_TOPS = listOf(2.0, 12.0, 20.0, 29.0, 39.0, 50.0)

    private val FEEL = listOf(
        "Smoke rises straight up.",
        "You feel it on your face; leaves rustle.",
        "Leaves and small twigs keep moving; flags stretch out.",
        "It raises dust and loose paper; small branches move.",
        "Small trees sway; walking into it takes effort.",
        "Big branches move; umbrellas are hard to hold.",
        "Whole trees move; walking is hard and driving needs care.",
    )

    private fun wind(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        val b = band(w.windKmh, WIND_TOPS)
        val h = next(w)
        val now = buildList {
            add(Says(FEEL[b]))
            if (w.windKmh >= 2) {
                add(Says("From the {0}: wind is named for where it comes from, so it blows toward the {1}.", listOf(Weather.compassWord(w.windFrom), Weather.compassWord(w.windFrom + 180))))
            }
            w.gust?.let { g ->
                if (g >= w.windKmh + 8) add(Says("Gusts up to {0} km/h: the air is turbulent, so expect sudden pushes.", listOf(n(g))))
            }
            if (egypt(w) && w.windKmh >= 2) when (quarter(w.windFrom)) {
                Quarter.NORTH -> add(Says("In Egypt a north wind comes off the Mediterranean: cooler, moister air."))
                Quarter.SOUTH -> add(
                    // The Khamaseen blows in spring; the rest of the year a south wind is just desert air.
                    if (w.now.monthValue in 2..5) Says("In Egypt a south wind crosses the desert: warmer, drier air that can carry dust (the Khamaseen, in spring).")
                    else Says("In Egypt a south wind crosses the desert: warmer, drier air that can carry dust."),
                )
                Quarter.EAST -> add(Says("An east wind comes over the Eastern Desert and Sinai: dry air."))
                Quarter.WEST -> add(Says("A west wind comes over the Western Desert: dry air that can carry dust."))
            }
        }
        val ahead = buildList {
            val top = h.maxByOrNull { it.wind }
            val gust = h.maxOfOrNull { it.gust } ?: 0.0
            if (top != null) {
                // Gusts only when they add something over the steady wind.
                if (gust >= top.wind + 5) add(Says("Strongest about {0} km/h around {1}, gusts up to {2} km/h.", listOf(n(top.wind), clock(top.at), n(gust))))
                else add(Says("Strongest about {0} km/h around {1}.", listOf(n(top.wind), clock(top.at))))
                if (top.at.hour in 11..17 && top.wind >= w.windKmh + 5) {
                    add(Says("Wind usually builds by early afternoon, when the sun-warmed ground stirs the air, and calms after sunset."))
                }
                val turn = top.windFrom
                if (turn != null && quarter(turn) != quarter(w.windFrom) && top.wind >= 8) {
                    add(Says("Turning to come from the {0} by {1}.", listOf(Weather.compassWord(turn), clock(top.at))))
                }
            }
        }
        // Same hours and limits as the TODAY line's wind warning.
        val gustMax = win.maxOfOrNull { maxOf(it.gust, it.wind) } ?: maxOf(w.gust ?: 0.0, w.windKmh)
        val windy = win.any { it.wind >= WIND_WATCH || it.gust >= GUST_WATCH }
        val advice = buildList {
            when {
                gustMax >= GUST_SEVERE -> add(Says("Tie down or bring in loose things on balconies and roofs; drive carefully, especially in a tall vehicle."))
                windy -> add(Says("Expect dust and flying litter outdoors; umbrellas will struggle."))
                else -> add(Says("Nothing to plan for."))
            }
        }
        return Explanation(
            Gauge.WIND, WIND_SCALE, b, severity = when { gustMax >= GUST_SEVERE || b >= 5 -> 2; windy || b >= 4 -> 1; else -> 0 }, bandOf = null,
            means = listOf(Says("How fast the air moves 10 m above the ground, averaged over a few minutes. Gusts are the short bursts on top of it.")),
            now = now, ahead = ahead, advice = advice,
        )
    }

    // ---- UV ------------------------------------------------------------------------------

    val UV_SCALE = listOf("LOW", "MODERATE", "HIGH", "VERY HIGH", "EXTREME")
    private val UV_TOPS = listOf(3.0, 6.0, 8.0, 11.0)

    private fun uv(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        // Today's hours (UV is a daytime number; the scale shows the day's peak).
        val today = w.hours.filter { it.at.toLocalDate() == w.now.toLocalDate() }
        val peakHour = today.maxByOrNull { it.uv }
        val peak = maxOf(w.today?.uv ?: 0.0, peakHour?.uv ?: 0.0, w.uv)
        val b = band(peak, UV_TOPS)
        val t = w.today
        // Sunrise and sunset when the feed gave them, else its day/night flag.
        val dark = if (t?.sunrise != null && t.sunset != null) w.now.isBefore(t.sunrise) || w.now.isAfter(t.sunset) else !w.isDay
        val now = buildList {
            when {
                dark -> add(Says("{0} now: the sun is below the horizon.", listOf(n(w.uv))))
                w.uv < 3 && (w.now.hour < 10 || w.now.hour >= 15) -> add(Says("{0} now: the sun is low, so its rays cross more air, which filters out UV.", listOf(n(w.uv))))
                else -> add(Says("{0} now: the sun is high, so little air filters its rays.", listOf(n(w.uv))))
            }
            w.cloud?.let { c ->
                if (c >= 70) add(Says("Thick cloud ({0}%) cuts UV, but thin cloud lets most of it through: you can burn on a grey day.", listOf(pct(c))))
            }
        }
        val ahead = buildList {
            val left = today.filter { !it.at.isBefore(w.now.withMinute(0)) }
            val top = left.maxByOrNull { it.uv }
            if (top != null && top.uv >= 0.5) {
                add(Says("Peaks at {0} around {1}.", listOf(n(top.uv), clock(top.at))))
            } else if (peakHour != null && peakHour.uv >= 0.5) {
                add(Says("Today's peak was {0}; it only falls from here.", listOf(n(peak))))
            }
            val strong = left.filter { it.uv >= 3 }
            if (strong.isNotEmpty()) {
                add(Says("3 or more (worth protecting your skin) from {0} to {1}.", listOf(clock(strong.first().at), clock(strong.last().at.plusHours(1)))))
            } else {
                add(Says("Stays under 3 for the rest of the day."))
            }
        }
        // Advice goes by the strongest sun in the TODAY line's waking hours, as that line does.
        val sunPeak = awake(win).maxOfOrNull { it.uv } ?: peak
        val advice = listOf(
            Says(
                when (uvBand(sunPeak)) {
                    0 -> "No protection needed for normal time outdoors."
                    1 -> "Shade around midday and sunglasses; sunscreen if you are outside for long."
                    2 -> "Sunscreen, a hat and sunglasses; keep to the shade from 11 to 3."
                    3 -> "Fair skin can burn in about 15–20 minutes: cover up and use sunscreen."
                    else -> "Fair skin can burn in about 10 minutes: avoid the midday sun."
                },
            ),
        )
        return Explanation(
            Gauge.UV, UV_SCALE, b, severity = if (b >= 3) 2 else if (b >= 1) 1 else 0, bandOf = "TODAY'S PEAK",
            means = listOf(Says("How strong the sun's burning (ultraviolet) rays are. It depends on how high the sun is, not on how warm it is: a cool, clear day can still burn.")),
            now = now, ahead = ahead, advice = advice,
        )
    }

    // ---- DUST ----------------------------------------------------------------------------

    val DUST_SCALE = listOf("CLEAR", "LIGHT HAZE", "HAZY", "DUSTY", "DUST STORM")
    private val DUST_TOPS = listOf(20.0, 60.0, 150.0, 500.0)

    private fun dust(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        val d = w.dust ?: 0.0
        val b = band(d, DUST_TOPS)
        val now = buildList {
            when {
                d < 20 -> add(Says("Very little dust in the air: winds over the desert are light or blowing away from here."))
                egypt(w) && quarter(w.windFrom) != Quarter.NORTH ->
                    add(Says("The wind from the {0} is bringing dust in from the desert.", listOf(Weather.compassWord(w.windFrom))))
                else -> add(Says("Dust lifted by strong winds over the desert has drifted here; it can travel hundreds of kilometres."))
            }
            val pm = w.pm10
            if (pm != null && pm > 0 && d >= 1) {
                add(Says("Dust is part of PM10: about {0}% of it right now.", listOf(((d / pm) * 100).coerceAtMost(100.0).roundToInt().toString())))
            }
        }
        val ahead = buildList {
            val day = w.hours.take(24).filter { it.dust != null }
            val top = day.maxByOrNull { it.dust!! }
            if (top == null) {
                add(Says("No dust forecast available."))
            } else if (top.dust!! < 20) {
                add(Says("Stays low (under 20 µg/m³) for the next 24 hours."))
            } else {
                add(Says("Peaks about {0} µg/m³ around {1}.", listOf(n(top.dust), clock(top.at))))
                val peakBand = band(top.dust, DUST_TOPS)
                if (peakBand > b) add(Says("At its worst: {0}.", listOf(DUST_SCALE[peakBand])))
            }
        }
        // The worst over the TODAY line's hours, as that line warns.
        val worst = win.mapNotNull { it.dust }.maxOrNull() ?: d
        val advice = listOf(
            Says(
                when (band(worst, DUST_TOPS)) {
                    0 -> "Nothing to plan for."
                    1 -> "Light haze: you may see it on the horizon; most people won't feel it."
                    2 -> "Haze: people with asthma or allergies may feel it in the throat and eyes."
                    3 -> "With asthma or allergies, keep your inhaler handy, close the windows and wear a mask outdoors."
                    else -> "Limit time outdoors, close the windows, and drive slowly: visibility can drop fast."
                },
            ),
        )
        return Explanation(
            Gauge.DUST, DUST_SCALE, b, severity = if (b >= 3) 2 else if (b >= 2) 1 else 0, bandOf = null,
            means = listOf(Says("Fine desert sand and mineral dust in the air near the ground, mostly lifted from the Sahara by strong winds.")),
            now = now, ahead = ahead, advice = advice,
        )
    }

    // ---- PM10 ----------------------------------------------------------------------------

    val PM10_SCALE = listOf("GOOD", "MODERATE", "POOR", "UNHEALTHY", "VERY UNHEALTHY")
    private val PM10_TOPS = listOf(45.0, 100.0, 150.0, 250.0)
    const val WHO_PM10_DAY = 45.0

    private fun pm10(w: WeatherData, clock: (LocalDateTime) -> String, at: LocalDateTime): Explanation {
        val win = Weather.window(w, at)
        val p = w.pm10 ?: 0.0
        val b = band(p, PM10_TOPS)
        val now = buildList {
            if (p <= WHO_PM10_DAY) {
                add(Says("Under the WHO daily guideline of 45 µg/m³."))
            } else {
                add(Says("{0} times the WHO daily guideline of 45 µg/m³.", listOf("%.1f".format(Locale.US, p / WHO_PM10_DAY))))
            }
            val d = w.dust
            if (d != null && p > 0) {
                if (d / p >= 0.5) add(Says("Mostly desert dust ({0} of the {1} µg/m³).", listOf(n(d), n(p))))
                else if (d < 1) add(Says("Mostly local: traffic, industry, building work, burning and sea salt. Almost none of it is desert dust."))
                else add(Says("Mostly local: traffic, industry, building work, burning and sea salt. Desert dust is only {0} µg/m³ of it.", listOf(n(d))))
            }
            w.pm25?.let { f -> add(Says("The finest part (PM2.5, mostly smoke and exhaust) is {0} µg/m³; it reaches deepest into the lungs.", listOf(n(f)))) }
            val h = w.now.hour
            if (w.windKmh < 8 && (h in 5..9 || h in 17..23)) {
                add(Says("Calm air at this hour keeps pollution close to the ground; wind and the day's warmth mix it away later."))
            }
        }
        val ahead = buildList {
            val day = w.hours.take(24).filter { it.pm10 != null }
            val hi = day.maxByOrNull { it.pm10!! }
            val lo = day.minByOrNull { it.pm10!! }
            if (hi != null && lo != null) {
                add(Says("Highest about {0} µg/m³ around {1}, lowest about {2} around {3}.", listOf(n(hi.pm10!!), clock(hi.at), n(lo.pm10!!), clock(lo.at))))
            } else {
                add(Says("No PM10 forecast available."))
            }
        }
        // The worst over the TODAY line's hours, as that line warns.
        val airWorst = win.mapNotNull { it.pm10 }.maxOrNull() ?: p
        val advice = listOf(
            Says(
                when (pm10Band(airWorst)) {
                    0 -> "Fine for everyone, outdoor exercise included."
                    1 -> "Fine for most; people with asthma may want to take it easier outdoors."
                    2 -> "Asthma, heart or lung conditions, children and older people: cut long or hard outdoor effort."
                    3 -> "Everyone: cut hard outdoor effort; keep windows closed; a mask helps outdoors."
                    else -> "Stay indoors with windows closed if you can; wear a good mask (N95/FFP2) outside."
                },
            ),
        )
        return Explanation(
            Gauge.PM10, PM10_SCALE, b, severity = if (b >= 3) 2 else if (b >= 1) 1 else 0, bandOf = null,
            means = listOf(Says("All particles in the air smaller than 10 micrometres (about a seventh of a hair's width): dust, smoke, exhaust, sea salt. Small enough to breathe deep into the lungs.")),
            now = now, ahead = ahead, advice = advice,
        )
    }
}
