package dev.console.launcher.ui

import dev.console.launcher.data.AlertMode
import dev.console.launcher.ui.theme.Space
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.runtime.produceState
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

/** The steps by name, shown under the progress bar. */
private val STEP_NAMES = listOf("WELCOME", "HOME", "PRAYER", "LOOK", "GESTURES")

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

    Box(Modifier.fillMaxSize().blockTouchesBelow().pane(tr("Setting up Console")).background(Palette.Canvas).dotGrid()) {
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
            Spacer(Modifier.height(Space.s))
            // Each segment is named, so you know where you are and what's left.
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                STEP_NAMES.forEachIndexed { i, name ->
                    Column(Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(if (i <= step) Palette.Amber else Palette.Line),
                        )
                        Spacer(Modifier.height(Space.xs))
                        BasicText(
                            tr(name),
                            style = type.micro.copy(color = if (i == step) Palette.Amber else if (i < step) Palette.Dim else Palette.Faint),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Space.xl))

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn(MotionSpec.enter()) + slideInHorizontally(MotionSpec.enter()) { it / 10 }) togetherWith fadeOut(MotionSpec.exit())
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

            // The main button sits bottom right, under the thumb (in Arabic too); SKIP is small
            // and out of the way.
            RightThumb { Row(Modifier.padding(top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                if (step < STEPS - 1) BracketButton(tr("SKIP SETUP"), onClick = vm::finishOnboarding, color = Palette.Faint)
                Spacer(Modifier.weight(1f))
                if (step > 0) {
                    BracketButton(tr("BACK"), onClick = { go(step - 1) })
                    Spacer(Modifier.width(Space.xs))
                }
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = 112.dp)
                        .background(Palette.Amber, Shapes.Panel)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            haptics.confirm()
                            if (step < STEPS - 1) go(step + 1) else vm.finishOnboarding()
                        }
                        .padding(horizontal = Space.l, vertical = Space.m),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        when (step) {
                            0 -> tr("BEGIN")
                            STEPS - 1 -> tr("START")
                            else -> tr("NEXT")
                        },
                        style = type.chip.copy(color = Palette.OnTag),
                    )
                }
            } }
        }
    }
}

@Composable
private fun Title(text: String, sub: String) {
    val type = LocalType.current
    BasicText(text, style = type.title.copy(fontWeight = FontWeight.Bold), modifier = Modifier.background(Palette.Canvas))
    Spacer(Modifier.height(10.dp))
    BasicText(sub, style = type.mono.copy(color = Palette.Dim), modifier = Modifier.backing())
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun WelcomeStep() {
    val type = LocalType.current
    BasicText(tr("> CONSOLE"), style = type.clock.copy(color = Palette.Amber), modifier = Modifier.backing())
    BasicText(tr("LAUNCHER"), style = type.header.copy(letterSpacing = type.header.letterSpacing * 3), modifier = Modifier.backing())
    Spacer(Modifier.height(28.dp))
    BasicText(
        tr("A fast, quiet home screen. Your apps in tabs, live phone telemetry, and the day's prayer times at a glance. No feed, no ads, nothing tracked."),
        style = type.mono,
        modifier = Modifier.backing(),
    )
    Spacer(Modifier.height(24.dp))
    val rows = listOf(
        tr("TABS") to tr("Pin the apps you use, grouped your way."),
        tr("SEARCH") to tr("Swipe up and type two letters."),
        tr("TELEMETRY") to tr("Battery, free space and network, live."),
        tr("PRAYER") to tr("Five times, the next one counted down."),
    )
    // The labels' column is as wide as the longest label in this language, so every line
    // starts in the same place in English and in Arabic.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val labelStyle = type.monoSmall.copy(color = Palette.Amber)
    val labelW = remember(rows, labelStyle) {
        with(density) { rows.maxOf { measurer.measure(it.first, labelStyle, softWrap = false, maxLines = 1).size.width }.toDp() + 12.dp }
    }
    rows.forEach { (k, v) ->
        Row(Modifier.padding(vertical = 5.dp).backing()) {
            BasicText(k, style = labelStyle, softWrap = false, modifier = Modifier.width(labelW))
            BasicText(v, style = type.monoSmall.copy(color = Palette.Text), modifier = Modifier.weight(1f))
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
            Segmented(listOf("on" to tr("ON"), "off" to tr("OFF")), if (prayer.enabled) "on" else "off", { vm.setPrayerEnabled(it == "on") })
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
            BasicText(
                tr("USE MINE checks the phone's rough location (no GPS) while home is on screen, for prayer times and the weather. It stays on the phone; only the weather request carries it, rounded to about 1 km."),
                style = type.readoutLabel.copy(color = Palette.Dim),
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            // Method and Asr are right for most people as they come (AUTO picks by country), so
            // they fold into one line; [CHANGE] opens a plain list instead of ‹ › through 15.
            var adjust by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr("METHOD"), style = type.mono)
                    BasicText(
                        (if (prayer.method == "auto") tr("AUTO") + " · " else "") + tr(prayer.resolvedMethod.label) +
                            " · " + tr("ASR") + " " + (if (prayer.asrFactor == 2) tr("HANAFI") else tr("STANDARD")),
                        style = type.readoutLabel.copy(color = Palette.Dim),
                    )
                }
                BracketButton(if (adjust) tr("DONE") else tr("CHANGE"), onClick = { adjust = !adjust }, color = if (adjust) Palette.Amber else Palette.Dim)
            }
            AnimatedVisibility(visible = adjust) {
                Column(Modifier.padding(top = 6.dp, end = 10.dp)) {
                    val methods = listOf("auto" to tr("AUTO · BY COUNTRY")) + PrayerMethod.entries.map { it.key to tr(it.label) }
                    methods.forEach { (key, label) ->
                        val on = prayer.method == key
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton) { vm.updatePrayer { it.copy(method = key) } }
                                .then(if (on) Modifier.background(Palette.AmberWash, Shapes.Tile) else Modifier)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(if (on) "●" else "○", style = type.mono.copy(color = if (on) Palette.Amber else Palette.Faint))
                            Spacer(Modifier.width(10.dp))
                            BasicText(label, style = type.readoutLabel.copy(color = if (on) Palette.Amber else Palette.Text))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(tr("ASR"), style = type.mono, modifier = Modifier.weight(1f))
                        Segmented(listOf("1" to tr("STANDARD"), "2" to tr("HANAFI")), prayer.asrFactor.toString(), { f -> vm.updatePrayer { it.copy(asrFactor = f.toInt()) } })
                    }
                }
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
                            AlertMode.ATHAN -> tr("FULL ATHAN · BUILT IN, FAJR HAS ITS OWN")
                            AlertMode.NOTIFY -> tr("NOTIFICATION ONLY")
                            AlertMode.OFF -> tr("OFF")
                            else -> tr("MIXED · SEE [SYS] → ATHAN")
                        },
                        style = type.readoutLabel.copy(color = if (all == AlertMode.OFF) Palette.Dim else Palette.Phosphor),
                    )
                }
                listOf(AlertMode.OFF to tr("OFF"), AlertMode.NOTIFY to tr("NOTIFY"), AlertMode.ATHAN to tr("ATHAN")).forEach { (m, l) ->
                    BracketButton(l, onClick = {
                        vm.updatePrayer { it.copy(alerts = List(5) { m }) }
                        if (m != AlertMode.OFF && !dev.console.launcher.athan.Athan.canNotify(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }, color = if (all == m) Palette.Amber else Palette.Dim)
                }
            }
            if (all != null && all != AlertMode.OFF && !dev.console.launcher.athan.Athan.canExact(ctx)) {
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
            tr("Fine-tune minutes to match your masjid, or change the method later in [SYS] → PRAYER."),
            style = type.readoutLabel.copy(color = Palette.Dim),
            modifier = Modifier.backing(),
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
        Spacer(Modifier.height(Space.s))
        Segmented(listOf(Look.TELEMETRY.key to tr("TELEMETRY"), Look.INK_AUTO to tr("INK"), Look.PAPER.key to tr("PAPER"), Look.NIGHT.key to tr("NIGHT")), layout.look, vm::setLook)
        // No colour on an INK page, so nothing to pick.
        if (!inkLook) {
            Spacer(Modifier.height(6.dp))
            BasicText(tr("ACCENT · {0}", tr(Accent.of(layout.accent).label)), style = type.mono)
            Spacer(Modifier.height(4.dp))
            Row {
                Accent.entries.forEach { a ->
                    AccentSwatch(a, on = a.key == layout.accent, drawn = 34.dp) { vm.setAccent(a.key) }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr("TEXT SIZE") + " · " + tr(textSizeName(layout.textScale)), style = type.mono, modifier = Modifier.weight(1f))
            BracketButton("−", onClick = { vm.setTextScale(layout.textScale - 0.05f) })
            BracketButton("+", onClick = { vm.setTextScale(layout.textScale + 0.05f) })
        }
    }
    Spacer(Modifier.height(18.dp))
    // Live sample of the dock in the chosen accent and text size, labelled so it doesn't
    // read as part of the controls.
    BasicText(tr("PREVIEW"), style = type.readoutLabel, modifier = Modifier.padding(bottom = 6.dp).background(Palette.Canvas))
    // The real thing: your own tabs and the first row of your first tab, with their icons.
    val index by vm.index.collectAsStateWithLifecycle()
    val tabs = layout.tabs.take(2)
    Row(Modifier.fillMaxWidth().height(42.dp).panel()) {
        tabs.forEachIndexed { i, tab ->
            Box(
                Modifier.weight(1f).height(42.dp).background(if (i == 0) Palette.AmberWash else Palette.Card),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("[${tab.name}]", style = type.chip.copy(color = if (i == 0) Palette.Amber else Palette.Dim), maxLines = 1)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    // During setup the first tab is still empty (it fills with the phone's essentials when
    // setup ends), so the preview shows those essentials rather than four empty slots.
    val essentials by produceState(emptyList<String>()) { value = runCatching { vm.essentialKeys() }.getOrDefault(emptyList()) }
    val own = tabs.firstOrNull()?.slots.orEmpty().take(4)
    val first = (if (own.all { it == null }) essentials.take(4) else own).map { index.resolve(it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until 4) {
            val app = first.getOrNull(i)
            Column(
                Modifier
                    .weight(1f)
                    .height(76.dp)
                    .panel(border = if (i == 0) Palette.LineActive else Palette.Line, fill = if (app == null) Palette.Canvas else Palette.Card),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (app == null) {
                    BasicText("+", style = type.mono.copy(color = Palette.Faint))
                } else {
                    if (IconLook.shown) {
                        AppIcon(app, size = 30.dp, active = i == 0)
                        Spacer(Modifier.height(8.dp))
                    }
                    BasicText(
                        (layout.labels[app.key] ?: app.label).uppercase(),
                        style = type.tileLabel.copy(color = if (i == 0) Palette.Amber else Palette.Text),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

/** A solid patch of page behind text, so the dot grid never runs through the letters. */
private fun Modifier.backing(): Modifier = this.background(Palette.Canvas)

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
        style = type.readoutLabel.copy(color = Palette.Dim),
        modifier = Modifier.backing(),
    )
}
