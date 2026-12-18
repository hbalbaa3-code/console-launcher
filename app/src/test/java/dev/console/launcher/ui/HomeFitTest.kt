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

    @Test fun `weather comes first, no growing while it is still short`() {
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

    @Test fun `does not flip between two grown levels when the weather pays for the bigger dock`() {
        // A tall screen with the prayer card open: at -1 there are 64 px spare and the weather
        // shows everything; the taller dock of -2 takes the weather's hourly row, so the spare
        // stays at 64 (measured cost 0) but the weather is no longer complete.
        fun world(level: Int) = if (level <= -2) 64f to false else 64f to true
        var level = -1
        var entered: Pair<Int, Float>? = null
        val costs = HashMap<Int, Float>()
        val enteredAt = HashMap<Int, Float>()
        val seen = ArrayList<Int>()
        repeat(20) {
            val (spare, maxed) = world(level)
            entered?.let { (l, before) -> if (level == l) costs[l] = (before - spare).coerceAtLeast(0f); entered = null }
            val n = HomeFit.step(level, offered = 1000f, need = need, spare = spare, maxed = maxed, savings = emptyMap(), costs = costs, guess = { 40f }, margin = m)
            HomeFit.settle(level, n, enteredAt, costs)
            if (n < level && n < 0) { entered = n to spare; enteredAt[n] = spare }
            level = n
            seen += n
        }
        assertEquals(listOf(-1, -1, -1, -1, -1), seen.takeLast(5))
    }

    @Test fun `a level left once is tried again when there is more room`() {
        val costs = HashMap<Int, Float>()
        HomeFit.settle(from = -2, to = -1, enteredAt = mapOf(-2 to 64f), costs = costs)
        assertEquals(-1, HomeFit.grow(-1, spare = 64f, maxed = true, costs = costs, guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-1, spare = 120f, maxed = true, costs = costs, guess = guess, margin = m))
    }
}
