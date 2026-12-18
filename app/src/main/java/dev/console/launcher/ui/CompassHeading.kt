package dev.console.launcher.ui

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.console.launcher.data.Qibla
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * What the compass reports: heading from true north (null before the first reading), whether
 * the magnetometer wants calibrating, and whether this phone has no compass at all.
 */
/** How often the compass has asked for a redraw (read by the robot when a screen never settles). */
internal object CompassCount { @Volatile var redraws = 0L }

internal class Heading(val degrees: Double?, val unsure: Boolean, val noSensor: Boolean)

/**
 * The phone's heading from true north, for the qibla screen and the expanded prayer card.
 *
 * Works on any phone with a magnetometer, best source first: the fused rotation vector
 * (magnetometer + gyroscope, Samsung and most phones), the geomagnetic rotation vector
 * (phones without a gyroscope), then the raw accelerometer and magnetometer. The magnetic
 * heading is turned to true north with the declination for the prayer place, since the qibla
 * bearing is from true north. The axes follow the screen's rotation, so the arrow stays right
 * on a tablet or an unfolded phone turned on its side.
 *
 * The sensors run only while [active] and while Console is on screen (resumed): leaving home,
 * locking the phone or folding the card stops them.
 */
@Composable
internal fun rememberHeading(lat: Double, lng: Double, active: Boolean = true): Heading {
    val ctx = LocalContext.current
    val view = LocalView.current
    var heading by remember { mutableStateOf<Double?>(null) }
    var unsure by remember { mutableStateOf(false) }
    val manager = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val fused = remember { manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    val geomagnetic = remember { manager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR) }
    val accel = remember { manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val magnet = remember { manager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    val vector = fused ?: geomagnetic
    val noSensor = vector == null && (accel == null || magnet == null)
    val declination = remember(lat, lng) {
        GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble()
    }
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = active && !noSensor && resumed.isAtLeast(Lifecycle.State.RESUMED)

    DisposableEffect(running, declination) {
        if (!running || manager == null) return@DisposableEffect onDispose { }
        val raw = FloatArray(9)
        val matrix = FloatArray(9)
        val angles = FloatArray(3)
        val gravity = FloatArray(3)
        val field = FloatArray(3)
        var haveGravity = false
        var haveField = false
        val standing = FloatArray(9)
        var upright = false
        // Smoothed as a unit vector so 359° and 1° average to 0°, not 180°.
        var sx = 0.0
        var sy = 0.0
        var first = true

        fun report(azimuth: Double) {
            if (first) { sx = cos(azimuth); sy = sin(azimuth); first = false }
            else { sx += (cos(azimuth) - sx) * 0.2; sy += (sin(azimuth) - sy) * 0.2 }
            val deg = Qibla.trueHeading(Math.toDegrees(atan2(sy, sx)), declination)
            val old = heading
            // Whole degrees are all the screen shows; skip the rest of the redraws.
            if (old == null || kotlin.math.abs(Qibla.turn(old, deg)) >= 0.5) { heading = deg; CompassCount.redraws++ }
        }

        fun azimuthFrom(rotation: FloatArray): Double {
            // Keep "up" as the top of the screen however the screen is turned.
            when (view.display?.rotation ?: Surface.ROTATION_0) {
                Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(rotation, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, matrix)
                Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(rotation, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, matrix)
                Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(rotation, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, matrix)
                else -> System.arraycopy(rotation, 0, matrix, 0, 9)
            }
            SensorManager.getOrientation(matrix, angles)
            // Held upright, the flat-phone heading is ill-defined and swings at the smallest
            // shake: use where the back of the phone points instead (with some hysteresis, so
            // it doesn't flick between the two near the switch).
            val tilt = Math.toDegrees(kotlin.math.abs(angles[1].toDouble()))
            upright = if (upright) tilt > 45.0 else tilt > 55.0
            if (upright) {
                SensorManager.remapCoordinateSystem(matrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, standing)
                SensorManager.getOrientation(standing, angles)
            }
            return angles[0].toDouble()
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(raw, e.values)
                        report(azimuthFrom(raw))
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        // Gravity alone: a light low-pass takes the hand's shake out.
                        if (!haveGravity) { System.arraycopy(e.values, 0, gravity, 0, 3); haveGravity = true }
                        else for (i in 0..2) gravity[i] += (e.values[i] - gravity[i]) * 0.15f
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        unsure = e.accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
                        if (vector == null) {
                            System.arraycopy(e.values, 0, field, 0, 3)
                            haveField = true
                            if (haveGravity && haveField && SensorManager.getRotationMatrix(raw, null, gravity, field)) {
                                report(azimuthFrom(raw))
                            }
                        }
                    }
                }
            }

            override fun onAccuracyChanged(s: Sensor, accuracy: Int) {
                // The magnetometer's own accuracy is what calibration fixes; the fused
                // sensor's stands in only on a phone that doesn't report one.
                if (s.type == Sensor.TYPE_MAGNETIC_FIELD || magnet == null) {
                    unsure = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
                }
            }
        }
        if (vector != null) {
            manager.registerListener(listener, vector, SensorManager.SENSOR_DELAY_UI)
            // Read for its accuracy only (the figure-8 hint).
            magnet?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        } else {
            manager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
            manager.registerListener(listener, magnet, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { manager.unregisterListener(listener) }
    }
    return Heading(heading, unsure, noSensor)
}
