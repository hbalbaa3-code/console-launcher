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
        assertEquals(-1, HomeFit.grow(0, room = 200f, want = 0f, costs = emptyMap(), guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-1, room = 200f, want = 0f, costs = mapOf(-2 to 90f), guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-2, room = 500f, want = 0f, costs = emptyMap(), guess = guess, margin = m)) // floor
    }

    @Test fun `weather comes first when its next line fits`() {
        // The hourly row (140) fits in the 200 spare: only the 60 after it is free to grow into.
        assertEquals(0, HomeFit.grow(0, room = 200f, want = 140f, costs = emptyMap(), guess = guess, margin = m))
        assertEquals(-1, HomeFit.grow(0, room = 200f, want = 100f, costs = emptyMap(), guess = guess, margin = m))
        // Grown, and giving the clock's room back lets the weather show its next line: give it back.
        assertEquals(0, HomeFit.grow(-1, room = 10f, want = 40f, costs = mapOf(-1 to 50f), guess = guess, margin = m))
    }

    @Test fun `room the weather can't use is grown into`() {
        // A56, Dec 2026: the hourly row needs 160 px, 105 are left. It will never fit there, so
        // the room went to an empty band between the prayer card and the weather.
        assertEquals(-1, HomeFit.grow(0, room = 105f, want = 160f, costs = emptyMap(), guess = { 40f }, margin = m))
        // Once grown, giving the room back still wouldn't fit the row: stay.
        assertEquals(-1, HomeFit.grow(-1, room = 65f, want = 160f, costs = mapOf(-1 to 40f), guess = guess, margin = m))
    }

    @Test fun `does not grow when the measured cost does not fit`() {
        assertEquals(0, HomeFit.grow(0, room = 60f, want = 0f, costs = mapOf(-1 to 80f), guess = guess, margin = m))
        assertEquals(-1, HomeFit.grow(-1, room = 60f, want = 0f, costs = mapOf(-2 to 80f), guess = guess, margin = m))
    }

    @Test fun `after stepping back from a grow it does not bounce straight back`() {
        // Entered -1 with 100 room at a cost of 70: 30 left. The weather then wants 60 more,
        // so -1 is left; the room comes back to 100, and the 40 the weather doesn't take is
        // short of 70 + margin.
        assertEquals(0, HomeFit.grow(-1, room = 30f, want = 60f, costs = mapOf(-1 to 70f), guess = guess, margin = m))
        assertEquals(0, HomeFit.grow(0, room = 100f, want = 60f, costs = mapOf(-1 to 70f), guess = guess, margin = m))
    }

    @Test fun `step picks shrinking or growing`() {
        assertEquals(1, HomeFit.step(0, offered = 100f, need = need, room = 0f, want = 50f, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(-1, HomeFit.step(0, offered = 600f, need = need, room = 200f, want = 0f, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(0, HomeFit.step(-1, offered = 100f, need = need, room = 0f, want = 50f, savings = emptyMap(), costs = emptyMap(), guess = guess, margin = m))
        assertEquals(HomeFit.Hud.BIG, HomeFit.hud(-1))
        assertEquals(true, HomeFit.tallDock(-2))
        assertEquals(false, HomeFit.tallDock(-1))
    }

    /**
     * A small model of home: [base] room with nothing grown, each grown level costs its own
     * height, and the weather shows its hourly row ([row] px) when the room left takes it.
     * Runs the loop as the screen does and returns the levels it went through.
     */
    private fun run(start: Int, base: Float, row: Float, cost: Map<Int, Float>, steps: Int = 20): List<Int> {
        var level = start
        var entered: Pair<Int, Float>? = null
        val costs = HashMap<Int, Float>()
        val enteredAt = HashMap<Int, Float>()
        val seen = ArrayList<Int>()
        repeat(steps) {
            val offered = base - (level until 0).sumOf { (cost[it] ?: 0f).toDouble() }.toFloat()
            val shows = offered >= row
            val room = if (shows) offered - row else offered
            val want = if (shows) 0f else row
            entered?.let { (l, before) -> if (level == l) costs[l] = (before - offered).coerceAtLeast(0f); entered = null }
            val n = HomeFit.step(level, offered = offered + 1000f, need = need, room = room, want = want, savings = emptyMap(), costs = costs, guess = { 40f }, margin = m)
            HomeFit.settle(level, n, enteredAt, costs)
            if (n < level && n < 0) { entered = n to offered; enteredAt[n] = room }
            level = n
            seen += n
        }
        return seen
    }

    @Test fun `does not flip between two grown levels when the weather pays for the bigger dock`() {
        // A tall screen with the prayer card open: at -1 the hourly row (100) shows with 64
        // left; the taller dock of -2 (cost 90) would take the row.
        assertEquals(listOf(-1, -1, -1, -1, -1), run(-1, base = 164f + 50f, row = 100f, cost = mapOf(-1 to 50f, -2 to 90f)).takeLast(5))
    }

    @Test fun `settles with the hourly row when it fits, grows when it never can`() {
        // Room 200, row 100, clock 40, dock 66: row shows, then the clock grows (100 - 40 = 60
        // left), the dock doesn't fit after it.
        assertEquals(-1, run(0, base = 200f, row = 100f, cost = mapOf(-1 to 40f, -2 to 66f)).last())
        // Room 105, row 160: the row can never show, so both grow (105 - 40 - 41 = 24 left).
        assertEquals(-2, run(0, base = 105f, row = 160f, cost = mapOf(-1 to 40f, -2 to 41f)).last())
        // Same, no flip-flop at the end.
        assertEquals(listOf(-2, -2, -2, -2, -2), run(0, base = 105f, row = 160f, cost = mapOf(-1 to 40f, -2 to 41f)).takeLast(5))
    }

    @Test fun `a level left once is tried again when there is more room`() {
        val costs = HashMap<Int, Float>()
        HomeFit.settle(from = -2, to = -1, enteredAt = mapOf(-2 to 64f), costs = costs)
        assertEquals(-1, HomeFit.grow(-1, room = 64f, want = 0f, costs = costs, guess = guess, margin = m))
        assertEquals(-2, HomeFit.grow(-1, room = 120f, want = 0f, costs = costs, guess = guess, margin = m))
    }

    @Test fun `what's left at the end makes the dock rows taller`() {
        // A56: 105 px nobody can use (the hourly row needs 160), 3 rows of 250 px wide tiles.
        val per = HomeFit.dockExtra(room = 105f, want = 160f, margin = 6f, rows = 3, tileW = 250f, aspect = 1.3f)
        assertEquals(33, per)
        // The weather's next line fits: it keeps its share.
        assertEquals(15, HomeFit.dockExtra(room = 105f, want = 54f, margin = 6f, rows = 3, tileW = 250f, aspect = 1.3f))
        // Never taller than MIN_TILE_ASPECT: 250 / 0.85 - 250 / 1.3 = 101.8.
        assertEquals(101, HomeFit.dockExtra(room = 900f, want = 0f, margin = 6f, rows = 3, tileW = 250f, aspect = 1.3f))
        // Nothing left, or already taller than that: nothing added.
        assertEquals(0, HomeFit.dockExtra(room = 4f, want = 0f, margin = 6f, rows = 3, tileW = 250f, aspect = 1.3f))
        assertEquals(0, HomeFit.dockExtra(room = 300f, want = 0f, margin = 6f, rows = 2, tileW = 250f, aspect = 0.8f))
    }
}
