package dev.console.launcher.ui

import dev.console.launcher.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.console.launcher.data.TAB_NAME_MAX
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.i18n.tr

/** Name a new tab or rename one. */
@Composable
fun TabNameDialog(edit: TabEdit, onDone: (String) -> Unit, onCancel: () -> Unit) {
    PromptDialog(
        key = edit,
        title = if (edit.tabId == null) tr(R.string.new_tab) else tr(R.string.rename_tab),
        initial = edit.initial,
        placeholder = tr(R.string.e_g_work),
        maxLength = TAB_NAME_MAX,
        uppercase = true,
        confirm = if (edit.tabId == null) tr(R.string.add) else tr(R.string.save),
        onDone = onDone,
        onCancel = onCancel,
    )
}

/** A shorter name for an app on the dock. Leave it empty to go back to the app's own name. */
@Composable
fun LabelDialog(app: dev.console.launcher.data.AppEntry, current: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    PromptDialog(
        key = app.key,
        title = tr(R.string.rename_label),
        initial = current,
        placeholder = app.label.uppercase(),
        maxLength = dev.console.launcher.data.LABEL_MAX,
        uppercase = true,
        confirm = tr(R.string.save),
        onDone = onDone,
        onCancel = onCancel,
        hint = tr(R.string.shown_on_the_dock_only_clear_it_to_use_the_a),
        allowBlank = true,
    )
}

/** One-line console prompt above the keyboard; tap outside or Back to cancel. */
@Composable
fun PromptDialog(
    key: Any,
    title: String,
    initial: String,
    placeholder: String,
    maxLength: Int,
    uppercase: Boolean,
    confirm: String,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
    numeric: Boolean = false,
    hint: String? = null,
    allowBlank: Boolean = false,
) {
    val type = LocalType.current
    val haptics = rememberHaptics()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var value by remember(key) { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val canSave = allowBlank || value.text.isNotBlank()

    BackHandler { onCancel() }
    LaunchedEffect(key) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }

    val save = {
        if (canSave) {
            haptics.confirm()
            onDone(value.text)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Canvas.copy(alpha = 0.8f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCancel() }
            .imePadding()
            .padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .panel(border = Palette.Amber)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
        ) {
            BasicText(title, style = type.header.copy(color = Palette.Amber))
            if (hint != null) {
                Spacer(Modifier.height(4.dp))
                BasicText(hint, style = type.readoutLabel.copy(color = Palette.Dim), modifier = Modifier.padding(end = 10.dp))
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
                BasicText(">", style = type.mono.copy(color = Palette.Amber))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = value,
                    onValueChange = {
                        if (it.text.length <= maxLength) value = if (uppercase) it.copy(text = it.text.uppercase()) else it
                    },
                    singleLine = true,
                    textStyle = type.mono.copy(fontSize = type.listLabel.fontSize),
                    cursorBrush = SolidColor(Palette.Amber),
                    keyboardOptions = KeyboardOptions(
                        capitalization = if (uppercase) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        // Decimal pad: digits plus . , - and space on Samsung Keyboard / Gboard.
                        keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        Box {
                            if (value.text.isEmpty()) {
                                BasicText(placeholder, style = type.mono.copy(fontSize = type.listLabel.fontSize, color = Palette.Faint))
                            }
                            inner()
                        }
                    },
                )
                BasicText("${value.text.length}/$maxLength", style = type.readoutLabel)
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Spacer(Modifier.weight(1f))
                BracketButton(tr(R.string.cancel), onClick = onCancel)
                BracketButton(confirm, onClick = save, color = if (canSave) Palette.Amber else Palette.Faint)
            }
        }
    }
}
