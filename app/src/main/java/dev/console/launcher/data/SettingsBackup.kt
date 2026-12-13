package dev.console.launcher.data

import android.content.Context
import android.content.SharedPreferences
import dev.console.launcher.athan.Athan
import java.io.File
import java.util.Base64
import org.json.JSONObject

/**
 * The parts of an export file beyond the home layout: prayer settings (method, offsets,
 * alerts, place), the weather's place, and the user's own athan recordings. Android backup is
 * off for Console, so without these a new phone or a reset would lose them.
 */
object SettingsBackup {
    const val KEY = "settings"
    /** Recordings bigger than this stay out of the file (it would get unwieldy). */
    const val MAX_AUDIO_BYTES = 15L * 1024 * 1024

    private const val PRAYER = "prayer"
    private const val WEATHER_PLACE = "weather_place"

    fun export(ctx: Context): JSONObject = JSONObject().apply {
        put(PRAYER, PrefsJson.dump(ctx.getSharedPreferences(PRAYER, Context.MODE_PRIVATE)))
        put(WEATHER_PLACE, PrefsJson.dump(ctx.getSharedPreferences(WEATHER_PLACE, Context.MODE_PRIVATE)))
        val athan = JSONObject()
        for (fajr in listOf(true, false)) {
            val f = Athan.file(ctx, fajr)
            if (f.length() in 1..MAX_AUDIO_BYTES) athan.put(if (fajr) "fajr" else "regular", Base64.getEncoder().encodeToString(f.readBytes()))
        }
        put("athan", athan)
    }

    /** Writes the saved settings back. The stores re-read them afterwards. */
    fun restore(ctx: Context, o: JSONObject) {
        o.optJSONObject(PRAYER)?.let { PrefsJson.load(ctx.getSharedPreferences(PRAYER, Context.MODE_PRIVATE), it) }
        o.optJSONObject(WEATHER_PLACE)?.let { PrefsJson.load(ctx.getSharedPreferences(WEATHER_PLACE, Context.MODE_PRIVATE), it) }
        o.optJSONObject("athan")?.let { a ->
            for (fajr in listOf(true, false)) {
                val data = a.optString(if (fajr) "fajr" else "regular").takeIf { it.isNotEmpty() } ?: continue
                val bytes = runCatching { Base64.getDecoder().decode(data) }.getOrNull() ?: continue
                val dest = Athan.file(ctx, fajr)
                dest.parentFile?.mkdirs()
                val tmp = File(dest.parentFile, dest.name + ".part")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(dest)) { tmp.copyTo(dest, overwrite = true); tmp.delete() }
            }
        }
    }
}

/** A SharedPreferences file as JSON with each value's type, so it reads back exactly. Pure. */
object PrefsJson {
    fun dump(prefs: SharedPreferences): JSONObject = encode(prefs.all)

    fun encode(all: Map<String, *>): JSONObject = JSONObject().apply {
        for ((k, v) in all) {
            val (t, value) = when (v) {
                is Boolean -> "b" to v
                is Int -> "i" to v
                is Long -> "l" to v
                is Float -> "f" to v.toDouble()
                is String -> "s" to v
                else -> continue // string sets: none in these files
            }
            put(k, JSONObject().put("t", t).put("v", value))
        }
    }

    /** Typed values back from [encode]; unknown entries are skipped. */
    fun decode(o: JSONObject): Map<String, Any> = buildMap {
        for (k in o.keys()) {
            val e = o.optJSONObject(k) ?: continue
            val v: Any = when (e.optString("t")) {
                "b" -> e.optBoolean("v")
                "i" -> e.optInt("v")
                "l" -> e.optLong("v")
                "f" -> e.optDouble("v").toFloat()
                "s" -> e.optString("v")
                else -> continue
            }
            put(k, v)
        }
    }

    fun load(prefs: SharedPreferences, o: JSONObject) {
        val e = prefs.edit().clear()
        for ((k, v) in decode(o)) {
            when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
            }
        }
        e.commit()
    }
}
