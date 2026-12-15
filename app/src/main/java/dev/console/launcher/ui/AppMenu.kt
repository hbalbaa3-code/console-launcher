package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.console.launcher.data.AppEntry
import dev.console.launcher.data.Tab
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import dev.console.launcher.i18n.tr

/**
 * Long-press actions. [dockTab]/[dockSlot] are set when opened from a dock tile, which
 * offers MOVE and UNPIN; otherwise it offers PIN/UNPIN for each tab.
 */
@Composable
fun AppMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    app: AppEntry,
    vm: LauncherViewModel,
    bounds: BoundsRef,
    dockTab: Tab? = null,
    dockSlot: Int? = null,
) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val view = LocalView.current
    val layout by vm.layout.collectAsStateWithLifecycle()

    // The app's own shortcuts ("New chat", "Scan QR"…), read when the menu opens.
    var shortcuts by remember(app.key) { mutableStateOf<List<android.content.pm.ShortcutInfo>>(emptyList()) }
    LaunchedEffect(app.key, expanded) {
        if (expanded) shortcuts = vm.shortcuts(app)
    }

    ConsoleMenu(expanded = expanded, onDismiss = onDismiss) {
        MenuHeader(vm.labelFor(app).uppercase() + if (app.isOtherProfile) "  [W]" else "")

        val act: (() -> Unit) -> Unit = { action ->
            haptics.tap()
            onDismiss()
            action()
        }

        if (shortcuts.isNotEmpty()) {
            shortcuts.forEach { sc ->
                MenuItem("> " + sc.shortLabel.toString(), Palette.Phosphor) {
                    act {
                        val (rect, options) = launchArgs(view, bounds.value)
                        if (vm.launchShortcut(sc, rect, options)) haptics.confirm() else haptics.reject()
                    }
                }
            }
            MenuRule()
        }
        if (dockTab != null && dockSlot != null) {
            MenuItem(tr(R.string.move)) {
                haptics.arm()
                onDismiss()
                vm.startMove(dockSlot)
            }
            MenuItem(tr(R.string.unpin)) { act { vm.unpin(dockTab, app) } }
            MenuItem(tr(R.string.rename_label)) { act { vm.labelEdit = app } }
        } else {
            val pinned = remember(app.key, expanded, layout) { vm.pinnedTabIds(app) }
            layout.tabs.forEach { tab ->
                if (tab.id in pinned) {
                    MenuItem(tr(R.string.unpin_0, tab.name), Palette.Dim) { act { vm.unpin(tab, app) } }
                } else {
                    MenuItem(tr(R.string.pin_0, tab.name)) {
                        onDismiss()
                        if (vm.pin(tab, app)) haptics.confirm() else haptics.reject()
                    }
                }
            }
        }
        if (dockTab == null) {
            val hidden = remember(app.key, expanded, layout) { vm.isHidden(app) }
            MenuItem(if (hidden) tr(R.string.show_in_list) else tr(R.string.hide_from_list), if (hidden) Palette.Text else Palette.Dim) {
                act { vm.setAppHidden(app, !hidden) }
            }
        }
        MenuItem(tr(R.string.app_info)) {
            act {
                val (rect, _) = launchArgs(view, bounds.value)
                vm.appInfo(app, rect)
            }
        }
        // Apart from the rest, so it is never hit on the way to APP INFO.
        MenuRule()
        androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
        MenuItem(tr(R.string.uninstall), Palette.Alert) { act { vm.uninstall(app) } }
    }
}

/**
 * A Console panel instead of Material's rounded, elevated popup: card black, tile corners,
 * an accent hairline, no shadow. Every long-press menu goes through this.
 */
@Composable
fun ConsoleMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    // Home behind the menu dims by half, so the menu stands apart from the black tiles.
    if (expanded) {
        androidx.compose.ui.window.Popup(
            popupPositionProvider = ScreenTopLeft,
            properties = androidx.compose.ui.window.PopupProperties(focusable = false),
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Palette.Canvas.copy(alpha = 0.5f)))
        }
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = Shapes.Tile,
        // The raised card and a stronger edge: the menu sits above home, not in it.
        containerColor = Palette.CardRaised,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, Palette.Amber.copy(alpha = if (Palette.ink) 1f else 0.55f)),
        content = content,
    )
}

/** Places a popup at the top-left of the window, so a full-size one covers it all. */
private object ScreenTopLeft : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset.Zero
}

/** Amber title line of a menu, with a hairline under it. */
@Composable
fun MenuHeader(text: String) {
    val type = LocalType.current
    BasicText(text, style = type.header.copy(color = Palette.Amber), modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp))
    MenuRule()
}

@Composable
fun MenuRule() {
    HorizontalDivider(color = Palette.Line, thickness = 1.dp, modifier = Modifier.padding(vertical = 2.dp))
}

@Composable
fun MenuItem(label: String, color: Color = Palette.Text, onClick: () -> Unit) {
    val type = LocalType.current
    DropdownMenuItem(
        text = { BasicText(label, style = type.chip.copy(color = color)) },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    )
}
