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

    private val guess: (Int) -> Float = { 50f }

    @Test fun `grows into spare room once the weather shows everything`() {
        assertEquals(-1, HomeFit.grow(0, spare = 200f, maxed = true, costs = emptyMap(), guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-1, spare = 200f, maxed = true, costs = mapOf(-2 to 90f), guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-2, spare = 500f, maxed = true, costs = emptyMap(), guess = guess, margin = m)) // floor
    }

    @Test fun `weather comes first: no growing while it is still short`() {
        assertEquals(0, HomeFit.grow(0, spare = 200f, maxed = false, costs = emptyMap(), guess = guess, margin = m))
        assertEquals(0, HomeFit.grow(-1, spare = 10f, maxed = false, costs = emptyMap(), guess = guess, margin = m))
    }

    @Test fun `does not grow when the measured cost does not fit`() {
        assertEquals(0, HomeFit.grow(0, spare = 60f, maxed = true, costs = mapOf(-1 to 80f), guess = guess, margin = m))
        assertEquals(-1, HomeFit.grow(-1, spare = 60f, maxed = true, costs = mapOf(-2 to 80f), guess = guess, margin = m))
    }

    @Test fun `after stepping back from a grow it does not bounce straight back`() {
        // Entered -1 with 100 spare at a cost of 70: 30 left. The weather then wants 20 more,
        // so -1 is left; the spare comes back to 30 + 70 - 20 = 80, short of 70 + margin.
        assertEquals(0, HomeFit.grow(-1, spare = 0f, maxed = false, costs = mapOf(-1 to 70f), guess = guess, margin = m))
        assertEquals(0, HomeFit.grow(0, spare = 80f, maxed = true, costs = mapOf(-1 to 70f), guess = guess, margin = m))
    }

    @Test fun `step picks shrinking or growing`() {
        assertEquals(1, HomeFit.step(0, offered = 100f, need = need, spare = 0f, maxed = false, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(-1, HomeFit.step(0, offered = 600f, need = need, spare = 200f, maxed = true, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(0, HomeFit.step(-1, offered = 100f, need = need, spare = 0f, maxed = false, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(HomeFit.Hud.BIG, HomeFit.hud(-1))
        assertEquals(true, HomeFit.tallDock(-2))
        assertEquals(false, HomeFit.tallDock(-1))
    }
}
