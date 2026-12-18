package dev.console.launcher.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import dev.console.launcher.i18n.I18n
import dev.console.launcher.i18n.Script

/**
 * One digit rule for home: the readings Console writes itself (clock, date, next alarm,
 * battery, storage, weather) follow the interface language, so an Arabic home shows
 * Arabic-Indic digits throughout. The prayer widget keeps its own language and digits
 * ([Script.prayerArabic]), and text the user typed is never touched.
 */
internal fun uiDigits(s: String): String = Script.digits(s, I18n.isArabic)

/** [BasicText] for a home reading, with [uiDigits] applied. */
@Composable
internal fun HudText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(uiDigits(text), modifier, style, overflow = overflow, softWrap = softWrap, maxLines = maxLines)

/** The same for styled text; the digit swap keeps every character's place, so spans stay put. */
@Composable
internal fun HudText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    AnnotatedString(uiDigits(text.text), text.spanStyles, text.paragraphStyles),
    modifier, style, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
)

/** What [FitText] settled on: which wording, at what size, on how many lines. */
internal data class Fit(val text: String, val scale: Float, val lines: Int)

/**
 * Picks the first way of showing [options] that fits the width it is given without a cut:
 * each wording on one line at full size, then slightly smaller (down to [minScale]), then
 * wrapped at spaces on up to [maxLines] lines (never mid-word when the words fit), then, as the
 * last resort, the shortest wording wrapped as it must. Pure, so it is unit-tested.
 * [measure] gives (width of the whole text on one line, width of its longest word) at a scale.
 */
internal fun pickFit(
    options: List<String>,
    maxWidth: Float,
    maxLines: Int,
    minScale: Float,
    measure: (String, Float) -> Pair<Float, Float>,
    linesAt: (String, Float) -> Int,
    /** Wrap the first wording before falling back to a shorter one (a tip says more). */
    wrapFirst: Boolean = false,
    /** Allow the last-resort sizes below [minScale]; off while a tip is tried before its short prompt. */
    rescueSizes: Boolean = true,
): Fit {
    val scales = buildList {
        add(1f)
        var s = 0.92f
        while (s >= minScale - 0.001f) { add(s); s -= 0.08f }
    }
    if (wrapFirst && options.size > 1) {
        val first = pickFit(options.take(1), maxWidth, maxLines, minScale, measure, linesAt, rescueSizes = false)
        if (first.lines != Int.MAX_VALUE) return first
        return pickFit(options.drop(1), maxWidth, maxLines, minScale, measure, linesAt)
    }
    // One line, each wording, from full size down.
    for (o in options) for (s in scales) if (measure(o, s).first <= maxWidth) return Fit(o, s, 1)
    // Wrapped at spaces: every word must fit on its own line.
    if (maxLines > 1) for (o in options) for (s in scales) {
        val (_, word) = measure(o, s)
        if (word <= maxWidth && linesAt(o, s) <= maxLines) return Fit(o, s, linesAt(o, s))
    }
    // Last resort, before a word would break in the middle (big system text on a narrow phone):
    // smaller still, down to 0.6, first on one line, then wrapped at spaces. Text that fitted
    // above never gets here, so normal phones look the same.
    val rescue = if (!rescueSizes) emptyList() else buildList {
        var s = minScale - 0.06f
        while (s >= 0.6f - 0.001f) { add(s); s -= 0.06f }
    }
    for (o in options) for (s in rescue) if (measure(o, s).first <= maxWidth) return Fit(o, s, 1)
    if (maxLines > 1) for (o in options) for (s in rescue) {
        val (_, word) = measure(o, s)
        if (word <= maxWidth && linesAt(o, s) <= maxLines) return Fit(o, s, linesAt(o, s))
    }
    val last = options.last()
    return Fit(last, rescue.lastOrNull() ?: scales.last(), Int.MAX_VALUE)
}

/**
 * Text that is never cut: given wordings from longest to shortest, it shows the first that
 * fits on one line, shrinking a little if it must, then wraps at spaces (see [pickFit]).
 * Measured once per width, wording and size, not on every frame.
 */
@Composable
internal fun FitText(
    options: List<String>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
    minScale: Float = 0.84f,
    digits: Boolean = true,
    wrapFirst: Boolean = false,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val shown = if (digits) options.map(::uiDigits) else options
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val maxW = constraints.maxWidth
        // The lines the height allows, when the height is bounded.
        val lineH = with(androidx.compose.ui.platform.LocalDensity.current) {
            (if (style.lineHeight.isSp) style.lineHeight else style.fontSize * 1.25f).toPx()
        }
        val byHeight = if (constraints.hasBoundedHeight && lineH > 0f) (constraints.maxHeight / lineH).toInt().coerceAtLeast(1) else maxLines
        val allowed = minOf(maxLines, byHeight)
        val fit = androidx.compose.runtime.remember(shown, style, maxW, allowed, minScale, wrapFirst) {
            if (maxW == androidx.compose.ui.unit.Constraints.Infinity) Fit(shown.first(), 1f, 1)
            else {
                fun at(s: Float) = style.copy(fontSize = style.fontSize * s, lineHeight = if (style.lineHeight.isSp) style.lineHeight * s else style.lineHeight)
                pickFit(
                    shown, maxW.toFloat(), allowed, minScale,
                    measure = { t, s ->
                        val st = at(s)
                        val whole = measurer.measure(t, st, softWrap = false, maxLines = 1).size.width.toFloat()
                        val word = t.split(' ').filter { it.isNotEmpty() }.maxOfOrNull { measurer.measure(it, st, softWrap = false, maxLines = 1).size.width.toFloat() } ?: 0f
                        whole to word
                    },
                    linesAt = { t, s -> measurer.measure(t, at(s), constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW)).lineCount },
                    wrapFirst = wrapFirst,
                )
            }
        }
        val st = if (fit.scale == 1f) style else style.copy(
            fontSize = style.fontSize * fit.scale,
            lineHeight = if (style.lineHeight.isSp) style.lineHeight * fit.scale else style.lineHeight,
        )
        // Always laid out at the full width (softWrap on): a forced single line is measured
        // a little short for Arabic digits, which then lost their last character.
        BasicText(fit.text, style = st, maxLines = fit.lines)
    }
}
