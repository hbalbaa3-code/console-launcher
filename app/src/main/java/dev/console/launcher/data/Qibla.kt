package dev.console.launcher.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The direction of the Kaaba from any point, worked out on the phone with no network. */
object Qibla {
    const val KAABA_LAT = 21.422487
    const val KAABA_LNG = 39.826206
    private const val EARTH_KM = 6371.0

    /** Great-circle bearing to the Kaaba, in degrees clockwise from true north (0 until 360). */
    fun bearing(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LNG - lng)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** Distance to the Kaaba along the earth's surface, in kilometres. */
    fun distanceKm(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dp = p2 - p1
        val dl = Math.toRadians(KAABA_LNG - lng)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_KM * atan2(sqrt(a), sqrt(1 - a))
    }

    /**
     * How far to turn, in degrees from -180 to 180, from the way the phone points ([heading],
     * clockwise from true north) to the qibla ([qibla]). Negative means turn left.
     */
    fun turn(heading: Double, qibla: Double): Double {
        val d = ((qibla - heading) % 360.0 + 540.0) % 360.0 - 180.0
        return if (d == -180.0) 180.0 else d
    }

    /**
     * A compass reading turned from magnetic to true north: [declination] is how far magnetic
     * north lies east of true north at the place (negative when west). 0 until 360.
     */
    fun trueHeading(magnetic: Double, declination: Double): Double = ((magnetic + declination) % 360.0 + 360.0) % 360.0

    /** Within this many degrees, the phone counts as facing the qibla. */
    const val FACING_DEGREES = 5.0

    fun facing(heading: Double, qibla: Double): Boolean = kotlin.math.abs(turn(heading, qibla)) <= FACING_DEGREES

    /** Kilometres rounded for display: whole km, or tens of km beyond 1,000. */
    fun roundedKm(km: Double): Int = if (km < 1000) km.roundToInt() else (km / 10).roundToInt() * 10
}
