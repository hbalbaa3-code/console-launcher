package dev.console.launcher.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Canvas
import dev.console.launcher.ui.theme.glow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxHeight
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
    /** How much room home gave the HUD ([HomeFit]): FULL, COMPACT (no status line or bars), MINI. */
    size: HomeFit.Hud = HomeFit.Hud.FULL,
) {
    val full = size == HomeFit.Hud.FULL
    val mini = size == HomeFit.Hud.MINI
    val gap = if (full) 8.dp else if (mini) 4.dp else 6.dp
    val type = LocalType.current
    val countUp = rememberEntryProgress()
    var peek by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier
            .fillMaxWidth()
            .panel()
            .lightSweep()
            .padding(horizontal = 14.dp, vertical = if (mini) 7.dp else 10.dp),
    ) {
        if ("status" !in hidden && full) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr("SYS·CONSOLE"), style = type.header)
                Spacer(Modifier.weight(1f))
                StatusLamp(on = network?.validated == true)
                Spacer(Modifier.width(6.dp))
                BasicText(if (network?.validated == true) tr("LIVE") else tr("OFFLINE"), style = type.readoutLabel)
            }
            Spacer(Modifier.height(6.dp))
        }
        Box(Modifier.fillMaxWidth().tapCell(bordered = false, label = tr("Open alarms")) { SystemShortcuts.alarms(ctx) }) {
            Clock(
                hijri = if (prayer.showHijri) prayer.hijriAdjust else null,
                showCalendar = "calendar" !in hidden,
                scale = if (full) 1f else if (mini) 0.62f else 0.82f,
            )
        }
        val cells = listOf("power", "storage", "network").filter { it !in hidden }
        if (cells.isNotEmpty()) {
            Spacer(Modifier.height(gap))
            Box(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(Palette.Line) })
            Spacer(Modifier.height(gap))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                if ("power" in cells) PowerReadout(battery, countUp, full, Modifier.weight(1f).fillMaxHeight().tapCell(active = battery?.charging == true, label = tr("Open battery usage")) { SystemShortcuts.battery(ctx) })
                if ("storage" in cells) StorageReadout(storage, countUp, full, Modifier.weight(1f).fillMaxHeight().tapCell(active = storage?.low == true, label = tr("Open storage settings")) { SystemShortcuts.storage(ctx) })
                if ("network" in cells) NetReadout(network, full, Modifier.weight(1f).fillMaxHeight().tapCell(label = tr("Open internet settings")) { SystemShortcuts.internet(ctx) })
            }
        }
        if (prayer.enabled) {
            Spacer(Modifier.height(gap))
            Box(Modifier.fillMaxWidth().height(1.dp).drawBehind { drawRect(Palette.Line) })
            Spacer(Modifier.height(gap))
            Column(
                Modifier.tapCell(active = peek, label = if (peek) tr("Hide sunrise and night details") else tr("Show sunrise and night details")) { peek = !peek },
            ) { PrayerStrip(prayer, peek = peek, gauge = !mini) }
        }
    }
}

private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val HM12 = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val AMPM = DateTimeFormatter.ofPattern("a", Locale.US)

/** Five daily prayers with the next one lit and a countdown. Recomposes once a minute. */
@Composable
internal fun PrayerStrip(cfg: PrayerConfig, peek: Boolean = false, gauge: Boolean = true) {
    val type = LocalType.current
    val millis by rememberTicker(60_000)
    val now = remember(millis) { LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()) }
    val today = now.toLocalDate()
    val params = cfg.params
    val day = remember(today, cfg) { PrayerCalc.day(today, cfg.lat, cfg.lng, params) }
    val next = remember(millis, cfg) { PrayerCalc.next(now, cfg.lat, cfg.lng, params) }
    val soon = next.minutesLeft <= 15
    // For 20 minutes after a prayer comes in, say so instead of counting down to the next.
    val recent = remember(millis, cfg) { PrayerCalc.recent(day.times, now) }
    // How far through the interval since the previous prayer we are, for the countdown gauge.
    val elapsed = remember(millis, cfg) {
        val prev = day.times.values.filter { !it.isAfter(now) }.maxOrNull()
            ?: PrayerCalc.day(today.minusDays(1), cfg.lat, cfg.lng, params).times.getValue(Prayer.ISHA)
        val total = java.time.Duration.between(prev, next.at).toMinutes().coerceAtLeast(1)
        1f - next.minutesLeft.toFloat() / total
    }

    val playing by dev.console.launcher.athan.Athan.playing.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    playing?.let { p ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoundMark(waves = 2, color = Palette.Amber, size = 10.dp)
            Spacer(Modifier.width(6.dp))
            BasicText(
                Script.prayerPhrase("{0} · ATHAN PLAYING", Script.prayer(p)),
                style = type.readoutLabel.copy(color = Palette.Amber, fontWeight = FontWeight.Bold).glow(),
            )
            Spacer(Modifier.weight(1f))
            BracketButton(tr("STOP"), onClick = { dev.console.launcher.athan.Athan.stop(ctx) }, color = Palette.Amber)
        }
        Spacer(Modifier.height(2.dp))
    }
    // Alerts are on but Android only allows inexact alarms: say so where the times are.
    val inexact = remember(millis, cfg.alerts) {
        cfg.alerts.any { it != "off" } && !dev.console.launcher.athan.Athan.canExact(ctx)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            when {
                // Not located: the times shown are Cairo's, minutes off elsewhere (Alexandria
                // is ~5 min later). Say so where the times are.
                !cfg.located -> tr("PRAYER · CAIRO TIMES · SET LOCATION IN [SYS]")
                inexact -> tr("PRAYER · ALERTS MAY BE LATE")
                else -> tr("PRAYER")
            },
            style = type.readoutLabel.copy(color = if (cfg.located && !inexact) Palette.Faint else Palette.Amber),
        )
        Spacer(Modifier.weight(1f))
        // While the athan plays, the line above already names the prayer (with [STOP]);
        // the right side stays empty instead of repeating it as "MIN AGO".
        if (playing != null) {
            // nothing
        } else if (recent != null) {
            BasicText(
                Script.prayerPhrase("{0} · {1} MIN AGO", Script.prayer(recent.first), "%02d".format(Locale.US, recent.second)),
                style = type.readoutLabel.copy(color = Palette.Phosphor, fontWeight = FontWeight.Bold),
            )
        } else {
            if (soon) {
                BasicText(Script.prayerPhrase("IMMINENT"), style = type.readoutLabel.copy(color = Palette.Amber, fontWeight = FontWeight.Bold).glow())
                Spacer(Modifier.width(6.dp))
            }
            BasicText(
                Script.prayerPhrase("{0} −{1}", Script.prayer(next.prayer), "%02d:%02d".format(Locale.US, next.minutesLeft / 60, next.minutesLeft % 60)),
                style = type.readoutLabel.copy(color = Palette.Amber, fontWeight = FontWeight.Bold),
            )
        }
    }
    Spacer(Modifier.height(5.dp))
    // The gauge and the five times read in the prayer names' direction: Arabic names run
    // right to left (الفجر on the right), English left to right, whatever the interface is.
    val prayerDir = if (Script.prayerArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides prayerDir) {
    if (gauge) {
        SegmentBar(fraction = elapsed, color = if (soon) Palette.Amber else Palette.Phosphor, segments = 24)
        Spacer(Modifier.height(6.dp))
    }
    Row {
        Prayer.entries.forEach { p ->
            val isNext = next.prayer == p
            val at = if (isNext) next.at else day.times.getValue(p)
            val passed = !isNext && at.isBefore(now)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        // In 12h mode AM/PM rides on the label line so the times stay one size.
                        if (cfg.use24h) Script.prayerShort(p) else Script.prayerShort(p) + " " + trAs(Script.prayerArabic, at.format(AMPM).uppercase(Locale.US)),
                        style = type.readoutLabel.copy(color = if (isNext) Palette.Amber else Palette.Faint),
                    )
                    // A sound alert is set for this prayer: a small speaker (two waves for the
                    // athan, one for a beep). Not a music note: the athan is not music.
                    val waves = when (cfg.alertFor(p)) { "athan" -> 2; "beep" -> 1; else -> 0 }
                    if (waves > 0) {
                        Spacer(Modifier.width(4.dp))
                        SoundMark(waves, if (isNext) Palette.Amber else Palette.Faint, 8.dp)
                    }
                }
                BasicText(
                    Script.prayerTime(at.format(if (cfg.use24h) HM else HM12)),
                    style = type.readout.copy(
                        color = when {
                            isNext -> Palette.Amber
                            passed -> Palette.Faint
                            else -> Palette.Text
                        }
                    ),
                )
                if (isNext) {
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.fillMaxWidth(0.7f).height(2.dp).background(Palette.Amber))
                }
            }
        }
    }
    }
    if (peek) {
        val sunrise = day.sunrise
        val third = remember(today, cfg, now.isBefore(sunrise)) { PrayerCalc.lastThird(now, cfg.lat, cfg.lng, params) }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
        Spacer(Modifier.height(6.dp))
        Row {
            listOf(tr("SUNRISE") to sunrise, tr("LAST 1/3") to third).forEach { (label, at) ->
                Column(Modifier.weight(1f)) {
                    BasicText(
                        if (cfg.use24h) label else label + " " + tr(at.format(AMPM).uppercase(Locale.US)),
                        style = type.readoutLabel,
                    )
                    BasicText(
                        Script.prayerTime(at.format(if (cfg.use24h) HM else HM12)),
                        style = type.readout.copy(color = if (at.isBefore(now)) Palette.Faint else Palette.Text),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            cfg.placeLabel.let { if (it.startsWith("DEFAULT")) tr(it) else it } + " · " +
                (if (cfg.method == "auto") tr("AUTO · ") else "") + tr(cfg.resolvedMethod.label) +
                (if (cfg.asrFactor == 2) " · " + tr("HANAFI") else ""),
            style = type.readoutLabel,
        )
        val adjusted = Prayer.entries.zip(cfg.offsets).filter { it.second != 0 }
        BasicText(
            if (adjusted.isEmpty()) tr("CALCULATED ON THE PHONE · NO MINUTE ADJUSTMENTS")
            else tr("CALCULATED ON THE PHONE · ADJUSTED {0}", adjusted.joinToString(" ") { tr(it.first.short) + (if (it.second > 0) "+" else "") + it.second }),
            style = type.readoutLabel,
        )
    }
}

/** Only this composable recomposes every second. */
@Composable
private fun Clock(hijri: Int?, showCalendar: Boolean = true, scale: Float = 1f) {
    val type = LocalType.current
    val millis by rememberTicker(1_000)
    val now = remember(millis) { LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()) }
    Row(verticalAlignment = Alignment.Bottom) {
        BasicText(
            buildAnnotatedString {
                val h24 = UiPrefs.clock24h
                append(now.format(if (h24) HourMin else HourMin12))
                withStyle(type.clockSeconds.copy(fontSize = type.clockSeconds.fontSize * scale).toSpanStyle()) {
                    append(":" + now.format(Sec))
                    if (!h24) append(" " + tr(now.format(AmPm).uppercase(Locale.US)))
                }
            },
            style = type.clock.copy(fontSize = type.clock.fontSize * scale),
        )
        Spacer(Modifier.weight(1f))
        if (showCalendar) Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = (6 * scale).dp)) {
            BasicText(
                Script.digits(now.format(dateFormat()).uppercase(Locale.US), Script.arabicDigits(Script.dateArabic)),
                style = type.monoSmall.copy(color = Palette.Text),
            )
            val hArabic = Script.hijriArabic
            val hDigits = Script.arabicDigits(hArabic)
            val hijriText = remember(now.toLocalDate(), hijri, hArabic, hDigits) {
                hijri?.let { Hijri.label(now.toLocalDate(), it, hArabic, hDigits) }.orEmpty()
            }
            BasicText(
                if (hijriText.isNotEmpty()) hijriText
                else tr("WK {0} · D{1}", "%02d".format(Locale.US, now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)), "%03d".format(Locale.US, now.dayOfYear)),
                style = type.readoutLabel,
            )
        }
    }
}

@Composable
private fun PowerReadout(b: BatteryReading?, countUp: Float, bars: Boolean, modifier: Modifier) {
    val type = LocalType.current
    val low = b != null && b.percent <= 15 && !b.charging
    val color = if (low) Palette.Alert else Palette.Phosphor
    Column(modifier) {
        BasicText(tr("PWR"), style = type.readoutLabel)
        Row(verticalAlignment = Alignment.Bottom) {
            BasicText(b?.let { "${(it.percent * countUp).toInt()}%" } ?: "--", style = type.readout.copy(color = color))
            if (b?.charging == true) {
                Spacer(Modifier.width(4.dp))
                BasicText(if (b.full) tr("FULL") else tr("▲CHG"), style = type.readoutLabel.copy(color = Palette.Amber))
            }
        }
        if (bars) {
            Spacer(Modifier.height(5.dp))
            SegmentBar(fraction = (b?.percent ?: 0) / 100f * countUp, color = color)
        }
    }
}

@Composable
private fun StorageReadout(s: StorageReading?, countUp: Float, bars: Boolean, modifier: Modifier) {
    val type = LocalType.current
    Column(modifier) {
        BasicText(tr("FREE SPACE"), style = type.readoutLabel)
        BasicText(
            s?.let { gb(it.freeGb * countUp) } ?: "--",
            style = type.readout.copy(color = if (s?.low == true) Palette.Alert else Palette.Phosphor),
        )
        // The bar is space used, so a full disk reads as a full bar.
        if (bars) Spacer(Modifier.height(5.dp))
        if (bars) SegmentBar(fraction = (s?.usedFraction ?: 0f) * countUp, color = if (s?.low == true) Palette.Alert else Palette.Amber)
    }
}

/** "41.2G" under 100 GB, "112G" above: three significant figures fit the cell. */
private fun gb(v: Float): String = if (v >= 100f) "%.0fG".format(Locale.US, v) else "%.1fG".format(Locale.US, v)

@Composable
private fun NetReadout(n: NetReading?, bars: Boolean, modifier: Modifier) {
    val type = LocalType.current
    val down = n == null || n.kind == NetKind.NONE
    Column(modifier) {
        BasicText(tr("NET"), style = type.readoutLabel)
        // VPN sits as a small tag beside the link type, so the status line stays one line.
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                if (down) tr("NO LINK") else tr(n!!.kind.label),
                style = type.readout.copy(color = if (down) Palette.Alert else Palette.Phosphor),
                maxLines = 1,
            )
            if (!down && n!!.vpn && n.kind != NetKind.VPN) {
                Spacer(Modifier.width(5.dp))
                BasicText(
                    tr("VPN"),
                    style = type.readoutLabel.copy(color = Palette.Dim),
                    modifier = Modifier.border(1.dp, Palette.Line, Shapes.Tile).padding(horizontal = 3.dp),
                )
            }
        }
        // Compact: the status line only when something's wrong.
        if (bars || down || n?.validated != true) {
        Spacer(Modifier.height(5.dp))
        BasicText(
            when {
                down -> tr("OFFLINE")
                n!!.validated -> listOfNotNull(tr("OK"), if (n.metered) tr("METERED") else null).joinToString(" · ")
                else -> tr("NO INTERNET")
            },
            style = type.readoutLabel.copy(color = if (!down && n!!.validated) Palette.Dim else Palette.Amber),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        }
    }
}

/** 10-segment bar gauge. */
@Composable
internal fun SegmentBar(fraction: Float, color: Color, segments: Int = 12, modifier: Modifier = Modifier.fillMaxWidth()) {
    // Micro-gauge: [segments] vertical 2dp ticks, spread across the width, lit in proportion.
    val lit = (fraction.coerceIn(0f, 1f) * segments + 0.5f).toInt()
    val off = Palette.Line.copy(alpha = 0.18f)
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
private fun SoundMark(waves: Int, color: Color, size: Dp) {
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
