package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import android.app.ActivityOptions
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.AppEntry
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Look
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import androidx.compose.ui.geometry.Rect as ComposeRect

val LocalIcons = staticCompositionLocalOf<IconSource> { error("IconSource missing") }

// ---- Icon treatment ------------------------------------------------------------------

private fun luminanceTo(color: Color, gain: Float): ColorMatrix {
    val r = color.red * gain
    val g = color.green * gain
    val b = color.blue * gain
    return ColorMatrix(
        floatArrayOf(
            0.2126f * r, 0.7152f * r, 0.0722f * r, 0f, 0f,
            0.2126f * g, 0.7152f * g, 0.0722f * g, 0f, 0f,
            0.2126f * b, 0.7152f * b, 0.0722f * b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
    )
}

/**
 * Greyscale for the INK looks: luminance only, mapped into [range] (see Palette.inkIconRange),
 * so icons read on the cream page as well as on black.
 */
private fun inkGrey(range: ClosedFloatingPointRange<Float>): ColorMatrix {
    val span = range.endInclusive - range.start
    val off = range.start * 255f
    val r = 0.2126f * span
    val g = 0.7152f * span
    val b = 0.0722f * span
    return ColorMatrix(
        floatArrayOf(
            r, g, b, 0f, off,
            r, g, b, 0f, off,
            r, g, b, 0f, off,
            0f, 0f, 0f, 1f, 0f,
        )
    )
}

/**
 * How app icons are drawn. On the TELEMETRY look: "mono" (default, grayscale with a hint of
 * the accent), "color" (the app's own artwork) or "hidden" (labels only). On the INK looks:
 * "grey" (the app's artwork in greyscale), "glyph" (ink glyphs) or "hidden".
 */
object IconLook {
    var mode by mutableStateOf("mono")
    val shown: Boolean get() = mode != "hidden"

    /** The drawing mode for a layout: the INK looks have their own icon setting. */
    fun modeOf(s: dev.console.launcher.data.LayoutState): String =
        if (dev.console.launcher.ui.theme.Look.of(s.look).ink) {
            when (s.inkIconMode) { "mono" -> "glyph"; "hidden" -> "hidden"; else -> "grey" }
        } else {
            s.iconMode
        }

    fun apply(s: dev.console.launcher.data.LayoutState, cache: dev.console.launcher.data.IconCache) {
        val mode = modeOf(s)
        if (this.mode == mode) return
        // "color" and "grey" both draw the full artwork; greyscale is a filter at draw time.
        cache.colorMode = mode == "color" || mode == "grey"
        this.mode = mode
    }
}

/** Display preferences read deep in the tree (clock, haptics); set from the layout by the activities. */
object UiPrefs {
    var clock24h by mutableStateOf(true)
    @Volatile var haptics = true

    fun apply(s: dev.console.launcher.data.LayoutState) {
        if (clock24h != s.clock24h) clock24h = s.clock24h
        haptics = s.haptics
    }
}

/** Blend of a neutral light grey with ~10% of the accent, so idle glyphs sit in the palette. */
private fun idleTint(): Color {
    val base = Color(0xFFD2D5DC)
    val a = Palette.Amber
    val t = 0.10f
    return Color(base.red + (a.red - base.red) * t, base.green + (a.green - base.green) * t, base.blue + (a.blue - base.blue) * t)
}

/**
 * Luminance mapped into [floor]..1 and tinted: black parts of an icon come out as a dark grey
 * instead of vanishing into the OLED black, white stays white. Offsets are in 0..255.
 */
private fun liftedMono(color: Color, floor: Float): ColorMatrix {
    val m = luminanceTo(color, 1f - floor)
    val off = floor * 255f
    val v = m.values
    v[4] = off * color.red; v[9] = off * color.green; v[14] = off * color.blue
    return m
}

private val glyphIdle = HashMap<Color, ColorFilter>()
private fun GlyphIdle(): ColorFilter = glyphIdle.getOrPut(Palette.Amber) { ColorFilter.tint(idleTint()) }
private val glyphActive = HashMap<Color, ColorFilter>()
private fun GlyphActive(): ColorFilter = glyphActive.getOrPut(Palette.Amber) { ColorFilter.tint(Palette.Amber) }
private val fullIdle = HashMap<Color, ColorFilter>()
private fun FullIdle(): ColorFilter = fullIdle.getOrPut(Palette.Amber) { ColorFilter.colorMatrix(liftedMono(idleTint(), 0.35f)) }
private val greyFilters = HashMap<Pair<Look, Boolean>, ColorFilter>()
private fun Grey(active: Boolean): ColorFilter =
    greyFilters.getOrPut(Palette.look to active) { ColorFilter.colorMatrix(inkGrey(Palette.inkIconRange(active))) }
private val inkGlyph = HashMap<Color, ColorFilter>()
private fun InkGlyph(c: Color): ColorFilter = inkGlyph.getOrPut(c) { ColorFilter.tint(c) }
private val fullActive = HashMap<Color, ColorFilter>()
private fun FullActive(): ColorFilter = fullActive.getOrPut(Palette.Amber) { ColorFilter.colorMatrix(liftedMono(Palette.Amber, 0.3f)) }

/**
 * Monochrome app glyph. Uses the app's own monochrome layer when it has one, otherwise
 * a desaturated render; both turn amber when [active].
 */
@Composable
fun AppIcon(app: AppEntry, size: Dp, active: Boolean, modifier: Modifier = Modifier) {
    val mode = IconLook.mode
    if (mode == "hidden") return
    val source = LocalIcons.current
    // State is re-created whenever the app (or the icon mode) changes, so a reused slot
    // (e.g. the same dock position in another tab) never keeps the previous app's icon.
    // A new icon mode (switching to or from PAPER and INK) keeps drawing the old artwork
    // until the new one is ready, instead of flashing every tile to a letter box.
    val iconState = remember(app.key, app.versionCode) { mutableStateOf(source.peek(app)) }
    LaunchedEffect(app.key, app.versionCode, mode) {
        val ready = source.peek(app)
        iconState.value = ready ?: source.load(app) ?: iconState.value
    }
    val icon = iconState.value
    val current = icon
    // A paused app (app timer, Focus mode) is drawn faded, so it doesn't look broken when tapped.
    @Suppress("NAME_SHADOWING")
    val modifier = if (app.paused) modifier.graphicsLayer { alpha = 0.4f } else modifier
    if (current == null) {
        // Until the icon is drawn: its first letter in the same footprint, so nothing jumps.
        val type = LocalType.current
        Box(modifier.size(size).padding(size / 8).border(1.dp, Palette.Line, Shapes.Tile), contentAlignment = Alignment.Center) {
            BasicText(
                app.label.trim().take(1).uppercase(),
                style = type.chip.copy(color = if (active) Palette.Amber else Palette.Dim, fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() }),
            )
        }
    } else {
        val filter = when {
            mode == "color" -> null
            // INK looks: ink-tinted glyphs, everything else through the greyscale matrix.
            mode == "glyph" && current.isGlyph -> InkGlyph(if (active) Palette.Amber else Palette.Text)
            mode == "grey" || mode == "glyph" -> Grey(active)
            current.isGlyph && active -> GlyphActive()
            current.isGlyph -> GlyphIdle()
            active -> FullActive()
            else -> FullIdle()
        }
        Image(
            bitmap = current.image,
            contentDescription = null,
            modifier = modifier.size(size),
            colorFilter = filter,
            filterQuality = if (Palette.ink) FilterQuality.High else FilterQuality.Medium,
        )
    }
}

// ---- Bracket button: [CLR] -----------------------------------------------------------

@Composable
fun BracketButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Palette.Dim,
    style: TextStyle = LocalType.current.chip,
    /** Spoken by TalkBack instead of the bracketed text, e.g. "Fajr alert: athan. Change". */
    description: String? = null,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // Inside a settings row, TalkBack hears what the button changes: "Text size: larger".
    val row = LocalRowLabel.current
    val spoken = description ?: spokenSymbol(text).let { t -> if (!row.isNullOrEmpty()) "$row: $t" else if (t != text) t else null }
    // The text keeps its compact look; the touch area is at least 48 × 48 dp (Android's
    // minimum target), centred on it, with a little room either side so two buttons side by
    // side are never one long target.
    Box(
        modifier
            .padding(horizontal = 2.dp)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = "[$text]", style = style.copy(color = if (pressed) Palette.Amber else color))
    }
}

/** The settings row a control sits in, so its buttons can say what they change. */
val LocalRowLabel = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** Spoken names for the symbol buttons (−, +, ‹, ›, ▶, ■), written for each language. */
internal fun spokenSymbol(text: String): String = when (text) {
    "−", "-" -> dev.console.launcher.i18n.tr(R.string.smaller)
    "+" -> dev.console.launcher.i18n.tr(R.string.larger_2)
    "‹" -> dev.console.launcher.i18n.tr(R.string.previous)
    "›" -> dev.console.launcher.i18n.tr(R.string.next_2)
    "▶" -> dev.console.launcher.i18n.tr(R.string.play)
    "■" -> dev.console.launcher.i18n.tr(R.string.stop_2)
    else -> text
}

// ---- Panel ---------------------------------------------------------------------------

fun Modifier.panel(shape: Shape = Shapes.Panel, border: Color = Palette.Line, fill: Color = Palette.Card): Modifier =
    this
        .background(fill, shape)
        .border(1.dp, border, shape)

/**
 * Console's signature panel: the hairline frame with one chamfered corner (top end), like
 * the bezel of an instrument. Used for the big home panels; small cells keep [panel].
 */
fun Modifier.instrumentPanel(border: Color = Palette.Line, fill: Color = Palette.Card): Modifier =
    panel(Shapes.Chamfer, border, fill)

// ---- Tag: ▲ caution and alert --------------------------------------------------------

enum class TagKind { CAUTION, ALERT }

/**
 * A problem, said as a filled tag with ▲: caution (amber block) or alert (red block). The
 * shape, not the colour alone, sets it apart from the accent, so it still reads when the
 * accent is amber or red, and on an INK page it prints as a black block with paper text.
 */
@Composable
fun Tag(text: String, kind: TagKind = TagKind.CAUTION, modifier: Modifier = Modifier) {
    val type = LocalType.current
    BasicText(
        "▲ $text",
        style = type.chip.copy(color = Palette.OnTag),
        modifier = modifier
            .background(if (kind == TagKind.ALERT) Palette.Alert else Palette.Caution, Shapes.Tile)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

// ---- Launch animation helpers --------------------------------------------------------

/** Converts a composable's root-relative bounds into launcher source bounds + clip-reveal options. */
fun launchArgs(view: View, bounds: ComposeRect?): Pair<Rect?, Bundle?> {
    if (bounds == null || bounds.isEmpty) return null to null
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    val l = bounds.left.toInt()
    val t = bounds.top.toInt()
    val w = bounds.width.toInt()
    val h = bounds.height.toInt()
    val screen = Rect(loc[0] + l, loc[1] + t, loc[0] + l + w, loc[1] + t + h)
    val options = ActivityOptions.makeClipRevealAnimation(view, l, t, w, h).toBundle()
    return screen to options
}

/** Mutable holder for bounds that must not trigger recomposition when they change. */
class BoundsRef {
    var value: ComposeRect? = null
}


/**
 * Press-in: while [pressed] the element sinks to 97% in about 70 ms; on release it springs
 * back with the settle spring. Use with a lighter fill while pressed.
 */
@Composable
fun Modifier.pressIn(pressed: Boolean): Modifier {
    val s by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.97f else 1f,
        animationSpec = if (pressed) androidx.compose.animation.core.tween(70) else MotionSpec.settle(),
        label = "pressIn",
    )
    return this.then(Modifier.graphicsLayer { scaleX = s; scaleY = s })
}


/** A dashed hairline round a tile: an empty slot, or a free slot to move an app to. */
fun Modifier.dashedBorder(color: Color, radius: Dp = 3.dp): Modifier = this.then(
    Modifier.drawBehind {
        val stroke = 1.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = stroke,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
            ),
        )
    },
)


/**
 * One choice from a few, as one control: a framed row of 48 dp segments with the chosen one
 * filled (printed in reverse on an INK page). Replaces a run of loose bracket buttons.
 */
@Composable
fun Segmented(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Big text on a narrow phone: all the labels step down together (and the segments draw
    // in closer) before the last one would be cut. At normal sizes nothing changes.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val maxW = constraints.maxWidth
    val k = remember(options, maxW, type.chip, density) {
        if (maxW == androidx.compose.ui.unit.Constraints.Infinity) 1f
        else listOf(1f, 0.9f, 0.8f, 0.72f, 0.65f, 0.58f).firstOrNull { k ->
            with(density) {
                val pad = (if (k < 1f) 6.dp else 10.dp).roundToPx() * 2
                val minSeg = 44.dp.roundToPx()
                val labels = options.sumOf { (_, l) ->
                    val tw = measurer.measure(l, type.chip.copy(fontSize = type.chip.fontSize * k), maxLines = 1, softWrap = false).size.width
                    maxOf(minSeg, tw + pad)
                }
                labels + (options.size - 1) * 1.dp.roundToPx() + 12.dp.roundToPx() <= maxW
            }
        } ?: 0.58f
    }
    androidx.compose.foundation.layout.Row(
        Modifier
            .padding(end = 10.dp)
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .border(1.dp, Palette.LineStrong, dev.console.launcher.ui.theme.Shapes.Tile),
    ) {
        options.forEachIndexed { i, (key, label) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.LineStrong))
            val on = key == selected
            Box(
                Modifier
                    .sizeIn(minWidth = 44.dp, minHeight = 48.dp)
                    .background(
                        when {
                            on && Palette.ink -> Palette.Amber
                            on -> Palette.AmberWash
                            else -> Color.Transparent
                        },
                    )
                    .androidx_selectable(on) {
                        if (!on) {
                            haptics.tap()
                            onSelect(key)
                        }
                    }
                    .then(LocalRowLabel.current?.takeIf { it.isNotEmpty() }?.let { row -> Modifier.semantics { contentDescription = "$row: $label" } } ?: Modifier)
                    .padding(horizontal = if (k < 1f) 6.dp else 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    label,
                    style = type.chip.copy(
                        color = when {
                            on && Palette.ink -> Palette.OnTag
                            on -> Palette.Amber
                            else -> Palette.Dim
                        },
                        fontSize = type.chip.fontSize * k,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
    }
}

@Composable
private fun Modifier.androidx_selectable(selected: Boolean, onClick: () -> Unit): Modifier =
    this.then(
        Modifier.selectable(
            selected = selected,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.RadioButton,
            onClick = onClick,
        ),
    )


/**
 * A soft fade at the top or bottom edge of a scrolling sheet, so the list slips under the edge
 * instead of being cut through a panel.
 */
@Composable
fun EdgeFade(top: Boolean, modifier: Modifier = Modifier, height: Dp = 24.dp) {
    val canvas = Palette.Canvas
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    if (top) listOf(canvas, canvas.copy(alpha = 0f)) else listOf(canvas.copy(alpha = 0f), canvas),
                ),
            ),
    )
}

/**
 * The close key for a full sheet: a 48 dp key that floats over the list, bottom right. Raised
 * card and strong hairline on the console, an ink block on an INK page.
 */
@Composable
fun CloseKey(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val ink = Palette.ink
    Box(
        modifier
            .pressIn(pressed)
            .sizeIn(minWidth = 96.dp, minHeight = 48.dp)
            .background(if (ink) Palette.Amber else Palette.CardRaised, dev.console.launcher.ui.theme.Shapes.Tile)
            .border(1.dp, if (ink) Palette.Amber else Palette.LineStrong, dev.console.launcher.ui.theme.Shapes.Tile)
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = Space_l),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            "×  " + dev.console.launcher.i18n.tr(R.string.close),
            style = type.chip.copy(color = if (ink) Palette.OnTag else Palette.Text),
            maxLines = 1,
        )
    }
}

private val Space_l = dev.console.launcher.ui.theme.Space.l

/**
 * For a full-screen panel drawn over Home (search, setup, settings, widgets): its empty parts
 * take touches too. Without this a tap on a gap or a plain label (the drawer's status line,
 * setup's step bar) falls through to Home underneath and can open a dock app.
 */
/** Names a full-screen panel for TalkBack, which announces it when it opens. */
fun Modifier.pane(title: String): Modifier =
    this.then(Modifier.semantics { paneTitle = title })

fun Modifier.blockTouchesBelow(): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent() }
    },
)

/**
 * Lays [content] out left to right in both languages. For rows whose main key is placed for
 * the right thumb (setup's NEXT, the athan's STOP): in Arabic, "end" is the left edge, out of
 * reach of a right hand. Text inside still reads in its own direction.
 */
@Composable
fun RightThumb(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr,
        content = content,
    )
}

/**
 * One accent colour to pick: a [drawn] swatch centred in a touch area [touchWidth] wide and
 * 48dp tall, so the small square is still easy to hit. TalkBack hears "Accent amber",
 * selected or not.
 */
@Composable
fun AccentSwatch(
    a: dev.console.launcher.ui.theme.Accent,
    on: Boolean,
    drawn: Dp,
    touchWidth: Dp = 48.dp,
    onPick: () -> Unit,
) {
    Box(
        Modifier
            .size(touchWidth, 48.dp)
            .selectable(
                selected = on,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onPick,
            )
            .semantics { contentDescription = dev.console.launcher.i18n.tr(R.string.accent_0, dev.console.launcher.i18n.tr(a.label)) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(drawn)
                .background(a.color, Shapes.Tile)
                .border(if (on) 2.dp else 0.dp, if (on) Palette.Text else Palette.Canvas, Shapes.Tile),
        )
    }
}
