package dev.console.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFitTest {
    private val need = 300f
    private val m = 24f

    @Test fun `steps down while weather is squeezed, one level at a time`() {
        assertEquals(1, HomeFit.next(0, offered = 120f, need = need, savings = emptyMap(), margin = m))
        assertEquals(2, HomeFit.next(1, offered = 200f, need = need, savings = mapOf(1 to 80f), margin = m))
        assertEquals(3, HomeFit.next(2, offered = 260f, need = need, savings = mapOf(1 to 80f, 2 to 60f), margin = m))
        assertEquals(3, HomeFit.next(3, offered = 100f, need = need, savings = emptyMap(), margin = m)) // floor
    }

    @Test fun `stays when it fits`() {
        assertEquals(0, HomeFit.next(0, offered = 400f, need = need, savings = emptyMap(), margin = m))
        // Fits now, but going back up would squeeze it again: stay.
        assertEquals(2, HomeFit.next(2, offered = 320f, need = need, savings = mapOf(2 to 60f), margin = m))
    }

    @Test fun `steps back up only when the freed room is really there`() {
        assertEquals(1, HomeFit.next(2, offered = 400f, need = need, savings = mapOf(2 to 60f), margin = m))
        assertEquals(2, HomeFit.next(2, offered = 400f, need = need, savings = emptyMap(), margin = m)) // unknown: stay
    }

    @Test fun `levels map to panel sizes`() {
        assertEquals(HomeFit.Hud.FULL, HomeFit.hud(0))
        assertEquals(HomeFit.Hud.COMPACT, HomeFit.hud(1))
        assertEquals(HomeFit.Hud.MINI, HomeFit.hud(2))
        assertEquals(HomeFit.Hud.MINI, HomeFit.hud(3))
        assertEquals(false, HomeFit.slimDock(2))
        assertEquals(true, HomeFit.slimDock(3))
    }
}
