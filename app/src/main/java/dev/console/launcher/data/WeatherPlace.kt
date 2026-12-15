package dev.console.launcher.data

import androidx.compose.runtime.Immutable

/**
 * Where the weather is for. Since Dec 2026 it is always prayer times' place (one place for
 * both, set in [SYS] → PRAYER & ATHAN or WEATHER → LOCATION); this is that place as the weather
 * shows it. AUTO follows the phone, FIXED stays on one place.
 */
@Immutable
data class WeatherPlace(
    val auto: Boolean = true,
    val lat: Double = PrayerConfig.CAIRO_LAT,
    val lng: Double = PrayerConfig.CAIRO_LNG,
    val located: Boolean = false,
    val place: String? = null,
    /** When a location fix last confirmed this place (ms; 0 = never). */
    val checkedAt: Long = 0L,
) {
    val placeLabel: String get() = Geo.placeLabel(located, place, lat, lng)

    companion object {
        /** Prayer times' place, as the weather uses it. */
        fun from(prayer: PrayerConfig, checkedAt: Long = 0L) =
            WeatherPlace(auto = prayer.autoLocate, lat = prayer.lat, lng = prayer.lng, located = prayer.located, place = prayer.place, checkedAt = checkedAt)
    }
}
