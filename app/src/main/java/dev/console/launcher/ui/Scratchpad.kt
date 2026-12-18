package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import dev.console.launcher.data.NoteMath
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import kotlinx.coroutines.delay
import dev.console.launcher.i18n.tr

/**
 * In-place text capture. Autosaves (debounced in the store); CLR keeps an UNDO for 6s.
 * [revision] changes only when the text is replaced from outside (clear/undo/import).
 */
@Composable
fun Scratchpad(
    text: String,
    revision: Int,
    onChange: (String) -> Unit,
    onReplace: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Show results after maths lines (see [dev.console.launcher.data.NoteMath]). */
    math: Boolean = true,
    maxHeight: Dp = 126.dp,
    autoFocus: Boolean = false,
    /** Shown at the right of the header, e.g. [CLOSE] when opened over home. */
    trailing: @Composable () -> Unit = {},
) {
    val type = LocalType.current
    var value by remember(revision) { mutableStateOf(text) }
    var undo by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { focus.requestFocus() }
    }

    LaunchedEffect(undo) {
        if (undo != null) {
            delay(6_000)
            undo = null
        }
    }

    Column(modifier.fillMaxWidth().panel().padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.scratch), style = type.header)
            Spacer(Modifier.width(8.dp))
            BasicText(
                if (value.isEmpty()) tr(R.string.nothing_written_yet) else tr(R.string.s_0_ch_saved, value.length),
                style = type.readoutLabel,
            )
            Spacer(Modifier.weight(1f))
            val pending = undo
            if (pending != null) {
                BracketButton(tr(R.string.undo), onClick = {
                    undo = null
                    onReplace(pending)
                }, color = Palette.Amber)
            }
            BracketButton(tr(R.string.clr), onClick = {
                if (value.isNotEmpty()) {
                    undo = value
                    onReplace("")
                }
            })
            trailing()
        }
        Box(Modifier.padding(end = 10.dp)) {
            BasicTextField(
                value = value,
                onValueChange = {
                    value = it
                    onChange(it)
                },
                textStyle = type.mono,
                visualTransformation = if (math) remember(Palette.look, Palette.accent, Palette.nightDim) { MathGhosts(if (Palette.ink) Palette.Dim else Palette.Phosphor) } else VisualTransformation.None,
                cursorBrush = SolidColor(Palette.Amber),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp, max = maxHeight).focusRequester(focus),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            BasicText(tr(R.string.log_a_thought), style = type.mono.copy(color = Palette.Faint))
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/**
 * The scratchpad folded to one line on home: the last line you wrote (with its result when
 * maths is on), or the prompt when empty. Tap to open it over home.
 */
@Composable
fun ScratchLine(text: String, math: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val summary = remember(text, math) { scratchSummary(text, math) }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .panel()
            .clickable(onClickLabel = tr(R.string.open_the_scratchpad)) { onOpen() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(tr(R.string.scratch), style = type.header)
        Spacer(Modifier.width(10.dp))
        if (summary == null) {
            BasicText(
                tr(R.string.log_a_thought), style = type.mono.copy(color = Palette.Faint), maxLines = 1, softWrap = false,
                modifier = Modifier.weight(1f),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                    minFontSize = type.micro.fontSize, maxFontSize = type.mono.fontSize, stepSize = 0.5.sp,
                ),
            )
        } else {
            BasicText(summary.first, style = type.mono, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            summary.second?.let {
                Spacer(Modifier.width(6.dp))
                BasicText(it, style = type.mono.copy(color = Palette.Phosphor), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
        }
        val lines = remember(text) { text.lines().count { it.isNotBlank() } }
        if (lines > 1) {
            Spacer(Modifier.width(8.dp))
            BasicText(tr(R.string.s_0_lines, lines), style = type.readoutLabel)
        }
    }
}

/** (last non-blank line, its result) — or null for an empty pad. */
internal fun scratchSummary(text: String, math: Boolean): Pair<String, String?>? {
    val all = text.split('\n')
    val i = all.indexOfLast { it.isNotBlank() }
    if (i < 0) return null
    val result = if (math) NoteMath.evaluate(text).getOrNull(i)?.takeIf { it.shown }?.ghost?.trim() else null
    return all[i].trim() to result
}

/** The scratchpad opened over home: the full editor, keyboard up; Back or outside folds it. */
@Composable
fun ScratchSheet(
    visible: Boolean,
    text: String,
    revision: Int,
    math: Boolean,
    onChange: (String) -> Unit,
    onReplace: (String) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { -it / 14 },
        exit = fadeOut(MotionSpec.exit()) + slideOutVertically(MotionSpec.exit()) { -it / 18 },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Palette.Canvas.copy(alpha = 0.86f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Scratchpad(
                text = text,
                revision = revision,
                onChange = onChange,
                onReplace = onReplace,
                math = math,
                maxHeight = 420.dp,
                autoFocus = true,
                modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            )
            // Same close key as [SYS] and the weather sheet: bottom right, above the keyboard.
            CloseKey(
                onClick = onClose,
                modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight),
            )
        }
    }
}

/**
 * Draws each maths line's result after it ("245*18 = 4410"), Apple-Notes style. The results
 * are display-only: they're never part of the saved text, and the cursor skips over them.
 */
private class MathGhosts(private val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val original = text.text
        val inserts = NoteMath.inserts(original, NoteMath.evaluate(original))
        if (inserts.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val shown = buildAnnotatedString {
            var from = 0
            for ((at, ghost) in inserts) {
                append(text.subSequence(from, at))
                withStyle(SpanStyle(color = color)) { append(ghost) }
                from = at
            }
            append(text.subSequence(from, original.length))
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = NoteMath.toTransformed(offset, inserts)
            override fun transformedToOriginal(offset: Int) = NoteMath.toOriginal(offset, inserts, original.length)
        }
        return TransformedText(shown, mapping)
    }

    override fun equals(other: Any?) = other is MathGhosts && other.color == color
    override fun hashCode() = color.hashCode()
}
