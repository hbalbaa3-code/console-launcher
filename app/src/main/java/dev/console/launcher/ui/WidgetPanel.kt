package dev.console.launcher.ui

import dev.console.launcher.R

import android.appwidget.AppWidgetHostView
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absolutePadding
import dev.console.launcher.ui.theme.Space
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.console.launcher.ConsoleApp
import dev.console.launcher.data.Search
import dev.console.launcher.data.WidgetChoice
import dev.console.launcher.data.WidgetSlot
import dev.console.launcher.ui.theme.LocalType
import dev.console.launcher.ui.theme.Palette
import dev.console.launcher.ui.theme.Shapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.console.launcher.i18n.tr

@Composable
fun rememberWidgetSlot(): WidgetSlot {
    val ctx = LocalContext.current
    return remember { (ctx.applicationContext as ConsoleApp).widget }
}

/** The hosted widget, framed as a console panel. Renders nothing when no widget is set. */
@Composable
fun WidgetPanel(vm: LauncherViewModel, modifier: Modifier = Modifier) {
    val slot = rememberWidgetSlot()
    val state by slot.state.collectAsStateWithLifecycle()
    val id = state.id ?: return
    val type = LocalType.current
    val density = LocalDensity.current.density
    val info = remember(id) { slot.info(id) }
    var menu by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth().panel().padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.widget), style = type.header)
            Spacer(Modifier.width(8.dp))
            BasicText(
                if (info == null) tr(R.string.offline) else tr(R.string.s_0_dp, state.heightDp),
                style = type.readoutLabel.copy(color = if (info == null) Palette.Alert else Palette.Faint),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box {
                BracketButton(tr(R.string.adjust), onClick = { menu = true })
                ConsoleMenu(expanded = menu, onDismiss = { menu = false }) {
                    WidgetMenuItem(tr(R.string.taller)) { menu = false; slot.resize(+20) }
                    WidgetMenuItem(tr(R.string.shorter)) { menu = false; slot.resize(-20) }
                    WidgetMenuItem(tr(R.string.replace)) { menu = false; vm.openWidgetPicker() }
                    WidgetMenuItem(tr(R.string.remove), alert = true) { menu = false; slot.remove() }
                }
            }
        }
        if (info == null) {
            BasicText(
                tr(R.string.this_widget_s_app_was_removed_or_updated_adj),
                style = type.monoSmall.copy(color = Palette.Alert),
                modifier = Modifier.padding(vertical = 6.dp),
            )
        } else {
            key(id) {
                val holder = remember { arrayOfNulls<AppWidgetHostView>(1) }
                val greyApplied = remember { arrayOfNulls<Boolean>(1) }
                AndroidView(
                    factory = { ctx ->
                        slot.host.createView(ctx, id, info).apply {
                            setPadding(0, 0, 0, 0)
                            holder[0] = this
                        }
                    },
                    // INK looks: the widget is drawn through a greyscale layer, like the icons.
                    update = { view ->
                        val grey = Palette.ink
                        if (greyApplied[0] != grey) {
                            greyApplied[0] = grey
                            if (grey) {
                                view.setLayerType(
                                    android.view.View.LAYER_TYPE_HARDWARE,
                                    android.graphics.Paint().apply {
                                        colorFilter = android.graphics.ColorMatrixColorFilter(
                                            android.graphics.ColorMatrix().apply { setSaturation(0f) },
                                        )
                                    },
                                )
                            } else {
                                view.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
                            }
                        }
                    },
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .fillMaxWidth()
                        .height(state.heightDp.dp)
                        .onSizeChanged { size ->
                            holder[0]?.let { applySize(it, size.width / density, size.height / density) }
                        },
                )
            }
        }
    }
}

private fun applySize(view: AppWidgetHostView, widthDp: Float, heightDp: Float) {
    if (widthDp <= 0f || heightDp <= 0f) return
    if (Build.VERSION.SDK_INT >= 31) {
        view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
    } else {
        @Suppress("DEPRECATION")
        view.updateAppWidgetSize(Bundle(), widthDp.toInt(), heightDp.toInt(), widthDp.toInt(), heightDp.toInt())
    }
}

@Composable
private fun WidgetMenuItem(label: String, alert: Boolean = false, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    MenuItem(label, if (alert) Palette.Alert else Palette.Text) {
        haptics.tap()
        onClick()
    }
}

// ---- Picker ----------------------------------------------------------------------------

@Composable
fun WidgetPicker(vm: LauncherViewModel) {
    AnimatedVisibility(
        visible = vm.widgetPickerOpen,
        enter = fadeIn(MotionSpec.fast()) + slideInVertically(MotionSpec.enter()) { it / 14 },
        exit = fadeOut(MotionSpec.exit()),
    ) {
        BackHandler { vm.closeWidgetPicker() }
        WidgetPickerContent(vm)
    }
}

@Composable
private fun WidgetPickerContent(vm: LauncherViewModel) {
    val type = LocalType.current
    val slot = rememberWidgetSlot()
    val actions = LocalActions.current
    val haptics = rememberHaptics()
    var filter by remember { mutableStateOf("") }
    val all by produceState<List<WidgetChoice>?>(null) {
        value = withContext(Dispatchers.IO) { slot.choices() }
    }
    val shown = remember(all, filter) {
        val q = Search.normalize(filter)
        all.orEmpty().filter { q.isEmpty() || it.searchKey.contains(q) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .pane(tr(R.string.add_a_widget))
            .background(Palette.Canvas)
            .systemBarsPadding()
            .imePadding(),
    ) {
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 48.dp + Space.s * 2)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(tr(R.string.sys_widget), style = type.header.copy(color = Palette.Amber))
            Spacer(Modifier.weight(1f))
            BracketButton(tr(R.string.close), onClick = vm::closeWidgetPicker)
        }
        Row(
            Modifier
                .padding(vertical = 10.dp)
                .fillMaxWidth()
                .height(50.dp)
                .panel(border = Palette.LineStrong)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(">", style = type.mono.copy(color = Palette.Amber))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = filter,
                onValueChange = { filter = it },
                singleLine = true,
                textStyle = type.mono,
                cursorBrush = SolidColor(Palette.Amber),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (filter.isEmpty()) BasicText(tr(R.string.filter_widgets_e_g_prayer), style = type.mono.copy(color = Palette.Faint))
                        inner()
                    }
                },
            )
        }
        BasicText(
            when {
                all == null -> tr(R.string.scanning_providers)
                else -> dev.console.launcher.i18n.Words.widgets(shown.size)
            },
            style = type.readoutLabel,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.info.provider.flattenToString() + it.info.profile.hashCode() }) { choice ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            haptics.confirm()
                            actions.addWidget(choice.info)
                        }
                        .padding(vertical = 4.dp)
                        .background(Palette.Card, Shapes.Tile)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicText(choice.appLabel, style = type.listLabel)
                    BasicText(
                        tr(R.string.s_0_1_2_dp, choice.widgetLabel.ifEmpty { tr(R.string.widget) }.uppercase(), choice.minWidthDp, choice.minHeightDp),
                        style = type.readoutLabel.copy(color = Palette.Dim),
                    )
                }
            }
        }
    }
    // The same close key as the other sheets, bottom right for the right thumb, in a band of
    // its own under the list.
    CloseKey(
        onClick = vm::closeWidgetPicker,
        modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.BottomRight).absolutePadding(right = Space.l, bottom = Space.s),
    )
    }
}
