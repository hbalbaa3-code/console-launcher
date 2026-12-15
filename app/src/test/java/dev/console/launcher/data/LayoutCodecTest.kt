package dev.console.launcher.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The saved-layout format must keep loading across versions: data loss here loses pins. */
class LayoutCodecTest {

    @Test fun `round trip keeps every field`() {
        val s = LayoutState(
            tabs = listOf(
                Tab("home", "HOME", 2, listOf("a/b#0", null, "c/d#0", null, null, null, null, null)),
                Tab("t2", "MACHINING", 1, listOf(null, "e/f#10", null, null)),
            ),
            activeId = "t2",
            launchCounts = mapOf("a/b#0" to 7),
            scratchpad = "line one\nline two",
            textScale = 1.25f,
            motion = false,
            accent = "cyan",
            iconMode = "color",
            look = "paper",
            inkIconMode = "mono",
            autoLaunch = true,
            frequentRow = true,
            frecency = mapOf("a/b#0" to (3.5 to 1_700_000_000_000L)),
            clock24h = false,
            haptics = false,
            scratchMath = false,
            hidden = setOf("storage", "scratchpad"),
            labels = mapOf("a/b#0" to "BANK"),
            quietStatus = false,
            hiddenApps = setOf("e/f#10", "g/h#0"),
            hand = "left",
            thumbList = false,
        )
        val back = LayoutCodec.decode(JSONObject(LayoutCodec.encode(s).toString()))
        assertEquals(s.copy(scratchRevision = back.scratchRevision), back)
    }

    @Test fun `every look survives a save and reload`() {
        // "ink" was once dropped on load, so INK reset to TELEMETRY after every restart.
        for (look in listOf("telemetry", "paper", "night", "ink")) {
            val s = LayoutState(tabs = listOf(Tab("home", "HOME", 1, List(4) { null })), activeId = "home", look = look)
            val back = LayoutCodec.decode(JSONObject(LayoutCodec.encode(s).toString()))
            assertEquals(look, back.look)
        }
    }

    @Test fun `every look the app offers is a look the file keeps`() {
        val offered = dev.console.launcher.ui.theme.Look.entries.map { it.key } + dev.console.launcher.ui.theme.Look.INK_AUTO
        assertEquals(offered.toSet(), LOOKS)
    }

    @Test fun `version 1 files with fixed pins still load`() {
        val v1 = JSONObject(
            """{"format":"console-layout","mode":"PLANT",
               "pins":{"WORK":["a/b#0",null,"x/y#0"],"PLANT":["p/q#0"]},
               "launchCounts":{"a/b#0":30}}"""
        )
        val s = LayoutCodec.decode(v1)
        assertEquals(listOf("work", "machining"), s.tabs.map { it.id })
        assertEquals("machining", s.activeId)
        assertEquals("a/b#0", s.tabs[0].slots[0])
        assertNull(s.tabs[0].slots[1])
        assertEquals("p/q#0", s.tabs[1].slots[0])
        assertEquals(8, s.tabs[0].slots.size)
        // Older files had no frecency: seeded from counts, capped at 20.
        assertEquals(20.0, s.frecency.getValue("a/b#0").first, 0.0)
    }

    @Test fun `missing newer fields fall back to defaults`() {
        val minimal = JSONObject("""{"format":"console-layout","version":2,"tabs":[{"id":"home","name":"HOME","rows":1,"slots":[]}]}""")
        val s = LayoutCodec.decode(minimal)
        assertEquals("mono", s.iconMode)
        assertEquals("telemetry", s.look)
        assertEquals("grey", s.inkIconMode)
        assertEquals("amber", s.accent)
        assertEquals(false, s.autoLaunch)
        assertEquals(false, s.frequentRow)
        assertEquals(true, s.motion)
        assertEquals(4, s.tabs[0].slots.size)
    }

    @Test fun `out-of-range values are clamped, unknown active tab falls back`() {
        val o = JSONObject(
            """{"format":"console-layout","version":2,"active":"gone","textScale":9,
               "tabs":[{"id":"a","name":"A","rows":99,"slots":[]},{"id":"a","name":"DUP","rows":1}]}"""
        )
        val s = LayoutCodec.decode(o)
        assertEquals(1, s.tabs.size) // duplicate id dropped
        assertEquals(ROWS_MAX, s.tabs[0].rows)
        assertEquals("a", s.activeId)
        assertTrue(s.textScale <= TEXT_SCALE_MAX)
    }

    @Test fun `unknown hidden sections are dropped, defaults show everything`() {
        val o = JSONObject("""{"format":"console-layout","version":2,"hidden":["memory","bogus"],"tabs":[{"id":"a","name":"A","rows":1}]}""")
        // "memory" (the old RAM cell) carries over as the free-space cell it was replaced by.
        assertEquals(setOf("storage"), LayoutCodec.decode(o).hidden)
        val d = LayoutCodec.decode(JSONObject("""{"format":"console-layout","version":2,"tabs":[{"id":"a","name":"A","rows":1}]}"""))
        assertTrue(d.hidden.isEmpty())
        assertTrue(d.clock24h && d.haptics)
    }

    @Test fun `presets only change section visibility and the frequent row`() {
        val s = LayoutState(
            tabs = listOf(Tab("home", "HOME", 1, listOf("a/b#0", null, null, null))),
            scratchpad = "keep me",
        )
        assertEquals(HomePreset.CONSOLE, HomePreset.matching(s)) // a fresh layout is "Console"
        val m = HomePreset.MINIMAL.applyTo(s)
        assertEquals(HomePreset.MINIMAL, HomePreset.matching(m))
        assertEquals(s.tabs, m.tabs)
        assertEquals("keep me", m.scratchpad)
        assertTrue("scratchpad" in m.hidden && "power" in m.hidden)
        val c = HomePreset.CONSOLE.applyTo(m.copy(frequentRow = true))
        assertTrue(c.hidden.isEmpty() && c.frequentRow) // a preset leaves the FREQUENT switch alone
        assertEquals(HomePreset.CONSOLE, HomePreset.matching(c))
        assertEquals(null, HomePreset.matching(c.copy(hidden = setOf("storage")))) // custom mix
        assertEquals(2, HomePreset.entries.size)
        HomePreset.entries.forEach { pr -> assertTrue(pr.hidden.all { it in HomeSection.keys }) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a file that isn't a Console layout is rejected`() {
        LayoutCodec.decode(JSONObject("""{"hello":"world"}"""))
    }

    @Test fun `unknown look or ink icon mode falls back to the defaults`() {
        val odd = JSONObject("""{"format":"console-layout","version":2,"look":"sepia","inkIconMode":"color","tabs":[{"id":"home","name":"HOME","rows":1,"slots":[]}]}""")
        val s = LayoutCodec.decode(odd)
        assertEquals("telemetry", s.look)
        assertEquals("grey", s.inkIconMode)
    }

    @Test fun `usage is trimmed to the most used apps`() {
        val now = 1_000_000_000_000L
        val day = 24L * 60 * 60 * 1000
        val frecency = (0 until MAX_USAGE + 5).associate { i -> "app$i/Main" to (1.0 to now - i * day) }
        val counts = frecency.keys.associateWith { 1 } + ("gone/Old" to 9)
        val trimmed = LayoutState(launchCounts = counts, frecency = frecency).trimUsage(now)
        assertEquals(MAX_USAGE, trimmed.frecency.size)
        assertEquals(trimmed.frecency.keys, trimmed.launchCounts.keys)
        assertTrue("app0/Main" in trimmed.frecency)
        assertTrue("gone/Old" !in trimmed.launchCounts)
        assertTrue("app${MAX_USAGE + 4}/Main" !in trimmed.frecency)
    }

    @Test fun `small usage is left alone`() {
        val s = LayoutState(launchCounts = mapOf("a/B" to 2), frecency = mapOf("a/B" to (1.0 to 0L)))
        assertEquals(s, s.trimUsage(now = 0L))
    }

    @Test fun `a file from before hidden apps and the quiet status line loads with their defaults`() {
        val old = JSONObject().put("format", "console-layout").put("version", 2)
        val s = LayoutCodec.decode(old)
        assertTrue(s.quietStatus)
        assertTrue(s.hiddenApps.isEmpty())
        assertEquals("right", s.hand)
    }
}
