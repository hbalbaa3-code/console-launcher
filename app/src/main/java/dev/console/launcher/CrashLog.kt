package dev.console.launcher

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime

/**
 * Keeps the last crash on the phone (nothing is sent anywhere) so it can be shared from
 * [SYS] when reporting a problem. The system's own crash handling still runs afterwards.
 */
object CrashLog {
    private const val NAME = "last_crash.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
                File(app.filesDir, NAME).writeText(
                    "Console ${version ?: "?"} · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
                        "${LocalDateTime.now()} · thread ${thread.name}\n\n" + trace.take(20_000) +
                        "\n\nLast actions before the crash:\n" + Trail.snapshot().takeLast(30).joinToString("\n"),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = File(context.filesDir, NAME).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, NAME).delete()
    }
}
