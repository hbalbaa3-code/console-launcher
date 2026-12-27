package dev.darb.widgets.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.darb.widgets.R
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.core.DayPoint
import dev.darb.widgets.core.Explanation
import dev.darb.widgets.core.Gauge
import dev.darb.widgets.core.HourPoint
import dev.darb.widgets.core.Lang
import dev.darb.widgets.core.OutlookLine
import dev.darb.widgets.core.PrayerConfig
import dev.darb.widgets.core.Weather
import dev.darb.widgets.core.WeatherData
import dev.darb.widgets.core.WeatherExplain
import dev.darb.widgets.core.WeatherState
import dev.darb.widgets.core.WeatherText
import dev.darb.widgets.core.Words
import dev.darb.widgets.widget.WeatherJob
import dev.darb.widgets.widget.Widgets
import java.time.LocalDateTime
import java.time.format.TextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The weather widget opened up: Darb's whole weather sheet over the home screen. Every heads-up
 * for the day, each reading with what it means and what to do, the next 24 hours, the week and
 * the sun, and an update button. Tap outside the sheet, or Back, to close it.
 */
class WeatherActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.context(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as WidgetsApp
        setContent {
            AppTheme {
                WeatherSheet(app, onClose = { finish() })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = application as WidgetsApp
        val c = app.prayer.config.value
        kotlinx.coroutines.MainScope().launch {
            runCatching { app.weather.refresh(c.lat, c.lng) }
            Widgets.updateAll(this@WeatherActivity)
        }
    }
}

@Composable
private fun WeatherSheet(app: WidgetsApp, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val w = remember(ctx) { Words(ctx) }
    val cfg by app.prayer.config.collectAsState()
    val state by app.weather.state.collectAsState()
    val checkedAt by app.prayer.checkedAt.collectAsState()
    val scope = rememberCoroutineScope()
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L + 200L)
            nowMs = System.currentTimeMillis()
        }
    }
    val update: () -> Unit = {
        scope.launch {
            runCatching { WeatherJob.update(ctx) }
        }
    }
    val use24h = cfg.use24h(ctx)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(top = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding(),
        ) {
            // The sheet's handle.
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(w.s(R.string.weather), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            cfg.place ?: Widgets.placeName(w, cfg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(placeStatus(w, cfg, checkedAt, nowMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = update, enabled = !state.loading) { Text(w.s(if (state.loading) R.string.updating else R.string.update)) }
                }
                val data = state.data
                if (data == null) {
                    Text(w.s(R.string.no_reading), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 24.dp))
                    return@Column
                }
                state.error?.let { e ->
                    Text(
                        w.s(if (e == "OFFLINE") R.string.weather_failed_offline else R.string.weather_failed_server),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Reading(w, data)
                Outlook(w, data, use24h, nowMs)
                Readings(w, data, use24h, nowMs)
                Spacer(Modifier.height(16.dp))
                Label(w.s(R.string.next_24))
                TempTrace(data.hours.take(24), Modifier.fillMaxWidth().height(56.dp))
                TraceLabels(w, data.hours.take(24), use24h)
                Spacer(Modifier.height(16.dp))
                Label(w.s(R.string.week), end = if (data.days.take(6).any { it.rain >= 10 }) w.s(R.string.rain_col) else null)
                val lo = data.days.minOfOrNull { it.min } ?: 0.0
                val hi = data.days.maxOfOrNull { it.max } ?: 1.0
                data.days.take(6).forEachIndexed { i, d -> DayRow(w, d, i == 0, lo, hi) }
                data.today?.let { t ->
                    if (t.sunrise != null && t.sunset != null) {
                        val mins = Weather.minutesUntil(t.sunrise, t.sunset)
                        Text(
                            w.s(R.string.sun_line, w.time(t.sunrise, use24h), w.time(t.sunset, use24h), (mins / 60).toString(), "%02d".format(java.util.Locale.US, mins % 60)),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                val age = Weather.ageMinutes(data, nowMs)
                Text(
                    w.s(R.string.data_credit) + " · " + if (age < 1) w.s(R.string.updated_just_now) else w.s(R.string.updated_ago, w.span(age)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            }
        }
    }
}

private fun placeStatus(w: Words, cfg: PrayerConfig, checkedAt: Long, nowMs: Long): String = when {
    !cfg.autoLocate -> w.s(R.string.wx_fixed)
    !cfg.located -> w.s(R.string.wx_follows_cairo)
    checkedAt <= 0L -> w.s(R.string.wx_follows_not_checked)
    else -> {
        val min = ((nowMs - checkedAt) / 60_000L).coerceAtLeast(0L)
        if (min < 1) w.s(R.string.wx_follows_just_now) else w.s(R.string.wx_follows_checked, w.span(min))
    }
}

@Composable
private fun Reading(w: Words, d: WeatherData) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
        Image(painterResource(Widgets.skyIcon(d.sky, d.isDay)), null, Modifier.size(64.dp))
        Spacer(Modifier.width(16.dp))
        Text(w.deg(Weather.fmt(d.temp)), fontSize = 52.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(w.s(Widgets.skyText(d.sky)), style = MaterialTheme.typography.titleLarge)
            d.today?.let { Text(w.s(R.string.hilo, w.deg(Weather.fmt(it.max)), w.deg(Weather.fmt(it.min))), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun levelColor(level: Int): Color = when (level) {
    2 -> MaterialTheme.colorScheme.error
    1 -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Every heads-up for the hours ahead: Darb's TODAY / REST OF TODAY / TONIGHT & TOMORROW. */
@Composable
private fun Outlook(w: Words, d: WeatherData, use24h: Boolean, nowMs: Long) {
    val now = LocalDateTime.now()
    val o = remember(d, nowMs / 3_600_000L, use24h) { Widgets.outlook(w, d, now, use24h) }
    if (o.lines.isEmpty()) return
    Column(
        Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            w.s(when (o.title) { "TONIGHT & TOMORROW" -> R.string.tonight_tomorrow; "REST OF TODAY" -> R.string.rest_today; else -> R.string.today }),
            style = MaterialTheme.typography.titleSmall,
        )
        o.lines.forEach { l -> OutlookRow(w, l) }
    }
}

@Composable
private fun OutlookRow(w: Words, l: OutlookLine) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(levelColor(l.level)))
        Spacer(Modifier.width(10.dp))
        Text(
            Widgets.lineText(w, l),
            style = MaterialTheme.typography.bodyMedium,
            color = if (l.level == 0) MaterialTheme.colorScheme.onSurface else levelColor(l.level),
            fontWeight = if (l.level >= 2) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** The readings, two to a row. Tap one for what it means; it opens under its row. */
@Composable
private fun Readings(w: Words, d: WeatherData, use24h: Boolean, nowMs: Long) {
    val cells = buildList {
        add(Triple(Gauge.FEELS, w.s(R.string.g_feels), w.deg(Weather.fmt(d.feels))))
        add(Triple(Gauge.HUMIDITY, w.s(R.string.g_humidity), w.digits(d.humidity.toString()) + if (w.arabic) "٪" else "%"))
        add(Triple(Gauge.WIND, w.s(R.string.g_wind), w.digits(Weather.fmt(d.windKmh)) + " " + w.s(R.string.km_h) + " · " + WeatherText.say(w, Weather.compass(d.windFrom))))
        add(Triple(Gauge.UV, w.s(R.string.g_uv), uvNowPeak(w, d, use24h)))
        d.dust?.let { add(Triple(Gauge.DUST, w.s(R.string.g_dust), w.s(R.string.ug_m3, Weather.fmt(it)))) }
        d.pm10?.let { add(Triple(Gauge.PM10, w.c.getString(R.string.g_pm10), w.s(R.string.ug_m3, Weather.fmt(it)))) }
    }
    var open by remember { mutableStateOf<Gauge?>(null) }
    Column(Modifier.padding(top = 16.dp)) {
        cells.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (g, label, value) ->
                    val on = open == g
                    Column(
                        Modifier.weight(1f).heightIn(min = 72.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(onClickLabel = w.s(R.string.what_it_means)) { open = if (on) null else g }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleMedium, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            val shown = pair.firstOrNull { it.first == open }
            AnimatedVisibility(visible = shown != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                var last by remember { mutableStateOf(shown) }
                if (shown != null) last = shown
                last?.let { (g, label, value) ->
                    val clock = { t: LocalDateTime -> w.hour(t, use24h) }
                    val e = remember(d, g, nowMs / 3_600_000L, use24h) { WeatherExplain.explain(g, d, clock, LocalDateTime.now()) }
                    GaugeDetail(w, e, label, value, onClose = { open = null })
                }
            }
        }
        Text(w.s(R.string.tap_reading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun uvNowPeak(w: Words, d: WeatherData, use24h: Boolean): String {
    val peak = d.today?.uv ?: d.uv
    val ahead = d.hours.filter { it.at.toLocalDate() == d.now.toLocalDate() }.maxByOrNull { it.uv }
    return if (ahead != null && ahead.uv > d.uv && ahead.uv >= peak - 0.05) {
        w.s(R.string.uv_now_peak_at, Weather.fmt(d.uv), Weather.fmt(peak), w.hour(ahead.at, use24h))
    } else {
        w.s(R.string.uv_now_peak, Weather.fmt(d.uv), Weather.fmt(peak))
    }
}

/** Darb's explanation of one reading: its band on the scale, what it is, why now, the hours ahead, what to do. */
@Composable
private fun GaugeDetail(w: Words, e: Explanation, label: String, value: String, onClose: () -> Unit) {
    val tone = levelColor(e.severity).let { if (e.severity == 0) MaterialTheme.colorScheme.tertiary else it }
    // An explanation that opens near the bottom scrolls up into view.
    val seen = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(e.gauge) {
        delay(320)
        seen.bringIntoView()
    }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp)
            .bringIntoViewRequester(seen)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$label · $value", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    (e.bandOf?.let { WeatherText.say(w, it) + " · " } ?: "") + WeatherText.say(w, e.scale[e.band]),
                    style = MaterialTheme.typography.titleMedium, color = tone,
                    fontWeight = if (e.severity == 2) FontWeight.Bold else FontWeight.SemiBold,
                )
            }
            TextButton(onClick = onClose) { Text(w.s(R.string.close)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            e.scale.indices.forEach { i ->
                Box(
                    Modifier.weight(1f).height(if (i == e.band) 8.dp else 4.dp).clip(CircleShape)
                        .background(if (i == e.band) tone else if (i < e.band) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        if (e.scale.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(WeatherText.say(w, e.scale.first()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(WeatherText.say(w, e.scale.last()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val aheadTitle = when (e.gauge) {
            Gauge.UV -> R.string.rest_today
            Gauge.DUST, Gauge.PM10 -> R.string.next_24
            else -> R.string.next_12
        }
        listOf(R.string.what_it_is to e.means, R.string.right_now to e.now, aheadTitle to e.ahead, R.string.what_to_do to e.advice)
            .filter { it.second.isNotEmpty() }
            .forEach { (title, lines) ->
                Text(w.s(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                lines.forEach { line ->
                    Text(WeatherText.say(w, line.text, line.args), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
    }
}

@Composable
private fun Label(text: String, end: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.width(10.dp))
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        if (end != null) Text(end, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp).width(40.dp), textAlign = TextAlign.End)
    }
}

/** One bar per hour, its height the temperature within the day's range; rain hangs under the line. */
@Composable
private fun TempTrace(hours: List<HourPoint>, modifier: Modifier) {
    if (hours.isEmpty()) return
    val lo = hours.minOf { it.temp }
    val hi = hours.maxOf { it.temp }
    val tempC = MaterialTheme.colorScheme.primary
    val rainC = Color(0xFF3D8FE0)
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val n = hours.size
        val bar = (size.width / n) * 0.55f
        val step = size.width / n
        val rainBand = size.height * 0.22f
        val base = size.height - rainBand - 3.dp.toPx()
        drawRect(line, Offset(0f, base + 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        hours.forEachIndexed { i, h ->
            val f = if (hi - lo < 0.5) 0.5f else ((h.temp - lo) / (hi - lo)).toFloat()
            val hgt = base * (0.25f + 0.75f * f)
            val x = i * step + (step - bar) / 2
            drawRoundRect(if (i == 0) tempC else tempC.copy(alpha = 0.6f), Offset(x, base - hgt), Size(bar, hgt), androidx.compose.ui.geometry.CornerRadius(bar / 2))
            if (h.rain > 0) drawRect(rainC, Offset(x, base + 3.dp.toPx()), Size(bar, (rainBand * h.rain / 100f).coerceAtLeast(1f)))
        }
    }
}

@Composable
private fun TraceLabels(w: Words, hours: List<HourPoint>, use24h: Boolean) {
    if (hours.isEmpty()) return
    val picks = (hours.indices.filter { it % 6 == 0 } + hours.lastIndex).distinct()
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        picks.forEachIndexed { i, idx ->
            val h = hours[idx]
            val align = when (i) { 0 -> Alignment.Start; picks.lastIndex -> Alignment.End; else -> Alignment.CenterHorizontally }
            Column(Modifier.weight(1f), horizontalAlignment = align) {
                Text(if (idx == 0) w.s(R.string.count_now) else w.hour(h.at, use24h), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(w.deg(Weather.fmt(h.temp)), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun DayRow(w: Words, d: DayPoint, today: Boolean, lo: Double, hi: Double) {
    val name = if (today) w.s(R.string.today) else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, w.c.resources.configuration.locales[0])
    val c = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (today) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.width(64.dp), maxLines = 1)
        Image(painterResource(Widgets.skyIcon(Weather.sky(d.code), true)), null, Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(w.deg(Weather.fmt(d.min)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
        Canvas(Modifier.weight(1f).height(8.dp).padding(horizontal = 8.dp)) {
            val span = (hi - lo).takeIf { it > 0.5 } ?: 1.0
            val a = ((d.min - lo) / span).toFloat() * size.width
            val b = ((d.max - lo) / span).toFloat() * size.width
            val y = size.height / 2
            drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(c, Offset(a, y), Offset(b.coerceAtLeast(a + 2f), y), strokeWidth = 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        Text(w.deg(Weather.fmt(d.max)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(40.dp))
        Text(
            if (d.rain >= 10) w.digits(d.rain.toString()) + (if (w.arabic) "٪" else "%") else "",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(40.dp), textAlign = TextAlign.End,
        )
    }
}
