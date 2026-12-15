package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.AppEntry
import dev.console.launcher.data.AppIndex
import dev.console.launcher.data.LayoutState
import dev.console.launcher.data.frequentKeys
import dev.console.launcher.i18n.tr
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes

private const val FREQUENT_SLOTS = 4

/**
 * Four apps ranked by time-decayed launches (a launch counts half after a week), skipping
 * whatever is already pinned in the active tab so the row never repeats the dock.
 */
@Composable
fun FrequentRow(vm: LauncherViewModel, layout: LayoutState, index: AppIndex, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val pinned = layout.active.slots
    val apps = remember(layout.frecency, layout.hiddenApps, pinned, index) {
        val skip = pinned.mapNotNull { index.resolve(it)?.key }.toSet()
        layout.frequentKeys()
            .asSequence()
            .mapNotNull { index.resolve(it) }
            .filter { it.key !in skip && it.key !in layout.hiddenApps }
            .distinctBy { it.key }
            .take(FREQUENT_SLOTS)
            .toList()
    }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.frequent), style = type.readoutLabel)
            Spacer(Modifier.weight(1f))
            if (apps.isEmpty()) BasicText(tr(R.string.learning_launch_apps_to_fill), style = type.readoutLabel)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(FREQUENT_SLOTS) { i ->
                FrequentTile(apps.getOrNull(i), vm, Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FrequentTile(app: AppEntry?, vm: LauncherViewModel, modifier: Modifier) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val view = LocalView.current
    val bounds = remember { BoundsRef() }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var menu by remember { mutableStateOf(false) }
    val active = pressed || menu

    Box(
        modifier
            .height(48.dp)
            .pressIn(pressed)
            .onGloballyPositioned { bounds.value = it.boundsInRoot() }
            .background(if (active) Palette.CardRaised else Palette.Card, Shapes.Tile)
            .border(1.dp, if (active) Palette.LineActive else Palette.Line, Shapes.Tile)
            .then(
                if (app == null) Modifier else Modifier.combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = {
                        val (rect, options) = launchArgs(view, bounds.value)
                        if (vm.launch(app, rect, options)) haptics.confirm() else haptics.reject()
                    },
                    onLongClick = {
                        haptics.longPress()
                        menu = true
                    },
                )
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (app == null) {
            BasicText("·", style = type.mono.copy(color = Palette.Faint))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (IconLook.shown) {
                    AppIcon(app, size = 18.dp, active = active)
                    Spacer(Modifier.width(5.dp))
                }
                FitText(
                    listOf(app.label.uppercase()),
                    type.tileLabel.copy(color = if (active) Palette.Amber else Palette.Text),
                    maxLines = 2,
                    minScale = 0.8f,
                    digits = false,
                )
            }
            AppMenu(expanded = menu, onDismiss = { menu = false }, app = app, vm = vm, bounds = bounds)
        }
    }
}
