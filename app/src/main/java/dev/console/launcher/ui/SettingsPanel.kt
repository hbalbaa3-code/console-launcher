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

@Composable
fun SettingsPanel(vm: LauncherViewModel, index: AppIndex) {
    AnimatedVisibility(
        visible = vm.settingsOpen,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { it / 14 },
        exit = fadeOut(MotionSpec.exit()),
    ) {
        BackHandler { vm.closeSettings() }
        SettingsContent(vm, index)
    }
}

@Composable
private fun SettingsContent(vm: LauncherViewModel, index: AppIndex) {
    val type = LocalType.current
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val slot = rememberWidgetSlot()
    val widget by slot.state.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val prayer by vm.prayer.collectAsStateWithLifecycle()
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Both ways in ([ALLOW], [AUTO]) mean "follow the phone".
        if (granted) vm.setAutoLocate(true)
        else vm.showFlash(tr(R.string.location_denied_using_0, prayer.placeLabel), alert = true)
    }
    val askLocation = { locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }

    var isHome by remember { mutableStateOf(vm.isDefaultHome()) }
    var backups by remember { mutableStateOf<List<BackupFile>>(emptyList()) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var refresh by remember { mutableStateOf(0) }

    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val athanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importAthan(uri, fajr = false)
    }
    val fajrPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importAthan(uri, fajr = true)
    }
    var exact by remember { mutableStateOf(Athan.canExact(ctx)) }
    var canNotify by remember { mutableStateOf(Athan.canNotify(ctx)) }
    var batteryRestricted by remember { mutableStateOf(dev.console.launcher.athan.AthanLog.batteryRestricted(ctx)) }
    val autostartBrand = remember { dev.console.launcher.data.Oem.autostartBrand(android.os.Build.MANUFACTURER, android.os.Build.BRAND) }
    var athanLog by remember { mutableStateOf(dev.console.launcher.athan.AthanLog.read(ctx)) }
    val playing by Athan.playing.collectAsStateWithLifecycle()
    val previewTag by Athan.previewTag.collectAsStateWithLifecycle()
    val armed by Athan.armed.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        exact = Athan.canExact(ctx)
        canNotify = Athan.canNotify(ctx)
        batteryRestricted = dev.console.launcher.athan.AthanLog.batteryRestricted(ctx)
        Athan.schedule(ctx, prayer)
        athanLog = dev.console.launcher.athan.AthanLog.read(ctx)
        isHome = vm.isDefaultHome()
        onPauseOrDispose { }
    }
    // Re-read after any action; the status flash marks when async work has finished.
    LaunchedEffect(refresh, vm.flash?.id) {
        backups = vm.backups()
        cacheBytes = vm.iconCacheBytes()
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importFrom(uri)
            refresh++
        }
    }

    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    // HOME starts open (PRAYER instead while it has no location). One group is open at a time.
    // Remembered for the session: [SYS] opens as you left it.
    var openGroups by remember { mutableStateOf(vm.sysGroups ?: if (prayer.located) setOf("home") else setOf("prayer")) }
    LaunchedEffect(openGroups) { vm.sysGroups = openGroups }
    val weather by vm.weather.collectAsStateWithLifecycle()

    // The list runs the full height and scrolls under a soft fade at each edge, so no panel is
    // ever cut off by a hard line. CLOSE floats bottom right, under the thumb, just above the
    // navigation bar; the list ends with room to scroll clear of it.
    Box(
        Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .pane(tr(R.string.settings_2))
            .background(Palette.Canvas)
            .systemBarsPadding(),
    ) {
        // The list stops above a band kept for the close key, so the key never sits on a row.
        val keyBand = 48.dp + Space.s * 2
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = keyBand)
                .verticalScroll(rememberScrollState())
                .padding(start = Space.l, end = Space.l, top = Space.l, bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(tr(R.string.sys_config), style = type.header.copy(color = Palette.Amber))
                Spacer(Modifier.weight(1f))
                BracketButton(tr(R.string.close), onClick = vm::closeSettings)
            }

            val generalOpen = "general" in openGroups
            Group(
                tr(R.string.general),
                if (generalOpen) tr(R.string.language_haptics_hand_gestures)
                else listOf(
                    when (dev.console.launcher.i18n.I18n.setting) { "ar" -> tr(R.string.lang_name_arabic); "en" -> tr(R.string.lang_name_english); else -> tr(R.string.auto) },
                    tr(R.string.haptics) + " " + (if (layout.haptics) tr(R.string.on) else tr(R.string.off)),
                ).joinToString(" · "),
                open = generalOpen, onToggle = { openGroups = openGroups.toggle("general") },
            ) {
                Section(tr(R.string.general)) {
                    Line(tr(R.string.language), when (dev.console.launcher.i18n.I18n.setting) { "ar" -> tr(R.string.lang_name_arabic); "en" -> tr(R.string.lang_name_english); else -> tr(R.string.auto_follows_phone) }, ok = true, valueColorDim = true, jump = "language") {
                        Segmented(listOf("auto" to tr(R.string.auto), "en" to tr(R.string.lang_short_english), "ar" to tr(R.string.lang_short_arabic)), dev.console.launcher.i18n.I18n.setting, { dev.console.launcher.i18n.I18n.set(ctx, it) })
                    }
                    Line(tr(R.string.haptics), if (layout.haptics) tr(R.string.ticks_clicks_confirms) else tr(R.string.off), ok = layout.haptics, valueColorDim = true, jump = "haptics") {
                        OnOff(layout.haptics) { vm.setHaptics(it) }
                    }
                }
                Section(tr(R.string.hand), jump = "hand") {
                    Line(tr(R.string.used_with), if (layout.hand == "left") tr(R.string.left_hand) else tr(R.string.right_hand), ok = true, valueColorDim = true) {
                        Segmented(listOf("left" to tr(R.string.left), "right" to tr(R.string.right)), layout.hand, { vm.setHand(it) })
                    }
                    Line(
                        tr(R.string.app_list),
                        if (layout.thumbList) tr(R.string.names_on_the_thumb_s_side) else tr(R.string.names_where_reading_starts),
                        ok = true, valueColorDim = true,
                    ) {
                        Segmented(listOf("thumb" to tr(R.string.thumb), "reading" to tr(R.string.reading)), if (layout.thumbList) "thumb" else "reading", { vm.setThumbList(it == "thumb") })
                    }
                    BasicText(
                        tr(R.string.the_letter_strip_in_the_app_list_sits_on_thi),
                        style = type.prose.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }
                Section(tr(R.string.gestures), jump = "gestures") {
                    listOf(
                        tr(R.string.swipe_up) to tr(R.string.app_drawer),
                        tr(R.string.swipe_down) to tr(R.string.notifications),
                        tr(R.string.swipe_dock) to tr(R.string.next_previous_tab),
                        tr(R.string.long_press_tab) to tr(R.string.rename_rows_move_delete),
                        tr(R.string.tap_by_tabs) to tr(R.string.new_tab),
                        tr(R.string.tap_empty_slot) to tr(R.string.assign_app),
                        tr(R.string.long_press_app) to tr(R.string.pin_move_info_uninstall),
                        tr(R.string.enter_in_search) to tr(R.string.runs_the_marked_row),
                        tr(R.string.home_button) to tr(R.string.reset_to_dock),
                    ).forEach { (k, v) -> Line(k, v, ok = true, valueColorDim = true) }
                }

            }

            val homeOpen = "home" in openGroups
            Group(tr(R.string.home), if (homeOpen) tr(R.string.default_launcher_sections_hidden_apps_widget) else (if (isHome) tr(R.string.your_home_app) else tr(R.string.not_your_home_app_yet)) + " · " + (dev.console.launcher.data.HomePreset.matching(layout)?.let { presetName(it) } ?: tr(R.string.custom)), open = homeOpen, onToggle = { openGroups = openGroups.toggle("home") }) {
                Section(tr(R.string.home)) {
                    Line(tr(R.string.default_launcher), if (isHome) tr(R.string.active) else tr(R.string.inactive), ok = isHome) {
                        BracketButton(tr(R.string.set), onClick = actions::requestDefaultHome, color = if (isHome) Palette.Dim else Palette.Amber)
                    }
                    Line(tr(R.string.auto_launch), if (layout.autoLaunch) tr(R.string.opens_the_one_match_by_itself) else tr(R.string.enter_or_tap_to_open), ok = layout.autoLaunch, valueColorDim = true, jump = "autolaunch") {
                        OnOff(layout.autoLaunch) { vm.setAutoLaunch(it) }
                    }
                    Line(
                        tr(R.string.scratchpad_maths),
                        if (layout.scratchMath) tr(R.string.s_245_18_4410_rate_450_sum_total) else tr(R.string.off),
                        ok = layout.scratchMath, valueColorDim = true,
                    ) {
                        OnOff(layout.scratchMath) { vm.setScratchMath(it) }
                    }
                    Line(
                        tr(R.string.battery_space_network),
                        if (layout.quietStatus) tr(R.string.on_home_only_when_one_needs_you) else tr(R.string.always_on_home),
                        ok = true, valueColorDim = true, jump = "quiet",
                    ) {
                        Segmented(
                            listOf("quiet" to tr(R.string.when_needed), "always" to tr(R.string.always)),
                            if (layout.quietStatus) "quiet" else "always",
                            { vm.setQuietStatus(it == "quiet") },
                        )
                    }
                    Line(tr(R.string.frequent_row), if (layout.frequentRow) tr(R.string.s_4_most_used_fades_over_a_week) else tr(R.string.off), ok = layout.frequentRow, valueColorDim = true) {
                        OnOff(layout.frequentRow) { vm.setFrequentRow(it) }
                    }
                }

                Section(tr(R.string.home_layout)) {
                    val preset = dev.console.launcher.data.HomePreset.matching(layout)
                    Line(tr(R.string.preset), preset?.let { presetName(it) } ?: tr(R.string.custom), ok = true, valueColorDim = true, jump = "layout") {
                        Segmented(
                            dev.console.launcher.data.HomePreset.entries.map { it.key to presetName(it) },
                            preset?.key ?: "",
                            { k -> dev.console.launcher.data.HomePreset.entries.firstOrNull { it.key == k }?.let(vm::applyPreset) },
                        )
                    }
                    BasicText(
                        tr(R.string.minimal_clock_prayer_and_dock_console_adds_t),
                        style = type.prose.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                    dev.console.launcher.data.HomeSection.entries.forEach { sec ->
                        val shown = sec.key !in layout.hidden
                        // A state, so a segment (brackets are for actions): the lit side is how it is now.
                        Line(tr(sec.label), "", ok = shown) {
                            Segmented(listOf("shown" to tr(R.string.shown), "hidden" to tr(R.string.hidden)), if (shown) "shown" else "hidden", { vm.setSectionHidden(sec, it == "hidden") })
                        }
                    }
                }

                Section(tr(R.string.hidden_apps), jump = "hiddenapps") {
                    if (layout.hiddenApps.isEmpty()) {
                        Line(tr(R.string.hidden_apps), tr(R.string.none_long_press_an_app_hide_from_list), ok = true, valueColorDim = true)
                    } else {
                        // Hidden apps by name; one since uninstalled shows its package, still undoable.
                        layout.hiddenApps.map { k -> k to (index.resolve(k)?.let { vm.labelFor(it).uppercase() } ?: k.substringBefore('/')) }
                            .sortedBy { it.second }
                            .forEach { (k, name) ->
                                Line(name, "", ok = true) {
                                    BracketButton(tr(R.string.show), onClick = { vm.unhideKey(k) })
                                }
                            }
                    }
                    BasicText(
                        tr(R.string.hidden_apps_stay_out_of_the_list_and_the_fre),
                        style = type.prose.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }

                Section(tr(R.string.widget)) {
                    if (widget.id == null) {
                        Line(tr(R.string.home_widget), tr(R.string.none_e_g_prayer_times), ok = true, valueColorDim = true, jump = "widget") {
                            BracketButton(tr(R.string.add), onClick = vm::openWidgetPicker, color = Palette.Amber)
                        }
                    } else {
                        Line(tr(R.string.home_widget), tr(R.string.s_0_dp_tall, widget.heightDp), ok = true, jump = "widget") {
                            BracketButton("−", onClick = { slot.resize(-20) })
                            BracketButton("+", onClick = { slot.resize(+20) })
                        }
                        Line("", "", ok = true) {
                            BracketButton(tr(R.string.replace), onClick = vm::openWidgetPicker)
                            BracketButton(tr(R.string.remove), onClick = slot::remove, color = Palette.Alert)
                        }
                    }
                }
            }

            val inkLook = Look.of(layout.look).ink
            val lookOpen = "look" in openGroups
            // Closed, a group says how it is set: "TELEMETRY · AMBER · ×1.15".
            val lookNow = listOfNotNull(
                tr(mapOf(Look.TELEMETRY.key to "TELEMETRY", Look.INK_AUTO to "INK", Look.PAPER.key to "PAPER", Look.NIGHT.key to "NIGHT")[layout.look] ?: "TELEMETRY"),
                if (inkLook) null else tr(Accent.of(layout.accent).label),
                tr(textSizeName(layout.textScale)),
            ).joinToString(" · ")
            Group(tr(R.string.look), if (lookOpen) (if (inkLook) tr(R.string.look_icons_clock_text_motion) else tr(R.string.look_accent_icons_clock_text_motion)) else lookNow, open = lookOpen, onToggle = { openGroups = openGroups.toggle("look") }) {
                Section(tr(R.string.look)) {
                    // The prayer widget can be Arabic in an English launcher (or the other way round).
                    val pv = Script.setting(Script.Item.PRAYER)
                    Line(
                        tr(R.string.prayer_widget),
                        when (pv) {
                            "ar" -> tr(R.string.prayer_sample_arabic)
                            "en" -> tr(R.string.prayer_sample_english)
                            else -> tr(R.string.auto_follows_language)
                        },
                        ok = true, valueColorDim = pv == "auto",
                    ) {
                        Segmented(listOf("auto" to tr(R.string.auto), "en" to tr(R.string.lang_short_english), "ar" to tr(R.string.lang_short_arabic)), pv, { Script.set(ctx, Script.Item.PRAYER, it) })
                    }
                    Line(tr(R.string.look), tr(Look.label(layout.look)), ok = true, valueColorDim = true, jump = "look") {
                        Segmented(listOf(Look.TELEMETRY.key to tr(R.string.telemetry), Look.INK_AUTO to tr(R.string.ink), Look.PAPER.key to tr(R.string.paper), Look.NIGHT.key to tr(R.string.night)), layout.look, vm::setLook)
                    }
                    // The INK looks have no colour: no accent to pick, and their own icon choices.
                    if (!inkLook) {
                        Line(tr(R.string.accent), tr(Accent.of(layout.accent).label), ok = true, valueColorDim = true, jump = "accent") {
                            Row(Modifier.padding(end = 4.dp)) {
                                Accent.entries.forEach { a ->
                                    val on = a.key == layout.accent
                                    AccentSwatch(a, on, drawn = if (on) 26.dp else 22.dp, touchWidth = 40.dp) { vm.setAccent(a.key) }
                                }
                            }
                        }
                        Line(tr(R.string.icons), tr(layout.iconMode.uppercase(Locale.US)), ok = true, valueColorDim = true, jump = "icons") {
                            Segmented(listOf("mono" to tr(R.string.mono), "color" to tr(R.string.colour), "hidden" to tr(R.string.hidden)), layout.iconMode, vm::setIconMode)
                        }
                        // Isha to Fajr: text and readouts step down, the accent stays (Palette.nightDim).
                        Line(tr(R.string.night_dimming), if (layout.nightDim) tr(R.string.softer_from_isha_to_fajr) else tr(R.string.off), ok = layout.nightDim, valueColorDim = true) {
                            OnOff(layout.nightDim) { vm.setNightDim(it) }
                        }
                    } else {
                        Line(tr(R.string.icons), tr(when (layout.inkIconMode) { "mono" -> "GLYPH"; "hidden" -> "HIDDEN"; else -> "GREY" }), ok = true, valueColorDim = true, jump = "icons") {
                            Segmented(listOf("grey" to tr(R.string.grey), "mono" to tr(R.string.glyph), "hidden" to tr(R.string.hidden)), layout.inkIconMode, vm::setInkIconMode)
                        }
                    }
                    Line(tr(R.string.clock), if (layout.clock24h) tr(R.string.s_24h_15_50) else tr(R.string.s_12h_3_50_pm), ok = true, valueColorDim = true, jump = "clock") {
                        Segmented(listOf("12" to "12H", "24" to "24H"), if (layout.clock24h) "24" else "12", { vm.setClock24h(it == "24") })
                    }
                    Line(tr(R.string.text_size), tr(textSizeName(layout.textScale)) + " · ×" + "%.2f".format(java.util.Locale.US, layout.textScale), ok = true, jump = "textsize") {
                        BracketButton("−", onClick = { vm.setTextScale(layout.textScale - 0.05f) })
                        BracketButton("+", onClick = { vm.setTextScale(layout.textScale + 0.05f) })
                    }
                    Line(tr(R.string.motion), if (!layout.motion) tr(R.string.off) else if (inkLook) tr(R.string.boot_entrance) else tr(R.string.boot_entrance_sweep), ok = layout.motion, valueColorDim = true) {
                        OnOff(layout.motion) { vm.setMotion(it) }
                    }
                }
            }

            val weatherOpen = "weather" in openGroups
            Group(
                tr(R.string.weather),
                if (weatherOpen) tr(R.string.updates_place_privacy)
                else if ("weather" in layout.hidden) tr(R.string.hidden)
                else if (!prayer.located && !prayer.autoLocate) tr(R.string.not_set_using_cairo)
                else (if (prayer.autoLocate) tr(R.string.auto) else tr(R.string.fixed)) + " · " + prayer.placeLabel,
                open = weatherOpen, onToggle = { openGroups = openGroups.toggle("weather") },
            ) {
                Section(tr(R.string.weather)) {
                    val w = weather.data
                    val status = when {
                        "weather" in layout.hidden -> tr(R.string.hidden_nothing_is_fetched)
                        weather.loading -> tr(R.string.updating)
                        w == null -> weather.error?.let { tr(R.string.no_reading_0, tr(it)) } ?: tr(R.string.no_reading_yet)
                        else -> Weather.ageLabel(Weather.ageMinutes(w, System.currentTimeMillis())).let { (k, a) -> tr(R.string.updated_0_2, tr(k, *a.toTypedArray())) } +
                            (weather.error?.let { " · " + tr(it) } ?: "")
                    }
                    Line(tr(R.string.atmos), status, ok = w != null && weather.error == null, valueColorDim = w == null) {
                        if ("weather" !in layout.hidden) BracketButton(tr(R.string.update), onClick = vm::refreshWeather, color = Palette.Amber)
                    }
                    // The same place as prayer times (one place for both): the same row in both groups.
                    PlaceLine(vm, prayer, jump = "weatherplace", askLocation = askLocation)
                    BasicText(
                        tr(R.string.updates_every_30_minutes_while_home_is_on_sc),
                        style = type.prose.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }

            }

            val prayerOpen = "prayer" in openGroups
            Group(
                tr(R.string.prayer_athan),
                if (prayerOpen) tr(R.string.times_location_alerts_recordings)
                // The switch only hides the times; alerts still sound, so say so.
                else if (!prayer.enabled) (if (prayer.alerts.any { it != AlertMode.OFF }) tr(R.string.hidden_athan_on) else tr(R.string.hidden))
                else (if (prayer.located) prayer.placeLabel + " · " else "") + tr(prayer.resolvedMethod.label),
                open = prayerOpen, onToggle = { openGroups = openGroups.toggle("prayer") }) {
                Section(tr(R.string.prayer)) {
                    Line(tr(R.string.show_on_home), "", ok = prayer.enabled) {
                        OnOff(prayer.enabled) { vm.setPrayerEnabled(it) }
                    }
                    // AUTO follows the phone; FIXED keeps one place. The weather uses it too.
                    PlaceLine(vm, prayer, jump = "location", askLocation = askLocation)
                    BasicText(
                        tr(R.string.auto_checks_your_place_while_home_is_on_scre),
                        style = type.prose.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                    val methods = listOf("auto") + PrayerMethod.entries.map { it.key }
                    Line(
                        tr(R.string.method),
                        (if (prayer.method == "auto") tr(R.string.auto) + " · " else "") + tr(prayer.resolvedMethod.label) + " · " +
                            tr(R.string.fajr_0_isha_1, prayer.resolvedMethod.fajr,
                                if (prayer.resolvedMethod.ishaMinutes > 0) tr(R.string.s_0_after_maghrib, dev.console.launcher.i18n.Words.span(prayer.resolvedMethod.ishaMinutes))
                                else "${prayer.resolvedMethod.isha}°"),
                        ok = true, valueColorDim = true, jump = "method",
                    ) {
                        BracketButton("‹", onClick = { vm.updatePrayer { it.copy(method = cycle(methods, it.method, -1)) } })
                        BracketButton("›", onClick = { vm.updatePrayer { it.copy(method = cycle(methods, it.method, +1)) } })
                    }
                    Line(tr(R.string.asr), if (prayer.asrFactor == 2) tr(R.string.hanafi_later) else tr(R.string.standard_shafi_i_maliki_hanbali), ok = true, valueColorDim = true) {
                        Segmented(listOf("1" to tr(R.string.std), "2" to tr(R.string.hanafi)), prayer.asrFactor.toString(), { f -> vm.updatePrayer { it.copy(asrFactor = f.toInt()) } })
                    }
                    val rules = HighLatRule.entries.map { it.key }
                    Line(tr(R.string.high_latitude), tr(HighLatRule.of(prayer.highLat).label) + tr(R.string.only_matters_far_north_south), ok = true, valueColorDim = true) {
                        BracketButton("›", onClick = { vm.updatePrayer { it.copy(highLat = cycle(rules, it.highLat, +1)) } })
                    }
                    Line(tr(R.string.time_format), if (prayer.use24h) tr(R.string.s_24h_15_50) else tr(R.string.s_12h_3_50_pm), ok = true, valueColorDim = true) {
                        Segmented(listOf("12" to "12H", "24" to "24H"), if (prayer.use24h) "24" else "12", { vm.setPrayer24h(it == "24") })
                    }
                    var adjusting by remember { mutableStateOf(false) }
                    val adjusted = prayer.offsets.any { it != 0 }
                    Line(
                        tr(R.string.minute_adjustments),
                        if (adjusted) Prayer.entries.zip(prayer.offsets).filter { it.second != 0 }
                            .joinToString(" ") { Script.prayerShort(it.first) + (if (it.second > 0) "+" else "") + it.second }
                        else tr(R.string.none_match_your_local_masjid),
                        ok = true, valueColorDim = !adjusted,
                    ) {
                        BracketButton(if (adjusting) tr(R.string.done) else tr(R.string.edit), onClick = { adjusting = !adjusting })
                    }
                    if (adjusting) {
                        Prayer.entries.forEachIndexed { i, p ->
                            val v = prayer.offsets[i]
                            Line(Script.prayer(p), (if (v > 0) "+" else if (v < 0) "−" else "") + dev.console.launcher.i18n.Words.minutes(kotlin.math.abs(v)), ok = true, valueColorDim = v == 0) {
                                BracketButton("−", onClick = { vm.updatePrayer { c -> c.copy(offsets = c.offsets.mapIndexed { j, x -> if (j == i) (x - 1).coerceAtLeast(-30) else x }) } })
                                BracketButton("+", onClick = { vm.updatePrayer { c -> c.copy(offsets = c.offsets.mapIndexed { j, x -> if (j == i) (x + 1).coerceAtMost(30) else x }) } })
                            }
                        }
                        Line("", "", ok = true) {
                            BracketButton(tr(R.string.reset_all), onClick = { vm.updatePrayer { it.copy(offsets = List(5) { 0 }) } }, color = Palette.Dim)
                        }
                    }
                    Line(
                        tr(R.string.hijri_date),
                        if (!prayer.showHijri) tr(R.string.off) else Hijri.label(java.time.LocalDate.now(), prayer.hijriAdjust, Script.hijriArabic, Script.arabicDigits(Script.hijriArabic)) +
                            if (prayer.hijriAdjust != 0) "  (" + tr(if (prayer.hijriAdjust > 0) "{0} AHEAD" else "{0} BEHIND", dev.console.launcher.i18n.Words.days(kotlin.math.abs(prayer.hijriAdjust))) + ")" else "",
                        ok = prayer.showHijri, valueColorDim = !prayer.showHijri, jump = "hijri",
                    ) {
                        if (prayer.showHijri) {
                            BracketButton("−", onClick = { vm.updatePrayer { it.copy(hijriAdjust = (it.hijriAdjust - 1).coerceAtLeast(-2)) } })
                            BracketButton("+", onClick = { vm.updatePrayer { it.copy(hijriAdjust = (it.hijriAdjust + 1).coerceAtMost(2)) } })
                        }
                        OnOff(prayer.showHijri) { on -> vm.updatePrayer { it.copy(showHijri = on) } }
                    }
                }

                Section(tr(R.string.athan_2)) {
                    val anySound = prayer.alerts.any { it == AlertMode.BEEP || it == AlertMode.ATHAN }
                    val anyAlert = prayer.alerts.any { it != AlertMode.OFF }
                    Prayer.entries.forEach { p ->
                        val mode = prayer.alertFor(p)
                        val detail = when (mode) {
                            AlertMode.NOTIFY -> tr(R.string.notification_phone_s_sound)
                            AlertMode.BEEP -> tr(R.string.beep_pip_pip_peep)
                            AlertMode.ATHAN -> when {
                                p == Prayer.FAJR && prayer.fajrName != null -> tr(R.string.full_athan_your_fajr_recording)
                                p == Prayer.FAJR -> tr(R.string.full_athan_built_in_fajr_athan)
                                prayer.athanName != null -> tr(R.string.full_athan_your_recording)
                                else -> tr(R.string.full_athan_built_in_athan)
                            }
                            else -> tr(R.string.silent)
                        }
                        // The choice is shown, not cycled: brackets are kept for actions.
                        Line(Script.prayer(p), detail, ok = true, valueColorDim = true) {
                            Segmented(alertChoices(), mode, { vm.setAlert(p, it) })
                        }
                    }
                    Line(tr(R.string.all_prayers), "", ok = true, jump = "athan") {
                        val same = prayer.alerts.distinct().singleOrNull().orEmpty()
                        Segmented(alertChoices(), same, { m -> vm.updatePrayer { it.copy(alerts = List(5) { m }) } })
                    }
                    Line(
                        tr(R.string.athan_recording),
                        prayer.athanName ?: tr(R.string.built_in_dhuhr_asr_maghrib_isha),
                        ok = true, valueColorDim = prayer.athanName == null,
                    ) {
                        BracketButton(if (previewTag == "regular") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.DHUHR, AlertMode.ATHAN, "regular")
                        }, description = tr(R.string.preview_athan))
                        BracketButton(tr(R.string.own_file), onClick = { athanPicker.launch(arrayOf("audio/*")) }, color = Palette.Dim)
                        if (prayer.athanName != null) BracketButton("×", onClick = { vm.removeAthan(fajr = false) }, color = Palette.Dim, description = tr(R.string.back_to_the_built_in_athan))
                    }
                    Line(
                        tr(R.string.fajr_recording),
                        prayer.fajrName ?: tr(R.string.built_in_fajr_athan_with),
                        ok = true, valueColorDim = prayer.fajrName == null,
                    ) {
                        BracketButton(if (previewTag == "fajr") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.FAJR, AlertMode.ATHAN, "fajr")
                        }, description = tr(R.string.preview_fajr_athan))
                        BracketButton(tr(R.string.own_file), onClick = { fajrPicker.launch(arrayOf("audio/*")) }, color = Palette.Dim)
                        if (prayer.fajrName != null) BracketButton("×", onClick = { vm.removeAthan(fajr = true) }, color = Palette.Dim, description = tr(R.string.back_to_the_built_in_fajr_athan))
                    }
                    Line(tr(R.string.beep), tr(R.string.built_in_tap_to_hear), ok = true, valueColorDim = true) {
                        BracketButton(if (previewTag == "beep") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.ASR, AlertMode.BEEP, "beep")
                        })
                    }
                    Line(
                        tr(R.string.silent_vibrate_mode),
                        if (prayer.respectSilent) tr(R.string.follows_silent_mode_notification_only) else tr(R.string.plays_even_on_silent_alarm_volume),
                        ok = true, valueColorDim = true,
                    ) {
                        Segmented(listOf("respect" to tr(R.string.respect), "ignore" to tr(R.string.ignore)), if (prayer.respectSilent) "respect" else "ignore", { v -> vm.updatePrayer { it.copy(respectSilent = v == "respect") } })
                    }
                    if (anyAlert) {
                        Line(
                            tr(R.string.exact_timing),
                            if (exact) tr(R.string.on_on_the_minute) else tr(R.string.not_allowed_may_run_several_minutes_late),
                            ok = exact,
                        ) {
                            if (!exact && android.os.Build.VERSION.SDK_INT >= 31) {
                                BracketButton(tr(R.string.allow), onClick = { openSetting(ctx, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri = true) }, color = Palette.Amber)
                            }
                        }
                        Line(
                            tr(R.string.notifications),
                            if (canNotify) tr(R.string.allowed_stop_button_shows_while_playing) else tr(R.string.blocked_no_stop_button_no_notices),
                            ok = canNotify,
                        ) {
                            if (!canNotify && android.os.Build.VERSION.SDK_INT >= 33) {
                                BracketButton(tr(R.string.allow), onClick = { notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }, color = Palette.Amber)
                            }
                        }
                        // Samsung can hold back (or "put to sleep") apps that aren't Unrestricted;
                        // that is the usual reason an athan comes late or not at all.
                        Line(
                            tr(R.string.battery),
                            if (batteryRestricted) tr(R.string.optimized_the_athan_may_be_delayed_set_batte) else tr(R.string.unrestricted_nothing_holds_the_athan_back),
                            ok = !batteryRestricted,
                        ) {
                            if (batteryRestricted) BracketButton(tr(R.string.fix), onClick = { openSetting(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri = true) }, color = Palette.Amber)
                        }
                        // Xiaomi, OPPO, vivo, Huawei and Honor stop apps without "autostart" on
                        // top of Android's battery setting. There's no way to read that switch,
                        // so the line only says where it is.
                        autostartBrand?.let { brand ->
                            Line(tr(R.string.autostart), tr(R.string.allow_autostart_so_the_athan_comes_after_a_restart), ok = true, valueColorDim = true) {
                                BracketButton(tr(R.string.open), onClick = { SystemShortcuts.autostart(ctx, brand) }, color = Palette.Amber)
                            }
                        }
                        val a = armed
                        Line(
                            tr(R.string.next_alert),
                            if (a == null) tr(R.string.none) else tr(R.string.s_0_1, Script.prayer(a.first), a.second.format(java.time.format.DateTimeFormatter.ofPattern(if (prayer.use24h) "EEE HH:mm" else "EEE h:mm a", dev.console.launcher.i18n.I18n.locale)).uppercase(Locale.US)),
                            ok = a != null, valueColorDim = true,
                        )
                        if (anySound) {
                            BasicText(tr(R.string.to_stop_the_athan_use_the_notification_butto), style = type.prose.copy(color = Palette.Dim), modifier = Modifier.padding(end = 10.dp, top = 4.dp, bottom = 4.dp))
                        }
                        // What the athan actually did, newest first: armed / arrived / played / skipped.
                        Line(tr(R.string.athan_log), if (athanLog.isEmpty()) tr(R.string.empty) else tr(R.string.last_0, minOf(athanLog.size, 12)), ok = true, valueColorDim = true) {
                            if (athanLog.isNotEmpty()) BracketButton(tr(R.string.clear), onClick = {
                                dev.console.launcher.athan.AthanLog.clear(ctx)
                                athanLog = emptyList()
                            }, color = Palette.Dim)
                        }
                        athanLog.takeLast(12).asReversed().forEach { e ->
                            val c = when (e.kind) {
                                dev.console.launcher.athan.AthanLog.Kind.FAILED -> Palette.Alert
                                dev.console.launcher.athan.AthanLog.Kind.SKIPPED -> Palette.Amber
                                dev.console.launcher.athan.AthanLog.Kind.PLAYED -> Palette.Phosphor
                                else -> Palette.Dim
                            }
                            BasicText(
                                dev.console.launcher.athan.AthanLog.clock(e.at, dev.console.launcher.i18n.I18n.isArabic) + "  " + tr(dev.console.launcher.athan.AthanLog.kindWord(e.kind)) + "  " + (e.prayer?.let { Script.prayer(it) } ?: "") + "  " + dev.console.launcher.athan.AthanLog.describe(e.detail, dev.console.launcher.i18n.I18n.isArabic),
                                style = type.readoutLabel.copy(color = c),
                                modifier = Modifier.padding(end = 10.dp, bottom = 2.dp),
                            )
                        }
                    }
                }
            }

            Group(tr(R.string.system), tr(R.string.layout_file_backups_icons_diagnostics), open = "system" in openGroups, onToggle = { openGroups = openGroups.toggle("system") }) {
                Section(tr(R.string.layout)) {
                    Line(tr(R.string.export_to_file), tr(R.string.json), ok = true, jump = "backup") {
                        BracketButton(tr(R.string.export), onClick = { exporter.launch("console-layout-${LocalDate.now()}.json") })
                    }
                    Line(tr(R.string.import_from_file), tr(R.string.replaces_current), ok = true) {
                        BracketButton(tr(R.string.import_text), onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                    }
                }

                Section(tr(R.string.backups_auto_last_0, backups.size)) {
                    if (backups.isEmpty()) {
                        BasicText(tr(R.string.none_yet_created_on_every_layout_change), style = type.readoutLabel)
                    }
                    backups.forEach { b ->
                        Line(b.label, "", ok = true) {
                            BracketButton(tr(R.string.restore), onClick = {
                                vm.restore(b)
                                refresh++
                            })
                        }
                    }
                }

                Section(tr(R.string.icon_cache)) {
                    Line(
                        tr(R.string.cache),
                        tr(R.string.s_0_mb, "%.1f".format(Locale.US, cacheBytes / 1_048_576f)) + " · " + dev.console.launcher.i18n.Words.apps(index.apps.size),
                        ok = true,
                    ) {
                        BracketButton(tr(R.string.rebuild), onClick = {
                            vm.rebuildIcons()
                            refresh++
                        })
                    }
                }

                var crash by remember { mutableStateOf(dev.console.launcher.CrashLog.read(ctx)) }
                Section(tr(R.string.diagnostics)) {
                    var statsRev by remember { mutableStateOf(0) }
                    val st = remember(statsRev, refresh) { dev.console.launcher.data.SearchStats }
                    Line(
                        tr(R.string.search_time),
                        if (st.count == 0) tr(R.string.no_searches_yet)
                        else tr(R.string.last_0_avg_1_max_2, ms(st.lastMicros), ms(st.avgMicros), ms(st.maxMicros)) +
                            " · " + dev.console.launcher.i18n.Words.searches(st.count) + " · " + dev.console.launcher.i18n.Words.apps(st.appCount),
                        ok = st.count == 0 || st.maxMicros < 16_000, valueColorDim = st.count == 0,
                    ) {
                        BracketButton(tr(R.string.reset), onClick = { dev.console.launcher.data.SearchStats.reset(); statsRev++ })
                    }
                    Line(tr(R.string.bug_report), tr(R.string.device_settings_last_actions_no_personal_tex), ok = true, valueColorDim = true, jump = "report") {
                        BracketButton(tr(R.string.send_report), onClick = {
                            dev.console.launcher.Trail.log("send report")
                            val text = vm.bugReport()
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "Console report")
                                .putExtra(Intent.EXTRA_TEXT, text)
                            runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, color = Palette.Amber)
                    }
                    if (crash != null) {
                        Line(tr(R.string.last_crash), crash!!.lineSequence().drop(1).firstOrNull().orEmpty(), ok = false) {
                            BracketButton(tr(R.string.share), onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, crash)
                                runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }, color = Palette.Amber)
                            BracketButton(tr(R.string.clear), onClick = {
                                dev.console.launcher.CrashLog.clear(ctx)
                                crash = null
                            })
                        }
                    }
                }
            }

            BasicText(tr(R.string.console_v_0, version), style = type.readoutLabel, modifier = Modifier.padding(top = 4.dp))
        }
        EdgeFade(top = true, modifier = Modifier.align(Alignment.TopCenter))
        EdgeFade(top = false, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = keyBand))
        // What a change did, by the thumb that made it: just left of CLOSE, over the list.
        vm.flash?.let { f ->
            Box(
                Modifier
                    .align(androidx.compose.ui.AbsoluteAlignment.BottomLeft)
                    .absolutePadding(left = Space.l, right = Space.l + 96.dp + Space.s, bottom = Space.s)
                    .heightIn(min = 48.dp)
                    .panel(border = if (f.alert) Palette.Alert else Palette.Phosphor)
                    .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    (if (f.alert) "▲ " else "✓ ") + f.text,
                    style = type.readoutLabel.copy(color = if (f.alert) Palette.Alert else Palette.Phosphor),
                )
            }
        }
        CloseKey(
            onClick = vm::closeSettings,
            // Bottom right in both languages: it's placed for the right thumb.
            modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight).absolutePadding(right = Space.l, bottom = Space.s),
        )
    }
}
