package dev.console.launcher

import android.graphics.Bitmap
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
        assertTrue(report.startsWith("CONSOLE REPORT"))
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
        // Tap readings for what they mean (only when the emulator got a reading).
        for (g in listOf("HUMIDITY", "WIND", "UV")) {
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

    /** The weather keeps its own place: fixing it never moves prayer times, and back again. */
    @Test fun j09b_weather_place() {
        home()
        val prayerBefore = vm.prayer.value
        // Only the WEATHER group open, so the one [KEEP THIS PLACE] on screen is the weather's.
        robot.ui { vm.sysGroups = setOf("weather"); vm.openSettings() }
        robot.waitFor("SYS / CONFIG")
        robot.waitFor("goes to open-meteo.com", substring = true)
        if (robot.exists("[KEEP THIS PLACE]")) {
            robot.node("[KEEP THIS PLACE]").let { runCatching { it.performScrollTo() } }
            robot.shot("settings-weather-location")
            robot.tap("[KEEP THIS PLACE]")
            assertFalse("weather fixed", vm.weatherPlace.value.auto)
            robot.shot("weather-kept")
        } else {
            robot.ui { vm.setWeatherAuto(false) }
        }
        val prayerAfter = vm.prayer.value
        assertTrue("prayer place untouched", prayerBefore.autoLocate == prayerAfter.autoLocate && prayerBefore.lat == prayerAfter.lat && prayerBefore.lng == prayerAfter.lng)
        robot.ui { vm.setWeatherAuto(true) }
        assertTrue("weather follows again", vm.weatherPlace.value.auto)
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

    /**
     * Review walk (screenshots only, nothing asserted): the screens the other journeys don't
     * reach, for the design review. Every stop is independent; a failed stop is noted and the
     * walk goes on.
     */
    @Test fun j20_review() {
        home()
        fun step(name: String, block: () -> Unit) {
            runCatching(block).onFailure { robot.note("  step $name failed: ${it.toString().take(200)}") }
            runCatching { device.pressBack(); device.pressBack() }
            runCatching { home() }
        }
        fun longPress(text: String) {
            robot.waitFor(text)
            rule.onAllNodesWithText(text).onFirst().performTouchInput { longClick() }
            rule.waitForIdle()
        }
        fun typeInDrawer(q: String) {
            rule.waitUntil(8_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            val f = rule.onNode(hasSetTextAction())
            f.performTextClearance()
            f.performTextInput(q)
            rule.waitForIdle()
        }
        fun swipeSettings(times: Int) = repeat(times) { device.swipe(540, 1900, 540, 700, 20); rule.waitForIdle() }
        val sh = { c: String -> runCatching { device.executeShellCommand(c) } }
        val origPrayer = vm.prayer.value
        try {
            step("app-menu") { longPress("PHONE"); robot.shot("r-app-menu") }
            step("tab-menu") { longPress("WORK"); robot.shot("r-tab-menu") }
            step("new-tab") { robot.ui { vm.beginNewTab() }; robot.shot("r-new-tab"); robot.ui { vm.cancelTabEdit() } }
            step("move") { robot.ui { vm.startMove(0) }; robot.shot("r-move-mode"); robot.ui { vm.cancelMove() } }
            step("pick") {
                val tab = vm.layout.value.activeId
                robot.ui { vm.openDrawer(dev.console.launcher.ui.PickTarget(tab, 6)) }
                robot.shot("r-pick-slot")
            }
            step("timer") { robot.ui { vm.openDrawer() }; typeInDrawer("timer 10"); robot.shot("r-cmd-timer") }
            step("alarm") { robot.ui { vm.openDrawer() }; typeInDrawer("alarm 7:30 am"); robot.shot("r-cmd-alarm") }
            step("partial") { robot.ui { vm.openDrawer() }; typeInDrawer("m"); robot.shot("r-search-m") }
            step("help") { robot.ui { vm.openDrawer() }; typeInDrawer("help"); robot.shot("r-search-help") }
            step("undo") {
                robot.ui { vm.beginNewTab(); vm.commitTabEdit("TEST") }
                val t = vm.layout.value.tabs.last()
                robot.ui { vm.deleteTab(t) }
                robot.shot("r-flash-undo")
            }
            step("coord") { robot.ui { vm.openCoordPrompt() }; robot.shot("r-coord-prompt"); robot.ui { vm.closeCoordPrompt() } }
            step("widget-picker") { robot.ui { vm.openWidgetPicker() }; robot.shot("r-widget-picker"); robot.ui { vm.closeWidgetPicker() } }
            step("power") {
                robot.ui { vm.applyPreset(dev.console.launcher.data.HomePreset.POWER) }
                robot.shot("r-power-home")
                robot.ui { vm.applyPreset(dev.console.launcher.data.HomePreset.MINIMAL) }
                robot.shot("r-minimal-home")
                robot.ui { vm.applyPreset(dev.console.launcher.data.HomePreset.CONSOLE) }
            }
            step("located-alerts") {
                robot.ui { vm.updatePrayer { it.copy(located = true, alerts = listOf("athan", "notify", "beep", "athan", "off")) } }
                robot.shot("r-home-located-alerts")
            }
            step("settings-all") {
                robot.ui { vm.sysGroups = setOf("general", "home", "look", "weather", "prayer", "system"); vm.openSettings() }
                robot.waitFor("SYS / CONFIG")
                robot.shot("r-settings-all-0")
                for (i in 1..9) { swipeSettings(1); robot.shot("r-settings-all-$i") }
            }
            step("night") {
                robot.ui { vm.updatePrayer { it.copy(lat = 35.68, lng = 139.69, located = true) } }
                Thread.sleep(1500)
                robot.ui { vm.onBack() }
                robot.shot("r-night-home")
                robot.ui { vm.expand("weather") }
                robot.shot("r-night-atmos")
                robot.ui { vm.expand(null); vm.openDrawer() }
                robot.shot("r-night-drawer")
            }
            robot.ui { vm.updatePrayer { origPrayer.copy(located = true, alerts = listOf("athan", "notify", "beep", "athan", "off")) } }
            step("font-1.3") {
                sh("settings put system font_scale 1.3"); Thread.sleep(2500)
                robot.shot("r-sysfont13-home")
                robot.ui { vm.openSettings() }
                robot.shot("r-sysfont13-settings")
                robot.ui { vm.onBack(); vm.openDrawer() }
                robot.shot("r-sysfont13-drawer")
            }
            sh("settings put system font_scale 1.0"); Thread.sleep(1500)
            step("paper") {
                robot.ui { vm.setLook("paper") }
                longPress("PHONE"); robot.shot("r-paper-app-menu")
                device.pressBack()
                robot.ui { vm.openDrawer() }
                robot.shot("r-paper-drawer")
                robot.ui { vm.closeDrawer(); vm.expand("weather") }
                robot.shot("r-paper-atmos")
            }
            robot.ui { vm.setLook("telemetry") }
            // Arabic everywhere.
            robot.ui { I18n.set(ctx, "ar") }
            step("ar-home") { robot.shot("r-ar-home-located") }
            step("ar-app-menu") { longPress("PHONE"); robot.shot("r-ar-app-menu") }
            step("ar-tab") { robot.ui { vm.beginNewTab() }; robot.shot("r-ar-new-tab"); robot.ui { vm.cancelTabEdit() } }
            step("ar-cmd") { robot.ui { vm.openDrawer() }; typeInDrawer("مؤقت 10"); robot.shot("r-ar-cmd-timer") }
            step("ar-calc") { robot.ui { vm.openDrawer() }; typeInDrawer("5x5"); robot.shot("r-ar-calc") }
            step("ar-nothing") { robot.ui { vm.openDrawer() }; typeInDrawer("zzqxv"); robot.shot("r-ar-nothing") }
            step("ar-atmos") { robot.ui { vm.expand("weather") }; robot.shot("r-ar-atmos") }
            step("ar-scratch") { robot.ui { vm.expand("scratch") }; robot.shot("r-ar-scratch") }
            step("ar-settings") {
                robot.ui { vm.sysGroups = setOf("general", "home", "look", "weather", "prayer", "system"); vm.openSettings() }
                robot.shot("r-ar-settings-0")
                for (i in 1..9) { swipeSettings(1); robot.shot("r-ar-settings-$i") }
            }
            step("ar-setup") {
                for (s in 0..4) { robot.ui { vm.onboarding = true; vm.updateOnboardingStep(s) }; robot.shot("r-ar-setup-$s") }
                robot.ui { vm.onboarding = false }
            }
            step("ar-text13") { robot.ui { vm.setTextScale(1.3f) }; robot.shot("r-ar-text13-home"); robot.ui { vm.setTextScale(1f) } }
            step("ar-font13") {
                sh("settings put system font_scale 1.3"); Thread.sleep(2500)
                robot.shot("r-ar-sysfont13-home")
                robot.ui { vm.openSettings() }
                robot.shot("r-ar-sysfont13-settings")
            }
            sh("settings put system font_scale 1.0")
            step("ar-night") {
                robot.ui { vm.updatePrayer { it.copy(lat = 35.68, lng = 139.69, located = true) } }
                Thread.sleep(1500)
                robot.ui { vm.onBack() }
                robot.shot("r-ar-night-home")
            }
            robot.ui { I18n.set(ctx, "en") }
            step("en-setup") {
                for (s in 0..4) { robot.ui { vm.onboarding = true; vm.updateOnboardingStep(s) }; robot.shot("r-en-setup-$s") }
                robot.ui { vm.onboarding = false }
            }
        } finally {
            sh("settings put system font_scale 1.0")
            robot.ui { I18n.set(ctx, "en"); vm.setTextScale(1f); vm.setLook("telemetry"); vm.onboarding = false }
            robot.ui { vm.updatePrayer { origPrayer } }
            runCatching { home() }
        }
    }
}
