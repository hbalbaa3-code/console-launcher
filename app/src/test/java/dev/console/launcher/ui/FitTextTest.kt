package dev.console.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** [pickFit]: a little smaller first, then a second line, and never a cut word. */
class FitTextTest {
    // Every character is 10 px wide at full size.
    private val measure = { t: String, s: Float ->
        t.length * 10f * s to (t.split(' ').maxOf { it.length } * 10f * s)
    }
    private val lines = { t: String, s: Float, w: Float ->
        var n = 1
        var used = 0f
        for (word in t.split(' ')) {
            val ww = word.length * 10f * s
            used = if (used == 0f) ww else if (used + 10f * s + ww <= w) used + 10f * s + ww else { n++; ww }
        }
        n
    }

    private fun fit(options: List<String>, w: Float, maxLines: Int = 2, min: Float = 0.84f) =
        pickFit(options, w, maxLines, min, measure, linesAt = { t, s -> lines(t, s, w) })

    @Test fun `fits at full size on one line`() {
        assertEquals(Fit("CAIRO", 1f, 1), fit(listOf("CAIRO"), 100f))
    }

    @Test fun `gets a little smaller before it wraps`() {
        // 11 characters: 110 px, 101 px at 0.92.
        val f = fit(listOf("ALEXANDRIA!"), 95f)
        assertEquals(1, f.lines)
        assertEquals(0.84f, f.scale, 0.001f)
    }

    @Test fun `takes the shorter wording before wrapping`() {
        assertEquals(Fit("CAIRO", 1f, 1), fit(listOf("CAIRO, EGYPT TODAY", "CAIRO"), 100f))
    }

    @Test fun `wraps at a space when no wording fits on one line`() {
        val f = fit(listOf("SOUND ON DOCK"), 80f)
        assertEquals(2, f.lines)
        assertEquals("SOUND ON DOCK", f.text)
    }

    @Test fun `one line only falls back to the smallest size, never a cut`() {
        val f = fit(listOf("VERYLONGWORD"), 60f, maxLines = 1)
        assertEquals(0.6f, f.scale, 0.01f)
        assertEquals(Int.MAX_VALUE, f.lines)
    }

    @Test fun `a single long word gets smaller still before it would break in the middle`() {
        // MESSAGES: 80 px; at 0.8 still 64 px, too wide for 60, so it goes down to 0.74.
        val f = fit(listOf("MESSAGES"), 60f, min = 0.8f)
        assertEquals(1, f.lines)
        assertEquals(0.74f, f.scale, 0.001f)
    }

    @Test fun `the rescue sizes never touch text that already fits`() {
        assertEquals(Fit("SETTINGS", 1f, 1), fit(listOf("SETTINGS"), 80f, min = 0.8f))
    }

    @Test fun `a tip wraps before it gives way to the short prompt`() {
        val f = pickFit(listOf("LONG-PRESS AN APP FOR MORE", "SEARCH"), 140f, 2, 0.84f, measure, { t, s -> lines(t, s, 140f) }, wrapFirst = true)
        assertEquals("LONG-PRESS AN APP FOR MORE", f.text)
        assertEquals(2, f.lines)
        val g = pickFit(listOf("LONG-PRESS AN APP FOR MORE", "SEARCH"), 70f, 2, 0.84f, measure, { t, s -> lines(t, s, 70f) }, wrapFirst = true)
        assertEquals("SEARCH", g.text)
    }
}
