package dev.console.launcher.ui

import dev.console.launcher.R

import dev.console.launcher.data.AlertMode
import dev.console.launcher.ui.theme.Space
import androidx.core.net.toUri
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.selection.selectable
import dev.console.launcher.athan.Athan
import dev.console.launcher.data.ALERT_MODES
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import dev.console.launcher.data.HighLatRule
import dev.console.launcher.data.Hijri
import dev.console.launcher.data.Prayer
import dev.console.launcher.data.PrayerMethod
import dev.console.launcher.ui.theme.Accent
import dev.console.launcher.ui.theme.Look
import dev.console.launcher.ui.theme.Shapes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.console.launcher.data.AppIndex
import dev.console.launcher.data.BackupFile
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import java.time.LocalDate
import java.util.Locale
import dev.console.launcher.i18n.Script
import dev.console.launcher.i18n.tr
import dev.console.launcher.data.Weather

// Settings rows and helpers: groups, sections, lines, and the jump to a row. Split from SettingsPanel.kt.

/** Text size by name, as people think of it: ×1.15 is LARGE. */
internal fun textSizeName(scale: Float): String = when {
    scale < 0.93f -> "SMALL"
    scale < 1.07f -> "NORMAL"
    scale < 1.22f -> "LARGE"
    else -> "LARGER"
}

/** A two-way setting: [ON | OFF], the current one lit. */
@Composable
internal fun OnOff(on: Boolean, set: (Boolean) -> Unit) =
    Segmented(listOf("on" to tr(R.string.on), "off" to tr(R.string.off)), if (on) "on" else "off", { set(it == "on") })

/** The four athan choices, in order of how much they do. */
/**
 * A preset's name. English keeps MINIMAL / CONSOLE; Arabic has its own names, kept apart from
 * the app's name (CONSOLE).
 */
internal fun presetName(p: dev.console.launcher.data.HomePreset): String = when (p) {
    dev.console.launcher.data.HomePreset.MINIMAL -> tr(R.string.preset_minimal)
    dev.console.launcher.data.HomePreset.CONSOLE -> tr(R.string.preset_console)
}

internal fun alertChoices() = ALERT_MODES.map { it to tr(it.uppercase(Locale.US)) }

/** Microseconds as "0.42 ms". */
internal fun ms(us: Long): String = "%.2f ms".format(Locale.US, us / 1000.0)

internal fun cycle(list: List<String>, current: String, step: Int): String {
    val i = list.indexOf(current).coerceAtLeast(0)
    return list[(i + step + list.size) % list.size]
}

internal fun openSetting(ctx: Context, action: String, packageUri: Boolean = false) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (packageUri) intent.data = ("package:" + ctx.packageName).toUri()
    runCatching { ctx.startActivity(intent) }.onFailure {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ("package:" + ctx.packageName).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

// One group open at a time keeps settings short: opening one closes the others.
internal fun Set<String>.toggle(k: String) = if (k in this) this - k else setOf(k)

/** A collapsible group of sections: ▸ TITLE / one-line summary of what's inside. */
@Composable
internal fun Group(title: String, summary: String, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                // The CI journeys open groups by this tag: the summary line changes when a group opens.
                .testTag("group:$title")
                .panel(border = if (open) Palette.Amber.copy(alpha = 0.45f) else Palette.Line)
                .clickable(role = Role.Button, onClickLabel = if (open) tr(R.string.collapse) else tr(R.string.expand)) {
                    haptics.tap()
                    onToggle()
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(if (open) "▾" else "▸", style = type.mono.copy(color = Palette.Amber))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(title, style = type.chip.copy(color = if (open) Palette.Amber else Palette.Text))
                Spacer(Modifier.height(2.dp))
                // Wraps rather than ending in "…".
                BasicText(uiDigits(summary), style = type.readoutLabel)
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(MotionSpec.enter()) + fadeIn(MotionSpec.fast()),
            exit = shrinkVertically(MotionSpec.exit()) + fadeOut(MotionSpec.exit()),
        ) {
            // The group's header is the title: a section named like its group doesn't repeat it.
            androidx.compose.runtime.CompositionLocalProvider(LocalGroupTitle provides title) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
            }
        }
    }
}

@Composable
internal fun Section(title: String, jump: String? = null, content: @Composable () -> Unit) {
    val type = LocalType.current
    val repeat = title == LocalGroupTitle.current
    Column(Modifier.fillMaxWidth().jumpTarget(jump).panel().padding(start = 14.dp, end = 4.dp, top = if (repeat) 6.dp else 12.dp, bottom = 8.dp)) {
        if (!repeat) {
            BasicText(title, style = type.header)
            Spacer(Modifier.height(6.dp))
        }
        content()
    }
}

private val LocalGroupTitle = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** Rows a settings search can land on ([SettingsJump]): scrolled into view and lit for a moment. */
object SettingsJump {
    var target by mutableStateOf<String?>(null)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Modifier.jumpTarget(jump: String?): Modifier {
    if (jump == null) return this
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(jump) {
        androidx.compose.runtime.snapshotFlow { SettingsJump.target }.collect { t ->
            if (t == jump) {
                SettingsJump.target = null
                kotlinx.coroutines.delay(320) // let the group finish opening
                bring.bringIntoView()
                lit = true
                kotlinx.coroutines.delay(1800)
                lit = false
            }
        }
    }
    return this.bringIntoViewRequester(bring)
        .then(if (lit) Modifier.border(1.dp, Palette.Amber, Shapes.Panel) else Modifier)
}

@Composable
internal fun Line(
    label: String,
    value: String,
    ok: Boolean,
    valueColorDim: Boolean = false,
    jump: String? = null,
    /** The value only needs you when this is true (red); otherwise not-ok is just grey. */
    needsYou: Boolean = !ok && !valueColorDim,
    action: (@Composable () -> Unit)? = null,
) {
    val type = LocalType.current
    // Green says "on / working", red says "needs you"; a description is plain grey.
    val valueColor = when {
        valueColorDim -> Palette.Dim
        ok -> Palette.Phosphor
        needsYou -> Palette.Alert
        else -> Palette.Dim
    }
    // Label and control side by side; a value that doesn't fit beside the control gets the
    // whole row width under the label (it never runs under the switch). When the control
    // itself would take more than 60% of the row (four looks, large text, a narrow phone), it
    // drops below the label instead of squeezing it to a letter a line.
    // TalkBack: the label and its value are one stop ("Haptics, on"), and the row's buttons
    // say what they change ("Haptics: off").
    androidx.compose.runtime.CompositionLocalProvider(LocalRowLabel provides label) {
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().jumpTarget(jump).padding(vertical = 2.dp),
            content = {
                // One digit rule: Arabic digits throughout when the app is in Arabic.
                BasicText(
                    uiDigits(label),
                    style = type.mono.copy(fontSize = type.mono.fontSize),
                    modifier = Modifier.padding(top = 6.dp, bottom = if (value.isEmpty()) 6.dp else 0.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (value.isEmpty()) label else "$label, $value"
                        },
                )
                BasicText(
                    uiDigits(value),
                    style = type.readoutLabel.copy(color = valueColor),
                    modifier = Modifier.padding(bottom = if (value.isEmpty()) 0.dp else 6.dp).clearAndSetSemantics { },
                )
                if (action != null) Row(verticalAlignment = Alignment.CenterVertically) { action() }
            },
        ) { measurables, constraints ->
            // placeRelative mirrors for Arabic: label on the start side, control on the end side.
            val w = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val act = measurables.getOrNull(2)?.measure(loose.copy(maxWidth = w))
            val stacked = act != null && act.width > w * 0.6f
            val besideMax = if (act == null || stacked) w else (w - act.width).coerceAtLeast(0)
            val lab = measurables[0].measure(loose.copy(maxWidth = besideMax))
            // The value stays beside the control only when it fits there on one line.
            val valueBeside = act == null || stacked || measurables[1].maxIntrinsicWidth(Int.MAX_VALUE) <= besideMax
            val vals = measurables[1].measure(loose.copy(maxWidth = if (valueBeside) besideMax else w))
            if (stacked) {
                val h = lab.height + vals.height + act!!.height
                layout(w, h) {
                    lab.placeRelative(0, 0)
                    vals.placeRelative(0, lab.height)
                    act.placeRelative(w - act.width, lab.height + vals.height)
                }
            } else if (valueBeside) {
                val text = lab.height + vals.height
                val h = maxOf(text, act?.height ?: 0)
                layout(w, h) {
                    lab.placeRelative(0, (h - text) / 2)
                    vals.placeRelative(0, (h - text) / 2 + lab.height)
                    act?.let { it.placeRelative(w - it.width, (h - it.height) / 2) }
                }
            } else {
                // Label and control on the first line, the value full width under both.
                val top = maxOf(lab.height, act!!.height)
                layout(w, top + vals.height) {
                    lab.placeRelative(0, (top - lab.height) / 2)
                    act.placeRelative(w - act.width, (top - act.height) / 2)
                    vals.placeRelative(0, top)
                }
            }
        }
    }
}

/**
 * The one place, for prayer times and the weather alike: AUTO follows the phone, KEEP THIS
 * PLACE stops there, ENTER takes typed coordinates. Shown in PRAYER & ATHAN and in WEATHER.
 */
@Composable
internal fun PlaceLine(vm: LauncherViewModel, prayer: dev.console.launcher.data.PrayerConfig, jump: String, askLocation: () -> Unit) {
    val canLocate = vm.hasLocationPermission()
    Line(
        tr(R.string.location),
        when {
            !prayer.located && !prayer.autoLocate -> tr(R.string.not_set_using_cairo)
            prayer.autoLocate && !canLocate -> tr(R.string.auto_needs_location_access)
            prayer.autoLocate && !prayer.located -> tr(R.string.follows_you_cairo_until_the_first_location_c)
            prayer.autoLocate -> tr(R.string.auto_0, prayer.placeLabel)
            else -> tr(R.string.fixed_0, prayer.placeLabel)
        },
        ok = prayer.located && (!prayer.autoLocate || canLocate),
        needsYou = (!prayer.located && !prayer.autoLocate) || (prayer.autoLocate && !canLocate),
        jump = jump,
    ) {
        if (prayer.autoLocate && !canLocate) {
            BracketButton(tr(R.string.allow), onClick = askLocation, color = Palette.Amber)
        } else if (prayer.autoLocate) {
            BracketButton(tr(R.string.keep_this_place), onClick = { vm.setAutoLocate(false) })
        } else {
            BracketButton(tr(R.string.auto), onClick = { if (canLocate) vm.setAutoLocate(true) else askLocation() }, color = Palette.Amber)
        }
        BracketButton(tr(R.string.enter), onClick = vm::openCoordPrompt)
    }
}
