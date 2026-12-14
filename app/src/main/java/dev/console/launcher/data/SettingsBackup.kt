package dev.console.launcher.data

import android.content.Context
import android.content.SharedPreferences
import dev.console.launcher.athan.Athan
import java.io.File
import java.io.OutputStream
import java.util.Base64
import org.json.JSONObject

/**
 * The parts of an export file beyond the home layout: prayer settings (method, offsets,
 * alerts, place), the weather's place, and the user's own athan recordings. Android backup is
 * off for Console, so without these a new phone or a reset would lose them.
 */
object SettingsBackup {
    const val KEY = "settings"
    /** Same limit as picking a recording in settings, so every recording you have is exported. */
    const val MAX_AUDIO_BYTES = Athan.MAX_FILE_BYTES
    /** An export holds at most two recordings (Base64 adds a third) plus a small layout. */
    const val MAX_IMPORT_BYTES = 2 * MAX_AUDIO_BYTES * 4 / 3 + 4L * 1024 * 1024

    private const val PRAYER = "prayer"
    private const val WEATHER_PLACE = "weather_place"

    /** The type each known setting is saved as; anything else in an import is skipped. */
    private val PRAYER_TYPES = mapOf(
        "enabled" to "b", "lat" to "f", "lng" to "f", "located" to "b", "use24h" to "b",
        "method" to "s", "asr" to "i", "highLat" to "s", "offsets" to "s", "hijri" to "b",
        "hijriAdjust" to "i", "alerts" to "s", "athanName" to "s", "fajrName" to "s",
        "respectSilent" to "b", "autoLocate" to "b", "place" to "s",
    )
    private val WEATHER_TYPES = mapOf(
        "auto" to "b", "lat" to "f", "lng" to "f", "located" to "b", "place" to "s", "checkedAt" to "l",
    )

    /** What [export] wrote: which recordings went in. */
    data class Exported(val athan: Int, val skipped: Int)

    /**
     * Writes the whole export file to [out]: [layout] (the layout's JSON object) with the
     * settings added under [KEY]. The recordings are streamed into the file as Base64, so even
     * two long ones never sit in memory as text.
     */
    fun export(ctx: Context, layout: JSONObject, out: OutputStream): Exported {
        val settings = JSONObject()
            .put(PRAYER, PrefsJson.dump(ctx.getSharedPreferences(PRAYER, Context.MODE_PRIVATE)))
            .put(WEATHER_PLACE, PrefsJson.dump(ctx.getSharedPreferences(WEATHER_PLACE, Context.MODE_PRIVATE)))
        val w = out.bufferedWriter()
        w.write(layout.toString(2).trimEnd().removeSuffix("}").trimEnd())
        w.write(",\n  " + JSONObject.quote(KEY) + ": ")
        w.write(settings.toString().removeSuffix("}"))
        w.write(",\"athan\":{")
        var count = 0
        var skipped = 0
        for (fajr in listOf(true, false)) {
            val f = Athan.file(ctx, fajr)
            val size = f.length()
            if (size <= 0) continue
            if (size > MAX_AUDIO_BYTES) { skipped++; continue }
            if (count > 0) w.write(",")
            w.write(if (fajr) "\"fajr\":\"" else "\"regular\":\"")
            w.flush()
            // Base64 output is plain ASCII, so it can go straight into the JSON string.
            val enc = Base64.getEncoder().wrap(object : java.io.FilterOutputStream(out) {
                override fun close() = flush() // keep [out] open for the rest of the file
            })
            f.inputStream().use { it.copyTo(enc) }
            enc.close()
            w.write("\"")
            count++
        }
        w.write("}}\n}\n")
        w.flush()
        return Exported(count, skipped)
    }

    /** Writes the saved settings back. The stores re-read them afterwards. */
    fun restore(ctx: Context, o: JSONObject) {
        o.optJSONObject(PRAYER)?.let { PrefsJson.load(ctx.getSharedPreferences(PRAYER, Context.MODE_PRIVATE), it, PRAYER_TYPES) }
        o.optJSONObject(WEATHER_PLACE)?.let { PrefsJson.load(ctx.getSharedPreferences(WEATHER_PLACE, Context.MODE_PRIVATE), it, WEATHER_TYPES) }
        o.optJSONObject("athan")?.let { a ->
            for (fajr in listOf(true, false)) {
                val data = a.optString(if (fajr) "fajr" else "regular").takeIf { it.isNotEmpty() } ?: continue
                if (data.length / 4L * 3 > MAX_AUDIO_BYTES) continue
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

    /**
     * Replaces [prefs] with the values in [o]. With [types] (key → "b", "i", "l", "f", "s"),
     * only known keys of the right type are written, and floats must be finite: a damaged or
     * hand-edited file then can't leave a value the app would crash reading at every start.
     */
    fun load(prefs: SharedPreferences, o: JSONObject, types: Map<String, String>? = null) {
        val values = decode(o).filter { (k, v) ->
            if (v is Float && !v.isFinite()) return@filter false
            val want = types?.get(k) ?: return@filter types == null
            want == when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; else -> "s" }
        }
        val e = prefs.edit().clear()
        for ((k, v) in values) {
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
