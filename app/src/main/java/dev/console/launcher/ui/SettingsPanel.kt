package dev.console.launcher.ui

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
    val weatherPlace by vm.weatherPlace.collectAsStateWithLifecycle()
    // Which place asked for location access: prayer times' or the weather's.
    var askingFor by remember { mutableStateOf("prayer") }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Both ways in ([ALLOW], [AUTO]) mean "follow the phone".
        val forWeather = askingFor == "weather"
        when {
            granted && forWeather -> vm.setWeatherAuto(true)
            granted -> vm.setAutoLocate(true)
            else -> vm.showFlash(tr("LOCATION DENIED — USING {0}", if (forWeather) weatherPlace.placeLabel else prayer.placeLabel), alert = true)
        }
    }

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
            .pane(tr("Settings"))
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
                BasicText(tr("SYS / CONFIG"), style = type.header.copy(color = Palette.Amber))
                Spacer(Modifier.weight(1f))
                BracketButton(tr("CLOSE"), onClick = vm::closeSettings)
            }

            val generalOpen = "general" in openGroups
            Group(
                tr("GENERAL"),
                if (generalOpen) tr("LANGUAGE · HAPTICS · HAND · GESTURES")
                else listOf(
                    when (dev.console.launcher.i18n.I18n.setting) { "ar" -> "العربية"; "en" -> "ENGLISH"; else -> tr("AUTO") },
                    tr("HAPTICS") + " " + (if (layout.haptics) tr("ON") else tr("OFF")),
                ).joinToString(" · "),
                open = generalOpen, onToggle = { openGroups = openGroups.toggle("general") },
            ) {
                Section(tr("GENERAL")) {
                    Line(tr("LANGUAGE"), when (dev.console.launcher.i18n.I18n.setting) { "ar" -> "العربية"; "en" -> "ENGLISH"; else -> tr("AUTO · FOLLOWS PHONE") }, ok = true, valueColorDim = true, jump = "language") {
                        Segmented(listOf("auto" to tr("AUTO"), "en" to "EN", "ar" to "ع"), dev.console.launcher.i18n.I18n.setting, { dev.console.launcher.i18n.I18n.set(ctx, it) })
                    }
                    Line(tr("HAPTICS"), if (layout.haptics) tr("TICKS, CLICKS, CONFIRMS") else tr("OFF"), ok = layout.haptics, valueColorDim = true, jump = "haptics") {
                        OnOff(layout.haptics) { vm.setHaptics(it) }
                    }
                }
                Section(tr("HAND"), jump = "hand") {
                    Line(tr("USED WITH"), if (layout.hand == "left") tr("LEFT HAND") else tr("RIGHT HAND"), ok = true, valueColorDim = true) {
                        Segmented(listOf("left" to tr("LEFT"), "right" to tr("RIGHT")), layout.hand, { vm.setHand(it) })
                    }
                    Line(
                        tr("APP LIST"),
                        if (layout.thumbList) tr("NAMES ON THE THUMB'S SIDE") else tr("NAMES WHERE READING STARTS"),
                        ok = true, valueColorDim = true,
                    ) {
                        Segmented(listOf("thumb" to tr("THUMB"), "reading" to tr("READING")), if (layout.thumbList) "thumb" else "reading", { vm.setThumbList(it == "thumb") })
                    }
                    BasicText(
                        tr("The letter strip in the app list sits on this hand's side, and app names can lean towards the thumb."),
                        style = type.body.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }
                Section(tr("GESTURES"), jump = "gestures") {
                    listOf(
                        tr("SWIPE UP") to tr("APP DRAWER"),
                        tr("SWIPE DOWN") to tr("NOTIFICATIONS"),
                        tr("SWIPE DOCK ← →") to tr("NEXT / PREVIOUS TAB"),
                        tr("LONG-PRESS TAB") to tr("RENAME · ROWS · MOVE · DELETE"),
                        tr("TAP [+] BY TABS") to tr("NEW TAB"),
                        tr("TAP EMPTY SLOT") to tr("ASSIGN APP"),
                        tr("LONG-PRESS APP") to tr("PIN · MOVE · INFO · UNINSTALL"),
                        tr("ENTER IN SEARCH") to tr("RUNS THE MARKED ROW"),
                        tr("HOME BUTTON") to tr("RESET TO DOCK"),
                    ).forEach { (k, v) -> Line(k, v, ok = true, valueColorDim = true) }
                }

            }

            val homeOpen = "home" in openGroups
            Group(tr("HOME"), if (homeOpen) tr("DEFAULT LAUNCHER · SECTIONS · HIDDEN APPS · WIDGET") else (if (isHome) tr("YOUR HOME APP") else tr("NOT YOUR HOME APP YET")) + " · " + (dev.console.launcher.data.HomePreset.matching(layout)?.let { presetName(it) } ?: tr("CUSTOM")), open = homeOpen, onToggle = { openGroups = openGroups.toggle("home") }) {
                Section(tr("HOME")) {
                    Line(tr("DEFAULT LAUNCHER"), if (isHome) tr("ACTIVE") else tr("INACTIVE"), ok = isHome) {
                        BracketButton(tr("SET"), onClick = actions::requestDefaultHome, color = if (isHome) Palette.Dim else Palette.Amber)
                    }
                    Line(tr("AUTO-LAUNCH"), if (layout.autoLaunch) tr("OPENS THE ONE MATCH BY ITSELF") else tr("ENTER OR TAP TO OPEN"), ok = layout.autoLaunch, valueColorDim = true, jump = "autolaunch") {
                        OnOff(layout.autoLaunch) { vm.setAutoLaunch(it) }
                    }
                    Line(
                        tr("SCRATCHPAD MATHS"),
                        if (layout.scratchMath) tr("245*18 → = 4410 · rate = 450 · SUM / TOTAL") else tr("OFF"),
                        ok = layout.scratchMath, valueColorDim = true,
                    ) {
                        OnOff(layout.scratchMath) { vm.setScratchMath(it) }
                    }
                    Line(
                        tr("BATTERY, SPACE, NETWORK"),
                        if (layout.quietStatus) tr("ON HOME ONLY WHEN ONE NEEDS YOU") else tr("ALWAYS ON HOME"),
                        ok = true, valueColorDim = true, jump = "quiet",
                    ) {
                        Segmented(
                            listOf("quiet" to tr("WHEN NEEDED"), "always" to tr("ALWAYS")),
                            if (layout.quietStatus) "quiet" else "always",
                            { vm.setQuietStatus(it == "quiet") },
                        )
                    }
                    Line(tr("FREQUENT ROW"), if (layout.frequentRow) tr("4 MOST USED · FADES OVER A WEEK") else tr("OFF"), ok = layout.frequentRow, valueColorDim = true) {
                        OnOff(layout.frequentRow) { vm.setFrequentRow(it) }
                    }
                }

                Section(tr("HOME LAYOUT")) {
                    val preset = dev.console.launcher.data.HomePreset.matching(layout)
                    Line(tr("PRESET"), preset?.let { presetName(it) } ?: tr("CUSTOM"), ok = true, valueColorDim = true, jump = "layout") {
                        Segmented(
                            dev.console.launcher.data.HomePreset.entries.map { it.key to presetName(it) },
                            preset?.key ?: "",
                            { k -> dev.console.launcher.data.HomePreset.entries.firstOrNull { it.key == k }?.let(vm::applyPreset) },
                        )
                    }
                    BasicText(
                        tr("Minimal: clock, prayer and dock. Console adds telemetry, weather and the scratchpad. Power adds the frequent row. Tabs, pins and notes never change."),
                        style = type.body.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                    dev.console.launcher.data.HomeSection.entries.forEach { sec ->
                        val shown = sec.key !in layout.hidden
                        Line(tr(sec.label), if (shown) tr("SHOWN") else tr("HIDDEN"), ok = shown, valueColorDim = !shown) {
                            BracketButton(if (shown) tr("HIDE") else tr("SHOW"), onClick = { vm.setSectionHidden(sec, shown) })
                        }
                    }
                }

                Section(tr("HIDDEN APPS"), jump = "hiddenapps") {
                    if (layout.hiddenApps.isEmpty()) {
                        Line(tr("HIDDEN APPS"), tr("NONE · LONG-PRESS AN APP → HIDE FROM LIST"), ok = true, valueColorDim = true)
                    } else {
                        // Hidden apps by name; one since uninstalled shows its package, still undoable.
                        layout.hiddenApps.map { k -> k to (index.resolve(k)?.let { vm.labelFor(it).uppercase() } ?: k.substringBefore('/')) }
                            .sortedBy { it.second }
                            .forEach { (k, name) ->
                                Line(name, "", ok = true) {
                                    BracketButton(tr("SHOW"), onClick = { vm.unhideKey(k) })
                                }
                            }
                    }
                    BasicText(
                        tr("Hidden apps stay out of the list and the frequent row. Type an app's full name to open it."),
                        style = type.body.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }

                Section(tr("WIDGET")) {
                    if (widget.id == null) {
                        Line(tr("HOME WIDGET"), tr("NONE · E.G. PRAYER TIMES"), ok = true, valueColorDim = true, jump = "widget") {
                            BracketButton(tr("ADD"), onClick = vm::openWidgetPicker, color = Palette.Amber)
                        }
                    } else {
                        Line(tr("HOME WIDGET"), tr("{0}DP TALL", widget.heightDp), ok = true, jump = "widget") {
                            BracketButton("−", onClick = { slot.resize(-20) })
                            BracketButton("+", onClick = { slot.resize(+20) })
                        }
                        Line("", "", ok = true) {
                            BracketButton(tr("REPLACE"), onClick = vm::openWidgetPicker)
                            BracketButton(tr("REMOVE"), onClick = slot::remove, color = Palette.Alert)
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
            Group(tr("LOOK"), if (lookOpen) (if (inkLook) tr("LOOK · ICONS · CLOCK · TEXT · MOTION") else tr("LOOK · ACCENT · ICONS · CLOCK · TEXT · MOTION")) else lookNow, open = lookOpen, onToggle = { openGroups = openGroups.toggle("look") }) {
                Section(tr("LOOK")) {
                    // The prayer widget can be Arabic in an English launcher (or the other way round).
                    val pv = Script.setting(Script.Item.PRAYER)
                    Line(
                        tr("PRAYER WIDGET"),
                        when (pv) {
                            "ar" -> "العربية · الفجر ٠٤:٥٢"
                            "en" -> "ENGLISH · FJR 04:52"
                            else -> tr("AUTO · FOLLOWS LANGUAGE")
                        },
                        ok = true, valueColorDim = pv == "auto",
                    ) {
                        Segmented(listOf("auto" to tr("AUTO"), "en" to "EN", "ar" to "ع"), pv, { Script.set(ctx, Script.Item.PRAYER, it) })
                    }
                    Line(tr("LOOK"), tr(Look.label(layout.look)), ok = true, valueColorDim = true, jump = "look") {
                        Segmented(listOf(Look.TELEMETRY.key to tr("TELEMETRY"), Look.INK_AUTO to tr("INK"), Look.PAPER.key to tr("PAPER"), Look.NIGHT.key to tr("NIGHT")), layout.look, vm::setLook)
                    }
                    // The INK looks have no colour: no accent to pick, and their own icon choices.
                    if (!inkLook) {
                        Line(tr("ACCENT"), tr(Accent.of(layout.accent).label), ok = true, valueColorDim = true, jump = "accent") {
                            Row(Modifier.padding(end = 4.dp)) {
                                Accent.entries.forEach { a ->
                                    val on = a.key == layout.accent
                                    AccentSwatch(a, on, drawn = if (on) 26.dp else 22.dp, touchWidth = 40.dp) { vm.setAccent(a.key) }
                                }
                            }
                        }
                        Line(tr("ICONS"), tr(layout.iconMode.uppercase(Locale.US)), ok = true, valueColorDim = true, jump = "icons") {
                            Segmented(listOf("mono" to tr("MONO"), "color" to tr("COLOUR"), "hidden" to tr("HIDDEN")), layout.iconMode, vm::setIconMode)
                        }
                    } else {
                        Line(tr("ICONS"), tr(when (layout.inkIconMode) { "mono" -> "GLYPH"; "hidden" -> "HIDDEN"; else -> "GREY" }), ok = true, valueColorDim = true, jump = "icons") {
                            Segmented(listOf("grey" to tr("GREY"), "mono" to tr("GLYPH"), "hidden" to tr("HIDDEN")), layout.inkIconMode, vm::setInkIconMode)
                        }
                    }
                    Line(tr("CLOCK"), if (layout.clock24h) tr("24H · 15:50") else tr("12H · 3:50 PM"), ok = true, valueColorDim = true, jump = "clock") {
                        Segmented(listOf("12" to "12H", "24" to "24H"), if (layout.clock24h) "24" else "12", { vm.setClock24h(it == "24") })
                    }
                    Line(tr("TEXT SIZE"), tr(textSizeName(layout.textScale)) + " · ×" + "%.2f".format(java.util.Locale.US, layout.textScale), ok = true, jump = "textsize") {
                        BracketButton("−", onClick = { vm.setTextScale(layout.textScale - 0.05f) })
                        BracketButton("+", onClick = { vm.setTextScale(layout.textScale + 0.05f) })
                    }
                    Line(tr("MOTION"), if (!layout.motion) tr("OFF") else if (inkLook) tr("BOOT · ENTRANCE") else tr("BOOT · ENTRANCE · SWEEP"), ok = layout.motion, valueColorDim = true) {
                        OnOff(layout.motion) { vm.setMotion(it) }
                    }
                }
            }

            val weatherOpen = "weather" in openGroups
            Group(
                tr("WEATHER"),
                if (weatherOpen) tr("UPDATES · PLACE · PRIVACY")
                else if ("weather" in layout.hidden) tr("HIDDEN")
                else if (!weatherPlace.located && !weatherPlace.auto) tr("NOT SET · USING CAIRO")
                else (if (weatherPlace.auto) tr("AUTO") else tr("FIXED")) + " · " + weatherPlace.placeLabel,
                open = weatherOpen, onToggle = { openGroups = openGroups.toggle("weather") },
            ) {
                Section(tr("WEATHER")) {
                    val w = weather.data
                    val status = when {
                        "weather" in layout.hidden -> tr("HIDDEN · NOTHING IS FETCHED")
                        weather.loading -> tr("UPDATING…")
                        w == null -> weather.error?.let { tr("NO READING · {0}", tr(it)) } ?: tr("NO READING YET")
                        else -> Weather.ageLabel(Weather.ageMinutes(w, System.currentTimeMillis())).let { (k, a) -> tr("UPDATED {0}", tr(k, *a.toTypedArray())) } +
                            (weather.error?.let { " · " + tr(it) } ?: "")
                    }
                    Line(tr("ATMOS"), status, ok = w != null && weather.error == null, valueColorDim = w == null) {
                        if ("weather" !in layout.hidden) BracketButton(tr("UPDATE"), onClick = vm::refreshWeather, color = Palette.Amber)
                    }
                    // The weather's own place: follows the phone, or stays where it's set. Prayer
                    // times keep theirs (PRAYER & ATHAN → LOCATION); neither moves the other.
                    val canLocate = vm.hasLocationPermission()
                    Line(
                        tr("LOCATION"),
                        when {
                            !weatherPlace.located && !weatherPlace.auto -> tr("NOT SET · USING CAIRO")
                            weatherPlace.auto && !canLocate -> tr("AUTO · NEEDS LOCATION ACCESS")
                            weatherPlace.auto && !weatherPlace.located -> tr("FOLLOWS YOU · CAIRO UNTIL THE FIRST LOCATION CHECK")
                            weatherPlace.auto -> tr("AUTO · {0}", weatherPlace.placeLabel)
                            else -> tr("FIXED · {0}", weatherPlace.placeLabel)
                        },
                        ok = weatherPlace.located && (!weatherPlace.auto || canLocate),
                        // Cairo until the first check is a normal start, not a fault: only a
                        // missing permission needs you.
                        needsYou = weatherPlace.auto && !canLocate,
                        jump = "weatherplace",
                    ) {
                        if (weatherPlace.auto && !canLocate) {
                            BracketButton(tr("ALLOW"), onClick = { askingFor = "weather"; locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }, color = Palette.Amber)
                        } else if (weatherPlace.auto) {
                            BracketButton(tr("KEEP THIS PLACE"), onClick = { vm.setWeatherAuto(false) })
                        } else {
                            BracketButton(tr("AUTO"), onClick = {
                                if (canLocate) vm.setWeatherAuto(true) else { askingFor = "weather"; locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
                            }, color = Palette.Amber)
                        }
                        BracketButton(tr("ENTER"), onClick = vm::openWeatherCoordPrompt)
                    }
                    BasicText(
                        tr("Updates every 30 minutes while home is on screen, or when you tap [UPDATE]. Only the weather place, rounded to about 1 km, goes to open-meteo.com. No account, no key. Prayer times keep their own place."),
                        style = type.body.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                }

            }

            val prayerOpen = "prayer" in openGroups
            Group(
                tr("PRAYER & ATHAN"),
                if (prayerOpen) tr("TIMES · LOCATION · ALERTS · RECORDINGS")
                // The switch only hides the times; alerts still sound, so say so.
                else if (!prayer.enabled) (if (prayer.alerts.any { it != AlertMode.OFF }) tr("HIDDEN · ATHAN ON") else tr("HIDDEN"))
                else (if (prayer.located) prayer.placeLabel + " · " else "") + tr(prayer.resolvedMethod.label),
                open = prayerOpen, onToggle = { openGroups = openGroups.toggle("prayer") }) {
                Section(tr("PRAYER")) {
                    Line(tr("SHOW ON HOME"), "", ok = prayer.enabled) {
                        OnOff(prayer.enabled) { vm.setPrayerEnabled(it) }
                    }
                    // AUTO follows the phone (prayer times and weather); FIXED keeps one place.
                    val canLocate = vm.hasLocationPermission()
                    Line(
                        tr("LOCATION"),
                        when {
                            !prayer.located && !prayer.autoLocate -> tr("NOT SET · USING CAIRO")
                            prayer.autoLocate && !canLocate -> tr("AUTO · NEEDS LOCATION ACCESS")
                            prayer.autoLocate && !prayer.located -> tr("FOLLOWS YOU · CAIRO UNTIL THE FIRST LOCATION CHECK")
                            prayer.autoLocate -> tr("AUTO · {0}", prayer.placeLabel)
                            else -> tr("FIXED · {0}", prayer.placeLabel)
                        },
                        ok = prayer.located && (!prayer.autoLocate || canLocate),
                        needsYou = (!prayer.located && !prayer.autoLocate) || (prayer.autoLocate && !canLocate),
                        jump = "location",
                    ) {
                        if (prayer.autoLocate && !canLocate) {
                            BracketButton(tr("ALLOW"), onClick = { askingFor = "prayer"; locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }, color = Palette.Amber)
                        } else if (prayer.autoLocate) {
                            BracketButton(tr("KEEP THIS PLACE"), onClick = { vm.setAutoLocate(false) })
                        } else {
                            BracketButton(tr("AUTO"), onClick = {
                                if (canLocate) vm.setAutoLocate(true) else { askingFor = "prayer"; locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
                            }, color = Palette.Amber)
                        }
                        BracketButton(tr("ENTER"), onClick = vm::openCoordPrompt)
                    }
                    BasicText(
                        tr("Auto checks your place while home is on screen, and prayer times and the athan follow you. The weather keeps its own place (the Weather group). Typing coordinates switches to fixed."),
                        style = type.body.copy(color = Palette.Dim),
                        modifier = Modifier.padding(end = 10.dp, bottom = 4.dp),
                    )
                    val methods = listOf("auto") + PrayerMethod.entries.map { it.key }
                    Line(
                        tr("METHOD"),
                        (if (prayer.method == "auto") tr("AUTO") + " · " else "") + tr(prayer.resolvedMethod.label) + " · " +
                            tr("FAJR {0}° · ISHA {1}", prayer.resolvedMethod.fajr,
                                if (prayer.resolvedMethod.ishaMinutes > 0) tr("{0} AFTER MAGHRIB", dev.console.launcher.i18n.Words.span(prayer.resolvedMethod.ishaMinutes))
                                else "${prayer.resolvedMethod.isha}°"),
                        ok = true, valueColorDim = true, jump = "method",
                    ) {
                        BracketButton("‹", onClick = { vm.updatePrayer { it.copy(method = cycle(methods, it.method, -1)) } })
                        BracketButton("›", onClick = { vm.updatePrayer { it.copy(method = cycle(methods, it.method, +1)) } })
                    }
                    Line(tr("ASR"), if (prayer.asrFactor == 2) tr("HANAFI · LATER") else tr("STANDARD · SHAFI'I, MALIKI, HANBALI"), ok = true, valueColorDim = true) {
                        Segmented(listOf("1" to tr("STD"), "2" to tr("HANAFI")), prayer.asrFactor.toString(), { f -> vm.updatePrayer { it.copy(asrFactor = f.toInt()) } })
                    }
                    val rules = HighLatRule.entries.map { it.key }
                    Line(tr("HIGH LATITUDE"), tr(HighLatRule.of(prayer.highLat).label) + tr(" · ONLY MATTERS FAR NORTH/SOUTH"), ok = true, valueColorDim = true) {
                        BracketButton("›", onClick = { vm.updatePrayer { it.copy(highLat = cycle(rules, it.highLat, +1)) } })
                    }
                    Line(tr("TIME FORMAT"), if (prayer.use24h) tr("24H · 15:50") else tr("12H · 3:50 PM"), ok = true, valueColorDim = true) {
                        Segmented(listOf("12" to "12H", "24" to "24H"), if (prayer.use24h) "24" else "12", { vm.setPrayer24h(it == "24") })
                    }
                    var adjusting by remember { mutableStateOf(false) }
                    val adjusted = prayer.offsets.any { it != 0 }
                    Line(
                        tr("MINUTE ADJUSTMENTS"),
                        if (adjusted) Prayer.entries.zip(prayer.offsets).filter { it.second != 0 }
                            .joinToString(" ") { Script.prayerShort(it.first) + (if (it.second > 0) "+" else "") + it.second }
                        else tr("NONE · MATCH YOUR LOCAL MASJID"),
                        ok = true, valueColorDim = !adjusted,
                    ) {
                        BracketButton(if (adjusting) tr("DONE") else tr("EDIT"), onClick = { adjusting = !adjusting })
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
                            BracketButton(tr("RESET ALL"), onClick = { vm.updatePrayer { it.copy(offsets = List(5) { 0 }) } }, color = Palette.Dim)
                        }
                    }
                    Line(
                        tr("HIJRI DATE"),
                        if (!prayer.showHijri) tr("OFF") else Hijri.label(java.time.LocalDate.now(), prayer.hijriAdjust, Script.hijriArabic, Script.arabicDigits(Script.hijriArabic)) +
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

                Section(tr("ATHAN")) {
                    val anySound = prayer.alerts.any { it == AlertMode.BEEP || it == AlertMode.ATHAN }
                    val anyAlert = prayer.alerts.any { it != AlertMode.OFF }
                    Prayer.entries.forEach { p ->
                        val mode = prayer.alertFor(p)
                        val detail = when (mode) {
                            AlertMode.NOTIFY -> tr("NOTIFICATION · PHONE'S SOUND")
                            AlertMode.BEEP -> tr("BEEP · PIP PIP PEEP")
                            AlertMode.ATHAN -> when {
                                p == Prayer.FAJR && prayer.fajrName != null -> tr("FULL ATHAN · YOUR FAJR RECORDING")
                                p == Prayer.FAJR -> tr("FULL ATHAN · BUILT-IN FAJR ATHAN")
                                prayer.athanName != null -> tr("FULL ATHAN · YOUR RECORDING")
                                else -> tr("FULL ATHAN · BUILT-IN ATHAN")
                            }
                            else -> tr("SILENT")
                        }
                        // The choice is shown, not cycled: brackets are kept for actions.
                        Line(Script.prayer(p), detail, ok = true, valueColorDim = true) {
                            Segmented(alertChoices(), mode, { vm.setAlert(p, it) })
                        }
                    }
                    Line(tr("ALL PRAYERS"), "", ok = true, jump = "athan") {
                        val same = prayer.alerts.distinct().singleOrNull().orEmpty()
                        Segmented(alertChoices(), same, { m -> vm.updatePrayer { it.copy(alerts = List(5) { m }) } })
                    }
                    Line(
                        tr("ATHAN RECORDING"),
                        prayer.athanName ?: tr("BUILT IN · DHUHR, ASR, MAGHRIB, ISHA"),
                        ok = true, valueColorDim = prayer.athanName == null,
                    ) {
                        BracketButton(if (previewTag == "regular") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.DHUHR, AlertMode.ATHAN, "regular")
                        }, description = tr("Preview athan"))
                        BracketButton(tr("OWN FILE"), onClick = { athanPicker.launch(arrayOf("audio/*")) }, color = Palette.Dim)
                        if (prayer.athanName != null) BracketButton("×", onClick = { vm.removeAthan(fajr = false) }, color = Palette.Dim, description = tr("Back to the built-in athan"))
                    }
                    Line(
                        tr("FAJR RECORDING"),
                        prayer.fajrName ?: tr("BUILT IN · FAJR ATHAN, WITH «⁨الصلاة خير من النوم⁩»"),
                        ok = true, valueColorDim = prayer.fajrName == null,
                    ) {
                        BracketButton(if (previewTag == "fajr") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.FAJR, AlertMode.ATHAN, "fajr")
                        }, description = tr("Preview Fajr athan"))
                        BracketButton(tr("OWN FILE"), onClick = { fajrPicker.launch(arrayOf("audio/*")) }, color = Palette.Dim)
                        if (prayer.fajrName != null) BracketButton("×", onClick = { vm.removeAthan(fajr = true) }, color = Palette.Dim, description = tr("Back to the built-in Fajr athan"))
                    }
                    Line(tr("BEEP"), tr("BUILT IN · TAP TO HEAR"), ok = true, valueColorDim = true) {
                        BracketButton(if (previewTag == "beep") "■" else "▶", onClick = {
                            if (playing != null) vm.stopAthan() else vm.previewAthan(Prayer.ASR, AlertMode.BEEP, "beep")
                        })
                    }
                    Line(
                        tr("SILENT / VIBRATE MODE"),
                        if (prayer.respectSilent) tr("FOLLOWS SILENT MODE · NOTIFICATION ONLY") else tr("PLAYS EVEN ON SILENT · ALARM VOLUME"),
                        ok = true, valueColorDim = true,
                    ) {
                        BracketButton(if (prayer.respectSilent) tr("IGNORE") else tr("RESPECT"), onClick = { vm.updatePrayer { it.copy(respectSilent = !it.respectSilent) } })
                    }
                    if (anyAlert) {
                        Line(
                            tr("EXACT TIMING"),
                            if (exact) tr("ON · ON THE MINUTE") else tr("NOT ALLOWED · MAY RUN SEVERAL MINUTES LATE"),
                            ok = exact,
                        ) {
                            if (!exact && android.os.Build.VERSION.SDK_INT >= 31) {
                                BracketButton(tr("ALLOW"), onClick = { openSetting(ctx, Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri = true) }, color = Palette.Amber)
                            }
                        }
                        Line(
                            tr("NOTIFICATIONS"),
                            if (canNotify) tr("ALLOWED · STOP BUTTON SHOWS WHILE PLAYING") else tr("BLOCKED · NO STOP BUTTON, NO NOTICES"),
                            ok = canNotify,
                        ) {
                            if (!canNotify && android.os.Build.VERSION.SDK_INT >= 33) {
                                BracketButton(tr("ALLOW"), onClick = { notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }, color = Palette.Amber)
                            }
                        }
                        // Samsung can hold back (or "put to sleep") apps that aren't Unrestricted;
                        // that is the usual reason an athan comes late or not at all.
                        Line(
                            tr("BATTERY"),
                            if (batteryRestricted) tr("OPTIMIZED · THE ATHAN MAY BE DELAYED. SET BATTERY TO UNRESTRICTED") else tr("UNRESTRICTED · NOTHING HOLDS THE ATHAN BACK"),
                            ok = !batteryRestricted,
                        ) {
                            if (batteryRestricted) BracketButton(tr("FIX"), onClick = { openSetting(ctx, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri = true) }, color = Palette.Amber)
                        }
                        val a = armed
                        Line(
                            tr("NEXT ALERT"),
                            if (a == null) tr("NONE") else tr("{0} · {1}", Script.prayer(a.first), a.second.format(java.time.format.DateTimeFormatter.ofPattern(if (prayer.use24h) "EEE HH:mm" else "EEE h:mm a", dev.console.launcher.i18n.I18n.locale)).uppercase(Locale.US)),
                            ok = a != null, valueColorDim = true,
                        )
                        if (anySound) {
                            BasicText(tr("To stop the athan, use the notification button or [STOP] on the home prayer bar. It plays at alarm volume."), style = type.body.copy(color = Palette.Dim), modifier = Modifier.padding(end = 10.dp, top = 4.dp, bottom = 4.dp))
                        }
                        // What the athan actually did, newest first: armed / arrived / played / skipped.
                        Line(tr("ATHAN LOG"), if (athanLog.isEmpty()) tr("EMPTY") else tr("LAST {0}", minOf(athanLog.size, 12)), ok = true, valueColorDim = true) {
                            if (athanLog.isNotEmpty()) BracketButton(tr("CLEAR"), onClick = {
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

            Group(tr("SYSTEM"), tr("LAYOUT FILE · BACKUPS · ICONS · DIAGNOSTICS"), open = "system" in openGroups, onToggle = { openGroups = openGroups.toggle("system") }) {
                Section(tr("LAYOUT")) {
                    Line(tr("EXPORT TO FILE"), tr("JSON"), ok = true, jump = "backup") {
                        BracketButton(tr("EXPORT"), onClick = { exporter.launch("console-layout-${LocalDate.now()}.json") })
                    }
                    Line(tr("IMPORT FROM FILE"), tr("REPLACES CURRENT"), ok = true) {
                        BracketButton(tr("IMPORT"), onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                    }
                }

                Section(tr("BACKUPS · AUTO, LAST {0}", backups.size)) {
                    if (backups.isEmpty()) {
                        BasicText(tr("NONE YET — CREATED ON EVERY LAYOUT CHANGE"), style = type.readoutLabel)
                    }
                    backups.forEach { b ->
                        Line(b.label, "", ok = true) {
                            BracketButton(tr("RESTORE"), onClick = {
                                vm.restore(b)
                                refresh++
                            })
                        }
                    }
                }

                Section(tr("ICON CACHE")) {
                    Line(
                        tr("CACHE"),
                        tr("{0} MB", "%.1f".format(Locale.US, cacheBytes / 1_048_576f)) + " · " + dev.console.launcher.i18n.Words.apps(index.apps.size),
                        ok = true,
                    ) {
                        BracketButton(tr("REBUILD"), onClick = {
                            vm.rebuildIcons()
                            refresh++
                        })
                    }
                }

                var crash by remember { mutableStateOf(dev.console.launcher.CrashLog.read(ctx)) }
                Section(tr("DIAGNOSTICS")) {
                    var statsRev by remember { mutableStateOf(0) }
                    val st = remember(statsRev, refresh) { dev.console.launcher.data.SearchStats }
                    Line(
                        tr("SEARCH TIME"),
                        if (st.count == 0) tr("NO SEARCHES YET")
                        else tr("LAST {0} · AVG {1} · MAX {2}", ms(st.lastMicros), ms(st.avgMicros), ms(st.maxMicros)) +
                            " · " + dev.console.launcher.i18n.Words.searches(st.count) + " · " + dev.console.launcher.i18n.Words.apps(st.appCount),
                        ok = st.count == 0 || st.maxMicros < 16_000, valueColorDim = st.count == 0,
                    ) {
                        BracketButton(tr("RESET"), onClick = { dev.console.launcher.data.SearchStats.reset(); statsRev++ })
                    }
                    Line(tr("BUG REPORT"), tr("DEVICE · SETTINGS · LAST ACTIONS · NO PERSONAL TEXT"), ok = true, valueColorDim = true, jump = "report") {
                        BracketButton(tr("SEND REPORT"), onClick = {
                            dev.console.launcher.Trail.log("send report")
                            val text = vm.bugReport()
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "Console report")
                                .putExtra(Intent.EXTRA_TEXT, text)
                            runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, color = Palette.Amber)
                    }
                    if (crash != null) {
                        Line(tr("LAST CRASH"), crash!!.lineSequence().drop(1).firstOrNull().orEmpty(), ok = false) {
                            BracketButton(tr("SHARE"), onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, crash)
                                runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }, color = Palette.Amber)
                            BracketButton(tr("CLEAR"), onClick = {
                                dev.console.launcher.CrashLog.clear(ctx)
                                crash = null
                            })
                        }
                    }
                }
            }

            BasicText(tr("CONSOLE v{0}", version), style = type.readoutLabel, modifier = Modifier.padding(top = 4.dp))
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

/** Text size by name, as people think of it: ×1.15 is LARGE. */
internal fun textSizeName(scale: Float): String = when {
    scale < 0.93f -> "SMALL"
    scale < 1.07f -> "NORMAL"
    scale < 1.22f -> "LARGE"
    else -> "LARGER"
}

/** A two-way setting: [ON | OFF], the current one lit. */
@Composable
private fun OnOff(on: Boolean, set: (Boolean) -> Unit) =
    Segmented(listOf("on" to tr("ON"), "off" to tr("OFF")), if (on) "on" else "off", { set(it == "on") })

/** The four athan choices, in order of how much they do. */
/**
 * A preset's name. English keeps MINIMAL / CONSOLE / POWER; Arabic has its own three names, kept
 * apart from the app's name (CONSOLE) and the battery line (POWER).
 */
private fun presetName(p: dev.console.launcher.data.HomePreset): String = if (!dev.console.launcher.i18n.I18n.isArabic) tr(p.label) else when (p) {
    dev.console.launcher.data.HomePreset.MINIMAL -> tr("PRESET_MINIMAL")
    dev.console.launcher.data.HomePreset.CONSOLE -> tr("PRESET_CONSOLE")
    dev.console.launcher.data.HomePreset.POWER -> tr("PRESET_POWER")
}

private fun alertChoices() = ALERT_MODES.map { it to tr(it.uppercase(Locale.US)) }

/** Microseconds as "0.42 ms". */
private fun ms(us: Long): String = "%.2f ms".format(Locale.US, us / 1000.0)

private fun cycle(list: List<String>, current: String, step: Int): String {
    val i = list.indexOf(current).coerceAtLeast(0)
    return list[(i + step + list.size) % list.size]
}

private fun openSetting(ctx: Context, action: String, packageUri: Boolean = false) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (packageUri) intent.data = ("package:" + ctx.packageName).toUri()
    runCatching { ctx.startActivity(intent) }.onFailure {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ("package:" + ctx.packageName).toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

// One group open at a time keeps settings short: opening one closes the others.
private fun Set<String>.toggle(k: String) = if (k in this) this - k else setOf(k)

/** A collapsible group of sections: ▸ TITLE / one-line summary of what's inside. */
@Composable
private fun Group(title: String, summary: String, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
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
                .clickable(role = Role.Button, onClickLabel = if (open) tr("Collapse") else tr("Expand")) {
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
private fun Section(title: String, jump: String? = null, content: @Composable () -> Unit) {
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
private fun Line(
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
