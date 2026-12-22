package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.animation.core.animate
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.AppEntry
import dev.console.launcher.data.ROWS_MAX
import dev.console.launcher.data.ROWS_MIN
import dev.console.launcher.data.Tab
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.glow
import dev.console.launcher.ui.theme.Shapes
import dev.console.launcher.i18n.tr
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.customActions

/**
 * Dock tabs. Tap to switch; long-press for RENAME / ROWS / MOVE / DELETE; [+] adds a tab.
 * Up to 4 tabs share the width; more scroll sideways.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabChips(tabs: List<Tab>, activeId: String, vm: LauncherViewModel, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val scroll = rememberScrollState()
    val fits = tabs.size <= 4
    // A 48 dp segmented bar: names without brackets (brackets are for buttons), the active
    // segment filled. On an INK page it is printed in reverse: an ink block with paper text.
    Row(modifier.fillMaxWidth().height(48.dp).panel()) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(if (fits) Modifier else Modifier.horizontalScroll(scroll)),
        ) {
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            tabs.forEachIndexed { i, tab ->
              // Keyed by tab: the open menu and the delete confirmation belong to this tab, so
              // after MOVE they don't stay at the old position and act on the neighbour.
              androidx.compose.runtime.key(tab.id) {
                if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.Line))
                val isSelected = tab.id == activeId
                var menu by remember { mutableStateOf(false) }
                var confirmDelete by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .then(if (fits) Modifier.weight(1f) else Modifier.widthIn(min = 92.dp))
                        .fillMaxHeight()
                        .background(
                            when {
                                isSelected && Palette.ink -> Palette.Amber
                                isSelected || menu -> Palette.AmberWash
                                else -> Color.Transparent
                            },
                        )
                        // TalkBack says which tab is open, and that a long-press has options.
                        .semantics {
                            selected = isSelected
                            role = Role.Tab
                        }
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onLongClickLabel = tr(R.string.tab_options),
                            onClick = {
                                if (!isSelected) {
                                    haptics.context()
                                    vm.selectTab(tab.id)
                                }
                            },
                            onLongClick = {
                                haptics.longPress()
                                confirmDelete = false
                                menu = true
                            },
                        )
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // A long tab name gets a little smaller, then a second line; never "…".
                    FitText(
                        listOf(tab.name),
                        type.chip.copy(
                            color = when {
                                isSelected && Palette.ink -> Palette.OnTag
                                isSelected -> Palette.Amber
                                else -> Palette.Dim
                            },
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        ).let { if (isSelected) it.glow() else it },
                        maxLines = 2,
                        minScale = 0.8f,
                        digits = false,
                    )
                    if (isSelected && !Palette.ink) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(Palette.Amber),
                        )
                    }
                    ConsoleMenu(expanded = menu, onDismiss = { menu = false }) {
                        MenuHeader(tab.name + " · " + dev.console.launcher.i18n.Words.rows(tab.rows) + " · " + dev.console.launcher.i18n.Words.slots(tab.size))
                        MenuItem(tr(R.string.rename)) { menu = false; vm.beginRename(tab) }
                        if (tab.rows < ROWS_MAX) MenuItem(tr(R.string.add_row_4)) { haptics.tap(); vm.setRows(tab, tab.rows + 1) }
                        if (tab.rows > ROWS_MIN) MenuItem(tr(R.string.remove_row_4), Palette.Dim) { haptics.tap(); vm.setRows(tab, tab.rows - 1) }
                        // Named by where the tab goes on screen: in Arabic the first tab is on the right.
                        if (i > 0) MenuItem(tr(if (rtl) R.string.move_right else R.string.move_left)) { haptics.tap(); menu = false; vm.moveTab(tab, -1) }
                        if (i < tabs.lastIndex) MenuItem(tr(if (rtl) R.string.move_left else R.string.move_right)) { haptics.tap(); menu = false; vm.moveTab(tab, +1) }
                        if (tabs.size > 1) {
                            if (!confirmDelete) {
                                MenuItem(tr(R.string.delete_tab), Palette.Alert) { haptics.reject(); confirmDelete = true }
                            } else {
                                MenuItem(tr(R.string.tap_again_to_delete_0, tab.name), Palette.Alert) {
                                    menu = false
                                    haptics.confirm()
                                    vm.deleteTab(tab)
                                }
                            }
                        }
                    }
                }
              }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.Line))
        Box(
            Modifier
                .width(48.dp)
                .fillMaxHeight()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    haptics.tap()
                    vm.beginNewTab()
                },
            contentAlignment = Alignment.Center,
        ) {
            BasicText("+", style = type.value.copy(color = Palette.Dim))
        }
    }
}

/** How long empty slots stay drawn after a tap or long-press on an empty spot. */
internal const val DOCK_REVEAL_MS = 8_000L

/**
 * The active tab's grid: rows × 4. Horizontal swipe across it steps through tabs, so
 * switching works one-handed without reaching for the chips.
 */
@Composable
fun TacticalDock(
    slots: List<AppEntry?>,
    tab: Tab,
    moveFrom: Int?,
    vm: LauncherViewModel,
    modifier: Modifier = Modifier,
    /** Home is short of room ([HomeFit]): shorter tiles, no slot numbers. */
    slim: Boolean = false,
    /** Home has room to spare and the weather already shows everything: taller tiles. */
    tall: Boolean = false,
) {
    val haptics = rememberHaptics()
    // Swipe follows reading direction: towards the start of the line is "next".
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val layoutNow = vm.layout.collectAsStateWithLifecycle().value
    val tabCount = layoutNow.tabs.size
    val labels = layoutNow.labels
    // The grid follows the finger; let go past the threshold (or flick) and it carries on out,
    // the next tab comes in from the other side. Otherwise it springs back.
    val scope = rememberCoroutineScope()
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(1) }
    var settling by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Empty slots stay quiet (no outline, no +) so home never looks unfinished. They are drawn
    // while an app is being moved, on a tab with no apps yet, and for a few seconds after a tap
    // or long-press on an empty spot (the first tap shows where apps can go; the next pins one).
    val tabEmpty = slots.all { it == null }
    var reveal by remember(tab.id) { mutableStateOf(false) }
    LaunchedEffect(reveal) {
        if (reveal) {
            kotlinx.coroutines.delay(DOCK_REVEAL_MS)
            reveal = false
        }
    }
    val showEmpty = moveFrom != null || tabEmpty || reveal
    val aspect = dockAspect(tab.rows, slim, tall)
    androidx.compose.ui.layout.Layout(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(rtl, tabCount) {
                val threshold = 56.dp.toPx()
                val flick = 900.dp.toPx() // per second
                val tracker = VelocityTracker()
                fun settle(to: Float) = scope.launch {
                    animate(offset, to, animationSpec = MotionSpec.settle()) { v, _ -> offset = v }
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        settling?.cancel()
                        tracker.resetTracking()
                    },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        // One tab: nowhere to go, so the grid only gives a little.
                        offset += if (tabCount > 1) dx else dx * 0.25f
                    },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().x
                        val dir = when {
                            tabCount < 2 -> 0f
                            kotlin.math.abs(offset) > threshold -> kotlin.math.sign(offset)
                            kotlin.math.abs(v) > flick && kotlin.math.abs(offset) > 8f -> kotlin.math.sign(v)
                            else -> 0f
                        }
                        settling = if (dir == 0f) settle(0f) else scope.launch {
                            haptics.context()
                            animate(offset, dir * width * 0.45f, animationSpec = MotionSpec.exit()) { x, _ -> offset = x }
                            vm.stepTab(if ((dir < 0f) != rtl) 1 else -1)
                            offset = -dir * width * 0.3f
                            animate(offset, 0f, animationSpec = MotionSpec.settle()) { x, _ -> offset = x }
                        }
                    },
                    onDragCancel = { settling = settle(0f) },
                )
            }
            .graphicsLayer {
                translationX = offset
                alpha = 1f - (kotlin.math.abs(offset) / width).coerceIn(0f, 1f) * 0.8f
            },
        content = {
        for (row in 0 until tab.rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(DOCK_GAP)) {
                for (col in 0 until 4) {
                    val slot = row * 4 + col
                    DockTile(
                        slot = slot,
                        app = slots.getOrNull(slot),
                        label = slots.getOrNull(slot)?.let { labels[it.key] ?: it.label }.orEmpty(),
                        showEmpty = showEmpty,
                        onReveal = { reveal = true },
                        tab = tab,
                        aspect = aspect,
                        isMoveSource = moveFrom == slot,
                        moveActive = moveFrom != null,
                        vm = vm,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
        // A new or empty tab: every slot shows the same +, and one line under the grid says
        // what it does.
        if (slots.all { it == null } && moveFrom == null) {
            val type = LocalType.current
            FitText(
                listOf(tr(R.string.tap_to_pin_an_app)),
                type.tileLabel.copy(color = Palette.Dim, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                Modifier.fillMaxWidth(),
                maxLines = 2,
            )
        }
        },
    ) { ms, c ->
        // Rows of tiles [aspect] wide to high, 8 dp apart, then the help line if any. When
        // home gives more height than that (what nobody else used, [HomeStack]), each row
        // takes an equal share of it.
        val w = c.maxWidth
        val g = DOCK_GAP.roundToPx()
        val rows = tab.rows
        val textP = ms.drop(rows).map { it.measure(Constraints(minWidth = w, maxWidth = w)) }
        val textH = textP.sumOf { it.height + g }
        val natural = dockGridHeight(w, rows, aspect, g, 0) + textH
        val per = if (rows > 0 && c.minHeight > natural) (c.minHeight - natural) / rows else 0
        val rowH = ((w - 3 * g) / 4f / aspect).roundToInt() + per
        val rowP = ms.take(rows).map { it.measure(Constraints.fixed(w, rowH)) }
        val total = dockGridHeight(w, rows, aspect, g, per) + textH
        layout(w, total) {
            var y = 0
            rowP.forEach { it.placeRelative(0, y); y += it.height + g }
            if (rows == 0) y = 0
            textP.forEach { it.placeRelative(0, y); y += it.height + g }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockTile(
    slot: Int,
    app: AppEntry?,
    label: String,
    /** Draw an empty slot (dashed, with +); otherwise it is quiet space that a tap reveals. */
    showEmpty: Boolean,
    onReveal: () -> Unit,
    tab: Tab,
    aspect: Float,
    isMoveSource: Boolean,
    moveActive: Boolean,
    vm: LauncherViewModel,
    modifier: Modifier,
) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val view = LocalView.current
    val bounds = remember { BoundsRef() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var menu by remember { mutableStateOf(false) }

    val active = pressed || isMoveSource || menu
    val borderColor = when {
        isMoveSource -> Palette.Amber
        active || moveActive -> Palette.LineActive
        else -> Palette.Line
    }
    // Empty slots are drawn dashed when shown; while moving, every free slot is a lit, dashed target.
    val free = app == null
    val target = free && moveActive
    val quiet = free && !showEmpty

    Box(
        modifier = modifier
            .pressIn(pressed)
            .semantics(mergeDescendants = true) {
                // The name the tile shows (a renamed app reads as its new name).
                contentDescription = if (app != null) label.ifBlank { app.label } else tr(R.string.empty_slot_pin_an_app)
                role = Role.Button
                if (app != null && !moveActive) {
                    customActions = listOf(
                        androidx.compose.ui.semantics.CustomAccessibilityAction(tr(R.string.move_rename_and_app_info)) {
                            menu = true
                            true
                        },
                    )
                }
            }
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .background(if (active) Palette.CardRaised else if (free) Color.Transparent else Palette.Card, Shapes.Tile)
            .then(
                if (quiet) Modifier
                else if (free) Modifier.dashedBorder(if (target) Palette.Amber else Palette.LineStrong)
                else Modifier.border(1.dp, borderColor, Shapes.Tile),
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    when {
                        moveActive -> {
                            haptics.tick()
                            vm.completeMove(slot)
                        }
                        app != null -> {
                            val (rect, options) = launchArgs(view, bounds.value)
                            if (vm.launch(app, rect, options)) haptics.confirm() else haptics.reject()
                        }
                        quiet -> {
                            haptics.tap()
                            onReveal()
                        }
                        else -> {
                            haptics.tap()
                            vm.openDrawer(PickTarget(tab.id, slot))
                        }
                    }
                },
                onLongClick = when {
                    app != null && !moveActive -> {
                        {
                            haptics.longPress()
                            menu = true
                        }
                    }
                    quiet -> {
                        {
                            haptics.longPress()
                            onReveal()
                        }
                    }
                    else -> null
                },
            ),
    ) {
        // Slot numbers only while an app is being moved, when they say where it lands; the
        // rest of the time they were noise on every tile. Very short tiles never show them.
        // The number sits on the edge nearest the middle of the grid, away from the thumb's path.
        val inner = if (slot % 4 < 2) Alignment.TopEnd else Alignment.TopStart
        if (aspect < 1.9f && (moveActive || isMoveSource)) BasicText(
            (slot + 1).toString().padStart(2, '0'),
            style = type.slotIndex.copy(color = if (active || target) Palette.Amber else Palette.Faint),
            modifier = Modifier.align(inner).padding(horizontal = 5.dp, vertical = 4.dp),
        )
        if (app != null) {
            if (app.isOtherProfile) {
                BasicText(
                    "W",
                    style = type.slotIndex.copy(color = Palette.Amber),
                    modifier = Modifier.align(if (inner == Alignment.TopEnd) Alignment.TopStart else Alignment.TopEnd).padding(horizontal = 5.dp, vertical = 4.dp),
                )
            }
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val compact = aspect >= 1.35f
                val tiny = aspect >= 1.9f
                val tall = aspect < 1f
                if (IconLook.shown) {
                    AppIcon(app, size = if (tiny) 20.dp else if (compact) 24.dp else if (tall) 34.dp else 30.dp, active = active)
                    Spacer(Modifier.height(if (tiny) 2.dp else if (compact) 4.dp else 8.dp))
                }
                // Never cut: a long name first gets a little smaller, then takes a second line.
                FitText(
                    listOf(label.uppercase()),
                    type.tileLabel.copy(
                        color = if (active) Palette.Amber else Palette.Text,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    ),
                    maxLines = if (tiny) 1 else 2,
                    minScale = 0.8f,
                    digits = false,
                )
            }
            AppMenu(
                expanded = menu,
                onDismiss = { menu = false },
                app = app,
                vm = vm,
                bounds = bounds,
                dockTab = tab,
                dockSlot = slot,
            )
        } else if (!quiet) {
            BasicText(
                "+",
                style = type.mono.copy(color = if (target) Palette.Amber else Palette.Faint),
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/**
 * A tile's width to height. Shorter tiles as rows are added, so a 5-row tab still fits above
 * the prompt; [slim] and [tall] are home's fit levels ([HomeFit]).
 */
internal fun dockAspect(rows: Int, slim: Boolean, tall: Boolean): Float {
    val base = when (rows) {
        // Wider than tall: two rows used to take ~180 dp; now ~145, leaving room for ATMOS.
        1, 2 -> 1.12f
        3 -> 1.3f
        4 -> 1.45f
        else -> 1.65f
    }
    return when {
        slim -> base * 1.4f
        tall -> base / 1.25f
        else -> base
    }
}
