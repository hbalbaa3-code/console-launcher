package dev.console.launcher.ui

import dev.console.launcher.R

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

// The prayer strip on home. Split from TelemetryHud.kt.

private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val HM12 = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val AMPM = DateTimeFormatter.ofPattern("a", Locale.US)

/** The robot's switch for the "NOW" card (null: go by the clock). Never set by the app. */
object PrayerNow {
    var force by mutableStateOf<Prayer?>(null)
}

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
    // For a while after a prayer comes in (about the gap to the iqama, PrayerCalc.NOW_MINUTES),
    // the card holds "MAGHRIB · NOW" instead of counting down to the next.
    val forced = PrayerNow.force
    val recent = remember(millis, cfg, forced) { forced?.let { it to 3L } ?: PrayerCalc.recent(day.times, now) }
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
                listOf(Script.prayerPhrase(R.string.s_0_athan_playing, Script.prayer(p))),
                type.readout.copy(color = Palette.Amber, fontWeight = FontWeight.Bold),
                Modifier.weight(1f),
                maxLines = 2,
                digits = false,
            )
            BracketButton(tr(R.string.stop), onClick = { dev.console.launcher.athan.Athan.stop(ctx) }, color = Palette.Amber, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp))
        } }
        Spacer(Modifier.height(8.dp))
    } else if (hero && recent != null) {
        // The prayer's time has come: its name and NOW in the accent, held until about the
        // iqama, with the countdown to the next prayer smaller underneath.
        val bigSize = type.title.fontSize * (if (big) 1.15f else 1f)
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    Script.prayerPhrase(R.string.s_0_now, Script.prayer(recent.first)),
                    style = type.title.copy(color = Palette.Amber, fontWeight = FontWeight.Bold, fontSize = bigSize),
                    maxLines = 1, softWrap = false,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                        minFontSize = type.readout.fontSize,
                        maxFontSize = bigSize,
                        stepSize = 1.sp,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                BasicText(
                    Script.prayerPhrase(R.string.s_0_in_1_2, Script.prayer(next.prayer), Words.span(next.minutesLeft.toInt(), ar, dig)),
                    style = type.readoutLabel.copy(color = Palette.Dim),
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val at = day.times.getValue(recent.first)
                BasicText(Script.prayerPhrase(R.string.at), style = type.readoutLabel.copy(color = Palette.Dim))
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
    } else if (hero) {
        val caption = Script.prayerPhrase(R.string.next_0, Script.prayer(next.prayer))
        val bigText = Script.prayerPhrase(R.string.in_0, Words.span(next.minutesLeft.toInt(), ar, dig))
        val at = next.at
        val alertWaves = when (cfg.alertFor(next.prayer)) { AlertMode.ATHAN -> 2; AlertMode.BEEP -> 1; else -> 0 }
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
                if (soon) {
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
                BasicText(Script.prayerPhrase(R.string.at), style = type.readoutLabel.copy(color = Palette.Dim))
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
            BasicText(tr(R.string.prayer), style = type.readoutLabel)
            Spacer(Modifier.width(8.dp))
            // Steps down a size before it would be cut (small screens, big text).
            BasicText(
                if (recent != null) Script.prayerPhrase(R.string.s_0_now, Script.prayer(recent.first))
                else Script.prayerPhrase(R.string.s_0_in_1, Script.prayer(next.prayer), Words.span(next.minutesLeft.toInt(), ar, dig)),
                style = type.readoutLabel.copy(
                    color = if (recent != null) Palette.Amber else if (soon) Palette.Caution else Palette.Phosphor,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                    minFontSize = type.micro.fontSize,
                    maxFontSize = type.readoutLabel.fontSize,
                    stepSize = 0.5.sp,
                ),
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
        listOf(1f, 0.92f, 0.85f, 0.78f, 0.72f, 0.66f, 0.6f, 0.55f, 0.5f).firstOrNull { k ->
            Prayer.entries.all { pr ->
                val w = measurer.measure(Script.prayer(pr), nameStyle.copy(fontSize = nameStyle.fontSize * k), maxLines = 1, softWrap = false).size.width
                w + (if (cfg.alertFor(pr) == AlertMode.ATHAN || cfg.alertFor(pr) == AlertMode.BEEP) markPx else 0f) <= colPx
            }
        } ?: 0.5f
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
                    // INK has no colour to set the next time apart: print it in reverse. The end padding
                    // keeps a gap to the next time, so on narrow screens with big text the times don't run together.
                    modifier = Modifier.padding(end = 6.dp).then(if (isNext && Palette.ink) Modifier.background(Palette.Amber, Shapes.Tile).padding(horizontal = 3.dp) else Modifier),
                    // Down to below the label size only when the screen is narrow and the text big.
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                        minFontSize = type.micro.fontSize * 0.85f,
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
            // Shrinks a little, then wraps, before it would lose words (small screens, big text).
            FitText(
                listOf("▲ " + tr(R.string.showing_cairo_times)),
                style = type.readoutLabel.copy(color = Palette.Caution),
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
            BracketButton(tr(R.string.use_mine), onClick = onSetLocation, color = Palette.Caution, description = tr(R.string.use_this_phone_s_location_for_prayer_times))
        }
    } else if (inexact) {
        Spacer(Modifier.height(8.dp))
        Tag(tr(R.string.prayer_alerts_may_come_late))
    }
    if (peek) {
        val sunrise = day.sunrise
        val third = remember(today, cfg, now.isBefore(sunrise)) { PrayerCalc.lastThird(now, cfg.lat, cfg.lng, params) }
        Spacer(Modifier.height(8.dp))
        Rule()
        Spacer(Modifier.height(6.dp))
        Row {
            listOf(tr(R.string.sunrise) to sunrise, tr(R.string.last_third_of_the_night) to third).forEach { (label, at) ->
                Column(Modifier.weight(1f)) {
                    FitText(listOf(label), type.readoutLabel, maxLines = 2)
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
                (if (cfg.method == "auto") tr(R.string.auto) + " · " else "") + tr(cfg.resolvedMethod.label) +
                (if (cfg.asrFactor == 2) " · " + tr(R.string.hanafi) else ""),
            style = type.readoutLabel,
        )
        // The qibla with a live compass: runs only while this card is open.
        Spacer(Modifier.height(8.dp))
        Rule()
        Spacer(Modifier.height(8.dp))
        QiblaCard(cfg)
        Spacer(Modifier.height(8.dp))
        val adjusted = Prayer.entries.zip(cfg.offsets).filter { it.second != 0 }
        HudText(
            if (adjusted.isEmpty()) tr(R.string.calculated_on_the_phone_no_minute_adjustment)
            else tr(R.string.calculated_on_the_phone_adjusted_0, adjusted.joinToString(" ") { tr(it.first.short) + (if (it.second > 0) "+" else "") + it.second }),
            style = type.readoutLabel,
        )
    }
}
