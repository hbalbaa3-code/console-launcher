package dev.console.launcher.ui

/**
 * Home reflows like icons in a resized window. When the panels don't fit, they step down in a
 * fixed order (cheapest detail first) and step back up when there is room again. When there
 * is room to spare after the weather shows everything it has, home grows instead.
 *
 * Levels: -2 dock tiles tall (room for two-line names) · -1 clock and countdown a size up ·
 * 0 everything as designed · 1 HUD compact (no status line, no small bars) · 2 HUD mini
 * (small clock, no prayer gauge) · 3 dock tiles slim. ATMOS fits itself, by measuring, to
 * whatever height is left; what's still left over is spread evenly between the panels.
 *
 * Pure and unit-tested; the screen feeds it measured heights.
 */
object HomeFit {
    enum class Hud { BIG, FULL, COMPACT, MINI }

    const val MAX_LEVEL = 3
    const val MIN_LEVEL = -2

    fun hud(level: Int): Hud = when {
        level >= 2 -> Hud.MINI
        level == 1 -> Hud.COMPACT
        level <= -1 -> Hud.BIG
        else -> Hud.FULL
    }

    fun slimDock(level: Int): Boolean = level >= 3

    fun tallDock(level: Int): Boolean = level <= -2

    /**
     * One step of the shrinking loop. [offered] is the height ATMOS gets (px), [need] what it
     * needs to show in full with one heads-up line. [savings] holds how much height each level
     * freed when it was entered (measured), so a level is only left when the room it frees is
     * really there (no flip-flopping). [margin] keeps a little slack.
     */
    fun next(level: Int, offered: Float, need: Float, savings: Map<Int, Float>, margin: Float): Int {
        if (offered < need && level < MAX_LEVEL) return level + 1
        if (level > 0) {
            val freed = savings[level] ?: return level
            if (offered - freed >= need + margin) return level - 1
        }
        return level
    }

    /**
     * One step of the growing loop, used at level 0 and below. [spare] is the height nobody
     * uses (px) once ATMOS has laid out; [maxed] says ATMOS showed everything it has, so
     * more height would only be empty. A level is entered only when its [costs] (measured
     * when it was last entered, else [guess]) fit in the spare room, and left as soon as
     * ATMOS can't show everything any more, so the weather always comes first.
     */
    fun grow(level: Int, spare: Float, maxed: Boolean, costs: Map<Int, Float>, guess: (Int) -> Float, margin: Float): Int {
        if (level > 0) return level
        if (level < 0 && (!maxed || spare < 0f)) return level + 1
        if (maxed && level > MIN_LEVEL) {
            val cost = costs[level - 1] ?: guess(level - 1)
            if (spare >= cost + margin) return level - 1
        }
        return level
    }

    /**
     * After a step from [from] to [to]: a grown level that had to be left again is not tried
     * again until there is more spare room than when it was entered ([enteredAt], spare px).
     * Its measured cost can read as nothing when the weather gives up its hourly row to make
     * the room, and home would then flip between the two levels on every frame.
     */
    fun settle(from: Int, to: Int, enteredAt: Map<Int, Float>, costs: MutableMap<Int, Float>) {
        if (to > from && from < 0) enteredAt[from]?.let { costs[from] = maxOf(costs[from] ?: 0f, it + 1f) }
    }

    /** Which loop runs: shrinking while ATMOS is short of room or home is stepped down. */
    fun step(level: Int, offered: Float, need: Float, spare: Float, maxed: Boolean, savings: Map<Int, Float>, costs: Map<Int, Float>, guess: (Int) -> Float, margin: Float): Int =
        if (level > 0 || (level == 0 && offered < need)) next(level, offered, need, savings, margin)
        else grow(level, spare, maxed, costs, guess, margin)
}
