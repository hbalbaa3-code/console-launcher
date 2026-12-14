package dev.console.launcher.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the weather is for: its own place, separate from prayer times'. AUTO follows the phone
 * (the default), FIXED stays on one place. Moving one never moves the other.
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
        /** The first time: start from the prayer place (all there was before), following the phone. */
        fun from(prayer: PrayerConfig) = WeatherPlace(auto = true, lat = prayer.lat, lng = prayer.lng, located = prayer.located, place = prayer.place)
    }
}

class WeatherPlaceStore(context: Context, private val locator: Locator, prayer: PrayerConfig) {
    private val prefs = context.applicationContext.getSharedPreferences("weather_place", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(
        if (!prefs.contains("lat")) {
            WeatherPlace.from(prayer).also { save(it) }
        } else {
            read()
        },
    )
    val config: StateFlow<WeatherPlace> = _config.asStateFlow()

    private fun read() = WeatherPlace(
        auto = prefs.safeBoolean("auto", true),
        lat = prefs.safeFloat("lat", 0f).toDouble(),
        lng = prefs.safeFloat("lng", 0f).toDouble(),
        located = prefs.safeBoolean("located", false),
        place = prefs.safeString("place", null),
        checkedAt = prefs.safeLong("checkedAt", 0L),
    )

    /** After an import wrote the settings file: read it again. */
    fun reload() {
        if (prefs.contains("lat")) _config.value = read()
    }

    private val lock = Any()

    /** Read, change and save as one step (a background check and a tap may overlap). */
    private fun update(f: (WeatherPlace) -> WeatherPlace) = synchronized(lock) {
        val c = f(_config.value)
        _config.value = c
        save(c)
    }

    private fun save(c: WeatherPlace) {
        prefs.edit()
            .putBoolean("auto", c.auto)
            .putFloat("lat", c.lat.toFloat())
            .putFloat("lng", c.lng.toFloat())
            .putBoolean("located", c.located)
            .putString("place", c.place)
            .putLong("checkedAt", c.checkedAt)
            .apply()
    }

    private val tracker = PlaceTracker(
        locator, prefs, "fixAt",
        read = { _config.value.let { Spot(it.auto, it.lat, it.lng, it.located, it.place) } },
        write = { lat, lng, name -> update { it.copy(lat = lat, lng = lng, located = true, place = name) } },
        label = { _config.value.placeLabel },
        onChecked = { update { it.copy(checkedAt = System.currentTimeMillis()) } },
    )

    fun setAuto(on: Boolean) = update { it.copy(auto = on) }

    /** Typed coordinates; returns false if out of range. A deliberate place: stop following. */
    fun setCoordinates(lat: Double, lng: Double): Boolean {
        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return false
        update { it.copy(lat = lat, lng = lng, located = true, auto = false, place = null, checkedAt = System.currentTimeMillis()) }
        return true
    }

    suspend fun autoLocate(force: Boolean = false): Moved? = tracker.autoLocate(force)

    /** [UPDATE]: where the phone is right now, for the weather only. */
    suspend fun checkNow(): PlaceCheck = tracker.checkNow()

    fun hasLocationPermission(): Boolean = locator.hasPermission()
}
