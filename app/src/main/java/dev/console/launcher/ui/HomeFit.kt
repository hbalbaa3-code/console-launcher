package dev.console.launcher.ui

/**
 * Home reflows like icons in a resized window: when the panels don't fit, they step down in a
 * fixed order (cheapest detail first) and step back up when there is room again.
 *
 * Levels: 0 everything full · 1 HUD compact (no status line, no small bars) · 2 HUD mini
 * (small clock, no prayer gauge) · 3 dock tiles slim. ATMOS adapts last, by itself, to
 * whatever height is left (FULL → COMPACT → one line).
 *
 * The gauge is the height offered to ATMOS (or, with ATMOS hidden, the space left over).
 * Pure and unit-tested; the screen feeds it measured heights.
 */
object HomeFit {
    enum class Hud { FULL, COMPACT, MINI }

    const val MAX_LEVEL = 3

    fun hud(level: Int): Hud = when {
        level >= 2 -> Hud.MINI
        level == 1 -> Hud.COMPACT
        else -> Hud.FULL
    }

    fun slimDock(level: Int): Boolean = level >= 3

    /**
     * One step of the loop. [offered] is the height ATMOS gets (px), [need] what it needs to
     * show in full with one heads-up line. [savings] holds how much height each level freed
     * when it was entered (measured), so a level is only left when the room it frees is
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
}
