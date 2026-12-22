package dev.console.launcher.ui

/**
 * Home reflows like icons in a resized window. When the panels don't fit, they step down in a
 * fixed order (cheapest detail first) and step back up when there is room again. When there
 * is room to spare after the weather shows everything it has, home grows instead.
 *
 * Levels: -2 dock tiles tall (room for two-line names) · -1 clock and countdown a size up ·
 * 0 everything as designed · 1 HUD compact (no status line, no small bars) · 2 HUD mini
 * (small clock, no prayer gauge) · 3 dock tiles slim. ATMOS fits itself, by measuring, to
 * whatever height is left; what's still left over makes the dock tiles taller ([dockExtra]),
 * and only what they can't take is spread between the panels.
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
     * One step of the growing loop, used at level 0 and below. [room] is the height nobody uses
     * (px) once ATMOS has laid out, with the dock at its usual height (what [dockExtra] gives
     * the dock is only what's left at the end); [want] is what ATMOS would take for the next thing it can show
     * (its hourly row, another heads-up line), 0 when it shows everything. Room that ATMOS
     * can't use (its next thing doesn't fit) is no reason to wait: the clock and the dock grow
     * into it. A level is entered only when its [costs] (measured when it was last entered,
     * else [guess]) fit in the room ATMOS can't use, and left when giving its cost back would
     * let ATMOS show its next thing, so the weather still comes first.
     */
    fun grow(level: Int, room: Float, want: Float, costs: Map<Int, Float>, guess: (Int) -> Float, margin: Float): Int {
        if (level > 0) return level
        if (level < 0) {
            if (room < 0f) return level + 1
            if (want > room && want <= room + (costs[level] ?: guess(level))) return level + 1
        }
        if (level > MIN_LEVEL) {
            val cost = costs[level - 1] ?: guess(level - 1)
            if (unused(room, want) >= cost + margin) return level - 1
        }
        return level
    }

    /** The part of [room] that ATMOS won't take: all of it when its next thing doesn't fit. */
    fun unused(room: Float, want: Float): Float = if (want > 0f && want <= room) room - want else room

    /** Tiles never get taller than this (width / height): a little taller than square. */
    const val MIN_TILE_ASPECT = 0.85f

    /**
     * What's left once the levels have done what they can: the extra height (px) each dock
     * row takes, so home ends in bigger app tiles rather than an empty band between panels.
     * [room] and [want] as in [grow]; [tileW] is a tile's width and [aspect] its usual width
     * to height. Capped at [MIN_TILE_ASPECT]; whatever is still over is spread between panels.
     */
    fun dockExtra(room: Float, want: Float, margin: Float, rows: Int, tileW: Float, aspect: Float): Int {
        if (rows <= 0 || tileW <= 0f || aspect <= 0f) return 0
        val per = ((unused(room, want) - margin) / rows).coerceAtLeast(0f)
        val cap = (tileW / MIN_TILE_ASPECT - tileW / aspect).coerceAtLeast(0f)
        return kotlin.math.floor(minOf(per, cap)).toInt()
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
    fun step(level: Int, offered: Float, need: Float, room: Float, want: Float, savings: Map<Int, Float>, costs: Map<Int, Float>, guess: (Int) -> Float, margin: Float): Int = when {
        level > 0 || (level == 0 && offered < need) -> next(level, offered, need, savings, margin)
        // Grown, but the weather no longer has the room it needs: give the room back first.
        level < 0 && offered < need -> level + 1
        else -> grow(level, room, want, costs, guess, margin)
    }
}

/** The last few fit decisions, for the robot's report when home doesn't settle. Cheap: a few strings. */
internal object HomeFitTrace {
    private val last = ArrayDeque<String>()
    @Volatile var runs = 0L
    fun add(line: String) = synchronized(last) {
        runs++
        last.addLast(line)
        while (last.size > 16) last.removeFirst()
    }
    fun dump(): List<String> = synchronized(last) { last.toList() }
}
