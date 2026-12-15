package dev.console.launcher.ui

import dev.console.launcher.data.AlertMode
import dev.console.launcher.data.PrayerStore
import dev.console.launcher.data.WeatherPlaceStore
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
 * weather has its own place ([WeatherPlaceStore]); prayer times keep theirs, and the loop
 * checks both, but neither moves the other.
 */
class AtmosCoordinator(
    private val weather: WeatherStore,
    private val place: WeatherPlaceStore,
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
            place.config.map { it.lat to it.lng }.distinctUntilChanged().drop(1).collect { (lat, lng) ->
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
            // Prayer times' place (when it follows the phone): a notable move gets a notice.
            // Skipped when prayer times are hidden and no alert is on: nothing uses the place.
            val pc = prayer.config.value
            val prayerInUse = pc.enabled || pc.alerts.any { it != AlertMode.OFF }
            val moved = if (prayerInUse) runCatching { prayer.autoLocate() }.getOrNull() else null
            if (moved != null) dev.console.launcher.Trail.log("prayer place moved %.0f km".format(java.util.Locale.US, moved.km.coerceAtMost(99_999.0)))
            if (moved?.notable == true) flash(tr("LOCATION · {0} · PRAYER TIMES UPDATED", moved.label), false, 5_000)
            // The weather's own place (a second check a moment later reuses the same fix).
            if (enabled()) {
                val wm = runCatching { place.autoLocate() }.getOrNull()
                if (wm != null) dev.console.launcher.Trail.log("weather place moved %.0f km".format(java.util.Locale.US, wm.km.coerceAtMost(99_999.0)))
                val p = place.config.value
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
     * [UPDATE]: with the weather on AUTO, first find where the phone is now (a fresh fix; a
     * move over ~1 km is taken), then fetch the weather for there, whatever the age of the
     * last reading. Prayer times are not touched. On a fixed place it says so.
     */
    fun refreshNow() {
        scope.launch {
            val auto = place.config.value.auto
            if (auto) flash(tr("CHECKING LOCATION…"), false, 45_000)
            val check = if (auto) runCatching { place.checkNow() }.getOrNull() else null
            val p = place.config.value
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
                s.error != null -> flash(tr("WEATHER: {0} · KEPT THE LAST READING", tr(s.error)), true, 2_500)
                !auto -> flash(tr("WEATHER FOR {0} · FIXED PLACE · [AUTO] IN [SYS] → WEATHER FOLLOWS YOU", p.placeLabel), false, 4_000)
                moved != null -> flash(tr("WEATHER LOCATION · {0}", moved.label), false, 4_000)
                check?.auto == false -> flash(tr("NO LOCATION ACCESS · WEATHER FOR {0}", p.placeLabel), true, 3_000)
                check?.fix != true -> flash(tr("NO LOCATION FIX · WEATHER FOR {0}", p.placeLabel), true, 3_000)
                else -> flash(tr("UPDATED · {0}", p.placeLabel), false, 1_500)
            }
        }
    }
}
