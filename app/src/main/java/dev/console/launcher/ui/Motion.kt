package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import kotlinx.coroutines.delay
import dev.console.launcher.i18n.tr

/**
 * The one motion spec. Every transition in Console uses these, so things move alike:
 * - [ENTER_MS] panels and the drawer appearing; [EXIT_MS] leaving (exits are quicker);
 * - [FAST_MS] small state changes (a cell lighting, a key cap);
 * - [standard] easing for anything that moves; [settle] for things let go by the finger
 *   (tab swipe), which finish with a short, critically damped spring rather than a fixed time.
 * Nothing loops, and nothing animates when MOTION is off except finger-driven movement.
 */
object MotionSpec {
    const val FAST_MS = 110
    const val ENTER_MS = 170
    const val EXIT_MS = 120
    const val BOOT_LINE_MS = 60L
    /** Home's staggered entrance, per element. */
    const val REVEAL_MS = 220
    val standard = FastOutSlowInEasing

    fun <T> enter() = tween<T>(ENTER_MS, easing = standard)
    fun <T> exit() = tween<T>(EXIT_MS, easing = standard)
    fun <T> fast() = tween<T>(FAST_MS, easing = standard)
    fun <T> settle() = androidx.compose.animation.core.spring<T>(
        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
        stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
    )
}

/**
 * The phone's "Remove animations" (Accessibility) sets the animator duration scale to 0.
 * Console then skips its boot sequence, entrances and sweep, whatever MOTION says.
 */
fun systemAnimationsOff(ctx: android.content.Context): Boolean =
    runCatching {
        android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

/** Bumped each time home comes into view. [enabled] is the MOTION setting (and the phone allowing animation). */
@Immutable
data class Entry(val count: Int, val enabled: Boolean)

val LocalEntry = staticCompositionLocalOf { Entry(0, false) }

/** Staggered fade-and-rise each time home appears. [order] sets the delay. */
fun Modifier.reveal(order: Int): Modifier = composed {
    val entry = LocalEntry.current
    val progress = remember { Animatable(1f) }
    LaunchedEffect(entry.count) {
        if (!entry.enabled || entry.count == 0) return@LaunchedEffect
        progress.snapTo(0f)
        delay(order * 40L)
        progress.animateTo(1f, tween(MotionSpec.REVEAL_MS, easing = MotionSpec.standard))
    }
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise
    }
}

/** 0→1 over [durationMs] on each entry (1 immediately when motion is off). */
@Composable
fun rememberEntryProgress(durationMs: Int = 600, delayMs: Long = 120): Float =
    rememberEntryProgressReader(durationMs, delayMs)()

/**
 * The same progress as a reader: only the composable that calls it recomposes on each frame
 * of the count-up, not the one that set it up (the whole HUD).
 */
@Composable
fun rememberEntryProgressReader(durationMs: Int = 600, delayMs: Long = 120): () -> Float {
    val entry = LocalEntry.current
    val progress = remember { Animatable(1f) }
    LaunchedEffect(entry.count) {
        if (!entry.enabled || entry.count == 0) return@LaunchedEffect
        progress.snapTo(0f)
        delay(delayMs)
        progress.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    return remember(progress) { { progress.value } }
}

/** One amber light band sweeping left→right across the element on each entry. */
fun Modifier.lightSweep(): Modifier = composed {
    val entry = LocalEntry.current
    val sweep = remember { Animatable(-1f) }
    LaunchedEffect(entry.count) {
        // A page has no backlight to sweep: the INK looks skip it.
        if (!entry.enabled || entry.count == 0 || Palette.ink) return@LaunchedEffect
        sweep.snapTo(0f)
        delay(180)
        sweep.animateTo(1f, tween(650, easing = LinearEasing))
        sweep.snapTo(-1f)
    }
    drawWithContent {
        drawContent()
        val p = sweep.value
        if (p >= 0f) {
            val band = size.width * 0.35f
            val x = -band + (size.width + band) * p
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Palette.Amber.copy(alpha = 0.10f),
                    1f to Color.Transparent,
                    startX = x,
                    endX = x + band,
                ),
                topLeft = Offset(x, 0f),
                size = Size(band, size.height),
            )
        }
    }
}

/** Faint engineering-paper dot grid. Drawn once; never animates. */
fun Modifier.dotGrid(): Modifier = drawBehind {
    val step = 22.dp.toPx()
    val r = 0.9.dp.toPx()
    val color = if (Palette.ink) Palette.Faint.copy(alpha = 0.45f) else Palette.Line.copy(alpha = 0.7f)
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            drawCircle(color, r, Offset(x, y))
            x += step
        }
        y += step
    }
}

// ---- Boot sequence ---------------------------------------------------------------------

@Immutable
data class BootLine(val label: String, val value: String, val ok: Boolean = true)

/**
 * Cold-start only (after reboot or the OS killing the launcher): a short POST-style readout of
 * real values. About 0.8 s in all ([MotionSpec.BOOT_LINE_MS] per line); tap anywhere to skip.
 */
@Composable
fun BootOverlay(lines: List<BootLine>, version: String, onDone: () -> Unit) {
    val type = LocalType.current
    var shown by remember { mutableIntStateOf(0) }
    var cursor by remember { mutableStateOf(true) }
    val fade = remember { Animatable(1f) }
    val haptics = rememberHaptics()

    LaunchedEffect(Unit) {
        delay(80)
        for (i in 1..lines.size) {
            shown = i
            delay(MotionSpec.BOOT_LINE_MS)
        }
        shown = lines.size + 1 // READY line
        haptics.tick()
        repeat(2) {
            cursor = !cursor
            delay(90)
        }
        fade.animateTo(0f, MotionSpec.exit())
        onDone()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Palette.Canvas)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() }
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 48.dp),
    ) {
        Column {
            BasicText(tr(R.string.console_0, version), style = type.header.copy(color = Palette.Amber))
            BasicText((android.os.Build.MANUFACTURER + " · " + android.os.Build.MODEL).uppercase(java.util.Locale.ROOT), style = type.readoutLabel)
            Spacer(Modifier.height(18.dp))
            lines.take(shown.coerceAtMost(lines.size)).forEach { line ->
                Row {
                    BasicText("> ", style = type.mono.copy(color = Palette.Amber))
                    BasicText(
                        line.label.padEnd(18, '.') + " ",
                        style = type.mono.copy(color = Palette.Dim),
                    )
                    BasicText(line.value, style = type.mono.copy(color = if (line.ok) Palette.Phosphor else Palette.Alert))
                }
            }
            if (shown > lines.size) {
                Spacer(Modifier.height(10.dp))
                BasicText(tr(R.string.ready) + if (cursor) "_" else " ", style = type.mono.copy(color = Palette.Phosphor))
            }
        }
    }
}
