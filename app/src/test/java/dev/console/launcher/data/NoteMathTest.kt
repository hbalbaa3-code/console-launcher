package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMathTest {
    private fun shown(text: String): List<String?> = NoteMath.evaluate(text).map { it?.takeIf { l -> l.shown }?.display }

    @Test fun `expressions show their result as you type`() {
        assertEquals(listOf("4410"), shown("245*18"))
        assertEquals(listOf("42"), shown("12+30="))
        assertEquals(" 42", NoteMath.evaluate("12+30=")[0]!!.ghost)
        assertEquals(" = 4410", NoteMath.evaluate("245*18")[0]!!.ghost)
        assertEquals(listOf("12"), shown("3 x 4"))
        assertEquals(listOf("2.5"), shown("5/2"))
    }

    @Test fun `plain text, dates, times and phone numbers stay quiet`() {
        assertEquals(listOf<String?>(null), shown("buy milk"))
        assertEquals(listOf<String?>(null), shown("2026-10-26"))
        assertEquals(listOf<String?>(null), shown("26/10/2026"))
        assertEquals(listOf<String?>(null), shown("10:30"))
        assertEquals(listOf<String?>(null), shown("0100 123 4567"))
        assertEquals(listOf<String?>(null), shown("12 rolls"))
        assertEquals(listOf("1990"), shown("2026-10-26=")) // forced with "="
    }

    @Test fun `labels before a colon are ignored`() {
        assertEquals(listOf("5400"), shown("Paper: 12*450"))
    }

    @Test fun `sum and total add the block, including bare numbers`() {
        val r = NoteMath.evaluate("Rent: 5000\nFood: 1200+300\ntotal")
        assertFalse(r[0]!!.shown) // a bare number counts but shows nothing
        assertEquals("1500", r[1]!!.display)
        assertEquals("6500", r[2]!!.display)
        assertTrue(r[2]!!.shown)
    }

    @Test fun `two equations then sum`() {
        assertEquals(listOf("4410", "75", "4485"), shown("245*18\n300/4\nsum"))
        assertEquals(listOf("4410", "75", "4485"), shown("245*18\n300/4\nsum ="))
        assertEquals(listOf("4410", "75", "4485"), shown("245*18\n300/4\nالمجموع"))
    }

    @Test fun `a blank line or a total starts a new block`() {
        assertEquals(listOf("2", null, "4", "4"), shown("1+1\n\n2+2\nsum"))
        assertEquals(listOf("2", "3", "5", "10", "10"), shown("1+1\n1+2\ntotal\n5*2\ntotal"))
        assertEquals(listOf("2", "4", "3"), shown("1+1\n2+2\navg"))
    }

    @Test fun `ignored lines never feed a total`() {
        assertEquals(listOf(null, "6", "6"), shown("2026-10-26\n2*3\nsum"))
        assertNull(NoteMath.evaluate("sum")[0]) // nothing to add yet
    }

    @Test fun `variables and the previous answer`() {
        assertEquals(listOf("450", "12", "5400", "10800"), shown("rate = 450\nrolls = 12\nrate*rolls\nans*2"))
        assertEquals(listOf("20"), shown("width = 20").take(1))
        assertEquals(listOf<String?>(null), shown("unknown*2"))
    }

    @Test fun `percent of, units and Arabic digits`() {
        assertEquals(listOf("300"), shown("15% of 2000"))
        assertEquals(listOf("127 mm"), shown("5 in to mm"))
        assertEquals(listOf("12"), shown("٣*٤"))
        assertEquals(listOf("1500", "0.5 in"), shown("w = 1500\n12.7 mm to in"))
    }

    @Test fun `division by zero shows nothing`() {
        assertEquals(listOf<String?>(null), shown("5/0"))
    }

    @Test fun `ghost text offsets map both ways`() {
        val text = "2*3\nhello\n4+4"
        val ins = NoteMath.inserts(text, NoteMath.evaluate(text))
        assertEquals(listOf(3 to " = 6", 13 to " = 8"), ins)
        // Cursor at the end of line 1 stays before its ghost.
        assertEquals(3, NoteMath.toTransformed(3, ins))
        // After the first ghost, everything shifts by its length.
        assertEquals(4 + 4, NoteMath.toTransformed(4, ins))
        // Tapping inside a ghost lands at that line's end.
        assertEquals(3, NoteMath.toOriginal(5, ins, text.length))
        assertEquals(4, NoteMath.toOriginal(8, ins, text.length))
        assertEquals(text.length, NoteMath.toOriginal(NoteMath.toTransformed(text.length, ins) + 4, ins, text.length))
        for (o in 0..text.length) assertEquals(o, NoteMath.toOriginal(NoteMath.toTransformed(o, ins), ins, text.length))
    }

    @Test fun `a total that overflows is skipped, not a crash`() {
        val lines = NoteMath.evaluate("10^308\n10^308\ntotal")
        org.junit.Assert.assertNull(lines[2])
        org.junit.Assert.assertEquals("∞", Calc.format(Double.POSITIVE_INFINITY))
        org.junit.Assert.assertEquals("?", Calc.format(Double.NaN))
    }
}
