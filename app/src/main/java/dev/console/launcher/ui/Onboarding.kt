package dev.console.launcher.ui

import androidx.core.net.toUri
import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.console.launcher.data.PrayerMethod
import dev.console.launcher.ui.theme.Accent
import dev.console.launcher.ui.theme.Look
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import java.util.Locale
import dev.console.launcher.i18n.tr

private const val STEPS = 5

/**
 * First-run setup, in the console style: welcome, home app, prayer times, look, and a
 * one-screen guide to the gestures. Every step can be skipped; all of it lives in [SYS] later.
 */
@Composable
fun Onboarding(vm: LauncherViewModel) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val step = vm.onboardingStep
    fun go(s: Int) = vm.updateOnboardingStep(s.coerceIn(0, STEPS - 1))

    BackHandler(enabled = step > 0) { go(step - 1) }

    Box(Modifier.fillMaxSize().background(Palette.Canvas).dotGrid()) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr("SYS·SETUP"), style = type.header)
                Spacer(Modifier.weight(1f))
                BasicText(tr("STEP {0}/{1}", step + 1, STEPS), style = type.readoutLabel.copy(color = Palette.Amber))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(STEPS) { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .background(if (i <= step) Palette.Amber else Palette.Line),
                    )
                }
            }
            Spacer(Modifier.height(28.dp))

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 10 }) togetherWith fadeOut(tween(120))
                },
                modifier = Modifier.weight(1f),
                label = "step",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    when (s) {
                        0 -> WelcomeStep()
                        1 -> HomeStep(vm, onBecameHome = { if (vm.onboardingStep == 1) go(2) })
                        2 -> PrayerStep(vm)
                        3 -> LookStep(vm)
                        else -> GuideStep()
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) BracketButton(tr("BACK"), onClick = { go(step - 1) })
                Spacer(Modifier.weight(1f))
                if (step < STEPS - 1) {
                    BracketButton(tr("SKIP SETUP"), onClick = vm::finishOnboarding)
                    Spacer(Modifier.width(4.dp))
                }
                Box(
                    Modifier
                        .background(Palette.Amber, Shapes.Panel)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            haptics.confirm()
                            if (step < STEPS - 1) go(step + 1) else vm.finishOnboarding()
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    BasicText(
                        when (step) {
                            0 -> tr("BEGIN")
                            STEPS - 1 -> tr("START")
                            else -> tr("NEXT")
                        },
                        style = type.chip.copy(color = Palette.Canvas),
                    )
                }
            }
        }
    }
}

@Composable
private fun Title(text: String, sub: String) {
    val type = LocalType.current
    BasicText(text, style = type.clock.copy(fontSize = type.clock.fontSize * 0.7f, fontWeight = FontWeight.Bold))
    Spacer(Modifier.height(10.dp))
    BasicText(sub, style = type.mono.copy(color = Palette.Dim))
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun WelcomeStep() {
    val type = LocalType.current
    BasicText(tr("> CONSOLE"), style = type.clock.copy(color = Palette.Amber))
    BasicText(tr("LAUNCHER"), style = type.header.copy(letterSpacing = type.header.letterSpacing * 3))
    Spacer(Modifier.height(28.dp))
    BasicText(
        tr("A fast, quiet home screen. Your apps in tabs, live phone telemetry, and the day's prayer times at a glance. No feed, no ads, nothing tracked."),
        style = type.mono,
    )
    Spacer(Modifier.height(24.dp))
    listOf(
        tr("TABS") to tr("Pin the apps you use, grouped your way."),
        tr("SEARCH") to tr("Swipe up and type two letters."),
        tr("TELEMETRY") to tr("Battery, free space and network, live."),
        tr("PRAYER") to tr("Five times, the next one counted down."),
    ).forEach { (k, v) ->
        Row(Modifier.padding(vertical = 5.dp)) {
            BasicText(k.padEnd(10, ' '), style = type.monoSmall.copy(color = Palette.Amber))
            BasicText(v, style = type.monoSmall.copy(color = Palette.Text))
        }
    }
}

@Composable
private fun HomeStep(vm: LauncherViewModel, onBecameHome: () -> Unit) {
    val type = LocalType.current
    val actions = LocalActions.current
    var isHome by remember { mutableStateOf(vm.isDefaultHome()) }
    // Set here, so that coming back from the system dialog moves on by itself (after a beat
    // showing the green lamp). Arriving already set doesn't skip the step.
    var asked by remember { mutableStateOf(vm.homeAsked) }
    LifecycleResumeEffect(Unit) {
        isHome = vm.isDefaultHome()
        onPauseOrDispose { }
    }
    LaunchedEffect(isHome, asked) {
        if (isHome && asked) {
            vm.homeAsked = false
            kotlinx.coroutines.delay(700)
            onBecameHome()
        }
    }
    Title(tr("HOME BUTTON"), tr("Make Console what the Home button opens. You can switch back any time in your phone's settings."))
    Row(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusLamp(on = isHome)
        Spacer(Modifier.width(10.dp))
        BasicText(
            if (isHome) tr("CONSOLE IS YOUR HOME APP") else tr("NOT YET THE HOME APP"),
            style = type.chip.copy(color = if (isHome) Palette.Phosphor else Palette.Text),
            modifier = Modifier.weight(1f),
        )
        if (!isHome) BracketButton(tr("SET"), onClick = { asked = true; vm.homeAsked = true; actions.requestDefaultHome() }, color = Palette.Amber)
    }
}

@Composable
private fun PrayerStep(vm: LauncherViewModel) {
    val type = LocalType.current
    val prayer by vm.prayer.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.locate()
    }
    Title(tr("PRAYER TIMES"), tr("Shown on the home screen, worked out on the phone. Turn them off if you don't need them."))

    Column(Modifier.fillMaxWidth().panel().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr("SHOW PRAYER TIMES"), style = type.mono, modifier = Modifier.weight(1f))
            BracketButton(tr("ON"), onClick = { vm.setPrayerEnabled(true) }, color = if (prayer.enabled) Palette.Amber else Palette.Dim)
            BracketButton(tr("OFF"), onClick = { vm.setPrayerEnabled(false) }, color = if (!prayer.enabled) Palette.Amber else Palette.Dim)
        }
        if (prayer.enabled) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr("LOCATION"), style = type.mono)
                    BasicText(
                        if (prayer.located) prayer.placeLabel else tr("NOT SET"),
                        style = type.readoutLabel.copy(color = if (prayer.located) Palette.Phosphor else Palette.Amber),
                    )
                }
                BracketButton(tr("USE MINE"), onClick = {
                    if (vm.hasLocationPermission()) vm.locate() else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }, color = if (prayer.located) Palette.Dim else Palette.Amber)
                BracketButton(tr("ENTER"), onClick = vm::openCoordPrompt)
            }
            Spacer(Modifier.height(6.dp))
            val methods = listOf("auto") + PrayerMethod.entries.map { it.key }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr("METHOD"), style = type.mono)
                    BasicText(
                        (if (prayer.method == "auto") tr("AUTO · ") else "") + tr(prayer.resolvedMethod.label),
                        style = type.readoutLabel.copy(color = Palette.Dim),
                    )
                }
                BracketButton("‹", onClick = { vm.updatePrayer { it.copy(method = methods[(methods.indexOf(it.method).coerceAtLeast(0) - 1 + methods.size) % methods.size]) } })
                BracketButton("›", onClick = { vm.updatePrayer { it.copy(method = methods[(methods.indexOf(it.method).coerceAtLeast(0) + 1) % methods.size]) } })
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr("ASR"), style = type.mono, modifier = Modifier.weight(1f))
                BracketButton(tr("STANDARD"), onClick = { vm.updatePrayer { it.copy(asrFactor = 1) } }, color = if (prayer.asrFactor == 1) Palette.Amber else Palette.Dim)
                BracketButton(tr("HANAFI"), onClick = { vm.updatePrayer { it.copy(asrFactor = 2) } }, color = if (prayer.asrFactor == 2) Palette.Amber else Palette.Dim)
            }
        }
    }
    if (prayer.enabled) {
        Spacer(Modifier.height(10.dp))
        // Athan for all five prayers in one choice; per-prayer control lives in [SYS] → ATHAN.
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val all = prayer.alerts.distinct().singleOrNull()
        Column(Modifier.fillMaxWidth().panel().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr("ATHAN"), style = type.mono)
                    BasicText(
                        when (all) {
                            "athan" -> tr("FULL ATHAN · BUILT IN, FAJR HAS ITS OWN")
                            "notify" -> tr("NOTIFICATION ONLY")
                            "off" -> tr("OFF")
                            else -> tr("MIXED · SEE [SYS] → ATHAN")
                        },
                        style = type.readoutLabel.copy(color = if (all == "off") Palette.Dim else Palette.Phosphor),
                    )
                }
                listOf("off" to tr("OFF"), "notify" to tr("NOTIFY"), "athan" to tr("ATHAN")).forEach { (m, l) ->
                    BracketButton(l, onClick = {
                        vm.updatePrayer { it.copy(alerts = List(5) { m }) }
                        if (m != "off" && !dev.console.launcher.athan.Athan.canNotify(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }, color = if (all == m) Palette.Amber else Palette.Dim)
                }
            }
            if (all != null && all != "off" && !dev.console.launcher.athan.Athan.canExact(ctx)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(tr("ALLOW EXACT ALARMS SO IT PLAYS ON THE MINUTE"), style = type.readoutLabel.copy(color = Palette.Amber), modifier = Modifier.weight(1f))
                    BracketButton(tr("ALLOW"), onClick = {
                        runCatching {
                            ctx.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, ("package:" + ctx.packageName).toUri())
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }, color = Palette.Amber)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 12.dp)) {
            PrayerStrip(prayer)
        }
        Spacer(Modifier.height(8.dp))
        BasicText(
            tr("Fine-tune minutes to match your mosque, or change the method later in [SYS] → PRAYER."),
            style = type.readoutLabel.copy(color = Palette.Faint),
        )
    }
}

@Composable
private fun LookStep(vm: LauncherViewModel) {
    val type = LocalType.current
    val layout by vm.layout.collectAsStateWithLifecycle()
    val inkLook = Look.of(layout.look).ink
    Title(tr("LOOK"), if (inkLook) tr("Pick a look and a comfortable text size.") else tr("Pick a look, an accent colour and a comfortable text size."))
    Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 14.dp)) {
        BasicText(tr("LOOK · {0}", tr(Look.label(layout.look))), style = type.mono)
        Row {
            listOf("telemetry" to tr("TELEMETRY"), "ink" to tr("INK"), "paper" to tr("PAPER"), "night" to tr("NIGHT")).forEach { (k, l) ->
                BracketButton(l, onClick = { vm.setLook(k) }, color = if (layout.look == k) Palette.Amber else Palette.Dim)
            }
        }
        // No colour on an INK page, so nothing to pick.
        if (!inkLook) {
            Spacer(Modifier.height(6.dp))
            BasicText(tr("ACCENT · {0}", tr(Accent.of(layout.accent).label)), style = type.mono)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Accent.entries.forEach { a ->
                    val on = a.key == layout.accent
                    Box(
                        Modifier
                            .size(34.dp)
                            .background(a.color, Shapes.Tile)
                            .border(if (on) 2.dp else 0.dp, if (on) Palette.Text else Palette.Canvas, Shapes.Tile)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.setAccent(a.key) },
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr("TEXT SIZE · ×") + "%.2f".format(Locale.US, layout.textScale), style = type.mono, modifier = Modifier.weight(1f))
            BracketButton("−", onClick = { vm.setTextScale(layout.textScale - 0.05f) })
            BracketButton("+", onClick = { vm.setTextScale(layout.textScale + 0.05f) })
        }
    }
    Spacer(Modifier.height(18.dp))
    // Live sample of the dock in the chosen accent and text size, labelled so it doesn't
    // read as part of the controls.
    BasicText(tr("PREVIEW"), style = type.readoutLabel, modifier = Modifier.padding(bottom = 6.dp))
    Row(Modifier.fillMaxWidth().height(42.dp).panel()) {
        listOf(tr("HOME"), tr("WORK")).forEachIndexed { i, name ->
            Box(
                Modifier.weight(1f).height(42.dp).background(if (i == 0) Palette.AmberWash else Palette.Card),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("[$name]", style = type.chip.copy(color = if (i == 0) Palette.Amber else Palette.Dim))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(tr("PHONE"), tr("CAMERA"), tr("MESSAGES"), tr("CLOCK")).forEachIndexed { i, name ->
            Column(
                Modifier
                    .weight(1f)
                    .height(76.dp)
                    .panel(border = if (i == 0) Palette.LineActive else Palette.Line),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(name.take(1), style = type.readout.copy(fontSize = type.readout.fontSize * 1.6f, color = if (i == 0) Palette.Amber else Palette.Text))
                Spacer(Modifier.height(6.dp))
                BasicText(name, style = type.tileLabel.copy(color = if (i == 0) Palette.Amber else Palette.Text), maxLines = 1)
            }
        }
    }
}

@Composable
private fun GuideStep() {
    val type = LocalType.current
    Title(tr("READY_"), tr("Everything works with a few gestures."))
    Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 12.dp)) {
        listOf(
            tr("SWIPE UP") to tr("All apps and search"),
            tr("SWIPE DOWN") to tr("Notifications"),
            tr("SWIPE THE DOCK") to tr("Next / previous tab"),
            tr("TAP AN EMPTY SLOT") to tr("Pin an app there"),
            tr("LONG-PRESS AN APP") to tr("Pin, move, info, uninstall"),
            tr("LONG-PRESS A TAB") to tr("Rename, rows, delete"),
            tr("[SYS]") to tr("Settings, widget, layout"),
        ).forEach { (k, v) ->
            Row(Modifier.padding(vertical = 6.dp)) {
                BasicText(k, style = type.monoSmall.copy(color = Palette.Amber), modifier = Modifier.weight(0.9f))
                BasicText(v, style = type.monoSmall.copy(color = Palette.Text), modifier = Modifier.weight(1.1f))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    BasicText(
        tr("Your first tab starts with the phone's own essentials. Long-press to change them."),
        style = type.readoutLabel.copy(color = Palette.Faint),
    )
}
