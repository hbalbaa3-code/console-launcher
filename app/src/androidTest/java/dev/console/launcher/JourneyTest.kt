package dev.console.launcher

import android.graphics.Bitmap
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.console.launcher.data.Command
import dev.console.launcher.data.Commands
import dev.console.launcher.i18n.I18n
import dev.console.launcher.i18n.Script
import dev.console.launcher.ui.LauncherViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * The CI robot's scripted walk through Console on an emulator: the things a person does in
 * the first ten minutes, with a screenshot at every stop. Runs in order (j01 first: setup).
 * Every failure also leaves a FAIL-<test>.png of the screen at that moment.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class JourneyTest {
    private val rule = createAndroidComposeRule<MainActivity>()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext

    private val watcher = object : TestWatcher() {
        override fun starting(d: Description) = robotNote("== ${d.methodName}")
        override fun succeeded(d: Description) = robotNote("   PASS ${d.methodName}")
        override fun failed(e: Throwable, d: Description) {
            robotNote("   FAIL ${d.methodName}: ${e.toString().take(300)}")
            runCatching {
                val dir = File(ctx.filesDir, "shots").apply { mkdirs() }
                instr.uiAutomation.takeScreenshot()?.let { b ->
                    File(dir, "FAIL-${d.methodName}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    // The watcher sits inside the compose rule so a failure's screenshot shows the live screen.
    @get:Rule val chain: RuleChain = RuleChain.outerRule(rule).around(watcher)

    private val robot by lazy { Robot(rule) }
    private val vm: LauncherViewModel get() = ViewModelProvider(rule.activity)[LauncherViewModel::class.java]
    private val device: UiDevice get() = UiDevice.getInstance(instr)

    private fun robotNote(s: String) {
        runCatching { File(File(ctx.filesDir, "shots").apply { mkdirs() }, "journey.txt").appendText(s + "\n") }
    }

    /** Back to a plain home screen (setup finished, boot readout gone, nothing open). */
    private fun home() {
        rule.waitUntil(10_000) { !vm.bootPending }
        if (vm.onboarding) robot.ui { vm.finishOnboarding() } // j01 failed: don't cascade
        robot.ui { vm.onBack(); vm.onBack(); vm.onBack(); vm.onBack() }
        robot.waitForBar()
    }

    @Test fun j01_setup() {
        if (!vm.onboarding) { robot.note("  setup already done"); return }
        assertFalse("boot readout must not cover setup", vm.bootPending)
        robot.waitFor("BEGIN")
        robot.shot("setup-welcome")
        var guard = 0
        while (!robot.exists("START") && guard++ < 8) {
            robot.tap(if (robot.exists("BEGIN")) "BEGIN" else "NEXT")
            robot.shot("setup-step")
        }
        robot.tap("START")
        robot.waitForBar()
        assertFalse("setup finished", vm.onboarding)
        robot.shot("home-first")
    }

    @Test fun j02_home() {
        home()
        assertTrue(robot.exists("[SYS]"))
        robot.shot("home")
    }

    @Test fun j03_search() {
        home()
        robot.tapBar()
        rule.waitUntil(8_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        val field = rule.onNode(hasSetTextAction())
        robot.shot("search-open")
        fun type(q: String) {
            field.performTextClearance()
            if (q.isNotEmpty()) field.performTextInput(q)
            rule.waitForIdle()
        }
        // Maths: what the screen shows must match the calculator's own answer.
        for (q in listOf(
            "5x5", "2500 + 14%", "(3+4)/2", "257k * 2",
            // One conversion per kind, as typed on a phone.
            "257k mi to km", "1 sq m to sq ft", "1 gal to l", "5kg to lb", "37 c to f", "1 bar to psi",
            "100 km/h to mph", "60 m3/h to l/min", "90 min to h", "1 kWh to MJ", "100 kW to hp",
            "1 kN to lbf", "400 Nm to lb ft", "180 deg to rad", "1500 MB to GB", "5000 م إلى كم",
        )) {
            type(q)
            // The screen shows the reading form (grouped, conversions rounded); copy keeps .value.
            val value = ((Commands.parse(q) ?: Commands.implicit(q)) as? Command.Calc)?.shown
            if (value != null) robot.waitFor("= $value")
            robot.note("  $q -> $value")
            assertTrue("no answer for $q", value != null)
            if (q in setOf("5x5", "257k mi to km", "400 Nm to lb ft", "5000 م إلى كم")) robot.shot("search-calc")
        }
        type("zzqxv qqq")
        robot.shot("search-nothing")
        type("0100 123 4567")
        robot.shot("search-number")
        type("set")
        robot.shot("search-set")
        type("")
        robot.shot("search-all-apps")
        home()
    }

    @Test fun j04_settings() {
        home()
        robot.tap("[SYS]")
        robot.waitFor("SYS / CONFIG")
        robot.shot("settings")
        // Each group toggled twice (open and closed, in whichever order it starts), by tag:
        // a group's summary line changes when it opens.
        for (group in listOf("GENERAL", "HOME", "LOOK", "WEATHER", "PRAYER & ATHAN", "SYSTEM")) {
            robot.tapTag("group:$group")
            robot.shot("settings-group")
            robot.tapTag("group:$group")
        }
        // The report a person would send, built on a real device.
        var report = ""
        robot.ui { report = vm.bugReport() }
        File(robot.dir, "bug-report.txt").writeText(report)
        assertTrue(report.startsWith("DARB REPORT"))
        assertFalse("report failed: " + report.take(200), report.startsWith("Report failed"))
        home()
    }

    @Test fun j05_looks() {
        home()
        for (look in listOf("paper", "night", "ink", "telemetry")) {
            robot.ui { vm.setLook(look) }
            robot.shot("look-$look")
            robot.ui { vm.openSettings() }
            robot.shot("look-$look-settings")
            home()
        }
    }

    @Test fun j06_arabic() {
        home()
        try {
            robot.ui { Script.set(ctx, Script.Item.PRAYER, "ar") }
            robot.shot("prayer-widget-arabic")
            robot.ui { I18n.set(ctx, "ar") }
            robot.shot("arabic-home")
            robot.ui { vm.openSettings() }
            robot.shot("arabic-settings")
            robot.ui { vm.onBack(); vm.openDrawer() }
            robot.shot("arabic-search")
        } finally {
            robot.ui { I18n.set(ctx, "en"); Script.set(ctx, Script.Item.PRAYER, "auto") }
            home()
        }
    }

    @Test fun j07_text_size() {
        home()
        try {
            for (s in listOf(1.3f, 0.85f)) {
                robot.ui { vm.setTextScale(s) }
                robot.shot("text-$s")
            }
        } finally {
            robot.ui { vm.setTextScale(1f) }
        }
    }

    @Test fun j08_dock_rows() {
        home()
        val tab = vm.layout.value.tabs.first { it.id == vm.layout.value.activeId }
        try {
            for (extra in 1..3) {
                robot.ui { vm.setRows(vm.layout.value.tabs.first { it.id == tab.id }, tab.rows + extra) }
                robot.note("  rows ${tab.rows + extra}")
                robot.shot("rows-${tab.rows + extra}")
            }
        } finally {
            robot.ui { vm.setRows(vm.layout.value.tabs.first { it.id == tab.id }, tab.rows) }
        }
        robot.shot("rows-restored")
    }

    @Test fun j09_panels() {
        home()
        robot.ui { vm.expand("weather") }
        robot.shot("atmos-sheet")
        // Tap readings for what they mean (only when the emulator got a reading). The sheet
        // opens fresh for each: an open explanation pushes the next tile below the screen.
        for (g in listOf("HUMIDITY", "WIND", "UV")) {
            home()
            robot.ui { vm.expand("weather") }
            rule.waitForIdle()
            if (!robot.exists(g)) break
            robot.tap(g)
            robot.waitFor("WHAT IT IS")
            robot.shot("explain-" + g.lowercase())
        }
        home()
        robot.ui { vm.expand("scratch") }
        robot.shot("scratchpad")
        home()
    }

    /** Prayer times and the weather share one place: keeping it from WEATHER keeps both, and back again. */
    @Test fun j09b_weather_place() {
        home()
        // Only the WEATHER group open, so the one [KEEP THIS PLACE] on screen is in WEATHER.
        robot.ui { vm.sysGroups = setOf("weather"); vm.openSettings() }
        robot.waitFor("SYS / CONFIG")
        robot.waitFor("goes to open-meteo.com", substring = true)
        if (robot.exists("[KEEP THIS PLACE]")) {
            robot.node("[KEEP THIS PLACE]").let { runCatching { it.performScrollTo() } }
            robot.shot("settings-weather-location")
            robot.tap("[KEEP THIS PLACE]")
            robot.shot("weather-kept")
        } else {
            robot.ui { vm.setAutoLocate(false) }
        }
        assertFalse("place fixed", vm.prayer.value.autoLocate)
        assertFalse("weather fixed with it", vm.weatherPlace.value.auto)
        assertTrue("same place", vm.weatherPlace.value.lat == vm.prayer.value.lat && vm.weatherPlace.value.lng == vm.prayer.value.lng)
        robot.ui { vm.setAutoLocate(true) }
        assertTrue("both follow again", vm.prayer.value.autoLocate && vm.weatherPlace.value.auto)
        // Back on AUTO it checks the location ("CHECKING LOCATION…" on the command line); the
        // emulator has no fix, so every provider times out (~40 s) before the prompt returns.
        // Settings covers home (and hides it from the screen reader, so the bar's tag too):
        // close it first, then wait on the bar.
        robot.ui { vm.closeSettings() }
        rule.waitUntil(70_000) { robot.hasTag("console-bar") && vm.flash == null }
        robot.shot("after-location-check")
        home()
        // The full view opens only with a reading; the emulator's network can be slow.
        val reading = runCatching { rule.waitUntil(45_000) { vm.weather.value.data != null } }.isSuccess
        if (!reading) {
            robot.note("  no weather reading on the emulator: header check skipped")
            return
        }
        robot.ui { vm.expand("weather") }
        robot.waitFor("FOLLOWS YOU", substring = true)
        robot.shot("atmos-place-status")
        home()
    }

    /**
     * Nothing cut, anywhere a person looks first: home, ATMOS, settings and search, in English
     * and Arabic, at normal, LARGE and the largest text. Every cut text is written to the log
     * with where it was, and the journey fails if there is any.
     */
    @Test fun j11_no_cut_text() {
        home()
        val cut = mutableListOf<String>()
        fun check(where: String) {
            rule.waitForIdle()
            Thread.sleep(400)
            robot.cutTexts().forEach { t -> cut += "$where: $t"; robot.note("  CUT $where: $t") }
        }
        try {
            for (lang in listOf("en", "ar")) {
                robot.ui { I18n.set(ctx, lang) }
                for (s in listOf(1f, 1.15f, 1.3f)) {
                    val at = "$lang-$s"
                    robot.ui { vm.setTextScale(s) }
                    home()
                    robot.shot("fit-$at-home")
                    check("$at home")
                    if (vm.weather.value.data != null) {
                        robot.ui { vm.expand("weather") }
                        robot.shot("fit-$at-atmos")
                        check("$at atmos")
                        robot.ui { vm.expand(null) }
                    }
                    robot.ui { vm.openSettings() }
                    robot.shot("fit-$at-settings")
                    check("$at settings")
                    robot.ui { vm.closeSettings(); vm.openDrawer() }
                    robot.shot("fit-$at-search")
                    check("$at search")
                    robot.ui { vm.closeDrawer(); vm.openQibla() }
                    robot.shot("fit-$at-qibla")
                    check("$at qibla")
                    robot.ui { vm.closeQibla() }
                }
            }
        } finally {
            robot.ui { vm.setTextScale(1f); I18n.set(ctx, "en") }
            home()
        }
        assertTrue("cut text:\n" + cut.joinToString("\n"), cut.isEmpty())
    }

    /** The night look (Isha to Fajr): home, settings and search dimmed, then back to day. */
    @Test fun j12_night_dim() {
        home()
        try {
            robot.ui { dev.console.launcher.ui.theme.Palette.forceNight = true }
            rule.waitForIdle()
            assertTrue("night look on", dev.console.launcher.ui.theme.Palette.nightDim)
            robot.shot("night-home")
            robot.ui { vm.openSettings() }
            robot.shot("night-settings")
            robot.ui { vm.closeSettings(); vm.openDrawer() }
            robot.shot("night-search")
            robot.ui { vm.closeDrawer() }
            robot.ui { dev.console.launcher.ui.theme.Palette.forceNight = false }
            rule.waitForIdle()
            assertFalse("day look back", dev.console.launcher.ui.theme.Palette.nightDim)
            robot.shot("day-home")
        } finally {
            robot.ui { dev.console.launcher.ui.theme.Palette.forceNight = null }
            home()
        }
    }

    /** Quick open/close churn: the kind of thing that finds state left half-set. */
    @Test fun j10_churn() {
        home()
        repeat(15) {
            robot.ui { vm.openDrawer() }
            robot.ui { vm.closeDrawer() }
            robot.ui { vm.openSettings() }
            robot.ui { vm.closeSettings() }
            robot.ui { vm.expand("weather") }
            robot.ui { vm.expand(null) }
        }
        device.pressHome()
        robot.waitForBar()
        robot.shot("after-churn")
    }

    /** Battery, space and network show on home only when they need you, or always when asked. */
    @Test fun j13_quiet_status() {
        home()
        try {
            robot.ui { vm.setQuietStatus(false) }
            val shown = runCatching { robot.waitFor("PWR") }.isSuccess
            robot.shot("status-always")
            robot.ui { vm.setQuietStatus(true) }
            rule.waitForIdle()
            robot.shot("status-when-needed")
            if (!shown) robot.note("  status line not on this home layout")
            // The emulator's battery is full and charging, so PWR has nothing to say.
            else assertFalse("PWR hidden when it needs nothing", robot.exists("PWR"))
        } finally {
            robot.ui { vm.setQuietStatus(true) }
        }
    }

    /** A hidden app leaves the list, still opens by its full name, and comes back. */
    @Test fun j14_hidden_apps() {
        home()
        val app = vm.index.value.apps.firstOrNull { it.label.equals("Clock", true) }
            ?: vm.index.value.apps.first { it.label.length >= 5 }
        robot.note("  hiding ${app.label}")
        try {
            robot.ui { vm.setAppHidden(app, true) }
            assertTrue(vm.isHidden(app))
            robot.tapBar()
            rule.waitUntil(8_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            val field = rule.onNode(hasSetTextAction())
            field.performTextInput(app.label.take(3))
            rule.waitForIdle()
            robot.shot("hidden-partial")
            assertFalse("hidden app listed for a part of its name", robot.exists(app.label))
            field.performTextClearance()
            field.performTextInput(app.label)
            robot.waitFor(app.label)
            robot.shot("hidden-full-name")
            robot.ui { vm.closeDrawer(); vm.openSettingsAt("home", "hiddenapps") }
            robot.waitFor("HIDDEN APPS")
            robot.shot("settings-hidden-apps")
        } finally {
            robot.ui { vm.setAppHidden(app, false) }
            home()
        }
        assertFalse(vm.isHidden(app))
    }

    /** The letter strip and app names move to the hand that holds the phone. */
    @Test fun j15_hand() {
        home()
        try {
            for (hand in listOf("left", "right")) {
                for (thumb in listOf(true, false)) {
                    robot.ui { vm.setHand(hand); vm.setThumbList(thumb); vm.openDrawer() }
                    rule.waitForIdle()
                    robot.shot("hand-$hand-" + if (thumb) "thumb" else "reading")
                    robot.ui { vm.closeDrawer() }
                }
            }
            robot.ui { I18n.set(ctx, "ar"); vm.setHand("right"); vm.setThumbList(true); vm.openDrawer() }
            rule.waitForIdle()
            robot.shot("hand-right-thumb-arabic")
        } finally {
            robot.ui { vm.closeDrawer(); I18n.set(ctx, "en"); vm.setHand("right"); vm.setThumbList(true) }
            home()
        }
    }

    /** The qibla screen opens from search and closes with Back. */
    @Test fun j16_qibla() {
        home()
        robot.tapBar()
        rule.waitUntil(8_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("qibla")
        robot.tap("QIBLA · COMPASS")
        assertTrue("qibla open", vm.qiblaOpen)
        robot.waitFor("FROM NORTH", substring = true)
        Thread.sleep(800) // let the compass report once, if the emulator has one
        robot.shot("qibla")
        robot.ui { vm.onBack() }
        assertFalse("Back closes it", vm.qiblaOpen)
        robot.ui { I18n.set(ctx, "ar"); vm.openQibla() }
        robot.waitFor("من الشمال", substring = true)
        robot.shot("qibla-arabic")
        robot.ui { vm.closeQibla(); I18n.set(ctx, "en") }
        home()
    }

    /**
     * This round's polish, in both languages and at three text sizes: the command tip on its own
     * line, the prayer card's NOW state, night dimming, empty dock slots hidden until moving,
     * grey icons on paper and at night, the one-line weather card, and the state segments.
     */
    @Test fun j17_polish() {
        home()
        val cut = mutableListOf<String>()
        fun check(where: String) {
            rule.waitForIdle()
            Thread.sleep(400)
            robot.cutTexts().forEach { t -> cut += "$where: $t"; robot.note("  CUT $where: $t") }
        }
        try {
            for (lang in listOf("en", "ar")) {
                robot.ui { I18n.set(ctx, lang) }
                for (s in listOf(1f, 1.15f, 1.3f)) {
                    val at = "$lang-$s"
                    robot.ui { vm.setTextScale(s) }
                    home()
                    // The command tip under COMMAND (a long one: it must wrap, not run into the label).
                    robot.tapBar()
                    rule.waitUntil(8_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
                    rule.onNode(hasSetTextAction()).performTextInput("timer 10")
                    robot.ui { vm.showFlash(ctx.getString(R.string.allow_exact_alarms_so_it_plays_on_the_minute) + " " + ctx.getString(R.string.softer_from_isha_to_fajr), holdMs = 20_000) }
                    rule.waitForIdle()
                    robot.shot("polish-$at-command-tip")
                    check("$at command tip")
                    robot.ui { vm.closeDrawer() }
                    home()
                    // The prayer card while Maghrib is NOW.
                    robot.ui { dev.console.launcher.ui.PrayerNow.force = dev.console.launcher.data.Prayer.MAGHRIB }
                    rule.waitForIdle()
                    robot.shot("polish-$at-prayer-now")
                    check("$at prayer now")
                    robot.ui { dev.console.launcher.ui.PrayerNow.force = null }
                }
            }
            robot.ui { vm.setTextScale(1f); I18n.set(ctx, "en") }
            home()
            // Empty dock slots: quiet at rest, shown while moving an app.
            robot.shot("polish-dock-rest")
            robot.ui { vm.startMove(0) }
            rule.waitForIdle()
            robot.shot("polish-dock-moving")
            home()
            // Night dimming (Isha to Fajr) and its setting under LOOK.
            robot.ui { dev.console.launcher.ui.theme.Palette.forceNight = true }
            rule.waitForIdle()
            robot.shot("polish-night-home")
            robot.ui { vm.openSettingsAt("look", "look") }
            robot.waitFor("NIGHT DIMMING")
            robot.node("NIGHT DIMMING").let { runCatching { it.performScrollTo() } }
            robot.shot("polish-night-setting")
            robot.ui { vm.closeSettings(); dev.console.launcher.ui.theme.Palette.forceNight = null }
            home()
            // Grey icons on the cream page and on black.
            for (look in listOf("paper", "night")) {
                robot.ui { vm.setLook(look) }
                rule.waitForIdle()
                Thread.sleep(600)
                robot.shot("polish-icons-$look")
            }
            robot.ui { vm.setLook("telemetry") }
            home()
            // Segments for settings that pick a state: home sections, silent mode.
            robot.ui { vm.sysGroups = setOf("home"); vm.openSettings() }
            robot.waitFor("SYS / CONFIG")
            robot.shot("polish-settings-home")
            robot.ui { vm.closeSettings() }
            home()
            robot.ui { vm.sysGroups = setOf("prayer"); vm.openSettings() }
            robot.waitFor("SYS / CONFIG")
            robot.shot("polish-settings-prayer")
            robot.ui { vm.closeSettings() }
            home()
            // The weather card on home: one advice line and a count (only with a reading).
            if (runCatching { rule.waitUntil(30_000) { vm.weather.value.data != null } }.isSuccess) {
                rule.waitForIdle()
                robot.shot("polish-weather-home")
            } else robot.note("  no weather reading on the emulator")
        } finally {
            robot.ui {
                dev.console.launcher.ui.PrayerNow.force = null
                dev.console.launcher.ui.theme.Palette.forceNight = null
                vm.setLook("telemetry"); vm.setTextScale(1f); I18n.set(ctx, "en")
            }
            home()
        }
        assertTrue("cut text:\n" + cut.joinToString("\n"), cut.isEmpty())
    }

    /**
     * Any phone: run with the Device test's screen, font, api, cutout and nav inputs. Home, the
     * open prayer card with its live qibla compass, settings, search and the qibla screen, in
     * both languages at two text sizes. Nothing may be cut, and the dock's console bar must sit
     * fully on screen above the navigation bar.
     */
    @Test fun j18_devices() {
        home()
        val problems = mutableListOf<String>()
        val dm = ctx.resources.displayMetrics
        val cfg = ctx.resources.configuration
        robot.note("  screen ${dm.widthPixels}x${dm.heightPixels} px · ${cfg.screenWidthDp}x${cfg.screenHeightDp} dp · font ${cfg.fontScale} · API ${android.os.Build.VERSION.SDK_INT}")
        val sm = ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val kinds = listOf(
            android.hardware.Sensor.TYPE_ROTATION_VECTOR to "rotation", android.hardware.Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR to "geomagnetic",
            android.hardware.Sensor.TYPE_ACCELEROMETER to "accel", android.hardware.Sensor.TYPE_MAGNETIC_FIELD to "magnet", android.hardware.Sensor.TYPE_GYROSCOPE to "gyro",
        ).filter { sm.getDefaultSensor(it.first) != null }.joinToString(" ") { it.second }
        robot.note("  sensors: $kinds · orientation ${cfg.orientation}")
        fun check(where: String) {
            rule.waitForIdle()
            Thread.sleep(400)
            robot.cutTexts().forEach { t -> problems += "$where: cut: $t"; robot.note("  CUT $where: $t") }
        }
        fun barOnScreen(where: String) {
            val root = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().first()
            val bar = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("console-bar")).fetchSemanticsNodes().firstOrNull()
            if (bar == null) { problems += "$where: no console bar"; return }
            val b = bar.boundsInRoot
            if (b.top < 0f || b.bottom > root.size.height + 1f || b.height < 8f) {
                problems += "$where: console bar off screen ($b in ${root.size})"
                robot.note("  OFF $where: console bar $b")
            }
        }
        fun tapCard(at: String) = try { robot.tapTag("prayer-card") } catch (e: Throwable) {
            robot.note("  NOT IDLE after tapping the prayer card ($at)")
            robot.unsettled("dev-$at-unsettled")
            throw e
        }
        try {
            for (lang in listOf("en", "ar")) {
                robot.ui { I18n.set(ctx, lang) }
                for (s in listOf(1f, 1.3f)) {
                    val at = "$lang-$s"
                    robot.ui { vm.setTextScale(s) }
                    home()
                    robot.shot("dev-$at-home")
                    check("$at home")
                    barOnScreen("$at home")
                    homeBand("$at home")?.let { problems += it }
                    if (robot.hasTag("prayer-card")) {
                        tapCard(at)
                        Thread.sleep(1_200) // the compass reports, the card grows and home refits
                        robot.shot("dev-$at-prayer-open")
                        check("$at prayer open")
                        barOnScreen("$at prayer open")
                        tapCard(at)
                    } else robot.note("  no prayer card on home")
                    robot.ui { vm.openSettings() }
                    robot.shot("dev-$at-settings")
                    check("$at settings")
                    robot.ui { vm.closeSettings(); vm.openDrawer() }
                    robot.shot("dev-$at-search")
                    check("$at search")
                    robot.ui { vm.closeDrawer(); vm.openQibla() }
                    robot.shot("dev-$at-qibla")
                    check("$at qibla")
                    robot.ui { vm.closeQibla() }
                }
            }
            // The other looks at the normal size.
            robot.ui { I18n.set(ctx, "en"); vm.setTextScale(1f) }
            for (look in listOf("paper", "night")) {
                robot.ui { vm.setLook(look) }
                home()
                robot.shot("dev-look-$look")
                check("look $look")
            }
        } finally {
            robot.ui { vm.setLook("telemetry"); vm.setTextScale(1f); I18n.set(ctx, "en") }
            home()
        }
        assertTrue("problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    /**
     * The widest empty band on home between its panels (and under the last one), in dp, with
     * where it is. On a phone it may be no more than [BAND_MAX_DP]: what's left over goes to the
     * clock and the dock, not to blank space (Dec 2026: a band under the prayer card on the A56).
     */
    private fun homeBand(where: String): String? {
        rule.waitForIdle()
        Thread.sleep(600) // home refits over a frame or two
        rule.waitForIdle()
        val d = ctx.resources.displayMetrics.density
        fun b(tag: String) = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        val panels = listOf("home-hud", "home-atmos", "home-widget", "home-scratch")
            .mapNotNull { t -> b(t)?.takeIf { it.height > 0f }?.let { t to it } }
            .sortedBy { it.second.top }
        val below = b("home-frequent") ?: b("home-tabs")
        var worst = 0f
        var at = ""
        panels.forEachIndexed { i, (name, r) ->
            val next = panels.getOrNull(i + 1)
            val top = next?.second?.top ?: below?.top ?: return@forEachIndexed
            val gap = (top - r.bottom) / d
            if (gap > worst) { worst = gap; at = name + " → " + (next?.first ?: "tabs") }
        }
        robot.note("  band $where: %.0f dp (%s)".format(java.util.Locale.US, worst, at))
        val phone = ctx.resources.configuration.screenWidthDp < 600
        if (phone && worst > BAND_MAX_DP) robot.fitTrace(where)
        return if (phone && worst > BAND_MAX_DP) "$where: empty band of %.0f dp at %s".format(java.util.Locale.US, worst, at) else null
    }

    /**
     * Home fills its height: no empty band between the prayer card and the weather (or under
     * the last panel), with a weather reading, the A56 owner's set-up (no scratchpad, quiet
     * status line) and the default one, in both languages at three text sizes.
     */
    @Test fun j19_home_fill() {
        home()
        val problems = mutableListOf<String>()
        val cfg = ctx.resources.configuration
        robot.note("  screen ${cfg.screenWidthDp}x${cfg.screenHeightDp} dp · font ${cfg.fontScale}")
        val reading = runCatching { rule.waitUntil(45_000) { vm.weather.value.data != null } }.isSuccess
        if (!reading) robot.note("  no weather reading on the emulator: weather card is empty")
        try {
            for (scratch in listOf(false, true)) {
                robot.ui { vm.setSectionHidden(dev.console.launcher.data.HomeSection.SCRATCHPAD, !scratch); vm.setQuietStatus(true) }
                for (lang in listOf("en", "ar")) {
                    robot.ui { I18n.set(ctx, lang) }
                    for (sz in listOf(1f, 1.15f, 1.3f)) {
                        val at = "${if (scratch) "scratch" else "noscratch"}-$lang-$sz"
                        robot.ui { vm.setTextScale(sz) }
                        home()
                        homeBand(at)?.let { problems += it }
                        robot.shot("fill-$at")
                    }
                }
            }
        } finally {
            robot.ui {
                vm.setSectionHidden(dev.console.launcher.data.HomeSection.SCRATCHPAD, false)
                vm.setTextScale(1f)
                I18n.set(ctx, "en")
            }
            home()
        }
        assertTrue("problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private companion object {
        /** Widest gap allowed between home panels on a phone: the 10 dp spacing and some slack. */
        const val BAND_MAX_DP = 24f
    }
}
