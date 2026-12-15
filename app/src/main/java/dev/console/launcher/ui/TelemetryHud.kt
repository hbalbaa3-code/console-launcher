package dev.console.launcher.ui

import dev.console.launcher.data.AlertMode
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
    Column(
        modifier
            .fillMaxWidth()
            .instrumentPanel()
            .lightSweep()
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
                HudText(tr("CONSOLE"), style = type.header)
                Spacer(Modifier.width(8.dp))
                StatusLamp(on = network?.validated == true)
                Spacer(Modifier.width(6.dp))
                HudText(if (network?.validated == true) tr("LIVE") else tr("OFFLINE"), style = type.readoutLabel)
                Spacer(Modifier.weight(1f))
                rememberNextAlarm()?.let { NextAlarmCell(it) }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().tapCell(bordered = false, label = tr("Open alarms")) { SystemShortcuts.alarms(ctx) }) {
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
                Modifier.tapCell(bordered = false, active = peek, label = if (peek) tr("Hide sunrise and night details") else tr("Show sunrise and night details")) { peek = !peek },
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
        Modifier.heightIn(min = 48.dp).tapCell(bordered = false, label = tr("Open alarms")) { SystemShortcuts.alarms(ctx) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudText(tr("ALARM"), style = type.readoutLabel)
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
            tr("PWR"),
            b?.let { "${(it.percent * countUp).toInt()}%" } ?: "--",
            if (low) Palette.Alert else Palette.Phosphor,
            extra = when {
                b?.held == true -> tr("PLUGGED IN")
                b?.charging != true -> null
                b.full -> tr("FULL")
                else -> tr("CHARGING")
            },
            // When CHARGING doesn't fit (large text, a narrow phone) an arrow says it instead
            // of a cut-off "CHAR…".
            short = if (b?.charging == true && !b.full && !b.held) "↑" else null,
            label = tr("Open battery usage"),
        ) { SystemShortcuts.battery(ctx) }
        if ("storage" in cells) StripCell(
            tr("FREE"),
            s?.let { gb(it.freeGb * countUp) } ?: "--",
            if (s?.low == true) Palette.Alert else Palette.Phosphor,
            label = tr("Open storage settings"),
        ) { SystemShortcuts.storage(ctx) }
        if ("network" in cells) StripCell(
            tr("NET"),
            if (down) tr("NO LINK") else tr(n!!.kind.label),
            if (down) Palette.Alert else Palette.Phosphor,
            extra = if (!down && n!!.vpn && n.kind != NetKind.VPN) tr("VPN") else null,
            label = tr("Open internet settings"),
        ) { SystemShortcuts.internet(ctx) }
    }
    val tags = buildList {
        if (low) add(TagKind.ALERT to tr("BATTERY LOW"))
        if (s?.low == true) add(TagKind.ALERT to tr("STORAGE NEARLY FULL"))
        if ("network" in cells && !down && n?.validated != true) add(TagKind.CAUTION to tr("CONNECTED, BUT NO INTERNET"))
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

private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val HM12 = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val AMPM = DateTimeFormatter.ofPattern("a", Locale.US)

/** The minutes before a prayer when the countdown turns into a ▲ tag. */
private const val SOON_MIN = 10

/**
 * The next prayer as the hero of home (its name, "IN 24 MIN" at title size, the time) over
 * the five daily times. Recomposes once a minute. [hero] = false (MINI home) keeps one line.
 */
@Composable
internal fun PrayerStrip(
    cfg: PrayerConfig,
    peek: Boolean = false,
    gauge: Boolean = true,
    hero: Boolean = true,
    /** Home has room to spare: the countdown a size up. */
    big: Boolean = false,
    /** Null (setup, which has its own USE MINE right above) hides the not-located line. */
    onSetLocation: (() -> Unit)? = null,
) {
    val type = LocalType.current
    val millis by rememberTicker(60_000)
    val now = remember(millis) { LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()) }
    val today = now.toLocalDate()
    val params = cfg.params
    val day = remember(today, cfg) { PrayerCalc.day(today, cfg.lat, cfg.lng, params) }
    val next = remember(millis, cfg) { PrayerCalc.next(now, cfg.lat, cfg.lng, params) }
    val soon = next.minutesLeft <= SOON_MIN
    // For 20 minutes after a prayer comes in, say so instead of counting down to the next.
    val recent = remember(millis, cfg) { PrayerCalc.recent(day.times, now) }
    // How far through the interval since the previous prayer we are, for the countdown gauge.
    val elapsed = remember(millis, cfg) {
        val prev = day.times.values.filter { !it.isAfter(now) }.maxOrNull()
            ?: PrayerCalc.day(today.minusDays(1), cfg.lat, cfg.lng, params).times.getValue(Prayer.ISHA)
        val total = java.time.Duration.between(prev, next.at).toMinutes().coerceAtLeast(1)
        1f - next.minutesLeft.toFloat() / total
    }
    val ar = Script.prayerArabic
    val dig = Script.arabicDigits(ar)

    val playing by dev.console.launcher.athan.Athan.playing.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Alerts are on but Android only allows inexact alarms: say so where the times are.
    val inexact = remember(millis, cfg.alerts) {
        cfg.alerts.any { it != AlertMode.OFF } && !dev.console.launcher.athan.Athan.canExact(ctx)
    }
    fun timeOf(at: LocalDateTime) = Script.prayerTime(at.format(if (cfg.use24h) HM else HM12))
    fun ampm(at: LocalDateTime) = if (cfg.use24h) "" else trAs(ar, at.format(AMPM).uppercase(Locale.US))

    val p = playing
    if (p != null) {
        // The athan is playing: one full-width band with the speaker and a 48 dp STOP on the
        // right, where the thumb is (in Arabic too).
        RightThumb { Row(
            Modifier.fillMaxWidth().background(Palette.AmberWash, Shapes.Tile).border(1.dp, Palette.LineActive, Shapes.Tile).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoundMark(waves = 2, color = Palette.Amber, size = 12.dp)
            Spacer(Modifier.width(8.dp))
            FitText(
                listOf(Script.prayerPhrase("{0} · ATHAN PLAYING", Script.prayer(p))),
                type.readout.copy(color = Palette.Amber, fontWeight = FontWeight.Bold),
                Modifier.weight(1f),
                maxLines = 2,
                digits = false,
            )
            BracketButton(tr("STOP"), onClick = { dev.console.launcher.athan.Athan.stop(ctx) }, color = Palette.Amber, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp))
        } }
        Spacer(Modifier.height(8.dp))
    } else if (hero) {
        val (caption, bigText, at) = when {
            recent != null -> Triple(
                Script.prayerPhrase("{0} BEGAN", Script.prayer(recent.first)),
                // Under a minute: "NOW", not "0 MIN AGO".
                if (recent.second < 1) Script.prayerPhrase("NOW") else Script.prayerPhrase("{0} AGO", Words.minutes(recent.second.toInt(), ar, dig)),
                day.times.getValue(recent.first),
            )
            else -> Triple(
                Script.prayerPhrase("NEXT · {0}", Script.prayer(next.prayer)),
                Script.prayerPhrase("IN {0}", Words.span(next.minutesLeft.toInt(), ar, dig)),
                next.at,
            )
        }
        val alertWaves = when (cfg.alertFor(recent?.first ?: next.prayer)) { AlertMode.ATHAN -> 2; AlertMode.BEEP -> 1; else -> 0 }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(caption, style = type.readoutLabel.copy(color = Palette.Dim), maxLines = 1)
                    if (alertWaves > 0) {
                        Spacer(Modifier.width(6.dp))
                        SoundMark(alertWaves, Palette.Dim, 9.dp)
                    }
                }
                Spacer(Modifier.height(2.dp))
                if (soon && recent == null) {
                    // The last minutes: a filled ▲ tag, so it reads as "now" at a glance.
                    BasicText(
                        "▲ $bigText",
                        style = type.title.copy(color = Palette.OnTag, fontWeight = FontWeight.Bold, fontSize = type.title.fontSize * (if (big) 1.15f else 1f)),
                        maxLines = 1,
                        modifier = Modifier.background(Palette.Caution, Shapes.Tile).padding(horizontal = 6.dp),
                    )
                } else {
                    // Never cut (in Arabic at large text it used to lose its first word): it
                    // steps down a size before it would run out of room.
                    BasicText(
                        bigText, style = type.title.copy(color = Palette.Phosphor, fontSize = type.title.fontSize * (if (big) 1.15f else 1f)), maxLines = 1, softWrap = false,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                            minFontSize = type.readout.fontSize,
                            maxFontSize = type.title.fontSize * (if (big) 1.15f else 1f),
                            stepSize = 1.sp,
                        ),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                BasicText(Script.prayerPhrase("AT"), style = type.readoutLabel.copy(color = Palette.Dim))
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(timeOf(at), style = type.readout.copy(color = Palette.Text))
                    val ap = ampm(at)
                    if (ap.isNotEmpty()) {
                        Spacer(Modifier.width(3.dp))
                        BasicText(ap, style = type.micro.copy(color = Palette.Dim), modifier = Modifier.padding(bottom = 2.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    } else {
        // MINI home: one line.
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr("PRAYER"), style = type.readoutLabel)
            Spacer(Modifier.weight(1f))
            BasicText(
                if (recent != null) Script.prayerPhrase("{0} · {1} AGO", Script.prayer(recent.first), Words.minutes(recent.second.toInt(), ar, dig))
                else Script.prayerPhrase("{0} IN {1}", Script.prayer(next.prayer), Words.span(next.minutesLeft.toInt(), ar, dig)),
                style = type.readoutLabel.copy(color = if (soon) Palette.Caution else Palette.Phosphor, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
    // The gauge and the five times read in the prayer names' direction: Arabic names run
    // right to left (الفجر on the right), English left to right, whatever the interface is.
    val prayerDir = if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides prayerDir) {
    if (gauge) {
        SegmentBar(fraction = elapsed, color = if (soon) Palette.Caution else Palette.Phosphor, segments = 24)
        Spacer(Modifier.height(6.dp))
    }
    // Full names always (MAGHRIB, never MGR): when a column is tight, all five step down a
    // size together, so the row still reads as one row.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val nameStyle = type.readoutLabel.copy(fontWeight = FontWeight.Bold)
    val colPx = constraints.maxWidth / 5f - with(density) { 6.dp.toPx() }
    val markPx = with(density) { (8.dp * 1.4f + 3.dp).toPx() }
    val nameScale = remember(colPx, nameStyle, ar, cfg.alerts) {
        listOf(1f, 0.92f, 0.85f, 0.78f, 0.72f, 0.66f).firstOrNull { k ->
            Prayer.entries.all { pr ->
                val w = measurer.measure(Script.prayer(pr), nameStyle.copy(fontSize = nameStyle.fontSize * k), maxLines = 1, softWrap = false).size.width
                w + (if (cfg.alertFor(pr) == AlertMode.ATHAN || cfg.alertFor(pr) == AlertMode.BEEP) markPx else 0f) <= colPx
            }
        } ?: 0.66f
    }
    Row {
        Prayer.entries.forEach { pr ->
            val isNext = next.prayer == pr
            val at = if (isNext) next.at else day.times.getValue(pr)
            val passed = !isNext && at.isBefore(now)
            Column(Modifier.weight(1f)) {
                // The end padding keeps a gap to the next column, so MAGHRIB and ISHA never touch.
                Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        Script.prayer(pr),
                        style = type.readoutLabel.copy(
                            color = if (isNext) Palette.Text else Palette.Faint,
                            fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                            fontSize = type.readoutLabel.fontSize * nameScale,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // A sound alert is set for this prayer: a small speaker (two waves for the
                    // athan, one for a beep). Not a music note: the athan is not music.
                    val waves = when (cfg.alertFor(pr)) { AlertMode.ATHAN -> 2; AlertMode.BEEP -> 1; else -> 0 }
                    if (waves > 0) {
                        Spacer(Modifier.width(3.dp))
                        SoundMark(waves, if (isNext) Palette.Text else Palette.Faint, 8.dp)
                    }
                }
                // 12-hour mode: a small AM/PM after the time; the names stay untouched and the
                // time shrinks a step before it would crowd the next column.
                val color = when {
                    isNext -> Palette.Phosphor
                    passed -> Palette.Faint
                    else -> Palette.Text
                }
                BasicText(
                    buildAnnotatedString {
                        append(timeOf(at))
                        val ap = ampm(at)
                        // On the reversed INK block, AM/PM is paper on ink like the time, not grey on ink.
                        if (ap.isNotEmpty()) withStyle(type.micro.copy(color = if (isNext && Palette.ink) Palette.OnTag else Palette.Dim).toSpanStyle()) { append(" $ap") }
                    },
                    style = type.readout.copy(color = if (isNext && Palette.ink) Palette.OnTag else color, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 1,
                    softWrap = false,
                    // INK has no colour to set the next time apart: print it in reverse.
                    modifier = if (isNext && Palette.ink) Modifier.background(Palette.Amber, Shapes.Tile).padding(horizontal = 3.dp) else Modifier,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                        minFontSize = type.readoutLabel.fontSize,
                        maxFontSize = type.readout.fontSize,
                        stepSize = 0.5.sp,
                    ),
                )
                if (isNext && !Palette.ink) {
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.fillMaxWidth(0.7f).height(2.dp).background(if (soon) Palette.Caution else Palette.Phosphor))
                }
            }
        }
    }
    }
    }
    // Problems with the times themselves, as tags under them.
    if (!cfg.located && onSetLocation != null) {
        // One quiet line with its own [SET], which asks for the location right here.
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            HudText(
                "▲ " + tr("SHOWING CAIRO TIMES"),
                style = type.readoutLabel.copy(color = Palette.Caution),
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            BracketButton(tr("USE MINE"), onClick = onSetLocation, color = Palette.Caution, description = tr("Use this phone's location for prayer times"))
        }
    } else if (inexact) {
        Spacer(Modifier.height(8.dp))
        Tag(tr("PRAYER ALERTS MAY COME LATE"))
    }
    if (peek) {
        val sunrise = day.sunrise
        val third = remember(today, cfg, now.isBefore(sunrise)) { PrayerCalc.lastThird(now, cfg.lat, cfg.lng, params) }
        Spacer(Modifier.height(8.dp))
        Rule()
        Spacer(Modifier.height(6.dp))
        Row {
            listOf(tr("SUNRISE") to sunrise, tr("LAST THIRD OF THE NIGHT") to third).forEach { (label, at) ->
                Column(Modifier.weight(1f)) {
                    BasicText(label, style = type.readoutLabel, maxLines = 1)
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText(
                            timeOf(at),
                            style = type.readout.copy(color = if (at.isBefore(now)) Palette.Faint else Palette.Text),
                        )
                        val ap = ampm(at)
                        if (ap.isNotEmpty()) {
                            Spacer(Modifier.width(3.dp))
                            BasicText(ap, style = type.micro.copy(color = Palette.Dim), modifier = Modifier.padding(bottom = 2.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        HudText(
            cfg.placeLabel + " · " +
                (if (cfg.method == "auto") tr("AUTO") + " · " else "") + tr(cfg.resolvedMethod.label) +
                (if (cfg.asrFactor == 2) " · " + tr("HANAFI") else ""),
            style = type.readoutLabel,
        )
        val qibla = remember(cfg.lat, cfg.lng) {
            kotlin.math.round(dev.console.launcher.data.Qibla.bearing(cfg.lat, cfg.lng)).toInt().toString() to
                dev.console.launcher.data.Qibla.roundedKm(dev.console.launcher.data.Qibla.distanceKm(cfg.lat, cfg.lng)).toString()
        }
        HudText(tr("QIBLA {0}° FROM NORTH · {1} KM · SEARCH QIBLA FOR THE COMPASS", qibla.first, qibla.second), style = type.readoutLabel)
        val adjusted = Prayer.entries.zip(cfg.offsets).filter { it.second != 0 }
        HudText(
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
                else tr("WK {0} · D{1}", "%02d".format(Locale.US, now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)), "%03d".format(Locale.US, now.dayOfYear)),
                style = type.readoutLabel,
            )
        }
    }
}

/** "41 GB": whole gigabytes read at a glance; under 10 GB one decimal, where it matters. */
private fun gb(v: Float): String = tr("{0} GB", if (v >= 10f) "%.0f".format(Locale.US, v) else "%.1f".format(Locale.US, v))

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
