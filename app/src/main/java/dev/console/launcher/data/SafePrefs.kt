package dev.console.launcher.data

import android.content.SharedPreferences

/*
 * Settings readers that fall back to the default when a value has the wrong type or isn't a
 * real number. The plain getters throw ClassCastException on a wrong type, and the prayer
 * settings are read while the app starts, so one bad value would crash Console at every start
 * with only Clear data (which also wipes the layout) as a way out.
 */

internal fun SharedPreferences.safeBoolean(key: String, def: Boolean): Boolean =
    runCatching { getBoolean(key, def) }.getOrDefault(def)

internal fun SharedPreferences.safeInt(key: String, def: Int): Int =
    runCatching { getInt(key, def) }.getOrDefault(def)

internal fun SharedPreferences.safeLong(key: String, def: Long): Long =
    runCatching { getLong(key, def) }.getOrDefault(def)

internal fun SharedPreferences.safeFloat(key: String, def: Float): Float =
    runCatching { getFloat(key, def) }.getOrDefault(def).takeIf { it.isFinite() } ?: def

internal fun SharedPreferences.safeString(key: String, def: String?): String? =
    runCatching { getString(key, def) }.getOrDefault(def)
