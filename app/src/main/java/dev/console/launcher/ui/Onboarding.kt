package dev.console.launcher.ui

import dev.console.launcher.R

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

    Box(Modifier.fillMaxSize().blockTouchesBelow().pane(tr(R.string.setting_up_console)).background(Palette.Canvas).dotGrid()) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr(R.string.sys_setup), style = type.header)
                Spacer(Modifier.weight(1f))
                BasicText(tr(R.string.step_0_1, step + 1, STEPS), style = type.readoutLabel.copy(color = Palette.Amber))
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
                if (step < STEPS - 1) BracketButton(tr(R.string.skip_setup), onClick = vm::finishOnboarding, color = Palette.Faint)
                Spacer(Modifier.weight(1f))
                if (step > 0) {
                    BracketButton(tr(R.string.back), onClick = { go(step - 1) })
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
                            0 -> tr(R.string.begin)
                            STEPS - 1 -> tr(R.string.start)
                            else -> tr(R.string.next)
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
    BasicText(sub, style = type.prose.copy(color = Palette.Dim), modifier = Modifier.backing())
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun WelcomeStep() {
    val type = LocalType.current
    BasicText(tr(R.string.console_2), style = type.clock.copy(color = Palette.Amber), modifier = Modifier.backing())
    BasicText(tr(R.string.launcher), style = type.header.copy(letterSpacing = type.header.letterSpacing * 3), modifier = Modifier.backing())
    Spacer(Modifier.height(28.dp))
    BasicText(
        tr(R.string.a_fast_quiet_home_screen_your_apps_in_tabs_l),
        style = type.prose.copy(fontSize = type.prose.fontSize * 1.15f, lineHeight = type.prose.lineHeight * 1.15f),
        modifier = Modifier.backing(),
    )
    Spacer(Modifier.height(24.dp))
    val rows = listOf(
        tr(R.string.tabs) to tr(R.string.pin_the_apps_you_use_grouped_your_way),
        tr(R.string.search) to tr(R.string.swipe_up_and_type_two_letters),
        tr(R.string.telemetry) to tr(R.string.battery_free_space_and_network_live),
        tr(R.string.prayer) to tr(R.string.five_times_the_next_one_counted_down),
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
            BasicText(v, style = type.prose, modifier = Modifier.weight(1f))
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
    Title(tr(R.string.home_button), tr(R.string.make_console_what_the_home_button_opens_you))
    Row(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusLamp(on = isHome)
        Spacer(Modifier.width(10.dp))
        BasicText(
            if (isHome) tr(R.string.console_is_your_home_app) else tr(R.string.not_yet_the_home_app),
            style = type.chip.copy(color = if (isHome) Palette.Phosphor else Palette.Text),
            modifier = Modifier.weight(1f),
        )
        if (!isHome) BracketButton(tr(R.string.set), onClick = { asked = true; vm.homeAsked = true; actions.requestDefaultHome() }, color = Palette.Amber)
    }
}

@Composable
private fun PrayerStep(vm: LauncherViewModel) {
    val type = LocalType.current
    val prayer by vm.prayer.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.locate()
    }
    Title(tr(R.string.prayer_times), tr(R.string.shown_on_the_home_screen_worked_out_on_the_p))

    Column(Modifier.fillMaxWidth().panel().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.show_prayer_times), style = type.mono, modifier = Modifier.weight(1f))
            Segmented(listOf("on" to tr(R.string.on), "off" to tr(R.string.off)), if (prayer.enabled) "on" else "off", { vm.setPrayerEnabled(it == "on") })
        }
        if (prayer.enabled) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr(R.string.location), style = type.mono)
                    BasicText(
                        if (prayer.located) prayer.placeLabel else tr(R.string.not_set),
                        style = type.readoutLabel.copy(color = if (prayer.located) Palette.Phosphor else Palette.Amber),
                    )
                }
                BracketButton(tr(R.string.use_mine), onClick = {
                    if (vm.hasLocationPermission()) vm.locate() else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }, color = if (prayer.located) Palette.Dim else Palette.Amber)
                BracketButton(tr(R.string.enter), onClick = vm::openCoordPrompt)
            }
            BasicText(
                tr(R.string.use_mine_checks_the_phone_s_rough_location_n),
                style = type.prose.copy(color = Palette.Dim),
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            // Method and Asr are right for most people as they come (AUTO picks by country), so
            // they fold into one line; [CHANGE] opens a plain list instead of ‹ › through 15.
            var adjust by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(tr(R.string.method), style = type.mono)
                    BasicText(
                        (if (prayer.method == "auto") tr(R.string.auto) + " · " else "") + tr(prayer.resolvedMethod.label) +
                            " · " + tr(R.string.asr) + " " + (if (prayer.asrFactor == 2) tr(R.string.hanafi) else tr(R.string.standard)),
                        style = type.readoutLabel.copy(color = Palette.Dim),
                    )
                }
                BracketButton(if (adjust) tr(R.string.done) else tr(R.string.change), onClick = { adjust = !adjust }, color = if (adjust) Palette.Amber else Palette.Dim)
            }
            AnimatedVisibility(visible = adjust) {
                Column(Modifier.padding(top = 6.dp, end = 10.dp)) {
                    val methods = listOf("auto" to tr(R.string.auto_by_country)) + PrayerMethod.entries.map { it.key to tr(it.label) }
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
                        BasicText(tr(R.string.asr), style = type.mono, modifier = Modifier.weight(1f))
                        Segmented(listOf("1" to tr(R.string.standard), "2" to tr(R.string.hanafi)), prayer.asrFactor.toString(), { f -> vm.updatePrayer { it.copy(asrFactor = f.toInt()) } })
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
                    BasicText(tr(R.string.athan_2), style = type.mono)
                    BasicText(
                        when (all) {
                            AlertMode.ATHAN -> tr(R.string.full_athan_built_in_fajr_has_its_own)
                            AlertMode.NOTIFY -> tr(R.string.notification_only)
                            AlertMode.OFF -> tr(R.string.off)
                            else -> tr(R.string.mixed_see_sys_athan)
                        },
                        style = type.readoutLabel.copy(color = if (all == AlertMode.OFF) Palette.Dim else Palette.Phosphor),
                    )
                }
            }
            // Choosing a state, so a segment (brackets are for actions). Mixed (set per prayer in
            // [SYS] → ATHAN) lights none of the three.
            Segmented(
                listOf(AlertMode.OFF to tr(R.string.off), AlertMode.NOTIFY to tr(R.string.notify), AlertMode.ATHAN to tr(R.string.athan_2)),
                all ?: "",
                { m ->
                    vm.updatePrayer { it.copy(alerts = List(5) { m }) }
                    if (m != AlertMode.OFF && !dev.console.launcher.athan.Athan.canNotify(ctx) && android.os.Build.VERSION.SDK_INT >= 33) {
                        notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                Modifier.padding(top = 6.dp),
            )
            if (all != null && all != AlertMode.OFF && !dev.console.launcher.athan.Athan.canExact(ctx)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(tr(R.string.allow_exact_alarms_so_it_plays_on_the_minute), style = type.prose.copy(color = Palette.Amber), modifier = Modifier.weight(1f))
                    BracketButton(tr(R.string.allow), onClick = {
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
            tr(R.string.fine_tune_minutes_to_match_your_masjid_or_ch),
            style = type.prose.copy(color = Palette.Dim),
            modifier = Modifier.backing(),
        )
    }
}

@Composable
private fun LookStep(vm: LauncherViewModel) {
    val type = LocalType.current
    val layout by vm.layout.collectAsStateWithLifecycle()
    val inkLook = Look.of(layout.look).ink
    Title(tr(R.string.look), if (inkLook) tr(R.string.pick_a_look_and_a_comfortable_text_size) else tr(R.string.pick_a_look_an_accent_colour_and_a_comfortab))
    Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 14.dp)) {
        BasicText(tr(R.string.look_0, tr(Look.label(layout.look))), style = type.mono)
        Spacer(Modifier.height(Space.s))
        Segmented(listOf(Look.TELEMETRY.key to tr(R.string.telemetry), Look.INK_AUTO to tr(R.string.ink), Look.PAPER.key to tr(R.string.paper), Look.NIGHT.key to tr(R.string.night)), layout.look, vm::setLook)
        // No colour on an INK page, so nothing to pick.
        if (!inkLook) {
            Spacer(Modifier.height(6.dp))
            BasicText(tr(R.string.accent_0_2, tr(Accent.of(layout.accent).label)), style = type.mono)
            Spacer(Modifier.height(4.dp))
            Row {
                Accent.entries.forEach { a ->
                    AccentSwatch(a, on = a.key == layout.accent, drawn = 34.dp) { vm.setAccent(a.key) }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.text_size) + " · " + tr(textSizeName(layout.textScale)), style = type.mono, modifier = Modifier.weight(1f))
            BracketButton("−", onClick = { vm.setTextScale(layout.textScale - 0.05f) })
            BracketButton("+", onClick = { vm.setTextScale(layout.textScale + 0.05f) })
        }
    }
    Spacer(Modifier.height(18.dp))
    // Live sample of the dock in the chosen accent and text size, labelled so it doesn't
    // read as part of the controls.
    BasicText(tr(R.string.preview), style = type.readoutLabel, modifier = Modifier.padding(bottom = 6.dp).background(Palette.Canvas))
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
    Title(tr(R.string.ready_2), tr(R.string.everything_works_with_a_few_gestures))
    Column(Modifier.fillMaxWidth().panel().padding(horizontal = 14.dp, vertical = 12.dp)) {
        listOf(
            tr(R.string.swipe_up) to tr(R.string.all_apps_and_search),
            tr(R.string.swipe_down) to tr(R.string.notifications_2),
            tr(R.string.swipe_the_dock) to tr(R.string.next_previous_tab_2),
            tr(R.string.tap_an_empty_slot) to tr(R.string.pin_an_app_there),
            tr(R.string.long_press_an_app) to tr(R.string.pin_move_info_uninstall_2),
            tr(R.string.long_press_a_tab) to tr(R.string.rename_rows_delete),
            tr(R.string.sys_2) to tr(R.string.settings_widget_layout),
        ).forEach { (k, v) ->
            Row(Modifier.padding(vertical = 6.dp)) {
                BasicText(k, style = type.monoSmall.copy(color = Palette.Amber), modifier = Modifier.weight(0.9f))
                BasicText(v, style = type.prose, modifier = Modifier.weight(1.1f))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    BasicText(
        tr(R.string.your_first_tab_starts_with_the_phone_s_own_e),
        style = type.prose.copy(color = Palette.Dim),
        modifier = Modifier.backing(),
    )
}
