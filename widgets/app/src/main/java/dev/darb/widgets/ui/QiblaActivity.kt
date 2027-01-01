package dev.darb.widgets.ui

import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.darb.widgets.R
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.core.Lang
import dev.darb.widgets.core.Qibla
import dev.darb.widgets.core.Words
import dev.darb.widgets.widget.Widgets
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Darb's qibla compass, as it is: a ring with the phone's own direction at the top, the qibla
 * marked around it and north where north lies; how far to turn, a buzz on facing it, and the
 * calibration hint. The direction comes from the place set for prayer times (no permission);
 * the compass runs only while this screen is open. Opened from the prayer widget's qibla and
 * from the app.
 */
class QiblaActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.context(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as WidgetsApp
        setContent { AppTheme { QiblaScreen(app, onClose = { finish() }) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QiblaScreen(app: WidgetsApp, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val w = remember(ctx) { Words(ctx) }
    val cfg by app.prayer.config.collectAsState()
    val qibla = remember(cfg.lat, cfg.lng) { Qibla.bearing(cfg.lat, cfg.lng) }
    val km = remember(cfg.lat, cfg.lng) { Qibla.roundedKm(Qibla.distanceKm(cfg.lat, cfg.lng)) }
    val degrees = qibla.roundToInt().toString()
    val h = rememberHeading(cfg.lat, cfg.lng)
    val facing = h.degrees?.let { Qibla.facing(it, qibla) } == true
    // One short buzz each time the phone comes round to the qibla.
    LaunchedEffect(facing) { if (facing) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
    val surfaces = LocalSurfaces.current
    Scaffold(
        containerColor = surfaces.page,
        topBar = {
            TopAppBar(
                title = { Text(w.s(R.string.qibla_compass)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = w.s(R.string.close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = surfaces.page),
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(w.s(R.string.qibla_from_north, degrees, km.toString()), style = MaterialTheme.typography.titleMedium)
            Text(
                cfg.place ?: Widgets.placeName(w, cfg),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!cfg.located) {
                Text(w.s(R.string.qibla_cairo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
            }
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (h.noSensor) {
                    Text(w.s(R.string.qibla_no_compass, degrees), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                } else {
                    val turn = h.degrees?.let { Qibla.turn(it, qibla) }
                    Dial(
                        w = w, turn = turn, facing = facing, heading = h.degrees,
                        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f).semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = when {
                                turn == null -> w.s(R.string.qibla_waiting)
                                facing -> w.s(R.string.qibla_facing)
                                turn < 0 -> w.s(R.string.qibla_turn_left_desc, (-turn).roundToInt().toString())
                                else -> w.s(R.string.qibla_turn_right_desc, turn.roundToInt().toString())
                            }
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        when {
                            turn == null -> w.s(R.string.qibla_waiting)
                            facing -> w.s(R.string.qibla_facing)
                            turn < 0 -> w.s(R.string.qibla_turn_left, (-turn).roundToInt().toString())
                            else -> w.s(R.string.qibla_turn_right, turn.roundToInt().toString())
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (facing) facingColor() else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (!h.noSensor) {
                Text(
                    w.s(if (h.unsure) R.string.qibla_unsure else R.string.qibla_hold_flat),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (h.unsure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }
    }
}

/** Darb's "facing" green, kept readable in light and dark. */
@Composable
private fun facingColor(): Color = if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFF7BD88F) else Color(0xFF1E7B3A)

/** Darb's dial: the phone's direction fixed at the top, the qibla arrow, north on the ring. */
@Composable
private fun Dial(w: Words, turn: Double?, facing: Boolean, heading: Double?, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val strong = MaterialTheme.colorScheme.outline
    val mark = if (facing) facingColor() else MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val northStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val northLetter = w.s(R.string.qibla_north)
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
                    Offset(c.x, c.y - r + if (long) 18.dp.toPx() else 8.dp.toPx()),
                    strokeWidth = if (long) 3.dp.toPx() else 1.5.dp.toPx(),
                )
            }
        }
        if (heading != null) {
            // North, just inside the ring, kept upright so it reads at any angle.
            val a = Math.toRadians(-heading)
            val at = r - 18.dp.toPx() - 6.dp.toPx()
            val layout = measurer.measure(northLetter, northStyle)
            val x = c.x + (at - layout.size.height / 2f) * sin(a).toFloat()
            val y = c.y - (at - layout.size.height / 2f) * cos(a).toFloat()
            drawText(layout, topLeft = Offset(x - layout.size.width / 2f, y - layout.size.height / 2f))
        }
        if (turn == null) return@Canvas
        rotate(turn.toFloat(), c) {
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
