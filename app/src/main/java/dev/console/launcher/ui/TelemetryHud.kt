package dev.console.launcher.ui

import androidx.compose.ui.platform.testTag

import dev.console.launcher.R

import dev.console.launcher.data.AlertMode
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Canvas
import dev.console.launcher.ui.theme.glow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import dev.console.launcher.i18n.Words
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.console.launcher.data.BatteryReading
import dev.console.launcher.data.StorageReading
import dev.console.launcher.data.NetKind
import dev.console.launcher.data.NetReading
import dev.console.launcher.data.Prayer
import dev.console.launcher.data.Hijri
import dev.console.launcher.data.PrayerCalc
import dev.console.launcher.data.PrayerConfig
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale
import kotlinx.coroutines.delay
import dev.console.launcher.i18n.Script
import dev.console.launcher.i18n.tr
import dev.console.launcher.i18n.trAs

/**
 * Emits wall-clock millis aligned to [periodMs] boundaries, only while the screen is at
 * least STARTED — no wakeups while an app is in front.
 */
@Composable
fun rememberTicker(periodMs: Long): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle, periodMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                value = now
                delay(periodMs - now % periodMs)
            }
        }
    }
}

private val HourMin = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val HourMin12 = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val AmPm = DateTimeFormatter.ofPattern("a", Locale.US)
private val Sec = DateTimeFormatter.ofPattern("ss", Locale.US)
private val DateFmt = DateTimeFormatter.ofPattern("EEE dd MMM yyyy", Locale.US)
private val DateFmtAr = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.forLanguageTag("ar"))

/** Day and month names follow WEEKDAY & DATE ([Script]); digits are converted by the caller. */
internal fun dateFormat(long: Boolean = false): DateTimeFormatter = when {
    Script.dateArabic -> DateFmtAr
    long -> DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy", Locale.US)
    else -> DateFmt
}

@Composable
fun TelemetryHud(
    battery: BatteryReading?,
    storage: StorageReading?,
    network: NetReading?,
    prayer: PrayerConfig,
    modifier: Modifier = Modifier,
    /** [dev.console.launcher.data.HomeSection] keys not to show. */
    hidden: Set<String> = emptySet(),
    /**
     * Battery, free space and network only when they need you, and no CONSOLE · LIVE line (the
     * phone's own status bar already says it is online). The next alarm still shows.
     */
    quiet: Boolean = false,
    /** How much room home gave the HUD ([HomeFit]): FULL, COMPACT (no status line), MINI. */
    size: HomeFit.Hud = HomeFit.Hud.FULL,
    /** Asks for the phone's location in place (the not-located banner's [SET]). */
    onSetLocation: (() -> Unit)? = null,
) {
    // BIG is FULL a size up: home had room to spare after the weather.
    val big = size == HomeFit.Hud.BIG
    val full = size == HomeFit.Hud.FULL || big
    val mini = size == HomeFit.Hud.MINI
    val gap = if (full) 12.dp else if (mini) 4.dp else 8.dp
    val type = LocalType.current
    val countUp = rememberEntryProgressReader()
    var peek by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // When the open prayer details are taller than the room home has (a short screen with big
    // text), the panel scrolls, and opening them brings the details into view. It scrolls only
    // then, so on a phone where everything fits, home's swipes stay exactly as they were.
    val scroll = androidx.compose.foundation.rememberScrollState()
    val overflow = scroll.maxValue > 0
    androidx.compose.runtime.LaunchedEffect(peek, overflow) {
        if (peek && overflow) scroll.animateScrollTo(scroll.maxValue)
    }
    Column(
        modifier
            .fillMaxWidth()
            .instrumentPanel()
            .lightSweep()
            .verticalScroll(scroll, enabled = overflow)
            .padding(horizontal = 14.dp, vertical = if (mini) 8.dp else 12.dp),
    ) {
        if ("status" !in hidden && full && quiet) {
            val alarm = rememberNextAlarm()
            if (alarm != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    NextAlarmCell(alarm)
                }
                Spacer(Modifier.height(8.dp))
            }
        } else if ("status" !in hidden && full) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HudText(tr(R.string.console), style = type.header)
                Spacer(Modifier.width(8.dp))
                StatusLamp(on = network?.validated == true)
                Spacer(Modifier.width(6.dp))
                HudText(if (network?.validated == true) tr(R.string.live) else tr(R.string.offline), style = type.readoutLabel)
                Spacer(Modifier.weight(1f))
                rememberNextAlarm()?.let { NextAlarmCell(it) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().tapCell(bordered = false, label = tr(R.string.open_alarms)) { SystemShortcuts.alarms(ctx) }) {
            Clock(
                hijri = if (prayer.showHijri) prayer.hijriAdjust else null,
                showCalendar = "calendar" !in hidden,
                scale = if (big) 1.2f else if (full) 1f else if (mini) 0.62f else 0.82f,
            )
        }
        if (prayer.enabled) {
            Spacer(Modifier.height(gap))
            Rule()
            Spacer(Modifier.height(gap))
            Column(
                Modifier
                    .testTag("prayer-card")
                    .tapCell(bordered = false, active = peek, label = if (peek) tr(R.string.hide_sunrise_and_night_details) else tr(R.string.show_sunrise_and_night_details)) { peek = !peek },
            ) { PrayerStrip(prayer, peek = peek, gauge = !mini, hero = !mini, big = big, onSetLocation = onSetLocation) }
        }
        val cells = listOf("power", "storage", "network").filter { it !in hidden }
            .let { if (quiet) it.filter { c -> statusNeedsYou(c, battery, storage, network) } else it }
        if (cells.isNotEmpty()) {
            Spacer(Modifier.height(if (mini) 2.dp else gap / 2))
            Rule()
            SystemStrip(battery, storage, network, cells, countUp)
        }
    }
}

/** A hairline across the panel. */
@Composable
internal fun Rule() {
    Box(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(Palette.Line) })
}

/**
 * The phone's next alarm ("ALARM 07:30"), read from Android, so an alarm set from the
 * console bar shows on home. Nothing when no alarm is set. Tap opens the Clock app.
 */
/**
 * The phone's next alarm when it is within a day, read from Android once a minute, so an alarm
 * set from the console bar shows on home. Null when none is set (or it is further away).
 */
@Composable
private fun rememberNextAlarm(): LocalDateTime? {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val millis by rememberTicker(60_000)
    return remember(millis) {
        val at = runCatching { ctx.getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime }.getOrNull()
        // More than a day away isn't "the next alarm" anyone is waiting on tonight.
        if (at == null || at - millis > 24L * 3600_000L) null
        else LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
    }
}

/** "ALARM 07:30". Tap opens the Clock app. */
@Composable
private fun NextAlarmCell(time: LocalDateTime) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val type = LocalType.current
    val text = if (UiPrefs.clock24h) time.format(HourMin) else time.format(HourMin12) + " " + tr(time.format(AmPm).uppercase(Locale.US))
    Row(
        Modifier.heightIn(min = 48.dp).tapCell(bordered = false, label = tr(R.string.open_alarms)) { SystemShortcuts.alarms(ctx) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudText(tr(R.string.alarm), style = type.readoutLabel)
        Spacer(Modifier.width(6.dp))
        HudText(text, style = type.readoutLabel.copy(color = Palette.Text))
    }
}

/**
 * Whether a status [cell] ("power", "storage", "network") needs you, so the quiet status line
 * shows it: a low battery that isn't charging, nearly full storage, no network, or a network
 * with no internet. A reading not in yet needs nothing.
 */
internal fun statusNeedsYou(cell: String, b: BatteryReading?, s: StorageReading?, n: NetReading?): Boolean = when (cell) {
    "power" -> b != null && b.percent <= LOW_BATTERY && !b.charging
    "storage" -> s?.low == true
    "network" -> n != null && (n.kind == NetKind.NONE || !n.validated)
    else -> false
}

/** At or below this the battery is low (red, and shown on the quiet status line). */
internal const val LOW_BATTERY = 15

/**
 * Power, free space and network on one line: they change slowly and matter less than the
 * prayer, so they no longer get three framed cells with bars. Each third is still a button
 * (battery usage, storage, internet settings). Problems show as tags on the line below.
 */
@Composable
private fun SystemStrip(b: BatteryReading?, s: StorageReading?, n: NetReading?, cells: List<String>, readCountUp: () -> Float) {
    val countUp = readCountUp()
    val type = LocalType.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val low = b != null && b.percent <= LOW_BATTERY && !b.charging
    val down = n == null || n.kind == NetKind.NONE
    StripRow {
        if ("power" in cells) StripCell(
            tr(R.string.pwr),
            b?.let { "${(it.percent * countUp).toInt()}%" } ?: "--",
            if (low) Palette.Alert else Palette.Phosphor,
            extra = when {
                b?.held == true -> tr(R.string.plugged_in)
                b?.charging != true -> null
                b.full -> tr(R.string.full)
                else -> tr(R.string.charging)
            },
            // When CHARGING doesn't fit (large text, a narrow phone) an arrow says it instead
            // of a cut-off "CHAR…".
            short = if (b?.charging == true && !b.full && !b.held) "↑" else null,
            label = tr(R.string.open_battery_usage),
        ) { SystemShortcuts.battery(ctx) }
        if ("storage" in cells) StripCell(
            tr(R.string.free),
            s?.let { gb(it.freeGb * countUp) } ?: "--",
            if (s?.low == true) Palette.Alert else Palette.Phosphor,
            label = tr(R.string.open_storage_settings),
        ) { SystemShortcuts.storage(ctx) }
        if ("network" in cells) StripCell(
            tr(R.string.net),
            if (down) tr(R.string.no_link) else tr(n!!.kind.label),
            if (down) Palette.Alert else Palette.Phosphor,
            extra = if (!down && n!!.vpn && n.kind != NetKind.VPN) tr(R.string.vpn) else null,
            label = tr(R.string.open_internet_settings),
        ) { SystemShortcuts.internet(ctx) }
    }
    val tags = buildList {
        if (low) add(TagKind.ALERT to tr(R.string.battery_low))
        if (s?.low == true) add(TagKind.ALERT to tr(R.string.storage_nearly_full))
        if ("network" in cells && !down && n?.validated != true) add(TagKind.CAUTION to tr(R.string.connected_but_no_internet))
    }
    tags.forEach { (kind, text) ->
        Spacer(Modifier.height(4.dp))
        Tag(text, kind)
    }
    if (tags.isNotEmpty()) Spacer(Modifier.height(4.dp))
}

/**
 * The three cells at their natural width, spread across the line with even gaps. When they
 * don't fit (large text, a narrow phone), FREE and NET keep their width and PWR takes what is
 * left, so a value is never cut and two cells never touch.
 */
@Composable
private fun StripRow(content: @Composable () -> Unit) {
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.roundToPx() }
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxWidth()) { ms, c ->
        val w = c.maxWidth
        if (ms.isEmpty()) return@Layout layout(w, 0) {}
        val natural = ms.map { it.maxIntrinsicWidth(c.maxHeight) }
        val gaps = gap * (ms.size - 1)
        val widths = if (natural.sum() + gaps <= w) natural else {
            val rest = natural.drop(1).sum()
            val first = (w - gaps - rest).coerceAtLeast(0)
            if (first > 0) listOf(first) + natural.drop(1)
            else { val each = ((w - gaps) / ms.size).coerceAtLeast(0); List(ms.size) { each } }
        }
        val ps = ms.mapIndexed { i, m -> m.measure(androidx.compose.ui.unit.Constraints(minWidth = 0, maxWidth = widths[i], minHeight = 0, maxHeight = c.maxHeight)) }
        val h = ps.maxOf { it.height }
        val spare = (w - ps.sumOf { it.width }).coerceAtLeast(0)
        val step = if (ps.size > 1) spare / (ps.size - 1) else 0
        layout(w, h) {
            var x = 0
            ps.forEach { p ->
                p.placeRelative(x, (h - p.height) / 2)
                x += p.width + step
            }
        }
    }
}

@Composable
private fun StripCell(
    name: String,
    value: String,
    color: Color,
    extra: String? = null,
    /** Shown in place of [extra] when it doesn't fit; nothing when null. */
    short: String? = null,
    label: String,
    onClick: () -> Unit,
) {
    val type = LocalType.current
    Row(
        Modifier.heightIn(min = 48.dp).tapCell(bordered = false, label = label, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudText(name, style = type.readoutLabel, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(6.dp))
        HudText(value, style = type.readout.copy(color = color), maxLines = 1, softWrap = false)
        if (extra != null) {
            Spacer(Modifier.width(4.dp))
            FullOrShort(extra, short, type.micro.copy(color = Palette.Dim))
        }
    }
}

/** [full] when it fits the room left, else [short], else nothing: never a word cut short. */
@Composable
private fun FullOrShort(full: String, short: String?, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    androidx.compose.ui.layout.Layout(modifier = modifier, content = {
        HudText(full, style = style, maxLines = 1, softWrap = false)
        HudText(short ?: "", style = style, maxLines = 1, softWrap = false)
    }) { ms, c ->
        val loose = c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
        val f = ms[0].measure(loose)
        val s = ms[1].measure(loose)
        val pick = when {
            f.width <= c.maxWidth -> f
            short != null && s.width <= c.maxWidth -> s
            else -> null
        }
        layout(pick?.width ?: 0, pick?.height ?: 0) { pick?.placeRelative(0, 0) }
    }
}


/** Only this composable recomposes every second. */
@Composable
private fun Clock(hijri: Int?, showCalendar: Boolean = true, scale: Float = 1f) {
    val type = LocalType.current
    val millis by rememberTicker(1_000)
    val now = remember(millis) { LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()) }
    Row(verticalAlignment = Alignment.Bottom) {
        // The time is one left-to-right run in both languages (hours, minutes, then seconds),
        // drawn as two texts on one baseline. Neither is forced onto one line: Android
        // measures Arabic digits a little short, and a forced line hid the last digit.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row {
                val h24 = UiPrefs.clock24h
                val ltr = androidx.compose.ui.text.style.TextDirection.Ltr
                // Arabic digits come from the Arabic font, which drops the last digit when the
                // letters are drawn tighter than they were made: no tightening for them.
                val spacing = if (dev.console.launcher.i18n.I18n.isArabic) 0.sp else type.clock.letterSpacing
                HudText(
                    now.format(if (h24) HourMin else HourMin12),
                    style = type.clock.copy(fontSize = type.clock.fontSize * scale, textDirection = ltr, letterSpacing = spacing),
                    modifier = Modifier.alignByBaseline(),
                )
                HudText(
                    ":" + now.format(Sec) + if (!h24) " " + tr(now.format(AmPm).uppercase(Locale.US)) else "",
                    style = type.clock.merge(type.clockSeconds).copy(fontSize = type.clockSeconds.fontSize * scale, textDirection = ltr, letterSpacing = spacing),
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (showCalendar) Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f).padding(bottom = (6 * scale).dp)) {
            HudText(
                Script.digits(now.format(dateFormat()).uppercase(Locale.US), Script.arabicDigits(Script.dateArabic)),
                style = type.monoSmall.copy(color = Palette.Text),
            )
            val hArabic = Script.hijriArabic
            val hDigits = Script.arabicDigits(hArabic)
            val hijriText = remember(now.toLocalDate(), hijri, hArabic, hDigits) {
                hijri?.let { Hijri.label(now.toLocalDate(), it, hArabic, hDigits) }.orEmpty()
            }
            HudText(
                if (hijriText.isNotEmpty()) hijriText
                else tr(R.string.wk_0_d_1, "%02d".format(Locale.US, now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)), "%03d".format(Locale.US, now.dayOfYear)),
                style = type.readoutLabel,
            )
        }
    }
}

/** "41 GB": whole gigabytes read at a glance; under 10 GB one decimal, where it matters. */
private fun gb(v: Float): String = tr(R.string.s_0_gb, if (v >= 10f) "%.0f".format(Locale.US, v) else "%.1f".format(Locale.US, v))

/** 10-segment bar gauge. */
@Composable
internal fun SegmentBar(fraction: Float, color: Color, segments: Int = 12, modifier: Modifier = Modifier.fillMaxWidth()) {
    // Micro-gauge: [segments] vertical 2dp ticks, spread across the width, lit in proportion.
    val lit = (fraction.coerceIn(0f, 1f) * segments + 0.5f).toInt()
    val off = Palette.Track
    // Fills from the start of the line: left in LTR, right in RTL.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.height(9.dp)) {
        val tick = 2.dp.toPx()
        val step = if (segments > 1) (size.width - tick) / (segments - 1) else 0f
        for (i in 0 until segments) {
            drawRect(
                color = if (i < lit) color else off,
                topLeft = Offset(if (rtl) size.width - tick - i * step else i * step, 0f),
                size = Size(tick, size.height),
            )
        }
    }
}

/** A telemetry readout framed by a 1dp hairline, like a cell on an instrument panel. */
/**
 * A [cell] that is also a button: lifts to the raised card colour and an accent hairline
 * while pressed, with a light tick. [bordered] = false keeps it frameless (the clock).
 */
@Composable
internal fun Modifier.tapCell(active: Boolean = false, bordered: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val shape = dev.console.launcher.ui.theme.Shapes.Tile
    val base = this
        .background(if (pressed) Palette.CardRaised else androidx.compose.ui.graphics.Color.Transparent, shape)
        .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label) {
            haptics.tap()
            onClick()
        }
    return if (bordered) {
        base.border(1.dp, if (pressed || active) Palette.LineActive else Palette.Line, shape).padding(horizontal = 8.dp, vertical = 7.dp)
    } else {
        base
    }
}

internal fun Modifier.cell(active: Boolean = false): Modifier =
    border(1.dp, if (active) Palette.LineActive else Palette.Line, dev.console.launcher.ui.theme.Shapes.Tile)
        .padding(horizontal = 8.dp, vertical = 7.dp)

@Composable
internal fun StatusLamp(on: Boolean) {
    Canvas(Modifier.width(6.dp).height(6.dp)) {
        drawCircle(if (on) Palette.Phosphor else Palette.Faint)
    }
}

/** A small speaker with [waves] sound arcs: "this prayer has an audible alert". */
@Composable
internal fun SoundMark(waves: Int, color: Color, size: Dp) {
    // Waves face the reading direction (towards the prayer name in an RTL row too).
    val flip = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Canvas(Modifier.size(width = size * 1.4f, height = size).graphicsLayer { scaleX = flip }) {
        val h = this.size.height
        val stroke = (h / 7f).coerceAtLeast(1f)
        // Speaker: a small box and its cone.
        val body = Path().apply {
            moveTo(0f, h * 0.35f)
            lineTo(h * 0.25f, h * 0.35f)
            lineTo(h * 0.55f, h * 0.1f)
            lineTo(h * 0.55f, h * 0.9f)
            lineTo(h * 0.25f, h * 0.65f)
            lineTo(0f, h * 0.65f)
            close()
        }
        drawPath(body, color)
        for (i in 1..waves) {
            val r = h * (0.18f + 0.2f * i)
            drawArc(
                color = color,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(h * 0.55f - r, h / 2 - r),
                size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
            )
        }
    }
}
