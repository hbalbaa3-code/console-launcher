package dev.console.launcher

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/**
 * Small helpers for the CI journeys: find-by-text taps that wait for the screen, and real
 * screenshots (the whole display, popups included) saved under the app's files/shots, which
 * ci/device-test.sh pulls into the report.
 */
class Robot(private val rule: AndroidComposeTestRule<*, *>) {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    val dir: File = File(target.filesDir, "shots").apply { mkdirs() }
    private val log = File(dir, "journey.txt")

    fun note(line: String) {
        log.appendText(line + "\n")
        android.util.Log.i("ConsoleRobot", line)
    }

    fun exists(text: String, substring: Boolean = false): Boolean =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    fun hasTag(tag: String): Boolean = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** The console bar on home (found by tag: its hint text rotates). */
    fun waitForBar(ms: Long = 8_000) = rule.waitUntil(ms) { hasTag("console-bar") }

    fun tapBar() {
        waitForBar()
        rule.onAllNodesWithTag("console-bar").onFirst().performClick()
        rule.waitForIdle()
        note("  tap console bar")
    }

    fun waitFor(text: String, substring: Boolean = false, ms: Long = 8_000) {
        rule.waitUntil(ms) { exists(text, substring) }
    }

    fun node(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        waitFor(text, substring)
        return rule.onAllNodesWithText(text, substring = substring).onFirst()
    }

    /** Scrolls the node into view when it sits in a scrolling column, then taps it. */
    fun tap(text: String, substring: Boolean = false) {
        val nd = node(text, substring)
        runCatching { nd.performScrollTo() }
        nd.performClick()
        rule.waitForIdle()
        note("  tap $text")
    }

    /** Taps the node with this test tag (scrolled into view first). */
    fun tapTag(tag: String) {
        rule.waitUntil(8_000) { hasTag(tag) }
        val nd = rule.onAllNodesWithTag(tag).onFirst()
        runCatching { nd.performScrollTo() }
        nd.performClick()
        rule.waitForIdle()
        note("  tap #$tag")
    }

    /** Runs [block] on the main thread (view-model calls change Compose state). */
    fun ui(block: () -> Unit) {
        rule.runOnUiThread(block)
        try {
            rule.waitForIdle()
        } catch (e: Throwable) {
            fitTrace("not idle")
            unsettled("not-idle")
            throw e
        }
    }

    /** Home's last fit decisions ([dev.console.launcher.ui.HomeFitTrace]). */
    fun fitTrace(why: String) {
        note("  fit trace ($why), ${dev.console.launcher.ui.HomeFitTrace.runs} runs:")
        dev.console.launcher.ui.HomeFitTrace.dump().forEach { note("    $it") }
    }

    /**
     * Every text on screen whose words don't fit where they are drawn (cut at the edge, ended
     * with "…", or stopped by a line limit). Empty means nothing is cut.
     */
    fun cutTexts(): List<String> {
        val key = androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult
        val nodes = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(key), useUnmergedTree = true)
            .fetchSemanticsNodes(atLeastOneRootRequired = false)
        val found = mutableListOf<String>()
        rule.runOnIdle {
            nodes.forEach { n ->
                val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                if (key in n.config) n.config[key].action?.invoke(out)
                out.firstOrNull()?.let { r ->
                    // Cut: lines dropped by a line limit, a line ending in "…", or one line
                    // wider than the space the text was given.
                    val mp = r.multiParagraph
                    val ellipsis = (0 until r.lineCount).any { r.isLineEllipsized(it) }
                    val tooWide = r.lineCount == 1 && mp.intrinsics.maxIntrinsicWidth > n.size.width + 2f
                    if (mp.didExceedMaxLines || ellipsis || tooWide) found += r.layoutInput.text.text
                }
            }
        }
        return found.distinct()
    }

    fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(350) // let animations settle so the picture is what a person would see
        val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val no = (dir.list()?.count { it.endsWith(".png") } ?: 0) + 1
        val file = File(dir, "%03d-%s.png".format(no, name))
        if (bmp == null) { note("  shot $name: FAILED"); return }
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        note("  shot ${file.name}")
    }

    /**
     * When the screen never settles: pictures taken without waiting, a few frames apart, and
     * where on screen they differ, so the report shows what keeps redrawing.
     */
    fun unsettled(name: String) {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun changes() = androidx.compose.runtime.Recomposer.runningRecomposers.value.sumOf { it.changeCount }
        val c0 = changes(); val h0 = dev.console.launcher.ui.CompassCount.redraws
        // Which state keeps changing: every applied change, by what it holds now.
        val seen = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val handle = androidx.compose.runtime.snapshots.Snapshot.registerApplyObserver { changed, _ ->
            changed.forEach { val k = it.toString().replace(Regex("@[0-9a-f]+"), "").take(120); seen.merge(k, 1, Int::plus) }
        }
        Thread.sleep(2_000)
        handle.dispose()
        note("  in 2 s: ${changes() - c0} recompositions, ${dev.console.launcher.ui.CompassCount.redraws - h0} compass redraws")
        seen.entries.sortedByDescending { it.value }.take(12).forEach { note("    ${it.value}× ${it.key}") }
        var last: Bitmap? = null
        repeat(8) { i ->
            val bmp = ui.takeScreenshot() ?: return@repeat
            last?.let { a ->
                var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var b = -1
                val w = minOf(a.width, bmp.width); val h = minOf(a.height, bmp.height)
                var y = 0
                while (y < h) { var x = 0; while (x < w) { if (a.getPixel(x, y) != bmp.getPixel(x, y)) { if (x < l) l = x; if (y < t) t = y; if (x > r) r = x; if (y > b) b = y }; x += 4 }; y += 4 }
                note(if (r < 0) "  frame $i: same" else "  frame $i: differs in x $l..$r y $t..$b")
            }
            if (i < 3) {
                val no = (dir.list()?.count { it.endsWith(".png") } ?: 0) + 1
                File(dir, "%03d-%s-raw$i.png".format(no, name)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            last = bmp
            Thread.sleep(250)
        }
    }
}
