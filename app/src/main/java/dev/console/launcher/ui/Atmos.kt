package dev.console.launcher.ui

import dev.console.launcher.R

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
 * ATMOS on home, built to fit what it is given, measured rather than guessed: the header and
 * the reading (sky, feels, high/low, humidity, wind, UV, wrapping rather than cut), then
 * every heads-up line that fits, then, when there is still room, a 12-hour strip. When the
 * reading itself doesn't fit it folds to two lines, then one. Nothing ends in "…": a line
 * that doesn't fit is left out and "+N MORE · TAP" says so. When the strip is in (or can't
 * fit) and room is still left, the other heads-ups fill it, one line at a time. [onFit]
 * reports what it would take next and what the extra heads-ups use ([AtmosFit]), so home
 * knows which spare height it can give to other panels.
 */
/**
 * How ATMOS fit (px): [want] is what its next main piece needs (a home line or the 12-hour
 * strip), 0 when all of them show; [flex] is what its extra heads-ups take; [next] is what the
 * next extra heads-up would take, 0 when none is left.
 */
@androidx.compose.runtime.Immutable
data class AtmosFit(val want: Int = 0, val flex: Int = 0, val next: Int = 0)

@Composable
fun AtmosPanel(
    state: WeatherState,
    place: String,
    onExpand: () -> Unit,
    onUpdate: () -> Unit,
    modifier: Modifier = Modifier,
    onFit: (AtmosFit) -> Unit = {},
) {
    val now = rememberMinuteTick()
    val w = state.data
    val clock = outlookClock()
    val outlook = remember(w, now / 3_600_000L, UiPrefs.clock24h, I18n.isArabic) {
        w?.let { Weather.outlook(it, LocalDateTime.now(), clock.first, clock.second) }
    }
    val lines = outlook?.lines.orEmpty()
    val strip = remember(w, now / 3_600_000L) { w?.let { stripHours(it, LocalDateTime.now()) }.orEmpty() }
    val fitNow = androidx.compose.runtime.rememberUpdatedState(onFit)
    Box(
        modifier
            .fillMaxWidth()
            .panel()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = tr(R.string.open_weather_details),
            ) { onExpand() },
    ) {
        androidx.compose.ui.layout.SubcomposeLayout(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, bottom = 8.dp)) { c ->
            val loose = c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity, minWidth = 0)
            val maxH = if (c.hasBoundedHeight) c.maxHeight else Int.MAX_VALUE
            fun one(key: String, content: @Composable () -> Unit) =
                subcompose(key, content).map { it.measure(loose) }
            val placed = ArrayList<androidx.compose.ui.layout.Placeable>()
            var used = 0
            fun take(ps: List<androidx.compose.ui.layout.Placeable>) { placed += ps; used += ps.sumOf { it.height } }
            // What the next thing that didn't fit would take (px); 0: everything is shown.
            var want = 0
            // Of the height used, what the extra heads-ups take: room they give up for other panels.
            var flex = 0
            // The next extra heads-up that didn't fit (px), 0 when none is left.
            var next = 0
            val full = one("full") {
                Column {
                    AtmosHeader(state, place, now, onUpdate)
                    if (w == null) AtmosEmpty(state) else AtmosReading(w)
                }
            }
            // The advice line(s) for home: one line (every red one if there are several), with
            // the count of the rest; all of them are in the weather sheet.
            val (homeLines, others) = if (w != null) Weather.homeLines(lines) else (emptyList<dev.console.launcher.data.OutlookLine>() to 0)
            val rows = homeLines.mapIndexed { i, l ->
                one("line$i") {
                    Box(Modifier.padding(top = if (i == 0) 6.dp else 3.dp, end = 8.dp)) {
                        OutlookRow(l, more = if (i == homeLines.lastIndex) others else 0)
                    }
                }
            }
            val fullH = full.sumOf { it.height }
            val rowsH = rows.sumOf { r -> r.sumOf { it.height } }
            // A heads-up (amber or red) is worth more than the humidity and wind: when it doesn't
            // fit under the full reading, home shows the one-line reading with the heads-up instead.
            val mustShow = homeLines.any { it.level >= 1 }
            if (w == null || (fullH <= maxH && (!mustShow || fullH + rowsH <= maxH))) {
                take(full)
                if (w != null) {
                    var shown = 0
                    while (shown < rows.size && used + rows[shown].sumOf { it.height } <= maxH) {
                        take(rows[shown]); shown++
                    }
                    if (shown < rows.size) {
                        want = rows[shown].sumOf { it.height }
                        val more = one("more${rows.size - shown + others}") {
                            HudText(tr(R.string.s_0_more_tap, rows.size - shown + others), style = LocalType.current.readoutLabel, modifier = Modifier.padding(top = 3.dp))
                        }
                        if (used + more.sumOf { it.height } <= maxH) take(more)
                    } else {
                        // Every home line shows. Next the 12-hour strip, then, in what would
                        // otherwise be blank, the other heads-ups one by one under the home
                        // line(s), the count moving to the last one shown.
                        val s = if (strip.isNotEmpty()) one("strip") { HourStrip(strip, Modifier.padding(top = 8.dp, end = 8.dp)) } else emptyList()
                        val sH = s.sumOf { it.height }
                        val stripFits = s.isNotEmpty() && used + sH <= maxH
                        if (s.isNotEmpty() && !stripFits) want = sH
                        val extra = lines.filterNot { l -> homeLines.any { it === l } }
                        val base = used + (if (stripFits) sH else 0)
                        var best: List<androidx.compose.ui.layout.Placeable>? = null
                        var bestH = 0
                        for (x in 1..extra.size) {
                            val left = extra.size - x
                            // The home lines again, without the count when lines follow them.
                            val head = one("head$x") {
                                Box(Modifier.padding(top = 6.dp, end = 8.dp)) {
                                    androidx.compose.foundation.layout.Column {
                                        homeLines.forEachIndexed { i, l ->
                                            Box(Modifier.padding(top = if (i == 0) 0.dp else 3.dp)) { OutlookRow(l) }
                                        }
                                        extra.take(x).forEachIndexed { i, l ->
                                            Box(Modifier.padding(top = 3.dp)) { OutlookRow(l, more = if (i == x - 1) left else 0) }
                                        }
                                    }
                                }
                            }
                            val h = head.sumOf { it.height }
                            if (base - rowsH + h > maxH) { next = h - bestH.coerceAtLeast(rowsH); break }
                            best = head; bestH = h
                        }
                        if (best != null) {
                            // Swap the home lines (with their count) for the longer list.
                            repeat(rows.sumOf { it.size }) { placed.removeAt(placed.lastIndex) }
                            used -= rowsH
                            take(best)
                            flex = bestH - rowsH
                        }
                        if (stripFits) take(s)
                    }
                }
            } else {
                want = fullH + (if (mustShow) rowsH else 0)
                val compact = one("compact") { Column { AtmosHeader(state, place, now, onUpdate); AtmosLine(w, lines.firstOrNull(), (lines.size - 1).coerceAtLeast(0)) } }
                if (compact.sumOf { it.height } <= maxH) take(compact)
                else take(one("mini") { Box(Modifier.padding(top = 6.dp)) { AtmosLine(w, lines.firstOrNull(), (lines.size - 1).coerceAtLeast(0)) } })
                want = (want - used).coerceAtLeast(1)
            }
            val result = AtmosFit(want, flex, next)
            val h = used.coerceAtMost(maxH).coerceAtLeast(c.minHeight)
            layout(c.maxWidth, h) {
                var y = 0
                placed.forEach { it.placeRelative(0, y); y += it.height }
                fitNow.value(result)
            }
        }
    }
}

/** Before the first reading: why there is none yet. */
@Composable
private fun AtmosEmpty(state: WeatherState) {
    val type = LocalType.current
    HudText(
        when {
            state.loading -> tr(R.string.first_reading)
            state.error != null -> tr(R.string.no_reading_0, tr(state.error))
            else -> tr(R.string.no_reading_yet)
        },
        style = type.readoutLabel.copy(color = if (state.error != null) Palette.Alert else Palette.Dim),
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

/**
 * The reading: glyph, temperature, then sky and feels, and high/low, humidity, wind and UV.
 * Each pair ("HUM 64%") is held together with no-break spaces, so the lines wrap between
 * readings, never inside one.
 */
@Composable
private fun AtmosReading(w: WeatherData) {
    val type = LocalType.current
    val nb = "\u00A0"
    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SkyGlyph(w.sky, w.isDay, 26.dp)
        Spacer(Modifier.width(10.dp))
        HudText(Weather.fmt(w.temp) + "°", style = type.title.copy(color = Palette.Phosphor), softWrap = false, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            HudText(
                skyLabel(w.sky) + " · " + tr(R.string.feels_0, Weather.fmt(w.feels)).replace(" ", nb),
                style = type.readoutLabel.copy(color = Palette.Text),
            )
            Spacer(Modifier.height(2.dp))
            val parts = buildList {
                w.today?.let { add("↑" + Weather.fmt(it.max) + "°" + nb + "↓" + Weather.fmt(it.min) + "°") }
                add(tr(R.string.hum) + nb + "${w.humidity}%")
                add(tr(R.string.wind) + nb + Weather.fmt(w.windKmh) + nb + tr(Weather.compass(w.windFrom)))
                add(tr(R.string.uv) + nb + Weather.fmt(w.uv))
            }
            HudText(parts.joinToString("  "), style = type.readoutLabel.copy(color = Palette.Dim))
        }
    }
}

/** The next 12 hours in steps of three: time over glyph over temperature. */
internal fun stripHours(w: WeatherData, now: LocalDateTime): List<HourPoint> {
    val ahead = w.hours.filter { it.at.isAfter(now) }
    return listOf(2, 5, 8, 11).mapNotNull { ahead.getOrNull(it) }
}

@Composable
private fun HourStrip(hours: List<HourPoint>, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val fmt = clockHourFormat()
    Row(modifier.fillMaxWidth()) {
        hours.forEach { h ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                HudText(h.at.format(fmt), style = type.readoutLabel.copy(color = Palette.Dim), softWrap = false, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                SkyGlyph(Weather.sky(h.code, h.dust, h.pm10), h.at.hour in 6..18, 16.dp)
                Spacer(Modifier.height(2.dp))
                HudText(Weather.fmt(h.temp) + "°", style = type.readoutLabel.copy(color = Palette.Text), softWrap = false, maxLines = 1)
            }
        }
    }
}

/** "SIDI BESHR, ALEXANDRIA", then "SIDI BESHR": the first part names the place well enough. */
internal fun placeOptions(place: String): List<String> {
    val first = place.split(",", " · ").first().trim()
    return if (first.isNotEmpty() && first != place) listOf(place, first) else listOf(place)
}

/**
 * The whole reading on one line, for when home is short of height:
 * glyph · 22° · FAIR · ▲ RAIN 14:00–16:00 · UMBRELLA (ellipsized). Tap the panel for the rest.
 */
@Composable
private fun AtmosLine(w: WeatherData, first: dev.console.launcher.data.OutlookLine?, more: Int = 0) {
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
            FitText(
                listOf((if (first.level == 0) "● " else "▲ ") + tr(first.text, *first.args.toTypedArray()) + (if (more > 0) "  " + tr(R.string.plus_0, more) else "")),
                style = type.readoutLabel.copy(color = c),
                maxLines = 3,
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
                HudText(tr(R.string.s_0_more, o.lines.size - max), style = type.readoutLabel)
            }
        }
        o.lines.take(max).forEach { OutlookRow(it) }
    }
}

@Composable
private fun OutlookRow(l: dev.console.launcher.data.OutlookLine, singleLine: Boolean = false, more: Int = 0) {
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
            modifier = if (more > 0) Modifier.weight(1f, fill = false) else Modifier,
        )
        if (more > 0) {
            Spacer(Modifier.width(6.dp))
            // The other lines, waiting in the weather sheet.
            HudText(tr(R.string.plus_0, more), style = type.monoSmall.copy(color = Palette.Faint), maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Times in heads-ups: "14:00" or "2 PM". A start time tomorrow gets "TMRW"; the end of a
 * range (second) never repeats it.
 */
@Composable
private fun outlookClock(): Pair<(LocalDateTime) -> String, (LocalDateTime) -> String> {
    val h24 = UiPrefs.clock24h
    val tmrw = tr(R.string.tmrw)
    val midnight = tr(R.string.midnight)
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

/** Under the sheet's header: "FOLLOWS YOU · CHECKED 12 MIN AGO", or that the place is fixed. */
fun atmosPlaceStatus(p: dev.console.launcher.data.WeatherPlace, nowMs: Long = System.currentTimeMillis()): String = when {
    !p.auto -> tr(R.string.fixed_place_auto_in_sys_weather_to_follow_yo)
    !p.located -> tr(R.string.follows_you_cairo_until_the_first_location_c)
    p.checkedAt <= 0L -> tr(R.string.follows_you_not_checked_yet)
    else -> Weather.ageLabel(((nowMs - p.checkedAt) / 60_000L).coerceAtLeast(0L)).let { (k, a) -> tr(R.string.follows_you_checked_0, tr(k, *a.toTypedArray())) }
}

/** UV now and today's peak, with the hour of the peak when the hours show it. */
internal fun uvNowPeak(w: WeatherData, hourFmt: DateTimeFormatter): String {
    val peak = w.today?.uv ?: w.uv
    // The peak's hour, when it is still ahead today; a peak already passed gets no hour.
    val ahead = w.hours.filter { it.at.toLocalDate() == w.now.toLocalDate() }.maxByOrNull { it.uv }
    return if (ahead != null && ahead.uv > w.uv && ahead.uv >= peak - 0.05) {
        tr(R.string.now_0_peak_1_at_2, Weather.fmt(w.uv), Weather.fmt(peak), ahead.at.format(hourFmt))
    } else {
        tr(R.string.now_0_peak_1, Weather.fmt(w.uv), Weather.fmt(peak))
    }
}

/** The whole reading, opened over home: readouts, 24 hours, the week, the sun. */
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
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            ) {
            Box(Modifier.weight(1f, fill = false)) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HudText(tr(R.string.atmos), style = type.header.copy(color = Palette.Amber))
                    Spacer(Modifier.width(8.dp))
                    FitText(placeOptions(place), type.readoutLabel, Modifier.weight(1f), maxLines = 2, minScale = 0.92f)
                }
                // Whether this place follows the phone, and when that was last checked.
                HudText(placeStatus, style = type.readoutLabel.copy(color = Palette.Faint), maxLines = 2)
                val w = state.data
                if (w == null) {
                    HudText(tr(R.string.no_reading_yet), style = type.readoutLabel, modifier = Modifier.padding(vertical = 16.dp))
                    BracketButton(tr(R.string.update), onClick = onUpdate, color = Palette.Amber)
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
                val hourFmt = clockHourFormat()
                val cells = buildList {
                    add(Triple(Gauge.FEELS, tr(R.string.feels), Weather.fmt(w.feels) + "°"))
                    add(Triple(Gauge.HUMIDITY, tr(R.string.humidity), "${w.humidity}%"))
                    add(Triple(Gauge.WIND, tr(R.string.wind), Weather.fmt(w.windKmh) + " " + tr(R.string.km_h) + " " + tr(Weather.compass(w.windFrom))))
                    add(Triple(Gauge.UV, tr(R.string.uv), uvNowPeak(w, hourFmt)))
                    // The number and its unit stay together on one line, in that order.
                    w.dust?.let { add(Triple(Gauge.DUST, tr(R.string.dust), tr(R.string.s_0_g_m, Weather.fmt(it)))) }
                    w.pm10?.let { add(Triple(Gauge.PM10, tr(R.string.pm10), tr(R.string.s_0_g_m, Weather.fmt(it)))) }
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
                                    .clickable(onClickLabel = tr(R.string.what_it_means)) {
                                        open = if (on) null else g
                                        dev.console.launcher.Trail.log("atmos explain: " + if (on) "close" else g.name.lowercase())
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HudText(k, style = type.readoutLabel, modifier = Modifier.weight(1f))
                                    HudText(if (on) "▴" else "▾", style = type.readoutLabel.copy(color = if (on) Palette.Amber else Palette.Faint))
                                }
                                FitText(listOf(v), type.readout, maxLines = 2, minScale = 0.8f)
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
                HudText(tr(R.string.tap_a_reading_to_see_what_it_means), style = type.readoutLabel.copy(color = Palette.Faint))
                Spacer(Modifier.height(8.dp))
                SheetLabel(tr(R.string.next_24_hours))
                TempTrace(w.hours.take(24), Modifier.fillMaxWidth().height(40.dp))
                TraceLabels(w.hours.take(24), every = 6)
                Spacer(Modifier.height(12.dp))
                SheetLabel(tr(R.string.week), end = if (w.days.take(6).any { it.rain >= 10 }) tr(R.string.rain) else null)
                val lo = w.days.minOfOrNull { it.min } ?: 0.0
                val hi = w.days.maxOfOrNull { it.max } ?: 1.0
                w.days.take(6).forEachIndexed { i, d -> DayRow(d, i == 0, lo, hi) }
                w.today?.let { t ->
                    if (t.sunrise != null && t.sunset != null) {
                        Spacer(Modifier.height(10.dp))
                        val fmt = clockFormat()
                        val mins = Weather.minutesUntil(t.sunrise, t.sunset)
                        HudText(
                            tr(R.string.sunrise_0_sunset_1_daylight_2_h_3_m, t.sunrise.format(fmt), t.sunset.format(fmt), (mins / 60).toString(), "%02d".format(Locale.US, mins % 60)),
                            style = type.readoutLabel.copy(color = Palette.Dim),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (age, args) = Weather.ageLabel(Weather.ageMinutes(w, now))
                    HudText(
                        tr(R.string.data_open_meteo_com) + " · " + tr(age, *args.toTypedArray()),
                        style = type.readoutLabel,
                        modifier = Modifier.weight(1f),
                    )
                    BracketButton(if (state.loading) tr(R.string.updating) else tr(R.string.update), onClick = onUpdate, color = Palette.Amber)
                }
                Spacer(Modifier.height(14.dp))
            }
            EdgeFade(top = false, modifier = Modifier.align(Alignment.BottomCenter), height = 18.dp)
            }
            // The close key has its own band under the list, so it never sits on a reading.
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                CloseKey(
                    onClick = onClose,
                    // Bottom right in both languages, as in [SYS]: placed for the right thumb.
                    modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight),
                )
            }
            }
        }
    }
}

@Composable
private fun AtmosHeader(state: WeatherState, place: String, nowMs: Long, onUpdate: () -> Unit) {
    val type = LocalType.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        HudText(tr(R.string.atmos), style = type.header)
        Spacer(Modifier.width(8.dp))
        // The place never ends in "…": the long name, then just its first part, then wrapped.
        FitText(placeOptions(place), style = type.readoutLabel, modifier = Modifier.weight(1f), maxLines = 2, minScale = 0.92f)
        val w = state.data
        val age = w?.let { Weather.ageMinutes(it, nowMs) }
        val stale = age != null && age >= Weather.STALE_MINUTES
        val label = when {
            state.loading -> tr(R.string.sync)
            age == null -> ""
            else -> Weather.ageLabel(age).let { (k, a) -> (if (stale) tr(R.string.stale) + " · " else "") + tr(k, *a.toTypedArray()) }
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
        BracketButton(tr(R.string.update), onClick = onUpdate, description = tr(R.string.update_the_weather_now))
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
    val body = type.prose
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
            BracketButton(tr(R.string.close), onClick = onClose)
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
            Gauge.UV -> tr(R.string.rest_of_today)
            Gauge.DUST, Gauge.PM10 -> tr(R.string.next_24_hours)
            else -> tr(R.string.next_12_hours)
        }
        listOf(tr(R.string.what_it_is) to e.means, tr(R.string.right_now) to e.now, aheadTitle to e.ahead, tr(R.string.what_to_do) to e.advice)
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
    // Each label has its own equal slot, time over temperature, so none runs into the next.
    val shown = picks.distinct()
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        shown.forEachIndexed { i, idx ->
            val h = hours[idx]
            val align = when (i) {
                0 -> Alignment.Start
                shown.lastIndex -> Alignment.End
                else -> Alignment.CenterHorizontally
            }
            Column(Modifier.weight(1f), horizontalAlignment = align) {
                HudText(if (idx == 0) tr(R.string.now) else h.at.format(fmt), style = type.readoutLabel.copy(color = Palette.Dim), maxLines = 1, softWrap = false)
                HudText(Weather.fmt(h.temp) + "°", style = type.readoutLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DayRow(d: DayPoint, today: Boolean, lo: Double, hi: Double) {
    val type = LocalType.current
    val name = if (today) tr(R.string.today) else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, if (I18n.isArabic) Locale.forLanguageTag("ar") else Locale.US).uppercase()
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

/** The sky word ("CLEAR"), kept apart from the CLEAR button, which Arabic words differently. */
private fun skyLabel(s: Sky): String = tr(
    when (s) {
        Sky.CLEAR -> R.string.sky_clear
        Sky.FAIR -> R.string.sky_fair
        Sky.CLOUD -> R.string.sky_cloud
        Sky.FOG -> R.string.sky_fog
        Sky.HAZE -> R.string.sky_haze
        Sky.DUST -> R.string.sky_dust
        Sky.DRIZZLE -> R.string.sky_drizzle
        Sky.RAIN -> R.string.sky_rain
        Sky.SHOWERS -> R.string.sky_showers
        Sky.SNOW -> R.string.sky_snow
        Sky.STORM -> R.string.sky_storm
    },
)

/** Monochrome weather glyphs, drawn with the same weight as the dock's icons. */
@Composable
fun SkyGlyph(sky: Sky, isDay: Boolean, size: Dp) {
    val ink = Palette.Text
    // The sun takes the accent only when icons are in colour; with plain icons it is plain too.
    val sun = if (IconLook.mode == "color") Palette.Amber else ink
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
