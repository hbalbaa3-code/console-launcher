package dev.console.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.glow
import dev.console.launcher.i18n.tr

/**
 * Bottom-anchored prompt. Tap opens the drawer; status messages (pins, moves, errors)
 * take over the line briefly, like a console status register.
 */
@Composable
fun CommandLine(
    appCount: Int,
    flash: Flash?,
    moveActive: Boolean,
    onOpen: () -> Unit,
    onCancelMove: () -> Unit,
    onSys: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            // The primary control on the screen: the only panel framed in the accent at rest.
            .panel(border = if (pressed) Palette.Amber else Palette.LineActive)
            .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = tr("Search apps and commands")) {
                haptics.tap()
                if (moveActive) onCancelMove() else onOpen()
            }
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(">", style = type.mono.copy(color = Palette.Amber, fontWeight = FontWeight.Bold, fontSize = (16f * type.scale).sp).glow())
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (flash != null) {
                BasicText(
                    flash.text,
                    style = type.mono.copy(color = if (flash.alert) Palette.Alert else Palette.Phosphor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                BasicText(tr("Query apps…"), style = type.mono.copy(color = Palette.Dim))
                BlinkCursor()
            }
        }
        if (moveActive) {
            BracketButton(tr("CANCEL"), onClick = onCancelMove, color = Palette.Amber)
        } else {
            BasicText(tr("[{0} APPS]", appCount), style = type.monoSmall.copy(color = Palette.Phosphor))
            BracketButton(tr("SYS"), onClick = onSys)
        }
    }
}

@Composable
private fun BlinkCursor() {
    // Blinks for a few seconds each time home shows, then holds steady, so an idle home screen
    // isn't redrawn twice a second for hours.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val on by produceState(true, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            repeat(BLINKS) {
                value = it % 2 == 0
                delay(530)
            }
            value = true
        }
    }
    Box(
        Modifier
            .padding(start = 4.dp)
            .size(width = 8.dp, height = 15.dp)
            // State is read in the layer block: blinking redraws one layer, no recomposition.
            .graphicsLayer { alpha = if (on) 1f else 0f }
            .background(Palette.Amber),
    )
}

/** About eight seconds of blinking. Even, so it ends on "on". */
private const val BLINKS = 16
