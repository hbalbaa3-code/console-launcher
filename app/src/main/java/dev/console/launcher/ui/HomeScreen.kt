package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.ui.semantics.clearAndSetSemantics
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import dev.console.launcher.data.BatteryReading
import dev.console.launcher.data.NetReading
import dev.console.launcher.data.PrayerConfig
import dev.console.launcher.data.StorageReading
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.console.launcher.ui.theme.LocalType
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.i18n.tr

@Composable
fun HomeScreen(vm: LauncherViewModel) {
    val index by vm.index.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    // Read only inside LiveHud (and the first-frame boot lines), so a battery or network change
    // redraws the HUD, not the whole home screen.
    val batteryState = vm.battery.collectAsStateWithLifecycle()
    val storageState = vm.storage.collectAsStateWithLifecycle()
    val networkState = vm.network.collectAsStateWithLifecycle()
    val prayer by vm.prayer.collectAsStateWithLifecycle()
    val locationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) vm.locate() }
    val weatherPlace by vm.weatherPlace.collectAsStateWithLifecycle()

    val actions = LocalActions.current
    val widgetState by rememberWidgetSlot().state.collectAsStateWithLifecycle()
    val hasWidget = widgetState.id != null

    // Re-checked every time home comes back into view (e.g. returning from Settings).
    var isDefault by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        isDefault = vm.isDefaultHome()
        onPauseOrDispose { }
    }

    // ATMOS: refreshes every 30 minutes while home is in view (at once if the last reading is
    // older); nothing runs in the background.
    val weather by vm.weather.collectAsStateWithLifecycle()
    val homeScope = androidx.compose.runtime.rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        val job = homeScope.launch { vm.weatherLoop() }
        onPauseOrDispose { job.cancel() }
    }

    val focusManager = LocalFocusManager.current
    val haptics = rememberHaptics()
    val ctx = LocalContext.current

    // Back never exits the launcher.
    BackHandler(enabled = true) { vm.onBack() }

    LaunchedEffect(vm.homeResets) { focusManager.clearFocus(force = true) }
    LaunchedEffect(vm.drawerOpen) { if (vm.drawerOpen) focusManager.clearFocus(force = true) }

    CompositionLocalProvider(
        LocalIcons provides vm,
        // Read again on each entry: the phone setting can change while Console is in the background.
        LocalEntry provides Entry(vm.entries, layout.motion && !remember(vm.entries) { systemAnimationsOff(ctx) }),
    ) {
        Box(Modifier.fillMaxSize().background(Palette.Canvas).dotGrid()) {
            // While a full-screen panel covers home, TalkBack shouldn't wander onto it underneath.
            val covered = vm.drawerOpen || vm.settingsOpen || vm.widgetPickerOpen || vm.qiblaOpen || vm.onboarding
            Column(
                Modifier
                    .fillMaxSize()
                    .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier)
                    .systemBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(top = 8.dp, bottom = 10.dp)
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
                    .pointerInput(Unit) {
                        var total = 0f
                        val threshold = 64.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onVerticalDrag = { change, dy ->
                                total += dy
                                change.consume()
                            },
                            onDragEnd = {
                                when {
                                    total < -threshold -> {
                                        haptics.tick()
                                        vm.openDrawer()
                                    }
                                    total > threshold -> {
                                        if (expandNotifications(ctx)) haptics.tick() else {
                                            haptics.reject()
                                            vm.showFlash(tr(R.string.can_t_open_notifications_swipe_from_the_top), alert = true)
                                        }
                                    }
                                }
                            },
                        )
                    },
            ) {
                if (!isDefault) {
                    DefaultHomeBanner(onSet = actions::requestDefaultHome)
                    Spacer(Modifier.height(8.dp))
                }

                // Top section takes what's left; the scratchpad gives up height first so the
                // dock and prompt (the thumb zone) never get pushed off screen.
                // Reflow ([HomeFit]): measure what each panel takes and what's left for ATMOS;
                // when that's too little, step the HUD and then the dock down, and back up
                // when the room returns (e.g. a dock row removed). When room is left that ATMOS
                // can't use (it shows all it has, or its next line doesn't fit), the clock and
                // then the dock grow into it; what's left after that makes the dock tiles a little
                // taller, and only what they can't take is spread between the panels.
                val density = androidx.compose.ui.platform.LocalDensity.current
                var topH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // Measured at least once: a top section squeezed to 0 then means "step down", not "not laid out yet".
                var topMeasured by remember { mutableStateOf(false) }
                var hudH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                var weatherH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // What ATMOS would take for its next line or its hourly row (px); 0: all shown.
                var weatherWant by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // What ATMOS's extra heads-up lines take: filler it gives up when anything grows.
                var weatherFlex by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // What ATMOS's next extra heads-up would take (px); 0: none left.
                var weatherNext by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // Height lent to each dock row from what's left at the end ([HomeFit.dockExtra]).
                var dockExtra by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                var topW by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // What the dock had been lent when the top section was last measured: the loops
                // read it with that measurement, never with a loan the layout hasn't seen yet
                // (that mix made home redraw for ever).
                var topLent by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                // Written while the dock is measured (before the top section, in the same pass):
                // the loan the dock was really laid out with. Plain memory, not state.
                val dockLaid = remember { IntArray(1) }
                var widgetH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                var scratchH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                var fitLevel by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                val savings = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
                val costs = remember { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
                var entered by remember { mutableStateOf<Pair<Int, Float>?>(null) }
                val enteredAt = remember { HashMap<Int, Float>() }
                // A new look, text size or set of panels changes every height the savings were
                // measured with: start again from full and step down afresh, or a level entered
                // under the old look can't find its way back up (weather left squeezed).
                val activeRows = layout.tabs.firstOrNull { it.id == layout.activeId }?.rows
                androidx.compose.runtime.LaunchedEffect(layout.look, layout.textScale, layout.hidden, layout.quietStatus, layout.frequentRow, activeRows, hasWidget) {
                    if (fitLevel != 0 || savings.isNotEmpty() || costs.isNotEmpty()) {
                        savings.clear()
                        costs.clear()
                        enteredAt.clear()
                        entered = null
                        fitLevel = 0
                    }
                    dockExtra = 0
                }
                val weatherOn = "weather" !in layout.hidden
                val scratchShown = "scratchpad" !in layout.hidden
                val panels = 1 + (if (weatherOn) 1 else 0) + (if (hasWidget) 1 else 0) + (if (scratchShown) 1 else 0)
                val gapsPx = with(density) { (10 * (panels - 1)).dp.toPx() }
                val fixedPx = hudH + (if (hasWidget) widgetH else 0) + (if (scratchShown) scratchH else 0) + gapsPx
                val dockRows = layout.active.rows
                // The dock gives back what it was lent, so the loops count it as free room.
                val lent = topLent
                val offered = topH - fixedPx + lent
                val spare = offered - (if (weatherOn) weatherH else 0)
                val want = if (weatherOn) weatherWant.toFloat() else 0f
                // Room for the grow and shrink loops: the extra heads-ups count as free.
                val room = spare + (if (weatherOn) weatherFlex else 0)
                val need = if (weatherOn) with(density) { (104 * layout.textScale / 1.15f).dp.toPx() } else 1f
                val margin = with(density) { 12.dp.toPx() }
                // First guesses at what growing costs; the real cost is measured on the way in.
                val guess: (Int) -> Float = { lvl ->
                    with(density) { if (lvl == -1) 40.dp.toPx() else ((activeRows ?: 2) * 22).dp.toPx() }
                }
                val nextLine = if (weatherOn) weatherNext.toFloat() else 0f
                androidx.compose.runtime.LaunchedEffect(offered, need, room, spare, want, nextLine) {
                    if (!topMeasured || hudH <= 0) return@LaunchedEffect
                    // Record what the level we just entered freed (stepping down) or cost
                    // (growing), for deciding later whether to step back. Both are read off the
                    // room the other panels leave, which the weather's own lines don't change.
                    entered?.let { (lvl, before) ->
                        if (fitLevel == lvl) {
                            if (lvl > 0) savings[lvl] = (offered - before).coerceAtLeast(0f)
                            else costs[lvl] = (before - offered).coerceAtLeast(0f)
                        }
                        entered = null
                    }
                    val n = HomeFit.step(fitLevel, offered, need, room, want, savings, costs, guess, margin)
                    HomeFit.settle(fitLevel, n, enteredAt, costs)
                    HomeFitTrace.add("L$fitLevel>$n off=${offered.toInt()} need=${need.toInt()} room=${room.toInt()} spare=${spare.toInt()} want=${want.toInt()} lent=$lent E=$dockExtra top=$topH hud=$hudH atm=$weatherH costs=$costs")
                    if (n > fitLevel && n > 0) entered = n to offered
                    if (n < fitLevel && n < 0) { entered = n to offered; enteredAt[n] = room }
                    if (n != fitLevel) {
                        // A new level changes every height: take the loan back, lend again after.
                        dockExtra = 0
                        fitLevel = n
                    } else {
                        val tileW = (topW - with(density) { 24.dp.toPx() }) / 4f
                        val extra = if (spare < 0f) 0 else HomeFit.dockExtra(
                            room = spare, want = if (want in 1f..spare) want else nextLine, margin = with(density) { 2.dp.toPx() }, rows = dockRows,
                            tileW = tileW, aspect = dockAspect(dockRows, HomeFit.slimDock(fitLevel), HomeFit.tallDock(fitLevel)),
                        )
                        // A pixel either way is rounding, not room: leave it, so home settles.
                        if (kotlin.math.abs(extra - dockExtra) > 1 || (extra == 0 && dockExtra != 0)) {
                            HomeFitTrace.add("  E $dockExtra>$extra")
                            dockExtra = extra
                        }
                    }
                }
                Column(
                    Modifier.weight(1f).layout { me, c ->
                        // Read here, while measuring: the dock was measured just before in this
                        // same pass, so its loan and this height belong together (callbacks after
                        // layout can pair a height with another frame's loan).
                        val p = me.measure(c)
                        val lentNow = dockLaid[0]
                        if (topH != p.height) topH = p.height
                        if (topW != p.width) topW = p.width
                        if (topLent != lentNow) topLent = lentNow
                        if (!topMeasured) topMeasured = true
                        this.layout(p.width, p.height) { p.place(0, 0) }
                    },
                    verticalArrangement = SpreadGaps,
                ) {
                    LiveHud(
                        battery = batteryState,
                        storage = storageState,
                        network = networkState,
                        prayer = prayer,
                        modifier = Modifier.reveal(0).testTag("home-hud").onSizeChanged { hudH = it.height },

                        hidden = layout.hidden,
                        quiet = layout.quietStatus,
                        size = HomeFit.hud(fitLevel),
                        onSetLocation = {
                            if (vm.hasLocationPermission()) vm.locate()
                            else locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                    )
                    if (weatherOn) {
                        AtmosPanel(
                            state = weather,
                            place = weatherPlace.placeLabel,
                            onExpand = { vm.expand("weather") },
                            onUpdate = vm::refreshWeather,
                            // Measured last, with what's left: the panel fits its heads-up lines
                            // to that height, and the scratchpad below always gets its line.
                            modifier = Modifier.weight(1f, fill = false).reveal(1).testTag("home-atmos").onSizeChanged { weatherH = it.height },
                            onFit = { fit ->
                                if (weatherWant != fit.want) weatherWant = fit.want
                                if (weatherFlex != fit.flex) weatherFlex = fit.flex
                                if (weatherNext != fit.next) weatherNext = fit.next
                            },
                        )
                    }
                    if (hasWidget) WidgetPanel(vm = vm, modifier = Modifier.reveal(1).testTag("home-widget").onSizeChanged { widgetH = it.height })
                    // Folded to one line; opens over home when tapped.
                    if (scratchShown) ScratchLine(
                        text = layout.scratchpad,
                        math = layout.scratchMath,
                        onOpen = { vm.expand("scratch") },
                        modifier = Modifier.reveal(2).testTag("home-scratch").onSizeChanged { scratchH = it.height },
                    )
                }
                Spacer(Modifier.height(10.dp))

                if (layout.frequentRow) {
                    FrequentRow(vm = vm, layout = layout, index = index, modifier = Modifier.reveal(3).testTag("home-frequent"))
                    Spacer(Modifier.height(10.dp))
                }
                TabChips(tabs = layout.tabs, activeId = layout.activeId, vm = vm, modifier = Modifier.reveal(3).testTag("home-tabs"))
                Spacer(Modifier.height(10.dp))
                TacticalDock(
                    slots = vm.dockFor(layout, index),
                    tab = layout.active,
                    moveFrom = vm.moveFrom,
                    vm = vm,
                    modifier = Modifier.reveal(4).let { m ->
                        val laid = dockExtra * layout.active.rows
                        m.layout { me, c ->
                            val p = me.measure(c)
                            dockLaid[0] = laid
                            this.layout(p.width, p.height) { p.place(0, 0) }
                        }
                    },
                    slim = HomeFit.slimDock(fitLevel),
                    tall = HomeFit.tallDock(fitLevel),
                    extraRowPx = dockExtra,
                )
                Spacer(Modifier.height(10.dp))
                CommandLine(
                    // Read inside the prompt only, so a status message redraws that line, not home.
                    flashOf = { vm.flash },
                    moveActive = vm.moveFrom != null,
                    onOpen = { vm.openDrawer() },
                    onCancelMove = vm::cancelMove,
                    onSys = vm::openSettings,
                    modifier = Modifier.reveal(5),
                )
            }

            AtmosSheet(
                visible = vm.expanded == "weather",
                state = weather,
                place = weatherPlace.placeLabel,
                placeStatus = atmosPlaceStatus(weatherPlace),
                onClose = { vm.expand(null) },
                onUpdate = vm::refreshWeather,
            )
            ScratchSheet(
                visible = vm.expanded == "scratch",
                text = layout.scratchpad,
                revision = layout.scratchRevision,
                math = layout.scratchMath,
                onChange = vm::setScratchpad,
                onReplace = vm::replaceScratchpad,
                onClose = { vm.expand(null) },
            )
            SearchDrawer(vm = vm, index = index, layout = layout)
            SettingsPanel(vm = vm, index = index)
            WidgetPicker(vm = vm)
            QiblaPanel(vm = vm)
            if (vm.onboarding) Onboarding(vm)
            vm.tabEdit?.let { edit -> TabNameDialog(edit, onDone = vm::commitTabEdit, onCancel = vm::cancelTabEdit) }
            vm.labelEdit?.let { app ->
                LabelDialog(
                    app,
                    current = layout.labels[app.key].orEmpty(),
                    onDone = { vm.setLabel(app, it) },
                    onCancel = { vm.labelEdit = null },
                )
            }
            vm.coordPrompt?.let { target ->
                // The one place, for prayer times and the weather.
                val (lat, lng, located) = Triple(prayer.lat, prayer.lng, prayer.located)
                PromptDialog(
                    key = "coords-$target",
                    title = tr(R.string.location),
                    hint = tr(R.string.latitude_longitude_in_decimal_degrees_find_t),
                    initial = if (located) "%.4f, %.4f".format(java.util.Locale.US, lat, lng) else "",
                    placeholder = "30.0444, 31.2357",
                    maxLength = 40,
                    uppercase = false,
                    confirm = tr(R.string.set),
                    onDone = vm::submitCoordinates,
                    onCancel = vm::closeCoordPrompt,
                    numeric = true,
                )
            }

            if (vm.bootPending) {
                // Real readings, not decoration: each line fills in as its value arrives
                // (the app index and battery usually land within the first frames).
                val icons by androidx.compose.runtime.produceState(-1) { value = vm.iconCacheCount() }
                val next = remember(prayer) {
                    if (!prayer.enabled || !prayer.located) null
                    else dev.console.launcher.data.PrayerCalc.next(java.time.LocalDateTime.now(), prayer.lat, prayer.lng, prayer.params)
                }
                val battery = batteryState.value
                val network = networkState.value
                val lines = listOf(
                    BootLine(tr(R.string.apps), if (index.apps.isEmpty()) tr(R.string.scanning) else (if (dev.console.launcher.i18n.I18n.isArabic) dev.console.launcher.i18n.Words.apps(index.apps.size) else tr(R.string.s_0_found, index.apps.size))),
                    BootLine(tr(R.string.icons), when { icons < 0 -> "…"; icons == 0 -> tr(R.string.drawing); else -> tr(R.string.s_0_cached, icons) }),
                    BootLine(tr(R.string.layout), layout.active.name + " · " + dev.console.launcher.i18n.Words.tabs(layout.tabs.size)),
                    BootLine(
                        tr(R.string.power),
                        battery?.let { "${it.percent}%" + if (it.charging) " · " + tr(R.string.charging) else "" } ?: "…",
                        ok = battery?.let { it.percent > 15 || it.charging } ?: true,
                    ),
                    BootLine(
                        tr(R.string.network),
                        network?.let { n -> if (n.kind == dev.console.launcher.data.NetKind.NONE) tr(R.string.no_link) else tr(n.kind.label) + if (n.validated) " · " + tr(R.string.ok) else "" } ?: "…",
                        ok = network?.kind != dev.console.launcher.data.NetKind.NONE,
                    ),
                    BootLine(
                        tr(R.string.next_prayer),
                        next?.let { dev.console.launcher.i18n.Script.prayer(it.prayer) + " " + it.at.format(java.time.format.DateTimeFormatter.ofPattern(if (prayer.use24h) "HH:mm" else "h:mm a", dev.console.launcher.i18n.I18n.locale)) } ?: tr(R.string.off),
                    ),
                )
                val version = remember {
                    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
                }
                BootOverlay(lines = lines, version = "v$version", onDone = vm::finishBoot)
            }
        }
    }
}

@Composable
private fun DefaultHomeBanner(onSet: () -> Unit) {
    val type = LocalType.current
    Row(
        Modifier
            .fillMaxWidth()
            .panel(border = Palette.Amber, fill = Palette.AmberWash)
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(tr(R.string.not_the_default_home_app), style = type.chip.copy(color = Palette.Amber), modifier = Modifier.weight(1f))
        BracketButton(tr(R.string.set), onClick = onSet, color = Palette.Amber)
    }
}

/**
 * Pulls down the notification shade. Hidden-but-allowed framework API used by launchers; there is
 * no public one. Returns false when a future Android or a vendor build removes it, so the swipe
 * says so instead of silently doing nothing.
 */
@SuppressLint("WrongConstant")
private fun expandNotifications(context: Context): Boolean {
    val service = context.getSystemService("statusbar") ?: return false
    return runCatching {
        Class.forName("android.app.StatusBarManager")
            .getMethod("expandNotificationsPanel")
            .invoke(service)
        true
    }.getOrDefault(false)
}

/** The HUD with its live readings read here, so only this part recomposes when they change. */
@Composable
private fun LiveHud(
    battery: State<BatteryReading?>,
    storage: State<StorageReading?>,
    network: State<NetReading?>,
    prayer: PrayerConfig,
    modifier: Modifier,
    hidden: Set<String>,
    quiet: Boolean,
    size: HomeFit.Hud,
    onSetLocation: () -> Unit,
) {
    TelemetryHud(
        battery = battery.value,
        storage = storage.value,
        network = network.value,
        prayer = prayer,
        modifier = modifier,
        hidden = hidden,
        quiet = quiet,
        size = size,
        onSetLocation = onSetLocation,
    )
}

/**
 * The top section's spacing: at least 10 dp between panels, and whatever height is left over
 * shared out evenly between them, so home never ends in one blank band. Panels of no height
 * take no gap.
 */
private object SpreadGaps : androidx.compose.foundation.layout.Arrangement.Vertical {
    override val spacing = 10.dp
    override fun androidx.compose.ui.unit.Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val shown = sizes.count { it > 0 }
        val min = spacing.roundToPx()
        val gap = if (shown > 1) maxOf(min, (totalSize - sizes.sum()) / (shown - 1)) else 0
        var y = 0
        sizes.forEachIndexed { i, h ->
            outPositions[i] = y
            if (h > 0) y += h + gap
        }
    }
}
