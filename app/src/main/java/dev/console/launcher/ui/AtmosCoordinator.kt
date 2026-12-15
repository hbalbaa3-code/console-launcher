package dev.console.launcher.ui

import dev.console.launcher.R

import dev.console.launcher.data.AlertMode
import dev.console.launcher.data.PrayerStore
import dev.console.launcher.data.Weather
import dev.console.launcher.data.WeatherState
import dev.console.launcher.data.WeatherStore
import dev.console.launcher.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Weather and AUTO location for home, kept out of [LauncherViewModel]: the 30-minute refresh
 * loop while home is in view, [UPD], and a refresh whenever the weather's place changes (a
 * move, typed coordinates), so the reading always belongs to the place in the header. The
 * weather and prayer times share one place ([PrayerStore]).
 */
class AtmosCoordinator(
    private val weather: WeatherStore,
    private val prayer: PrayerStore,
    private val scope: CoroutineScope,
    /** False while WEATHER is hidden: nothing is fetched then. */
    private val enabled: () -> Boolean,
    private val flash: (text: String, alert: Boolean, holdMs: Long) -> Unit,
) {
    val state: StateFlow<WeatherState> = weather.state

    init {
        // The place changed: refetch (WeatherStore skips it if the reading is already for here).
        scope.launch {
            prayer.config.map { it.lat to it.lng }.distinctUntilChanged().drop(1).collect { (lat, lng) ->
                if (enabled()) weather.refresh(lat, lng)
            }
        }
    }

    /**
     * Runs while home is in view: check where the phone is (AUTO), fetch when the reading is
     * 30 minutes old or for another place, then sleep until the next one is due.
     */
    suspend fun loop() {
        while (true) {
            // The one place (when it follows the phone): a notable move gets a notice. Skipped
            // when nothing uses it: prayer times hidden, no alert on and the weather hidden.
            val pc = prayer.config.value
            val prayerInUse = pc.enabled || pc.alerts.any { it != AlertMode.OFF }
            val moved = if (prayerInUse || enabled()) runCatching { prayer.autoLocate() }.getOrNull() else null
            if (moved != null) dev.console.launcher.Trail.log("place moved %.0f km".format(java.util.Locale.US, moved.km.coerceAtMost(99_999.0)))
            if (moved?.notable == true) {
                flash(if (prayerInUse) tr(R.string.location_0_prayer_times_updated, moved.label) else tr(R.string.weather_location_0, moved.label), false, 5_000)
            }
            if (enabled()) {
                val p = prayer.config.value
                weather.refresh(p.lat, p.lng)
            }
            val data = weather.state.value.data
            // A reading that's already due means the last fetch failed (offline): try again in
            // 5 minutes rather than every minute.
            val age = data?.let { Weather.ageMinutes(it, System.currentTimeMillis()) }
            val waitMin = if (age == null || age >= Weather.REFRESH_MINUTES) 5L else (Weather.REFRESH_MINUTES - age).coerceIn(1L, 30L)
            delay(waitMin * 60_000L)
        }
    }

    /**
     * [UPDATE]: with the place on AUTO, first find where the phone is now (a fresh fix; a
     * move over ~1 km is taken, for prayer times too), then fetch the weather for there,
     * whatever the age of the last reading. On a fixed place it says so.
     */
    fun refreshNow() {
        scope.launch {
            val auto = prayer.config.value.autoLocate
            if (auto) flash(tr(R.string.checking_location), false, 45_000)
            val check = if (auto) runCatching { prayer.checkNow() }.getOrNull() else null
            val p = prayer.config.value
            weather.refresh(p.lat, p.lng, force = true)
            val s = weather.state.value
            val moved = check?.moved
            dev.console.launcher.Trail.log(
                "weather update: " + (s.error ?: "ok") +
                    when {
                        !auto -> " · fixed place"
                        moved != null -> " · moved %.0f km".format(java.util.Locale.US, moved.km.coerceAtMost(99_999.0))
                        check?.fix == true -> " · same place"
                        check?.auto == false -> " · no location access"
                        else -> " · no location fix"
                    },
            )
            when {
                s.error != null -> flash(tr(R.string.weather_0_kept_the_last_reading, tr(s.error)), true, 2_500)
                !auto -> flash(tr(R.string.weather_for_0_fixed_place_auto_in_sys_weathe, p.placeLabel), false, 4_000)
                moved != null -> flash(tr(R.string.weather_location_0, moved.label), false, 4_000)
                check?.auto == false -> flash(tr(R.string.no_location_access_weather_for_0, p.placeLabel), true, 3_000)
                check?.fix != true -> flash(tr(R.string.no_location_fix_weather_for_0, p.placeLabel), true, 3_000)
                else -> flash(tr(R.string.updated_0, p.placeLabel), false, 1_500)
            }
        }
    }
}
