package dev.darb.widgets.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where the phone is: one engine shared by every place that can follow it (prayer times and
 * the weather each keep their own saved place, see [PlaceTracker]). Coarse location only.
 */
class Locator(context: Context) {
    private val appContext = context.applicationContext

    /** The last fix this engine got, so two places checking a moment apart share one request. */
    @Volatile private var lastFix: Location? = null

    /**
     * One request at a time: prayer and weather each follow the phone, and both may check at
     * once. The second waits, then finds the first one's fix fresh in [lastFix].
     */
    private val asking = kotlinx.coroutines.sync.Mutex()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * A coarse location. A fix younger than [maxKnownAgeMs] (ours or the phone's last known) is
     * taken as is; else the phone is asked, provider by provider: fused (Android's blend),
     * network (cell/Wi-Fi), then GPS (outdoors; coarsened for this app). With [freshOnly]
     * (UPDATE) an answer older than [Geo.FRESH_MAX_AGE_MS] doesn't count and there is no
     * fallback: better "no fix" than this morning's place. Otherwise a still-credible last-known
     * fix ([Geo.usableFallback]) is the fallback.
     */
    suspend fun currentFix(maxKnownAgeMs: Long = Geo.AUTO_MAX_KNOWN_AGE_MS, freshOnly: Boolean = false): Location? =
        asking.withLock { fix(maxKnownAgeMs, freshOnly) }

    @SuppressLint("MissingPermission")
    private suspend fun fix(maxKnownAgeMs: Long, freshOnly: Boolean): Location? {
        if (!hasPermission()) return null
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return null
        fun enabled(p: String) = runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)
        val known = (listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() } + listOfNotNull(lastFix))
            .minByOrNull { ageMs(it) }
        if (known != null && ageMs(known) < maxKnownAgeMs) return known.also { trail("last known", it) }
        val asked = mutableListOf<String>()
        run {
            // Coarse permission coarsens a GPS fix to the same block a network fix gives, so GPS
            // (20 s of radio, outdoors only) is asked only when nothing else can answer.
            val quick = listOf("fused", LocationManager.NETWORK_PROVIDER).filter(::enabled)
            val providers = quick.ifEmpty { listOf(LocationManager.GPS_PROVIDER).filter(::enabled) }
            for (p in providers) {
                val loc = request(lm, p, if (p == LocationManager.GPS_PROVIDER) 20_000L else 10_000L)
                if (loc == null) { asked += "$p none"; continue }
                if (!freshOnly || ageMs(loc) <= Geo.FRESH_MAX_AGE_MS) {
                    lastFix = loc
                    return loc.also { trail(p, it) }
                }
                asked += "$p stale ${ageMs(loc) / 60_000} min"
            }
        }
        trailLog("location: no fresh fix (" + asked.ifEmpty { listOf("location off") }.joinToString() + ")")
        if (freshOnly) return null
        return known?.takeIf { Geo.usableFallback(ageMs(it), if (it.hasAccuracy()) it.accuracy else null) }?.also { trail("old last known", it) }
    }

    /**
     * The phone's own place name for a point, on a background thread; null if unavailable.
     * The point is rounded to about a kilometre first: a district name needs no more, and the
     * geocoder may ask a server.
     */
    @Suppress("DEPRECATION")
    suspend fun placeName(exactLat: Double, exactLng: Double): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val lat = Geo.round2(exactLat)
        val lng = Geo.round2(exactLng)
        if (!android.location.Geocoder.isPresent()) return@withContext null
        val locale = Lang.locale(appContext)
        val g = android.location.Geocoder(appContext, locale)
        val a = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                withTimeoutOrNull(6_000) {
                    suspendCancellableCoroutine<android.location.Address?> { cont ->
                        g.getFromLocation(lat, lng, 1, object : android.location.Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<android.location.Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }
                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }
                }
            } else {
                g.getFromLocation(lat, lng, 1)?.firstOrNull()
            }
        }.getOrNull() ?: return@withContext null
        Geo.label(a.subLocality, a.locality, a.subAdminArea, a.adminArea)
    }

    /** Which provider answered and how good it was, never where (no coordinates in the trail). */
    private fun trail(source: String, l: Location) = trailLog(
        "location: $source, ${ageMs(l) / 1000} s old" + if (l.hasAccuracy()) ", ±${l.accuracy.toInt()} m" else "",
    )

    /** How old a fix is, by the clock that doesn't jump when the time zone or time changes. */
    private fun ageMs(l: Location): Long =
        (android.os.SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000L

    @SuppressLint("MissingPermission")
    private suspend fun request(lm: LocationManager, provider: String, timeoutMs: Long): Location? =
        if (Build.VERSION.SDK_INT < 30) requestOld(lm, provider, timeoutMs) else withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Location?> { cont ->
                val executor = Executors.newSingleThreadExecutor()
                val signal = android.os.CancellationSignal()
                // Timeout or cancel: stop the request and the thread, whatever the callback does.
                cont.invokeOnCancellation {
                    runCatching { signal.cancel() }
                    executor.shutdownNow()
                }
                runCatching {
                    lm.getCurrentLocation(provider, signal, executor) { loc ->
                        executor.shutdown()
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    executor.shutdown()
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
}

/**
 * Android 10's way to ask for one fix (getCurrentLocation came in Android 11). Every listener
 * method is written out: Android 10's interface has no defaults for them.
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private suspend fun requestOld(lm: LocationManager, provider: String, timeoutMs: Long): Location? =
    withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine<Location?> { cont ->
            val listener = object : android.location.LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { lm.removeUpdates(this) }
                    if (cont.isActive) cont.resume(location)
                }
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
            runCatching { lm.requestSingleUpdate(provider, listener, android.os.Looper.getMainLooper()) }
                .onFailure { if (cont.isActive) cont.resume(null) }
        }
    }

/** Where a saved place is: AUTO follows the phone, FIXED stays put. */
data class Spot(val auto: Boolean, val lat: Double, val lng: Double, val located: Boolean, val place: String?)

/** A move found by AUTO: where to, how far, and whether the place name changed. */
data class Moved(val label: String, val km: Double, val newCity: Boolean) {
    /** Worth a notice: another city, or a long way (home ↔ work across town is silent). */
    val notable: Boolean get() = newCity || km >= Geo.NOTICE_KM
}

/** What a check found: AUTO off, no fix to be had, same place, or a move. */
data class PlaceCheck(val auto: Boolean, val fix: Boolean, val moved: Moved?)

/**
 * One saved place that can follow the phone (prayer times' place, which the weather also uses).
 * [read] and [write] are the owner's view of the place; [onChecked]
 * hears when a fix confirmed it (same place or a move).
 */
class PlaceTracker(
    private val locator: Locator,
    private val prefs: SharedPreferences,
    private val fixKey: String,
    private val read: () -> Spot,
    private val write: (lat: Double, lng: Double, place: String?) -> Unit,
    private val label: () -> String,
    private val onChecked: () -> Unit = {},
) {
    private var lastAutoCheck = 0L

    /** Wall-clock time of the newest fix the place was checked against (kept across restarts). */
    private var fixAt: Long = prefs.getLong(fixKey, 0L)
    private var renamed = false

    private fun noteFix(t: Long, now: Long) {
        // A saved time in the future (the clock was ahead when it was taken) is replaced.
        if (t <= fixAt && fixAt <= now + Geo.CLOCK_SKEW_MS) return
        fixAt = t
        prefs.edit().putLong(fixKey, t).apply()
    }

    /**
     * AUTO: one coarse fix, at most every [AUTO_CHECK_MS] unless [force]. Moves under
     * [Geo.MOVE_KM] are ignored so the place doesn't wobble; a real move saves the new place.
     */
    suspend fun autoLocate(force: Boolean = false): Moved? = check(force, Geo.AUTO_MAX_KNOWN_AGE_MS, Geo.MOVE_KM, freshOnly = false).moved

    /**
     * [UPDATE]: where is the phone right now? A fresh fix (a last-known one only if under a
     * minute old), and any move past [Geo.UPDATE_MOVE_KM] is taken.
     */
    suspend fun checkNow(): PlaceCheck = check(true, Geo.UPDATE_MAX_KNOWN_AGE_MS, Geo.UPDATE_MOVE_KM, freshOnly = true)

    private suspend fun check(force: Boolean, maxKnownAgeMs: Long, minKm: Double, freshOnly: Boolean): PlaceCheck {
        val c = read()
        if (!c.auto || !locator.hasPermission()) return PlaceCheck(auto = false, fix = false, moved = null)
        val nowMs = System.currentTimeMillis()
        if (!force && nowMs - lastAutoCheck in 0L until AUTO_CHECK_MS) return PlaceCheck(auto = true, fix = false, moved = null)
        lastAutoCheck = nowMs
        val loc = locator.currentFix(maxKnownAgeMs, freshOnly) ?: return PlaceCheck(auto = true, fix = false, moved = null)
        // Never step back to a fix older than the one the saved place came from (an old home
        // fix must not pull the place back from work); a wrong clock can't freeze this.
        if (!Geo.newer(loc.time, fixAt, nowMs)) return PlaceCheck(auto = true, fix = false, moved = null)
        noteFix(loc.time, nowMs)
        onChecked()
        val km = if (c.located) Geo.km(c.lat, c.lng, loc.latitude, loc.longitude) else Double.MAX_VALUE
        if (!Geo.moved(km, minKm)) {
            // Same place, but saved before names existed, or with the district only: name it
            // (once per run, so a place that really is one name isn't looked up every time).
            if (c.located && !renamed && (c.place == null || " · " !in c.place)) {
                renamed = true
                locator.placeName(c.lat, c.lng)?.let { n -> if (n != c.place) write(c.lat, c.lng, n) }
            }
            return PlaceCheck(auto = true, fix = true, moved = null)
        }
        val name = locator.placeName(loc.latitude, loc.longitude)
        write(loc.latitude, loc.longitude, name)
        val city = { p: String? -> p?.substringAfterLast(" · ") }
        return PlaceCheck(auto = true, fix = true, moved = Moved(label(), km, newCity = name != null && city(name) != city(c.place)))
    }

    /** [LOCATE]: one fix now, saved with its place name. Returns true if found. */
    suspend fun locate(): Boolean {
        if (!locator.hasPermission()) return false
        val loc = locator.currentFix() ?: return false
        val now = System.currentTimeMillis()
        noteFix(loc.time, now)
        write(loc.latitude, loc.longitude, locator.placeName(loc.latitude, loc.longitude))
        onChecked()
        lastAutoCheck = now
        return true
    }

    private companion object {
        /** How often AUTO may ask the phone (each return home is rate-limited to this). */
        const val AUTO_CHECK_MS = 5 * 60_000L
    }
}


/** Darb kept a diagnostic trail; here these lines only go to logcat. */
internal fun trailLog(line: String) { android.util.Log.d("DarbWidgets", line) }
