package dev.console.launcher.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Native view haptics. These follow One UI's "Touch interactions" vibration setting, and
 * use the crisper framework constants where the OS has them.
 */
@Stable
class Haptics(private val view: View) {
    /** Chips, letter rail, mode changes. */
    fun tick() = perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)

    /** Alphabet scrubbing in the drawer: the lightest detent. */
    fun scrub() = perform(HapticFeedbackConstants.CLOCK_TICK)

    /** Switching tabs or swiping the dock. */
    fun context() = perform(HapticFeedbackConstants.CONTEXT_CLICK)

    /** Arming a slot for move. */
    fun arm() = perform(HapticFeedbackConstants.LONG_PRESS)

    /** Ordinary taps. */
    fun tap() = perform(HapticFeedbackConstants.KEYBOARD_TAP)

    /** App launch, successful pin. */
    fun confirm() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)

    /** Context menus. */
    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    /** Dock full, launch failed. */
    fun reject() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)

    private fun perform(constant: Int) {
        if (!UiPrefs.haptics) return
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
