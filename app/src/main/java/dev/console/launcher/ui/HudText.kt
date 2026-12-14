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
