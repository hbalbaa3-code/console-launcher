package dev.darb.widgets.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.darb.widgets.R
import dev.darb.widgets.WidgetsApp
import dev.darb.widgets.athan.Athan
import dev.darb.widgets.athan.AthanLog
import dev.darb.widgets.core.AlertMode
import dev.darb.widgets.core.Hijri
import dev.darb.widgets.core.Lang
import dev.darb.widgets.core.Prayer
import dev.darb.widgets.core.PrayerCalc
import dev.darb.widgets.core.PrayerConfig
import dev.darb.widgets.core.PrayerMethod
import dev.darb.widgets.core.Weather
import dev.darb.widgets.core.WeatherState
import dev.darb.widgets.core.Words
import dev.darb.widgets.widget.WeatherJob
import dev.darb.widgets.widget.Widgets
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GROUP = RoundedCornerShape(26.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: WidgetsApp, resumed: Int, section: Pair<String, Int>?, onLanguage: () -> Unit) {
    val ctx = LocalContext.current
    val cfg by app.prayer.config.collectAsState()
    val weather by app.weather.state.collectAsState()
    val playing by Athan.playing.collectAsState()
    val w = remember(ctx) { Words(ctx) }
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L + 200L)
            now = LocalDateTime.now()
        }
    }
    var dialog by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

    fun locateNow() {
        scope.launch {
            busy = true
            toast(w.s(R.string.locating))
            val ok = runCatching { app.prayer.locate() }.getOrDefault(false)
            busy = false
            if (ok) {
                toast(w.s(R.string.located_ok, Widgets.placeName(w, app.prayer.config.value)))
                val c = app.prayer.config.value
                runCatching { app.weather.refresh(c.lat, c.lng, force = true) }
                Widgets.updateAll(ctx)
            } else {
                toast(w.s(R.string.locate_failed))
            }
        }
    }

    val locationAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locateNow() else toast(w.s(R.string.location_denied))
    }
    val backgroundAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val notifyAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var importFajr by remember { mutableStateOf(false) }
    val audioPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val fajr = importFajr
            scope.launch {
                val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Athan.import(ctx, uri, fajr) }
                if (name == null) toast(w.s(R.string.import_failed))
                else app.prayer.update { if (fajr) it.copy(fajrName = name) else it.copy(athanName = name) }
            }
        }
    }

    // First open with "Follow my location" on: ask for location once.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (cfg.autoLocate && !app.prayer.hasLocationPermission()) locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    val surfaces = LocalSurfaces.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // The prayer widget opens here at the athan settings.
    androidx.compose.runtime.LaunchedEffect(section) {
        if (section?.first == MainActivity.SECTION_ATHAN) {
            scroll.state.heightOffset = scroll.state.heightOffsetLimit
            list.scrollToItem(if (playing != null) 9 else 8)
        }
    }
    var athanLog by remember(resumed, playing) { mutableStateOf(AthanLog.read(ctx)) }
    val previewTag by Athan.previewTag.collectAsState()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = surfaces.page,
        topBar = {
            LargeTopAppBar(
                title = { Text(w.s(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = surfaces.page, scrolledContainerColor = surfaces.page),
            )
        },
    ) { pad ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { TodayCard(w, cfg, now) }
            item {
                WeatherCard(w, cfg, weather, now, onUpdate = {
                    scope.launch {
                        runCatching { app.prayer.checkNow() }
                        val c = app.prayer.config.value
                        runCatching { app.weather.refresh(c.lat, c.lng, force = true) }
                        Widgets.updateAll(ctx)
                        app.weather.state.value.error?.let { e ->
                            toast(w.s(if (e == "OFFLINE") R.string.weather_failed_offline else R.string.weather_failed_server))
                        }
                    }
                })
            }
            if (playing != null) {
                item {
                    FilledTonalButton(onClick = { Athan.stop(ctx) }, modifier = Modifier.fillMaxWidth()) { Text(w.s(R.string.stop_athan)) }
                }
            }

            item { Header(w.s(R.string.section_widgets)) }
            item {
                Group {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { if (!Widgets.requestPin(ctx, weather = false)) toast(w.s(R.string.pin_unsupported)) }, modifier = Modifier.weight(1f)) {
                            Text(w.s(R.string.add_prayer_widget), maxLines = 2)
                        }
                        FilledTonalButton(onClick = { if (!Widgets.requestPin(ctx, weather = true)) toast(w.s(R.string.pin_unsupported)) }, modifier = Modifier.weight(1f)) {
                            Text(w.s(R.string.add_weather_widget), maxLines = 2)
                        }
                    }
                    Text(
                        w.s(R.string.add_widget_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    )
                }
            }

            item { Header(w.s(R.string.section_location)) }
            item {
                Group {
                    SwitchRow(
                        w.s(R.string.follow_location),
                        w.s(if (cfg.autoLocate) R.string.follow_location_on else R.string.follow_location_off),
                        cfg.autoLocate,
                    ) { on ->
                        app.prayer.update { it.copy(autoLocate = on) }
                        if (on && !app.prayer.hasLocationPermission()) locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        else if (on) locateNow()
                    }
                    Divider()
                    Item(w.s(R.string.place), if (cfg.located) Widgets.placeName(w, cfg).let { name -> cfg.place ?: name } else w.s(R.string.not_located))
                    Divider()
                    Item(w.s(if (busy) R.string.locating else R.string.locate_now), null) {
                        if (!app.prayer.hasLocationPermission()) locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION) else locateNow()
                    }
                    Divider()
                    Item(w.s(R.string.enter_coordinates), w.coords(cfg.lat, cfg.lng)) { dialog = "coords" }
                    if (cfg.autoLocate && app.prayer.hasLocationPermission()) {
                        val bg = remember(resumed) { WeatherJob.backgroundLocation(ctx) }
                        Divider()
                        Item(
                            w.s(R.string.background_location),
                            w.s(if (bg) R.string.background_location_on else R.string.background_location_desc),
                        ) {
                            if (!bg && Build.VERSION.SDK_INT >= 29) backgroundAsk.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    }
                }
            }

            item { Header(w.s(R.string.section_prayer)) }
            item {
                Group {
                    Item(w.s(R.string.method), methodLabel(w, cfg)) { dialog = "method" }
                    Divider()
                    Item(w.s(R.string.asr_method), w.s(if (cfg.asrFactor == 2) R.string.asr_hanafi else R.string.asr_standard)) { dialog = "asr" }
                    Divider()
                    Item(w.s(R.string.high_lat), w.s(highLatText(cfg.highLat))) { dialog = "highlat" }
                    Divider()
                    Item(w.s(R.string.clock), w.s(clockText(cfg.clock))) { dialog = "clock" }
                    Divider()
                    Item(w.s(R.string.adjust_times), offsetsLabel(w, cfg)) { dialog = "offsets" }
                    Divider()
                    SwitchRow(w.s(R.string.hijri_date), Hijri.label(w, now.toLocalDate(), cfg.hijriAdjust), cfg.showHijri) { on ->
                        app.prayer.update { it.copy(showHijri = on) }
                    }
                    if (cfg.showHijri) {
                        Divider()
                        Item(w.s(R.string.hijri_adjust), hijriAdjustText(w, cfg.hijriAdjust)) { dialog = "hijri" }
                    }
                }
            }

            item { Header(w.s(R.string.section_athan)) }
            item {
                Group {
                    Prayer.entries.forEachIndexed { i, p ->
                        if (i > 0) Divider()
                        Item(w.prayer(p), w.s(alertText(cfg.alertFor(p)))) { dialog = "alert:$i" }
                    }
                    Divider()
                    Item(w.s(R.string.athan_recording), cfg.athanName ?: w.s(R.string.built_in)) { dialog = "rec:regular" }
                    Divider()
                    Item(w.s(R.string.fajr_recording), cfg.fajrName ?: w.s(R.string.built_in_fajr)) { dialog = "rec:fajr" }
                    Divider()
                    PreviewRow(w.s(R.string.preview_athan), previewTag == "regular") {
                        if (playing != null) Athan.stop(ctx) else Athan.preview(ctx, Prayer.DHUHR, AlertMode.ATHAN, "regular")
                    }
                    Divider()
                    PreviewRow(w.s(R.string.preview_fajr_athan), previewTag == "fajr") {
                        if (playing != null) Athan.stop(ctx) else Athan.preview(ctx, Prayer.FAJR, AlertMode.ATHAN, "fajr")
                    }
                    Divider()
                    SwitchRow(w.s(R.string.respect_silent), w.s(R.string.respect_silent_desc), cfg.respectSilent) { on ->
                        app.prayer.update { it.copy(respectSilent = on) }
                    }
                    Divider()
                    val next = remember(cfg, now) { Athan.nextAlert(cfg) }
                    Item(
                        if (next == null) w.s(R.string.no_alerts) else w.s(R.string.next_alert, w.prayer(next.first), w.time(next.second, cfg.use24h(ctx))),
                        null,
                    )
                    if (cfg.alerts.any { it != AlertMode.OFF }) {
                        val notifyOk = remember(resumed) { Athan.canNotify(ctx) }
                        val exactOk = remember(resumed) { Athan.canExact(ctx) }
                        val batteryOk = remember(resumed) { ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true }
                        if (!notifyOk) {
                            Divider()
                            FixRow(w.s(R.string.fix_notifications), w.s(R.string.fix)) {
                                if (Build.VERSION.SDK_INT >= 33) notifyAsk.launch(Manifest.permission.POST_NOTIFICATIONS) else openAppSettings(ctx)
                            }
                        }
                        if (!exactOk && Build.VERSION.SDK_INT >= 31) {
                            Divider()
                            FixRow(w.s(R.string.fix_exact), w.s(R.string.fix)) {
                                runCatching {
                                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName)))
                                }.onFailure { openAppSettings(ctx) }
                            }
                        }
                        if (!batteryOk) {
                            Divider()
                            FixRow(w.s(R.string.fix_battery), w.s(R.string.fix)) { openAppSettings(ctx) }
                        }
                    }
                }
            }
            // What the athan actually did, newest first: alarm set, arrived, played, skipped.
            item {
                Group {
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(w.s(R.string.athan_log), style = MaterialTheme.typography.bodyLarge)
                            if (athanLog.isNotEmpty()) Text(w.s(R.string.last_n, minOf(athanLog.size, 12).toString()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (athanLog.isNotEmpty()) TextButton(onClick = { AthanLog.clear(ctx); athanLog = emptyList() }) { Text(w.s(R.string.clear)) }
                    }
                    if (athanLog.isEmpty()) {
                        Text(
                            w.s(R.string.athan_log_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                        )
                    } else {
                        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp, top = 4.dp)) {
                            athanLog.takeLast(12).asReversed().forEach { e ->
                                val tone = when (e.kind) {
                                    AthanLog.Kind.FAILED -> MaterialTheme.colorScheme.error
                                    AthanLog.Kind.SKIPPED -> MaterialTheme.colorScheme.tertiary
                                    AthanLog.Kind.PLAYED -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                androidx.compose.foundation.layout.Row(Modifier.padding(vertical = 3.dp)) {
                                    Text(AthanLog.clock(e.at, w.arabic).let(w::digits), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(76.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            w.s(AthanLog.kindText(e.kind)) + (e.prayer?.let { " · " + w.prayer(it) } ?: ""),
                                            style = MaterialTheme.typography.labelLarge, color = tone,
                                        )
                                        val d = AthanLog.describe(w, e.detail)
                                        if (d.isNotEmpty()) Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Darb's qibla: the bearing for the prayer place, and its live compass.
            item { Header(w.s(R.string.qibla)) }
            item {
                Group {
                    val qibla = remember(cfg.lat, cfg.lng) { dev.darb.widgets.core.Qibla.bearing(cfg.lat, cfg.lng) }
                    val km = remember(cfg.lat, cfg.lng) { dev.darb.widgets.core.Qibla.roundedKm(dev.darb.widgets.core.Qibla.distanceKm(cfg.lat, cfg.lng)) }
                    Item(w.s(R.string.qibla_compass), w.s(R.string.qibla_from_north, kotlin.math.round(qibla).toInt().toString(), km.toString())) {
                        ctx.startActivity(Intent(ctx, QiblaActivity::class.java))
                    }
                }
            }

            item { Header(w.s(R.string.section_language)) }
            item {
                Group {
                    Item(w.s(R.string.section_language), w.s(langText(Lang.setting(ctx)))) { dialog = "lang" }
                }
            }
            item {
                val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                Text(
                    w.s(R.string.about, version),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }

    val d = dialog
    val close = { dialog = null }
    when {
        d == "method" -> {
            val auto = w.s(R.string.method_auto, w.s(methodText(PrayerMethod.forZone(java.time.ZoneId.systemDefault().id))))
            Choice(w, w.s(R.string.method), listOf("auto" to auto) + PrayerMethod.entries.map { it.key to w.s(methodText(it)) }, cfg.method, close) { k ->
                app.prayer.update { it.copy(method = k) }
            }
        }
        d == "asr" -> Choice(w, w.s(R.string.asr_method), listOf("1" to w.s(R.string.asr_standard), "2" to w.s(R.string.asr_hanafi)), cfg.asrFactor.toString(), close) { k ->
            app.prayer.update { it.copy(asrFactor = k.toInt()) }
        }
        d == "highlat" -> Choice(w, w.s(R.string.high_lat), listOf("angle", "middle", "seventh", "none").map { it to w.s(highLatText(it)) }, cfg.highLat, close) { k ->
            app.prayer.update { it.copy(highLat = k) }
        }
        d == "clock" -> Choice(w, w.s(R.string.clock), listOf("auto", "24", "12").map { it to w.s(clockText(it)) }, cfg.clock, close) { k ->
            app.prayer.update { it.copy(clock = k) }
        }
        d == "lang" -> Choice(w, w.s(R.string.section_language), listOf("auto", "en", "ar").map { it to w.s(langText(it)) }, Lang.setting(ctx), close) { k ->
            if (k != Lang.setting(ctx)) {
                Lang.set(ctx, k)
                onLanguage()
            }
        }
        d == "hijri" -> Choice(w, w.s(R.string.hijri_adjust), (-2..2).map { it.toString() to hijriAdjustText(w, it) }, cfg.hijriAdjust.toString(), close) { k ->
            app.prayer.update { it.copy(hijriAdjust = k.toInt()) }
        }
        d != null && d.startsWith("alert:") -> {
            val i = d.removePrefix("alert:").toInt()
            val p = Prayer.entries[i]
            Choice(w, w.prayer(p), listOf(AlertMode.OFF, AlertMode.NOTIFY, AlertMode.BEEP, AlertMode.ATHAN).map { it to w.s(alertText(it)) }, cfg.alertFor(p), close) { k ->
                app.prayer.update { c -> c.copy(alerts = c.alerts.toMutableList().also { it[i] = k }) }
                if (k != AlertMode.OFF && !Athan.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) notifyAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        d != null && d.startsWith("rec:") -> {
            val fajr = d == "rec:fajr"
            RecordingDialog(
                w = w,
                title = w.s(if (fajr) R.string.fajr_recording else R.string.athan_recording),
                custom = if (fajr) cfg.fajrName != null else cfg.athanName != null,
                onDismiss = close,
                onChoose = { close(); importFajr = fajr; audioPick.launch("audio/*") },
                onPlay = { Athan.preview(ctx, if (fajr) Prayer.FAJR else Prayer.DHUHR, AlertMode.ATHAN, if (fajr) "fajr" else "regular") },
                onBuiltIn = {
                    close()
                    Athan.remove(ctx, fajr)
                    app.prayer.update { if (fajr) it.copy(fajrName = null) else it.copy(athanName = null) }
                },
            )
        }
        d == "offsets" -> OffsetsDialog(w, cfg, close) { list -> app.prayer.update { it.copy(offsets = list) } }
        d == "coords" -> CoordsDialog(w, cfg, close) { lat, lng ->
            val ok = app.prayer.setCoordinates(lat, lng)
            if (ok) {
                close()
                scope.launch {
                    runCatching { app.weather.refresh(lat, lng, force = true) }
                    Widgets.updateAll(ctx)
                }
            }
            ok
        }
    }
}

private fun openAppSettings(ctx: Context) {
    runCatching {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
    }
}

// ---- Labels -------------------------------------------------------------------------------

fun methodText(m: PrayerMethod): Int = when (m) {
    PrayerMethod.MWL -> R.string.m_mwl
    PrayerMethod.EGYPT -> R.string.m_egypt
    PrayerMethod.UMM_AL_QURA -> R.string.m_ummalqura
    PrayerMethod.ISNA -> R.string.m_isna
    PrayerMethod.KARACHI -> R.string.m_karachi
    PrayerMethod.DUBAI -> R.string.m_dubai
    PrayerMethod.KUWAIT -> R.string.m_kuwait
    PrayerMethod.QATAR -> R.string.m_qatar
    PrayerMethod.SINGAPORE -> R.string.m_singapore
    PrayerMethod.TURKEY -> R.string.m_turkey
    PrayerMethod.ALGERIA -> R.string.m_algeria
    PrayerMethod.MOROCCO -> R.string.m_morocco
    PrayerMethod.JORDAN -> R.string.m_jordan
}

private fun methodLabel(w: Words, cfg: PrayerConfig): String =
    PrayerMethod.of(cfg.method)?.let { w.s(methodText(it)) } ?: w.s(R.string.method_auto, w.s(methodText(cfg.resolvedMethod)))

private fun highLatText(k: String): Int = when (k) {
    "middle" -> R.string.hl_middle
    "seventh" -> R.string.hl_seventh
    "none" -> R.string.hl_none
    else -> R.string.hl_angle
}

private fun clockText(k: String): Int = when (k) {
    "24" -> R.string.clock_24
    "12" -> R.string.clock_12
    else -> R.string.clock_auto
}

private fun langText(k: String): Int = when (k) {
    "en" -> R.string.lang_en
    "ar" -> R.string.lang_ar
    else -> R.string.lang_auto
}

fun alertText(mode: String): Int = when (mode) {
    AlertMode.NOTIFY -> R.string.alert_notify
    AlertMode.BEEP -> R.string.alert_beep
    AlertMode.ATHAN -> R.string.alert_athan
    else -> R.string.alert_off
}

private fun signed(w: Words, n: Int): String = w.digits((if (n > 0) "+" else if (n < 0) "−" else "") + kotlin.math.abs(n))

private fun offsetsLabel(w: Words, cfg: PrayerConfig): String {
    val changed = Prayer.entries.zip(cfg.offsets).filter { it.second != 0 }
    if (changed.isEmpty()) return w.s(R.string.adjust_none)
    return changed.joinToString("، ".takeIf { w.arabic } ?: ", ") { (p, m) -> w.s(R.string.adjust_item, w.prayer(p), signed(w, m)) }
}

private fun hijriAdjustText(w: Words, n: Int): String = when {
    n > 0 -> w.s(R.string.hijri_ahead, w.plural(R.plurals.days, n))
    n < 0 -> w.s(R.string.hijri_back, w.plural(R.plurals.days, -n))
    else -> w.s(R.string.hijri_adjust_none)
}

// ---- Cards ----------------------------------------------------------------------------------

@Composable
private fun TodayCard(w: Words, cfg: PrayerConfig, now: LocalDateTime) {
    val ctx = LocalContext.current
    val use24h = cfg.use24h(ctx)
    val day = remember(cfg, now.toLocalDate()) { PrayerCalc.day(now.toLocalDate(), cfg.lat, cfg.lng, cfg.params) }
    val next = remember(cfg, now) { PrayerCalc.next(now, cfg.lat, cfg.lng, cfg.params) }
    val recent = remember(cfg, now) { PrayerCalc.recent(day.times, now) }
    Group {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_crescent), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(w.s(R.string.today), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(Widgets.placeName(w, cfg), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (cfg.showHijri) {
                Text(Hijri.label(w, now.toLocalDate(), cfg.hijriAdjust), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.height(10.dp))
            val rows = listOf<Pair<Prayer?, LocalDateTime>>(
                Prayer.FAJR to day.times.getValue(Prayer.FAJR),
                null to day.sunrise,
                Prayer.DHUHR to day.times.getValue(Prayer.DHUHR),
                Prayer.ASR to day.times.getValue(Prayer.ASR),
                Prayer.MAGHRIB to day.times.getValue(Prayer.MAGHRIB),
                Prayer.ISHA to day.times.getValue(Prayer.ISHA),
            )
            val highlight = recent?.first ?: next.prayer.takeIf { next.at.toLocalDate() == now.toLocalDate() }
            rows.forEach { (p, at) ->
                val hot = p != null && p == highlight
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (hot) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (p == null) w.s(R.string.sunrise) else w.prayer(p),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (hot) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (p == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (hot) {
                        Text(
                            if (recent != null) w.s(R.string.count_now) else w.s(R.string.count_in, w.span(next.minutesLeft)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 10.dp),
                        )
                    }
                    if (p != null && cfg.alertFor(p) != AlertMode.OFF) {
                        Image(
                            painterResource(if (cfg.alertFor(p) == AlertMode.NOTIFY) R.drawable.ic_alert_notify else R.drawable.ic_alert_sound),
                            null, Modifier.size(16.dp).padding(end = 2.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(w.time(at, use24h), style = MaterialTheme.typography.bodyLarge, fontWeight = if (hot) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun WeatherCard(w: Words, cfg: PrayerConfig, state: WeatherState, now: LocalDateTime, onUpdate: () -> Unit) {
    val ctx = LocalContext.current
    val data = state.data
    Group {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.s(R.string.weather), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onUpdate, enabled = !state.loading) { Text(w.s(if (state.loading) R.string.updating else R.string.update)) }
            }
            if (data == null) {
                Text(w.s(R.string.weather_waiting), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(Widgets.skyIcon(data.sky, data.isDay)), null, Modifier.size(56.dp))
                Spacer(Modifier.width(14.dp))
                Text(w.deg(Weather.fmt(data.temp)), fontSize = 44.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(w.s(Widgets.skyText(data.sky)), style = MaterialTheme.typography.titleMedium)
                    data.today?.let { Text(w.s(R.string.hilo, w.deg(Weather.fmt(it.max)), w.deg(Weather.fmt(it.min))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(w.s(R.string.feels_short, w.deg(Weather.fmt(data.feels))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                listOf(w.s(R.string.humidity, data.humidity), w.s(R.string.wind, Weather.fmt(data.windKmh)), w.s(R.string.uv, Weather.fmt(data.uv))).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Widgets.headsUp(w, data, now, cfg.use24h(ctx))?.let { line ->
                Text(
                    Widgets.lineText(w, line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (line.level) {
                        2 -> MaterialTheme.colorScheme.error
                        1 -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            val age = Weather.ageMinutes(data, System.currentTimeMillis())
            Text(
                if (age < 1) w.s(R.string.updated_just_now) else w.s(R.string.updated_ago, w.span(age)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

// ---- Building blocks ------------------------------------------------------------------------

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 12.dp),
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(GROUP).background(LocalSurfaces.current.group)) { content() }
}

@Composable
private fun Divider() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun Item(title: String, summary: String?, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!summary.isNullOrEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PreviewRow(title: String, playing: Boolean, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        androidx.compose.material3.FilledTonalIconButton(onClick = onClick) {
            androidx.compose.material3.Icon(
                painterResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play), contentDescription = title,
            )
        }
    }
}

@Composable
private fun FixRow(text: String, action: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun Choice(w: Words, title: String, options: List<Pair<String, String>>, selected: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (key, label) ->
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = key == selected, role = Role.RadioButton) { onPick(key); onDismiss() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = key == selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(w.s(R.string.cancel)) } },
    )
}

@Composable
private fun RecordingDialog(w: Words, title: String, custom: Boolean, onDismiss: () -> Unit, onChoose: () -> Unit, onPlay: () -> Unit, onBuiltIn: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TextButton(onClick = onPlay) { Text(w.s(R.string.play)) }
                TextButton(onClick = onChoose) { Text(w.s(R.string.choose_file)) }
                if (custom) TextButton(onClick = onBuiltIn) { Text(w.s(R.string.use_built_in)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(w.s(R.string.done)) } },
    )
}

@Composable
private fun OffsetsDialog(w: Words, cfg: PrayerConfig, onDismiss: () -> Unit, onChange: (List<Int>) -> Unit) {
    var values by remember { mutableStateOf(cfg.offsets) }
    AlertDialog(
        onDismissRequest = { onChange(values); onDismiss() },
        title = { Text(w.s(R.string.adjust_times)) },
        text = {
            Column {
                Prayer.entries.forEachIndexed { i, p ->
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(w.prayer(p), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { values = values.toMutableList().also { it[i] = (it[i] - 1).coerceAtLeast(-30) } }) { Text("−", fontSize = 20.sp) }
                        Box(Modifier.width(72.dp), contentAlignment = Alignment.Center) {
                            Text(w.s(R.string.minutes_short, signed(w, values[i])), style = MaterialTheme.typography.bodyLarge)
                        }
                        TextButton(onClick = { values = values.toMutableList().also { it[i] = (it[i] + 1).coerceAtMost(30) } }) { Text("+", fontSize = 20.sp) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onChange(values); onDismiss() }) { Text(w.s(R.string.done)) } },
    )
}

@Composable
private fun CoordsDialog(w: Words, cfg: PrayerConfig, onDismiss: () -> Unit, onSave: (Double, Double) -> Boolean) {
    var lat by remember { mutableStateOf("%.4f".format(java.util.Locale.US, cfg.lat)) }
    var lng by remember { mutableStateOf("%.4f".format(java.util.Locale.US, cfg.lng)) }
    var bad by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(w.s(R.string.enter_coordinates)) },
        text = {
            Column {
                OutlinedTextField(lat, { lat = it; bad = false }, label = { Text(w.s(R.string.latitude)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(lng, { lng = it; bad = false }, label = { Text(w.s(R.string.longitude)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (bad) Text(w.s(R.string.coords_bad), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = lat.trim().replace(',', '.').toDoubleOrNull()
                val b = lng.trim().replace(',', '.').toDoubleOrNull()
                bad = a == null || b == null || !onSave(a, b)
            }) { Text(w.s(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(w.s(R.string.cancel)) } },
    )
}
