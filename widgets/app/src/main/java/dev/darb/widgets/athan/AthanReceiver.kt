package dev.darb.widgets.athan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.darb.widgets.core.DirectBoot
import dev.darb.widgets.core.Prayer
import dev.darb.widgets.widget.WeatherJob
import dev.darb.widgets.widget.Widgets

/**
 * The athan's alarm, plus everything that should re-arm it and refresh the widgets (restart,
 * clock or time-zone change, an update of the app). Direct-boot aware: after a night-time
 * restart it re-arms from LOCKED_BOOT_COMPLETED, before anyone unlocks the phone.
 */
class AthanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Athan.ACTION_FIRE -> {
                val p = Prayer.entries.getOrNull(intent.getIntExtra(Athan.EXTRA_PRAYER, -1))
                if (p != null) Athan.fire(context, p, intent.getLongExtra(Athan.EXTRA_AT, 0L))
                else Athan.schedule(context)
            }
            Athan.ACTION_STOP -> Athan.stop(context)
            else -> {
                Athan.schedule(context)
                if (DirectBoot.unlocked(context)) {
                    runCatching { Widgets.updateAll(context) }
                    runCatching { WeatherJob.schedule(context) }
                }
            }
        }
    }
}
