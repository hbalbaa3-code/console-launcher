package dev.console.launcher.ui

/**
 * The examples the console bar shows in turn, one each time home comes back. Typing any of
 * them works.
 *
 * Every index is wrapped into range, so no count of turns (or a negative one) can point
 * outside the list. Build 115 started the count at -1 and crashed on open.
 */
internal object Hints {
    val ALL = listOf(
        // Short enough to fit beside [SYS] at large text sizes.
        "Search apps or commands",
        "timer 10 · countdown",
        "alarm 7:30 am",
        "= 12*4 · maths",
    )

    /** The hint showing now; the first one until home has been shown once. */
    var shown = 0
        private set

    private var turns = -1

    /** Moves on to the next hint and returns its index. The first call shows the first hint. */
    fun next(): Int {
        turns++
        shown = Math.floorMod(turns, ALL.size)
        return shown
    }

    /** The hint at [i], wrapped into range. */
    fun at(i: Int): String = ALL[Math.floorMod(i, ALL.size)]
}
