package dev.console.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The console bar's rotating hint must never ask for a hint outside the list (build 115 crashed on open). */
class HintsTest {
    @Test
    fun firstShownHintIsInRange() {
        assertTrue(Hints.shown in Hints.ALL.indices)
        assertEquals(Hints.ALL[Hints.shown], Hints.at(Hints.shown))
    }

    @Test
    fun anyIndexWraps() {
        for (i in listOf(-1, -5, 0, 3, 4, 101, Int.MIN_VALUE, Int.MAX_VALUE)) Hints.at(i)
        assertEquals(Hints.ALL.last(), Hints.at(-1))
        assertEquals(Hints.ALL.first(), Hints.at(Hints.ALL.size))
    }

    @Test
    fun nextStaysInRangeAndCycles() {
        val seen = (1..Hints.ALL.size * 3).map { Hints.next() }
        assertTrue(seen.all { it in Hints.ALL.indices })
        assertEquals(Hints.ALL.indices.toSet(), seen.toSet())
    }
}
