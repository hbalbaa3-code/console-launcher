package dev.console.launcher.ui

import dev.console.launcher.R

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.Qibla
import dev.console.launcher.i18n.tr
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The qibla compass: opened from search ("qibla", "قبلة"), drawn over home. The compass sensor
 * runs only while this screen is open. No permission is needed: the direction comes from the
 * place already set for prayer times.
 */
@Composable
fun QiblaPanel(vm: LauncherViewModel) {
    AnimatedVisibility(
        visible = vm.qiblaOpen,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { it / 14 },
        exit = fadeOut(MotionSpec.exit()),
    ) {
        BackHandler { vm.closeQibla() }
        QiblaContent(vm)
    }
}

/** What the compass sensor reports: heading from true north, or null before the first reading. */
private class Heading(val degrees: Double?, val unsure: Boolean, val noSensor: Boolean)

@Composable
private fun rememberHeading(lat: Double, lng: Double): Heading {
    val ctx = LocalContext.current
    var heading by remember { mutableStateOf<Double?>(null) }
    var unsure by remember { mutableStateOf(false) }
    val manager = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    val declination = remember(lat, lng) {
        GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble()
    }
    DisposableEffect(sensor, declination) {
        if (manager == null || sensor == null) return@DisposableEffect onDispose { }
        val matrix = FloatArray(9)
        val angles = FloatArray(3)
        // Smoothed as a unit vector so 359° and 1° average to 0°, not 180°.
        var sx = 0.0
        var sy = 0.0
        var first = true
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                SensorManager.getOrientation(matrix, angles)
                val a = angles[0].toDouble()
                if (first) { sx = cos(a); sy = sin(a); first = false }
                else { sx += (cos(a) - sx) * 0.2; sy += (sin(a) - sy) * 0.2 }
                val deg = (Math.toDegrees(atan2(sy, sx)) + declination + 360.0) % 360.0
                val old = heading
                // Whole degrees are all the screen shows; skip the rest of the redraws.
                if (old == null || kotlin.math.abs(Qibla.turn(old, deg)) >= 0.5) heading = deg
            }

            override fun onAccuracyChanged(s: Sensor, accuracy: Int) {
                unsure = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
            }
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    return Heading(heading, unsure, noSensor = sensor == null)
}

@Composable
private fun QiblaContent(vm: LauncherViewModel) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val prayer by vm.prayer.collectAsState()
    val qibla = remember(prayer.lat, prayer.lng) { Qibla.bearing(prayer.lat, prayer.lng) }
    val km = remember(prayer.lat, prayer.lng) { Qibla.roundedKm(Qibla.distanceKm(prayer.lat, prayer.lng)) }
    val h = rememberHeading(prayer.lat, prayer.lng)
    val facing = h.degrees?.let { Qibla.facing(it, qibla) } == true
    // One short buzz each time the phone comes round to the qibla.
    LaunchedEffect(facing) { if (facing) haptics.confirm() }

    Box(
        Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .pane(tr(R.string.qibla_compass_2))
            .background(Palette.Canvas)
            .systemBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr(R.string.qibla), style = type.header.copy(color = Palette.Amber))
                Spacer(Modifier.weight(1f))
                BracketButton(tr(R.string.close), onClick = vm::closeQibla)
            }
            Spacer(Modifier.height(6.dp))
            HudText(
                tr(R.string.s_0_from_north_1_km_to_makkah, qibla.roundToInt().toString(), km.toString()),
                style = type.monoSmall,
            )
            HudText(prayer.placeLabel, style = type.label)
            if (!prayer.located) {
                Spacer(Modifier.height(4.dp))
                Tag(tr(R.string.worked_out_for_cairo_set_your_location_in_pr))
            }
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (h.noSensor) {
                    BasicText(
                        tr(R.string.this_phone_has_no_compass_face_0_from_north, uiDigits(qibla.roundToInt().toString())),
                        style = type.prose.copy(textAlign = TextAlign.Center),
                    )
                } else {
                    val turn = h.degrees?.let { Qibla.turn(it, qibla) }
                    Dial(
                        turn = turn,
                        facing = facing,
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = when {
                                    turn == null -> tr(R.string.waiting_for_the_compass)
                                    facing -> tr(R.string.facing_the_qibla)
                                    turn < 0 -> tr(R.string.turn_left_0_degrees, (-turn).roundToInt().toString())
                                    else -> tr(R.string.turn_right_0_degrees, turn.roundToInt().toString())
                                }
                            },
                    )
                    Spacer(Modifier.height(16.dp))
                    BasicText(
                        when {
                            turn == null -> tr(R.string.waiting_for_the_compass_2)
                            facing -> tr(R.string.facing_the_qibla_2)
                            turn < 0 -> uiDigits(tr(R.string.turn_left_0, (-turn).roundToInt().toString()))
                            else -> uiDigits(tr(R.string.turn_right_0, turn.roundToInt().toString()))
                        },
                        style = type.title.copy(color = if (facing) Palette.Phosphor else Palette.Text),
                    )
                }
            }
            if (!h.noSensor) {
                BasicText(
                    if (h.unsure) tr(R.string.the_compass_is_unsure_move_the_phone_in_a_fi)
                    else tr(R.string.hold_the_phone_flat_away_from_metal_and_magn),
                    style = type.label.copy(color = if (h.unsure) Palette.Caution else Palette.Faint),
                )
            }
        }
    }
}

/** A ring with the phone's own direction fixed at the top and the qibla marked around it. */
@Composable
private fun Dial(turn: Double?, facing: Boolean, modifier: Modifier) {
    val line = Palette.Line
    val strong = Palette.LineStrong
    val mark = if (facing) Palette.Phosphor else Palette.Amber
    val text = Palette.Text
    Canvas(modifier) {
        val r = size.minDimension / 2f * 0.86f
        val c = center
        drawCircle(line, radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
        // Ticks every 30°; the top one is where the phone points.
        for (i in 0 until 12) {
            rotate(i * 30f, c) {
                val long = i == 0
                drawLine(
                    if (long) text else strong,
                    Offset(c.x, c.y - r),
                    Offset(c.x, c.y - r + (if (long) 18.dp else 8.dp).toPx()),
                    strokeWidth = (if (long) 3.dp else 1.5.dp).toPx(),
                )
            }
        }
        if (turn == null) return@Canvas
        rotate(turn.toFloat(), c) {
            // The arrow from the centre to the qibla, and a filled marker on the ring.
            drawLine(mark, c, Offset(c.x, c.y - r * 0.78f), strokeWidth = 4.dp.toPx())
            val tip = Path().apply {
                moveTo(c.x, c.y - r * 0.98f)
                lineTo(c.x - 12.dp.toPx(), c.y - r * 0.72f)
                lineTo(c.x + 12.dp.toPx(), c.y - r * 0.72f)
                close()
            }
            drawPath(tip, mark)
        }
        drawCircle(mark, radius = 6.dp.toPx(), center = c)
    }
}
