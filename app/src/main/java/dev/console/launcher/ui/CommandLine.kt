package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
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
    flashOf: () -> Flash?,
    moveActive: Boolean,
    onOpen: () -> Unit,
    onCancelMove: () -> Unit,
    onSys: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val flash = flashOf()
    val type = LocalType.current
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            // A minimum, not a fixed height: large system text still fits.
            .heightIn(min = 54.dp)
            // The CI journeys find the bar by this tag: its hint text rotates.
            .testTag("console-bar")
            // The primary control on the screen: the only panel framed in the accent at rest.
            .panel(border = if (pressed) Palette.Amber else Palette.LineActive)
            .clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = tr(R.string.search_apps_and_commands)) {
                haptics.tap()
                if (moveActive) onCancelMove() else onOpen()
            }
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(">", style = type.value.copy(color = Palette.Amber, fontWeight = FontWeight.Bold).glow())
        Spacer(Modifier.width(10.dp))
        // A live region: TalkBack reads each confirmation or warning as it appears.
        Row(Modifier.weight(1f).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            if (flash != null) {
                // Done reads ✓, a problem is a ▲ tag, a state (moving, locating) is plain.
                when {
                    flash.alert -> Tag(flash.text, TagKind.ALERT, Modifier.weight(1f, fill = false))
                    // Never cut: a long confirmation gets a little smaller, then wraps.
                    else -> FitText(
                        listOf((if (flash.neutral) "" else "✓ ") + flash.text),
                        type.mono.copy(color = if (flash.neutral) Palette.Text else Palette.Phosphor),
                        Modifier.weight(1f, fill = false),
                        maxLines = 3,
                        minScale = 0.8f,
                        digits = false,
                    )
                }
            } else {
                // A real prompt: the cursor sits where typing starts, the hint after it says
                // what the bar can do.
                BlinkCursor()
                Spacer(Modifier.width(8.dp))
                // A tip takes two lines at most, a little smaller if it must; one that still won't fit
                // gives way to the plain prompt.
                FitText(
                    listOf(rotatingHint(), tr(R.string.search_apps_or_commands)),
                    type.mono.copy(color = Palette.Dim),
                    Modifier.weight(1f, fill = false),
                    maxLines = 2,
                    minScale = 0.76f,
                    digits = false,
                    wrapFirst = true,
                )
            }
        }
        val undo = flash?.undo
        when {
            undo != null -> BracketButton(tr(R.string.undo), onClick = undo, color = Palette.Amber)
            moveActive -> BracketButton(tr(R.string.cancel), onClick = onCancelMove, color = Palette.Amber)
            else -> {
                BracketButton(tr(R.string.sys), onClick = onSys)
            }
        }
    }
}

/**
 * What the bar can do, one example at a time: each time home shows, the next hint. Typing
 * any of them works.
 */
@Composable
private fun rotatingHint(): String {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val i by produceState(Hints.shown, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            value = Hints.next()
        }
    }
    return tr(Hints.at(i))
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
            .size(width = 8.dp, height = 17.dp)
            // State is read in the layer block: blinking redraws one layer, no recomposition.
            .graphicsLayer { alpha = if (on) 1f else 0f }
            .background(Palette.Amber),
    )
}

/** About eight seconds of blinking. Even, so it ends on "on". */
private const val BLINKS = 16
