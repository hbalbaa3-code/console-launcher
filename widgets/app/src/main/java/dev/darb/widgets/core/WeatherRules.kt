package dev.darb.widgets.core

/**
 * The thresholds Darb's weather sheet uses (dev.console.launcher.data.WeatherExplain), the
 * part the heads-up line needs, so this app and Darb say the same thing about the same day.
 */
object WeatherRules {
    fun band(v: Double, tops: List<Double>): Int = tops.indexOfFirst { v < it }.let { if (it < 0) tops.size else it }

    /** Hours someone is up and about (00:00–05:59 left out). */
    fun awake(win: List<HourPoint>): List<HourPoint> = win.filter { it.at.hour >= 6 }.ifEmpty { win }

    private val FEELS_TOPS = listOf(5.0, 12.0, 18.0, 24.0, 29.0, 35.0)
    private val UV_TOPS = listOf(3.0, 6.0, 8.0, 11.0)
    private val DUST_TOPS = listOf(20.0, 60.0, 150.0, 500.0)
    private val PM10_TOPS = listOf(45.0, 100.0, 150.0, 250.0)

    fun wearBand(lo: Double, hi: Double): Int {
        val top = band(hi, FEELS_TOPS)
        return if (top >= 5) top else band(lo, FEELS_TOPS)
    }

    /** Keys of the clothing lines, by [wearBand]; {0} is the feels range. */
    val WEAR_LINE = listOf(
        "FEELS {0}° · COAT, COVER HANDS AND EARS",
        "FEELS {0}° · WARM JACKET",
        "FEELS {0}° · LIGHT JACKET OR SWEATER",
        "FEELS {0}° · LONG SLEEVES OR A LIGHT LAYER",
        "FEELS {0}° · T-SHIRT WEATHER",
        "FEELS {0}° · LIGHT CLOTHES, WATER, SHADE",
        "FEELS {0}° · AVOID THE MIDDAY SUN, WATER",
    )

    const val SWING = 6.0

    fun foggy(h: HourPoint): Boolean =
        h.code == 45 || h.code == 48 || (h.dew != null && h.temp - h.dew <= 1.5 && (h.humidity ?: 0) >= 90)

    const val WIND_WATCH = 29.0
    const val GUST_WATCH = 35.0
    const val GUST_SEVERE = 50.0

    fun uvBand(v: Double): Int = band(v, UV_TOPS)
    fun dustBand(v: Double): Int = band(v, DUST_TOPS)
    fun pm10Band(v: Double): Int = band(v, PM10_TOPS)
}
