package dev.console.launcher

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/**
 * The last [MAX] things that happened in Console ("search opened", "look → paper", "dock row
 * added", "weather: OFFLINE"), so a bug report shows the steps that led to a problem.
 *
 * Never logged: what was typed, contact names or numbers, app names. Kept on the phone
 * in filesDir/trail.txt; it only leaves inside a report the user sends themselves.
 */
object Trail {
    const val MAX = 150
    private val lines = ArrayDeque<String>()
    private var file: File? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "trail").apply { isDaemon = true } }
    private val TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss", Locale.US)

    fun init(context: Context) {
        val f = File(context.filesDir, "trail.txt")
        file = f
        runCatching { if (f.exists()) synchronized(lines) { f.readLines().takeLast(MAX).forEach { lines.addLast(it) } } }
        log("process start")
    }

    /** Pure: the line as stored ("11-13 19:21:05  search opened"); tabs and newlines flattened. */
    fun line(at: LocalDateTime, what: String): String = at.format(TIME) + "  " + what.replace('\n', ' ').replace('\t', ' ').take(120)

    fun log(what: String) {
        val l = line(LocalDateTime.now(), what)
        val copy = synchronized(lines) {
            lines.addLast(l)
            while (lines.size > MAX) lines.removeFirst()
            lines.toList()
        }
        val f = file ?: return
        io.execute { runCatching { f.writeText(copy.joinToString("\n")) } }
    }

    fun snapshot(): List<String> = synchronized(lines) { lines.toList() }
}
