package dev.console.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Home under the banner, laid out in one measure so nothing waits a frame on anything else:
 * the [hud], then the panels [after] it (widget, scratchpad), then [atmos] with what's left,
 * as if the dock had its usual height. What ATMOS leaves goes to the [dock] (taller tiles, up
 * to [HomeFit.MIN_TILE_ASPECT]); only what the dock can't take is spread between the panels.
 * [middle] (tabs, frequent row) and [bottom] (the prompt) keep their own height.
 *
 * [onMeasured] reports the HUD's height, the height ATMOS was offered and what it left, all
 * from this same measure, for the fit loop ([HomeFit]). Panels are 10 dp apart at least.
 */
@Composable
fun HomeStack(
    modifier: Modifier,
    dockRows: Int,
    dockAspect: Float,
    /** False when the dock shows more than its grid (an empty tab's help line): it keeps its height. */
    dockFill: Boolean,
    onMeasured: (hud: Int, offered: Int, spare: Int) -> Unit,
    hud: @Composable () -> Unit,
    atmos: @Composable () -> Unit,
    after: @Composable () -> Unit,
    middle: @Composable () -> Unit,
    dock: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    Layout(contents = listOf(hud, atmos, after, middle, dock, bottom), modifier = modifier) { lists, c ->
        val (hudM, atmosM, afterM, middleM, dockM, bottomM) = lists
        val w = c.maxWidth
        val h = if (c.hasBoundedHeight) c.maxHeight else 0
        val gap = 10.dp.roundToPx()
        val gridGap = DOCK_GAP.roundToPx()
        fun loose(max: Int) = Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = max.coerceAtLeast(0))

        val mid = middleM.map { it.measure(loose(h)) }
        val bot = bottomM.map { it.measure(loose(h)) }
        val midH = mid.sumOf { it.height }
        val botH = bot.sumOf { it.height }
        // The dock at its usual height: worked out when it can stretch, else measured now.
        var dockP: List<Placeable>? = null
        val dockNatural = if (dockFill && dockM.isNotEmpty()) dockGridHeight(w, dockRows, dockAspect, gridGap, 0)
        else dockM.map { it.measure(loose(h - midH - botH)) }.also { dockP = it }.sumOf { it.height }
        val top = (h - midH - botH - dockNatural).coerceAtLeast(0)

        val hudP = hudM.map { it.measure(loose(top)) }
        val hudH = hudP.sumOf { it.height }
        val panels = (if (hudM.isNotEmpty()) 1 else 0) + atmosM.size + afterM.size
        val gaps = gap * (panels - 1).coerceAtLeast(0)
        var left = top - hudH - gaps
        val afterP = afterM.map { m -> m.measure(loose(left)).also { left -= it.height } }
        val offered = left
        val atmosP = atmosM.map { it.measure(loose(offered)) }
        val spare = (offered - atmosP.sumOf { it.height }).coerceAtLeast(0)
        onMeasured(hudH, offered, if (atmosM.isEmpty()) offered.coerceAtLeast(0) else spare)

        // What nobody used: the dock first, up to its tallest tiles; the rest between panels.
        val extra = if (dockP == null && dockRows > 0) {
            val tileW = (w - 3 * gridGap) / 4f
            HomeFit.dockExtra(room = spare.toFloat(), want = 0f, margin = 0f, rows = dockRows, tileW = tileW, aspect = dockAspect) * dockRows
        } else 0
        val dockFinal = dockP ?: dockM.map { it.measure(Constraints(minWidth = w, maxWidth = w, minHeight = dockNatural + extra, maxHeight = dockNatural + extra)) }
        val rest = (spare - extra).coerceAtLeast(0)

        layout(w, h) {
            val shown = buildList { addAll(hudP); addAll(atmosP); addAll(afterP) }.filter { it.height > 0 }
            val spread = if (shown.size > 1) rest / (shown.size - 1) else 0
            var y = 0
            shown.forEach { p ->
                p.placeRelative(0, y)
                y += p.height + gap + spread
            }
            // Zero-height panels still get placed (nothing to see).
            (hudP + atmosP + afterP).filter { it.height == 0 }.forEach { it.placeRelative(0, 0) }
            var yb = h - botH
            bot.forEach { it.placeRelative(0, yb); yb += it.height }
            val dockH = dockFinal.sumOf { it.height }
            var yd = h - botH - dockH
            dockFinal.forEach { it.placeRelative(0, yd); yd += it.height }
            var ym = h - botH - dockH - midH
            mid.forEach { it.placeRelative(0, ym); ym += it.height }
        }
    }
}

private operator fun <T> List<T>.component6(): T = this[5]

/** The gap between dock rows and between tiles. */
internal val DOCK_GAP = 8.dp

/**
 * The dock grid's height (px) for a [width], [rows] of tiles [aspect] wide to high, [gap]
 * between rows, and [extraPerRow] added to each row. [DockGrid] lays out the same.
 */
internal fun dockGridHeight(width: Int, rows: Int, aspect: Float, gap: Int, extraPerRow: Int): Int {
    if (rows <= 0) return 0
    val tileW = (width - 3 * gap) / 4f
    return rows * ((tileW / aspect).roundToInt() + extraPerRow) + (rows - 1) * gap
}
