package dev.console.launcher.athan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.console.launcher.data.Prayer

/** Alarm firing, plus everything that should re-arm the next alert (boot, clock changes). */
class AthanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Athan.ACTION_FIRE -> {
                val p = Prayer.entries.getOrNull(intent.getIntExtra(Athan.EXTRA_PRAYER, -1))
                if (p != null) Athan.fire(context, p, intent.getLongExtra(Athan.EXTRA_AT, 0L))
                else Athan.schedule(context)
            }
            Athan.ACTION_STOP -> Athan.stop(context)
            else -> Athan.schedule(context)
        }
    }
}
