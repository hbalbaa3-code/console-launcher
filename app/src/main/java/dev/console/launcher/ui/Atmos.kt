package dev.console.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.console.launcher.data.DayPoint
import dev.console.launcher.data.Explanation
import dev.console.launcher.data.Gauge
import dev.console.launcher.data.Says
import dev.console.launcher.data.HourPoint
import dev.console.launcher.data.Sky
import dev.console.launcher.data.Weather
import dev.console.launcher.data.WeatherData
import dev.console.launcher.data.WeatherExplain
import dev.console.launcher.data.WeatherState
import dev.console.launcher.i18n.I18n
import dev.console.launcher.i18n.tr
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import dev.console.launcher.ui.theme.Space
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * ATMOS on home, built to fit: one header line, one reading line (glyph, temperature, sky,
 * high/low, humidity, wind), then as many heads-up lines as the space allows. It measures the
 * height it is given; when lines don't fit, the last one says "+N MORE · TAP". The trace,
 * the week and the details are in the sheet (tap).
 */
@Composable
fun AtmosPanel(
    state: WeatherState,
    place: String,
    onExpand: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = LocalType.current
    val now = rememberMinuteTick()
    val w = state.data
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .panel()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = tr("Open weather details"),
            ) { onExpand() },
    ) {
        val density = LocalDensity.current
        val clock = outlookClock()
        val outlook = remember(w, now / 3_600_000L, UiPrefs.clock24h, I18n.isArabic) {
            w?.let { Weather.outlook(it, LocalDateTime.now(), clock.first, clock.second) }
        }
        // How much height home left us. A tall dock (3+ rows) can leave very little, so the
        // panel has three densities instead of being cut off:
        //   FULL    header, reading, as many heads-up lines as fit;
        //   COMPACT two lines: place/age/[UPD], then glyph · temperature · sky · first heads-up;
        //   MINI    one line: glyph · temperature · sky · first heads-up (tap for the rest).
        val height = if (constraints.hasBoundedHeight) with(density) { constraints.maxHeight.toDp() } else 400.dp
        val lineH = with(density) { type.monoSmall.fontSize.toDp() * 1.4f + 3.dp }
        val fixed = 102.dp // header 48 + reading 40 + paddings 14
        val fit = ((height - fixed) / lineH).toInt()
        when {
            w == null || fit >= 1 -> Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 0.dp, bottom = 8.dp)) {
                AtmosHeader(state, place, now, onUpdate)
                if (w == null) {
                    HudText(
                        when {
                            state.loading -> tr("FIRST READING…")
                            state.error != null -> tr("NO READING · {0}", tr(state.error))
                            else -> tr("NO READING YET")
                        },
                        style = type.readoutLabel.copy(color = if (state.error != null) Palette.Alert else Palette.Dim),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    return@Column
                }
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SkyGlyph(w.sky, w.isDay, 26.dp)
                    Spacer(Modifier.width(10.dp))
                    HudText(
                        Weather.fmt(w.temp) + "°",
                        style = type.title.copy(color = Palette.Phosphor),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        HudText(
                            skyLabel(w.sky) + " · " + tr("FEELS {0}°", Weather.fmt(w.feels)),
                            style = type.readoutLabel.copy(color = Palette.Text),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val hl = w.today?.let { "↑" + Weather.fmt(it.max) + "° ↓" + Weather.fmt(it.min) + "°  " } ?: ""
                            HudText(
                                hl + tr("HUM") + " ${w.humidity}%  " + tr("WIND") + " " + Weather.fmt(w.windKmh) + " " + tr(Weather.compass(w.windFrom)),
                                style = type.readoutLabel.copy(color = Palette.Dim),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(4.dp))
                            WindArrow(w.windFrom, 8.dp)
                        }
                    }
                }
                // The heads-up: what's coming and what to do about it.
                if (outlook != null && outlook.lines.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val want = if (LocalDateTime.now().hour < 12) 3 else 2
                    val show = minOf(want, fit.coerceAtLeast(1), outlook.lines.size)
                    Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        outlook.lines.take(show).forEach { OutlookRow(it, singleLine = true) }
                        if (outlook.lines.size > show && fit > show) {
                            HudText(tr("+{0} MORE · TAP", outlook.lines.size - show), style = type.readoutLabel)
                        }
                    }
                }
            }
            height >= 74.dp -> Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 0.dp, bottom = 6.dp)) {
                AtmosHeader(state, place, now, onUpdate)
                AtmosLine(w, outlook?.lines?.firstOrNull())
            }
            else -> Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                AtmosLine(w, outlook?.lines?.firstOrNull())
            }
        }
    }
}

/**
 * The whole reading on one line, for when home is short of height:
 * glyph · 22° · FAIR · ▲ RAIN 14:00–16:00 · UMBRELLA (ellipsized). Tap the panel for the rest.
 */
@Composable
private fun AtmosLine(w: WeatherData, first: dev.console.launcher.data.OutlookLine?) {
    val type = LocalType.current
    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SkyGlyph(w.sky, w.isDay, 18.dp)
        Spacer(Modifier.width(8.dp))
        HudText(
            Weather.fmt(w.temp) + "°",
            style = type.readout.copy(color = Palette.Phosphor, fontWeight = FontWeight.Medium),
        )
        Spacer(Modifier.width(8.dp))
        HudText(skyLabel(w.sky), style = type.readoutLabel.copy(color = Palette.Text), maxLines = 1)
        if (first != null) {
            Spacer(Modifier.width(8.dp))
            val c = when (first.level) {
                2 -> Palette.Alert
                1 -> Palette.Amber
                else -> Palette.Dim
            }
            HudText(
                (if (first.level == 0) "● " else "▲ ") + tr(first.text, *first.args.toTypedArray()),
                style = type.readoutLabel.copy(color = c),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** "▸ TODAY" and the heads-up lines; [max] lines, then "+N MORE · TAP". */
@Composable
private fun OutlookBlock(o: dev.console.launcher.data.Outlook, max: Int) {
    val type = LocalType.current
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HudText("▸ " + tr(o.title), style = type.readoutLabel.copy(color = Palette.Dim, fontWeight = FontWeight.Bold))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f).height(1.dp).background(Palette.Line))
            if (o.lines.size > max) {
                Spacer(Modifier.width(8.dp))
                HudText(tr("+{0} MORE", o.lines.size - max), style = type.readoutLabel)
            }
        }
        o.lines.take(max).forEach { OutlookRow(it) }
    }
}

@Composable
private fun OutlookRow(l: dev.console.launcher.data.OutlookLine, singleLine: Boolean = false) {
    val type = LocalType.current
    val c = when (l.level) {
        2 -> Palette.Alert
        1 -> Palette.Amber
        else -> Palette.Phosphor
    }
    Row(verticalAlignment = Alignment.Top) {
        HudText(if (l.level == 0) "●" else "▲", style = type.monoSmall.copy(color = c))
        Spacer(Modifier.width(6.dp))
        HudText(
            tr(l.text, *l.args.toTypedArray()),
            style = type.monoSmall.copy(color = if (l.level == 0) Palette.Dim else Palette.Text),
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Times in heads-ups: "14:00" or "2 PM". A start time tomorrow gets "TMRW"; the end of a
 * range (second) never repeats it.
 */
@Composable
private fun outlookClock(): Pair<(LocalDateTime) -> String, (LocalDateTime) -> String> {
    val h24 = UiPrefs.clock24h
    val tmrw = tr("TMRW")
    val midnight = tr("MIDNIGHT")
    return remember(h24, tmrw, midnight) {
        val f = if (h24) DateTimeFormatter.ofPattern("HH:mm", Locale.US) else DateTimeFormatter.ofPattern("h a", dev.console.launcher.i18n.I18n.locale)
        val start: (LocalDateTime) -> String = { t ->
            (if (t.toLocalDate().isAfter(java.time.LocalDate.now())) "$tmrw " else "") + t.format(f)
        }
        // "19:00–MIDNIGHT" reads at a glance; "19:00–00:00" looks like a day long.
        val end: (LocalDateTime) -> String = { t -> if (t.hour == 0 && t.minute == 0) midnight else t.format(f) }
        start to end
    }
}

/** The whole reading, opened over home: readouts, 24 hours, the week, the sun. */
/** Under the sheet's header: "FOLLOWS YOU · CHECKED 12 MIN AGO", or that the place is fixed. */
fun atmosPlaceStatus(p: dev.console.launcher.data.WeatherPlace, nowMs: Long = System.currentTimeMillis()): String = when {
    !p.auto -> tr("FIXED PLACE · [AUTO] IN [SYS] → WEATHER TO FOLLOW YOU")
    p.checkedAt <= 0L -> tr("FOLLOWS YOU · NOT CHECKED YET")
    else -> Weather.ageLabel(((nowMs - p.checkedAt) / 60_000L).coerceAtLeast(0L)).let { (k, a) -> tr("FOLLOWS YOU · CHECKED {0}", tr(k, *a.toTypedArray())) }
}

@Composable
fun AtmosSheet(visible: Boolean, state: WeatherState, place: String, placeStatus: String, onClose: () -> Unit, onUpdate: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { -it / 14 },
        exit = fadeOut(MotionSpec.exit()) + slideOutVertically(MotionSpec.exit()) { -it / 18 },
    ) {
        val type = LocalType.current
        val now = rememberMinuteTick()
        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.Canvas.copy(alpha = 0.86f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
        ) {
            Column(
                Modifier
                    .systemBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .panel(border = Palette.Amber.copy(alpha = 0.35f))
                    // Taps inside the sheet don't close it.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HudText(tr("ATMOS"), style = type.header.copy(color = Palette.Amber))
                    Spacer(Modifier.width(8.dp))
                    HudText(place, style = type.readoutLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                // Whether this place follows the phone, and when that was last checked.
                HudText(placeStatus, style = type.readoutLabel.copy(color = Palette.Faint), maxLines = 2)
                val w = state.data
                if (w == null) {
                    HudText(tr("NO READING YET"), style = type.readoutLabel, modifier = Modifier.padding(vertical = 16.dp))
                    BracketButton(tr("UPDATE"), onClick = onUpdate, color = Palette.Amber)
                    return@Column
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkyGlyph(w.sky, w.isDay, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        HudText(
                            Weather.fmt(w.temp) + "°",
                            style = type.display.copy(color = Palette.Phosphor),
                        )
                        HudText(skyLabel(w.sky), style = type.chip.copy(color = Palette.Text))
                    }
                }
                val clock = outlookClock()
                val outlook = remember(w, now / 3_600_000L, UiPrefs.clock24h, I18n.isArabic) { Weather.outlook(w, LocalDateTime.now(), clock.first, clock.second) }
                if (outlook.lines.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    OutlookBlock(outlook, max = outlook.lines.size)
                }
                Spacer(Modifier.height(12.dp))
                // Readout grid: two columns of instrument cells. Tap one for what it means; the
                // explanation opens under that row (one at a time, tap again to close).
                val cells = buildList {
                    add(Triple(Gauge.FEELS, tr("FEELS"), Weather.fmt(w.feels) + "°"))
                    add(Triple(Gauge.HUMIDITY, tr("HUMIDITY"), "${w.humidity}%"))
                    add(Triple(Gauge.WIND, tr("WIND"), Weather.fmt(w.windKmh) + " " + tr("KM/H") + " " + tr(Weather.compass(w.windFrom))))
                    add(Triple(Gauge.UV, tr("UV"), Weather.fmt(w.uv) + " / " + Weather.fmt(w.today?.uv ?: w.uv)))
                    w.dust?.let { add(Triple(Gauge.DUST, tr("DUST"), Weather.fmt(it) + " µg/m³")) }
                    w.pm10?.let { add(Triple(Gauge.PM10, tr("PM10"), Weather.fmt(it) + " µg/m³")) }
                }
                var open by remember { mutableStateOf<Gauge?>(null) }
                cells.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { (g, k, v) ->
                            val on = open == g
                            Column(
                                Modifier
                                    .weight(1f)
                                    .panel(shape = Shapes.Tile, fill = if (on) Palette.Card else Palette.Canvas, border = if (on) Palette.LineActive else Palette.Line)
                                    .clickable(onClickLabel = tr("WHAT IT MEANS")) {
                                        open = if (on) null else g
                                        dev.console.launcher.Trail.log("atmos explain: " + if (on) "close" else g.name.lowercase())
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HudText(k, style = type.readoutLabel, modifier = Modifier.weight(1f))
                                    HudText(if (on) "▴" else "▾", style = type.readoutLabel.copy(color = if (on) Palette.Amber else Palette.Faint))
                                }
                                HudText(v, style = type.readout, maxLines = 1)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                    val shown = pair.firstOrNull { it.first == open }
                    AnimatedVisibility(
                        visible = shown != null,
                        enter = fadeIn(MotionSpec.fast()) + expandVertically(MotionSpec.enter()),
                        exit = fadeOut(MotionSpec.exit()) + shrinkVertically(MotionSpec.exit()),
                    ) {
                        // Keep the last one drawn while it folds away.
                        var last by remember { mutableStateOf(shown) }
                        if (shown != null) last = shown
                        last?.let { (g, k, v) ->
                            val e = remember(w, g, now / 3_600_000L, UiPrefs.clock24h, I18n.isArabic) { WeatherExplain.explain(g, w, clock.first, LocalDateTime.now()) }
                            GaugeDetail(e, k, v, onClose = { open = null })
                        }
                    }
                }
                HudText(tr("TAP A READING TO SEE WHAT IT MEANS"), style = type.readoutLabel.copy(color = Palette.Faint))
                Spacer(Modifier.height(8.dp))
                SheetLabel(tr("NEXT 24 HOURS"))
                TempTrace(w.hours.take(24), Modifier.fillMaxWidth().height(40.dp))
                TraceLabels(w.hours.take(24), every = 6)
                Spacer(Modifier.height(12.dp))
                SheetLabel(tr("WEEK"), end = if (w.days.take(6).any { it.rain >= 10 }) tr("RAIN") else null)
                val lo = w.days.minOfOrNull { it.min } ?: 0.0
                val hi = w.days.maxOfOrNull { it.max } ?: 1.0
                w.days.take(6).forEachIndexed { i, d -> DayRow(d, i == 0, lo, hi) }
                w.today?.let { t ->
                    if (t.sunrise != null && t.sunset != null) {
                        Spacer(Modifier.height(10.dp))
                        val fmt = clockFormat()
                        val mins = Weather.minutesUntil(t.sunrise, t.sunset)
                        HudText(
                            tr("SUNRISE {0} · SUNSET {1} · DAYLIGHT {2}H {3}M", t.sunrise.format(fmt), t.sunset.format(fmt), (mins / 60).toString(), "%02d".format(Locale.US, mins % 60)),
                            style = type.readoutLabel.copy(color = Palette.Dim),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (age, args) = Weather.ageLabel(Weather.ageMinutes(w, now))
                    HudText(
                        tr("DATA · OPEN-METEO.COM") + " · " + tr(age, *args.toTypedArray()),
                        style = type.readoutLabel,
                        modifier = Modifier.weight(1f),
                    )
                    BracketButton(if (state.loading) tr("UPDATING…") else tr("UPDATE"), onClick = onUpdate, color = Palette.Amber)
                }
                // Room so the close key never covers the last line.
                Spacer(Modifier.height(56.dp))
            }
            CloseKey(
                onClick = onClose,
                // Bottom right in both languages, as in [SYS]: placed for the right thumb.
                modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight)
                    .systemBarsPadding().absolutePadding(right = 12.dp + Space.l, bottom = Space.s),
            )
        }
    }
}

@Composable
private fun AtmosHeader(state: WeatherState, place: String, nowMs: Long, onUpdate: () -> Unit) {
    val type = LocalType.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        HudText(tr("ATMOS"), style = type.header)
        Spacer(Modifier.width(8.dp))
        HudText(place, style = type.readoutLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val w = state.data
        val age = w?.let { Weather.ageMinutes(it, nowMs) }
        val stale = age != null && age >= Weather.STALE_MINUTES
        val label = when {
            state.loading -> tr("SYNC…")
            age == null -> ""
            else -> Weather.ageLabel(age).let { (k, a) -> (if (stale) tr("STALE") + " · " else "") + tr(k, *a.toTypedArray()) }
        }
        HudText(
            label,
            style = type.readoutLabel.copy(color = when {
                state.loading -> Palette.Phosphor
                stale || state.error != null -> Palette.Amber
                else -> Palette.Faint
            }),
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        // Full 48dp touch height: a smaller target here was easy to miss and land on the panel.
        BracketButton(tr("UPDATE"), onClick = onUpdate, description = tr("Update the weather now"))
    }
}

@Composable
private fun Readout(label: String, value: String, warn: Boolean = false, arrowFrom: Int? = null) {
    val type = LocalType.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        HudText(label, style = type.readoutLabel)
        Spacer(Modifier.width(6.dp))
        HudText(value, style = type.monoSmall.copy(color = if (warn) Palette.Amber else Palette.Text))
        if (arrowFrom != null) {
            Spacer(Modifier.width(4.dp))
            WindArrow(arrowFrom, 9.dp)
        }
    }
}

/** Points where the wind is going (from + 180°), like a weathervane's tail. */
@Composable
private fun WindArrow(from: Int, size: Dp) {
    val c = Palette.Dim
    Canvas(Modifier.size(size)) {
        rotate((from + 180f) % 360f) {
            val w = this.size.width
            val p = Path().apply {
                moveTo(w / 2, 0f)
                lineTo(w * 0.85f, w * 0.75f)
                lineTo(w / 2, w * 0.58f)
                lineTo(w * 0.15f, w * 0.75f)
                close()
            }
            drawPath(p, c)
        }
    }
}

/**
 * The explanation behind one reading: where it sits on its scale, what it is, why it is what
 * it is now, the next hours, and what to do. Colours come from [Palette] (greys on INK, where
 * emphasis is weight).
 */
@Composable
private fun GaugeDetail(e: Explanation, label: String, value: String, onClose: () -> Unit) {
    val type = LocalType.current
    val body = type.listLabel.copy(fontSize = (13f * type.scale).sp, lineHeight = (19f * type.scale).sp, color = Palette.Text)
    val tone = when (e.severity) { 2 -> Palette.Alert; 1 -> Palette.Amber; else -> Palette.Phosphor }
    fun say(s: Says) = tr(s.text, *s.args.map { tr(it) }.toTypedArray())
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .panel(shape = Shapes.Tile, fill = Palette.Card, border = Palette.LineActive)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                HudText(label + " · " + value, style = type.readoutLabel.copy(color = Palette.Dim))
                HudText(
                    (e.bandOf?.let { tr(it) + " · " } ?: "") + tr(e.scale[e.band]),
                    style = type.chip.copy(color = tone, fontWeight = if (e.severity == 2) FontWeight.ExtraBold else FontWeight.Bold),
                )
            }
            BracketButton(tr("CLOSE"), onClick = onClose)
        }
        Spacer(Modifier.height(6.dp))
        // The scale: one segment per band, the reading's band lit.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            e.scale.indices.forEach { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(if (i == e.band) 6.dp else 3.dp)
                        .align(Alignment.CenterVertically)
                        .background(if (i == e.band) tone else if (i < e.band) Palette.LineStrong else Palette.Line),
                )
            }
        }
        if (e.scale.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            HudText(tr(e.scale.first()), style = type.readoutLabel, modifier = Modifier.weight(1f))
            HudText(tr(e.scale.last()), style = type.readoutLabel)
        }
        val aheadTitle = when (e.gauge) {
            Gauge.UV -> tr("REST OF TODAY")
            Gauge.DUST, Gauge.PM10 -> tr("NEXT 24 HOURS")
            else -> tr("NEXT 12 HOURS")
        }
        listOf(tr("WHAT IT IS") to e.means, tr("RIGHT NOW") to e.now, aheadTitle to e.ahead, tr("WHAT TO DO") to e.advice)
            .filter { it.second.isNotEmpty() }
            .forEach { (title, lines) ->
                Spacer(Modifier.height(10.dp))
                SheetLabel(title)
                lines.forEach { line ->
                    HudText(say(line), style = body, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
    }
}

@Composable
private fun SheetLabel(text: String, end: String? = null) {
    val type = LocalType.current
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        HudText(text, style = type.readoutLabel.copy(color = Palette.Dim))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Palette.Line))
        // Names the column under it (the week's chance of rain), so "40%" isn't a riddle.
        if (end != null) HudText(end, style = type.readoutLabel.copy(color = Palette.Amber, textAlign = androidx.compose.ui.text.style.TextAlign.End), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp).widthIn(min = 38.dp))
    }
}

/**
 * One tick per hour: height = temperature within the shown range, phosphor; an amber tick
 * hangs under the baseline for the chance of rain.
 */
@Composable
private fun TempTrace(hours: List<HourPoint>, modifier: Modifier) {
    if (hours.isEmpty()) return
    val lo = hours.minOf { it.temp }
    val hi = hours.maxOf { it.temp }
    val rainC = Palette.Amber
    // On an INK page rain and temperature cannot differ by hue, so temperature takes the lighter ink.
    val tempC = if (Palette.ink) Palette.Dim else Palette.Phosphor
    val off = Palette.Line
    Canvas(modifier.semantics { contentDescription = "temperature trace" }) {
        val n = hours.size
        val tick = 2.dp.toPx()
        val step = if (n > 1) (size.width - tick) / (n - 1) else 0f
        val rainBand = size.height * 0.22f
        val base = size.height - rainBand - 2.dp.toPx()
        drawRect(off, Offset(0f, base + 1.dp.toPx()), Size(size.width, 1f))
        hours.forEachIndexed { i, h ->
            val f = if (hi - lo < 0.5) 0.5f else ((h.temp - lo) / (hi - lo)).toFloat()
            val hgt = base * (0.25f + 0.75f * f)
            val x = i * step
            drawRect(if (i == 0) tempC else tempC.copy(alpha = 0.75f), Offset(x, base - hgt), Size(tick, hgt))
            if (h.rain > 0) {
                val r = rainBand * (h.rain / 100f)
                drawRect(rainC, Offset(x, base + 2.dp.toPx()), Size(tick, r.coerceAtLeast(1f)))
            }
        }
    }
}

@Composable
private fun TraceLabels(hours: List<HourPoint>, every: Int = 0) {
    if (hours.isEmpty()) return
    val type = LocalType.current
    val fmt = clockHourFormat()
    val picks = if (every > 0) hours.indices.filter { it % every == 0 } + hours.lastIndex else listOf(0, hours.size / 2, hours.lastIndex)
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        picks.distinct().forEachIndexed { i, idx ->
            if (i > 0) Spacer(Modifier.weight(1f))
            val h = hours[idx]
            HudText(
                if (idx == 0) tr("NOW") + " " + Weather.fmt(h.temp) + "°" else h.at.format(fmt) + " " + Weather.fmt(h.temp) + "°",
                style = type.readoutLabel,
            )
        }
    }
}

@Composable
private fun DayRow(d: DayPoint, today: Boolean, lo: Double, hi: Double) {
    val type = LocalType.current
    val name = if (today) tr("TODAY") else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, if (I18n.isArabic) Locale.forLanguageTag("ar") else Locale.US).uppercase()
    val c = Palette.Phosphor
    val track = Palette.Line
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        HudText(name, style = type.readoutLabel.copy(color = if (today) Palette.Amber else Palette.Dim), modifier = Modifier.width(52.dp))
        SkyGlyph(Weather.sky(d.code), true, 16.dp)
        Spacer(Modifier.width(10.dp))
        HudText(Weather.fmt(d.min) + "°", style = type.monoSmall, modifier = Modifier.width(34.dp))
        Canvas(Modifier.weight(1f).height(8.dp)) {
            val span = (hi - lo).takeIf { it > 0.5 } ?: 1.0
            val a = ((d.min - lo) / span).toFloat() * size.width
            val b = ((d.max - lo) / span).toFloat() * size.width
            val y = size.height / 2
            drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            drawLine(c, Offset(a, y), Offset(b.coerceAtLeast(a + 2f), y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Square)
        }
        HudText(Weather.fmt(d.max) + "°", style = type.monoSmall.copy(color = Palette.Text), modifier = Modifier.padding(start = 8.dp).width(34.dp))
        HudText(
            if (d.rain >= 10) "${d.rain}%" else "",
            style = type.readoutLabel.copy(color = Palette.Amber),
            modifier = Modifier.width(38.dp),
        )
    }
}

/** The sky word: the code itself in English ("CLEAR"), SKY_<code> in Arabic (CLEAR alone is the button). */
private fun skyLabel(s: Sky): String = if (I18n.isArabic) tr("SKY_" + s.code) else s.code

/** Monochrome weather glyphs, drawn with the same weight as the dock's icons. */
@Composable
fun SkyGlyph(sky: Sky, isDay: Boolean, size: Dp) {
    val ink = Palette.Text
    val sun = Palette.Amber
    Canvas(Modifier.size(size).semantics { contentDescription = sky.code }) {
        val s = this.size.width
        val stroke = (s / 16f).coerceAtLeast(1.5f)
        when (sky) {
            Sky.CLEAR -> if (isDay) drawSun(Offset(s / 2, s / 2), s * 0.2f, sun, stroke) else drawMoon(Offset(s / 2, s / 2), s * 0.3f, ink)
            Sky.FAIR -> {
                if (isDay) drawSun(Offset(s * 0.36f, s * 0.36f), s * 0.15f, sun, stroke) else drawMoon(Offset(s * 0.36f, s * 0.34f), s * 0.2f, ink)
                drawCloud(Offset(s * 0.58f, s * 0.64f), s * 0.62f, ink, stroke)
            }
            Sky.CLOUD -> drawCloud(Offset(s / 2, s * 0.55f), s * 0.86f, ink, stroke)
            Sky.FOG -> for (i in 0..2) drawLine(ink, Offset(s * 0.15f, s * (0.35f + i * 0.17f)), Offset(s * 0.85f, s * (0.35f + i * 0.17f)), stroke, StrokeCap.Round)
            Sky.HAZE -> {
                drawSun(Offset(s / 2, s * 0.38f), s * 0.15f, sun.copy(alpha = 0.7f), stroke)
                for (i in 0..1) drawLine(ink, Offset(s * 0.12f, s * (0.72f + i * 0.14f)), Offset(s * 0.88f, s * (0.72f + i * 0.14f)), stroke, StrokeCap.Round)
            }
            Sky.DUST -> {
                for (i in 0..2) {
                    val y = s * (0.3f + i * 0.2f)
                    val p = Path().apply {
                        moveTo(s * 0.1f, y)
                        cubicTo(s * 0.3f, y - s * 0.08f, s * 0.5f, y + s * 0.08f, s * 0.7f, y)
                    }
                    drawPath(p, ink, style = Stroke(stroke, cap = StrokeCap.Round))
                    drawCircle(sun, stroke * 0.8f, Offset(s * (0.8f + (i % 2) * 0.06f), y))
                }
            }
            Sky.DRIZZLE, Sky.RAIN, Sky.SHOWERS -> {
                drawCloud(Offset(s / 2, s * 0.4f), s * 0.8f, ink, stroke)
                val n = if (sky == Sky.DRIZZLE) 2 else 3
                for (i in 0 until n) {
                    val x = s * (0.32f + i * 0.18f)
                    if (sky == Sky.DRIZZLE) drawCircle(sun, stroke * 0.8f, Offset(x, s * 0.8f))
                    else drawLine(sun, Offset(x, s * 0.7f), Offset(x - s * 0.06f, s * 0.9f), stroke, StrokeCap.Round)
                }
            }
            Sky.SNOW -> {
                drawCloud(Offset(s / 2, s * 0.4f), s * 0.8f, ink, stroke)
                for (i in 0..2) drawCircle(ink, stroke, Offset(s * (0.3f + i * 0.2f), s * (0.78f + (i % 2) * 0.08f)))
            }
            Sky.STORM -> {
                drawCloud(Offset(s / 2, s * 0.38f), s * 0.8f, ink, stroke)
                val p = Path().apply {
                    moveTo(s * 0.55f, s * 0.58f)
                    lineTo(s * 0.42f, s * 0.78f)
                    lineTo(s * 0.54f, s * 0.78f)
                    lineTo(s * 0.44f, s * 0.97f)
                }
                drawPath(p, sun, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawSun(c: Offset, r: Float, color: Color, stroke: Float) {
    drawCircle(color, r, c, style = Stroke(stroke))
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        val x = Math.cos(a).toFloat()
        val y = Math.sin(a).toFloat()
        drawLine(color, Offset(c.x + x * r * 1.5f, c.y + y * r * 1.5f), Offset(c.x + x * r * 2.0f, c.y + y * r * 2.0f), stroke, StrokeCap.Round)
    }
}

private fun DrawScope.drawMoon(c: Offset, r: Float, color: Color) {
    val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(c.x + r * 0.45f, c.y - r * 0.3f), r * 0.85f)) }
    drawPath(Path().apply { op(full, bite, PathOperation.Difference) }, color)
}

/** An outlined cloud [w] wide, centred on [c]: three bumps and a flat base. */
private fun DrawScope.drawCloud(c: Offset, w: Float, color: Color, stroke: Float) {
    val h = w * 0.55f
    val left = c.x - w / 2
    val base = c.y + h / 2
    fun oval(cx: Float, cy: Float, r: Float) = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(cx, cy), r)) }
    var p = oval(left + w * 0.28f, base - h * 0.38f, h * 0.38f)
    p = Path().apply { op(p, oval(left + w * 0.55f, base - h * 0.56f, h * 0.5f), PathOperation.Union) }
    p = Path().apply { op(p, oval(left + w * 0.78f, base - h * 0.32f, h * 0.32f), PathOperation.Union) }
    val rect = Path().apply { addRect(androidx.compose.ui.geometry.Rect(left + w * 0.28f, base - h * 0.38f, left + w * 0.78f, base)) }
    p = Path().apply { op(p, rect, PathOperation.Union) }
    drawPath(p, color, style = Stroke(stroke))
}

/**
 * Recomposes once a minute (for "12 MIN AGO"), not every second, and only while home is on
 * screen: the ticker stops with the activity.
 */
@Composable
private fun rememberMinuteTick(): Long = rememberTicker(60_000L).value

@Composable
private fun clockFormat(): DateTimeFormatter =
    if (UiPrefs.clock24h) DateTimeFormatter.ofPattern("HH:mm", Locale.US) else DateTimeFormatter.ofPattern("h:mm a", dev.console.launcher.i18n.I18n.locale)

@Composable
private fun clockHourFormat(): DateTimeFormatter =
    if (UiPrefs.clock24h) DateTimeFormatter.ofPattern("HH:00", Locale.US) else DateTimeFormatter.ofPattern("h a", dev.console.launcher.i18n.I18n.locale)
