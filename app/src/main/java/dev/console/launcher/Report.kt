package dev.console.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.console.launcher.athan.Athan
import dev.console.launcher.athan.AthanLog
import dev.console.launcher.data.LayoutState
import dev.console.launcher.data.PrayerConfig
import dev.console.launcher.data.Weather
import dev.console.launcher.data.WeatherState
import java.time.LocalDateTime

/**
 * One plain-text bug report the user shares themselves ([SYS] → DIAGNOSTICS → SEND REPORT):
 * device, settings, permission states, last crash, athan log and the action [Trail].
 *
 * Deliberately left out: scratchpad text, contacts, typed searches, exact coordinates (the
 * place is reported to one decimal, ~10 km), app names.
 */
object Report {
    fun build(
        ctx: Context, layout: LayoutState, prayer: PrayerConfig, weather: WeatherState, isDefaultHome: Boolean,
        place: dev.console.launcher.data.WeatherPlace? = null,
    ): String {
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
        val dm = ctx.resources.displayMetrics
        val cfg = ctx.resources.configuration
        fun granted(p: String) = if (ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) "yes" else "no"
        val now = System.currentTimeMillis()
        return buildString {
            appendLine("CONSOLE REPORT · ${LocalDateTime.now().withNano(0)}")
            appendLine()
            appendLine("== Device")
            appendLine("Console $version (${ctx.packageName})")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.DISPLAY}")
            appendLine("Screen ${cfg.screenWidthDp}×${cfg.screenHeightDp} dp · density ${dm.density} · font scale ${cfg.fontScale} · locale ${cfg.locales[0]}")
            appendLine()
            appendLine("== Permissions and system")
            appendLine("Default home: ${if (isDefaultHome) "yes" else "no"}")
            appendLine("Location: ${granted(Manifest.permission.ACCESS_COARSE_LOCATION)} · Contacts: ${granted(Manifest.permission.READ_CONTACTS)} · Call: ${granted(Manifest.permission.CALL_PHONE)}")
            appendLine("Notifications: ${if (Athan.canNotify(ctx)) "yes" else "no"} · Exact alarms: ${if (Athan.canExact(ctx)) "yes" else "no"} · Battery: ${if (AthanLog.batteryRestricted(ctx)) "optimized (restricted)" else "unrestricted"}")
            appendLine()
            appendLine("== Settings")
            appendLine("Look ${layout.look} · accent ${layout.accent} · icons ${layout.iconMode}/${layout.inkIconMode} · text ×${layout.textScale} · motion ${layout.motion}")
            appendLine("Language ${dev.console.launcher.i18n.I18n.setting} · prayer widget ${dev.console.launcher.i18n.Script.setting(dev.console.launcher.i18n.Script.Item.PRAYER)} · 24h ${layout.clock24h}")
            appendLine("Tabs: " + layout.tabs.joinToString { "${it.rows} rows, ${it.slots.count { s -> s != null }} apps" } + " · active #" + (layout.tabs.indexOfFirst { it.id == layout.activeId } + 1))
            appendLine("Hidden sections: ${layout.hidden.sorted().ifEmpty { listOf("none") }.joinToString()}")
            appendLine("Frequent row ${layout.frequentRow} · auto-launch ${layout.autoLaunch} · scratch maths ${layout.scratchMath} · scratchpad ${if (layout.scratchpad.isBlank()) "empty" else "has text"}")
            appendLine("Prayer: shown ${prayer.enabled} · method ${prayer.method} · located ${prayer.located} · auto ${prayer.autoLocate} · near %.1f, %.1f".format(java.util.Locale.US, prayer.lat, prayer.lng))
            place?.let { p ->
                val checked = if (p.checkedAt > 0) "${(now - p.checkedAt) / 60_000} min ago" else "never"
                appendLine("Weather place: auto ${p.auto} · located ${p.located} · checked $checked · near %.1f, %.1f".format(java.util.Locale.US, p.lat, p.lng))
            }
            appendLine("Alerts: " + dev.console.launcher.data.Prayer.entries.joinToString { it.name.lowercase() + " " + prayer.alertFor(it) })
            appendLine()
            appendLine("== Weather")
            val w = weather.data
            appendLine(
                if (w == null) "No reading" + (weather.error?.let { " · last error $it" } ?: "")
                else "Reading ${Weather.ageMinutes(w, now)} min old · ${w.sky.code} ${Weather.fmt(w.temp)}° · ${w.hours.size} h, ${w.days.size} days" +
                    (weather.error?.let { " · last error $it" } ?: ""),
            )
            appendLine()
            appendLine("== Last crash")
            appendLine(CrashLog.read(ctx) ?: "none")
            appendLine()
            appendLine("== Athan log (oldest first)")
            AthanLog.read(ctx).forEach { appendLine(AthanLog.clock(it.at) + "  " + it.kind + "  " + (it.prayer?.name ?: "") + "  " + AthanLog.describe(it.detail, arabic = false)) }
            appendLine()
            appendLine("== Last actions (oldest first)")
            Trail.snapshot().forEach { appendLine(it) }
        }
    }
}
