package dev.console.launcher.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings

/** System screens reached by tapping HUD cells. Each tries the precise screen, then a fallback. */
object SystemShortcuts {
    fun battery(ctx: Context) = open(
        ctx,
        Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
        Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun internet(ctx: Context) = open(
        ctx,
        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
        Intent(Settings.ACTION_WIFI_SETTINGS),
        Intent(Settings.ACTION_WIRELESS_SETTINGS),
    )

    fun storage(ctx: Context) = open(
        ctx,
        Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        Intent(android.os.storage.StorageManager.ACTION_MANAGE_STORAGE),
        Intent(Settings.ACTION_SETTINGS),
    )

    fun alarms(ctx: Context) {
        // Samsung, Google, AOSP and Xiaomi, OnePlus, OPPO/realme, vivo, Honor.
        val clockApps = listOf(
            "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock",
            "com.oneplus.deskclock", "com.coloros.alarmclock", "com.android.BBKClock", "com.hihonor.deskclock",
        )
        val fallbacks = clockApps.mapNotNull { ctx.packageManager.getLaunchIntentForPackage(it) }
        open(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS), *fallbacks.toTypedArray())
    }

    /**
     * The phone maker's autostart list (Xiaomi, OPPO, vivo, Huawei, Honor), else Console's own
     * app page, where those phones keep the same switch.
     */
    fun autostart(ctx: Context, brand: dev.console.launcher.data.Oem.Brand): Boolean {
        val own = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))
        val screens = dev.console.launcher.data.Oem.autostartScreens(brand).map { (pkg, cls) ->
            Intent().setComponent(android.content.ComponentName(pkg, cls))
        }
        return open(ctx, *(screens + own).toTypedArray())
    }

    /** Opens the screen for a [dev.console.launcher.data.SysAction] id. */
    fun open(ctx: Context, id: String): Boolean = when (id) {
        "bluetooth" -> open(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        "wifi" -> open(
            ctx,
            Intent(Settings.Panel.ACTION_WIFI),
            Intent(Settings.ACTION_WIFI_SETTINGS),
        )
        "data" -> open(ctx, Intent(Settings.ACTION_DATA_USAGE_SETTINGS), Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "internet" -> internet(ctx)
        "hotspot" -> open(ctx, Intent("android.settings.TETHER_SETTINGS"), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "airplane" -> open(ctx, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "nfc" -> open(ctx, Intent(Settings.ACTION_NFC_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        "battery" -> battery(ctx)
        "display" -> open(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS))
        "sound" -> open(ctx, Intent(Settings.ACTION_SOUND_SETTINGS))
        "location" -> open(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        "apps" -> open(ctx, Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS), Intent(Settings.ACTION_APPLICATION_SETTINGS))
        "defaults" -> open(ctx, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), Intent(Settings.ACTION_HOME_SETTINGS))
        "date" -> open(ctx, Intent(Settings.ACTION_DATE_SETTINGS))
        "language" -> open(ctx, Intent(Settings.ACTION_LOCALE_SETTINGS))
        "keyboard" -> open(ctx, Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        "storage" -> open(ctx, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        "security" -> open(ctx, Intent(Settings.ACTION_SECURITY_SETTINGS))
        "accessibility" -> open(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        "developer" -> open(ctx, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        "vpn" -> open(ctx, Intent(Settings.ACTION_VPN_SETTINGS))
        "alarms" -> { alarms(ctx); true }
        "about" -> open(ctx, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        else -> open(ctx, Intent(Settings.ACTION_SETTINGS))
    }

    private fun open(ctx: Context, vararg intents: Intent): Boolean {
        for (i in intents) {
            if (ctx !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(i)
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
