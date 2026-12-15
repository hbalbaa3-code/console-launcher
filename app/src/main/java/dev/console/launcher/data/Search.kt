package dev.console.launcher.data

import java.text.Normalizer
import java.util.Locale

object Search {
    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[\\s\\-_.:+&/·]+")

    /**
     * Lowercase, strip accents and Arabic diacritics (harakat, shadda — all \p{Mn}), fold
     * alef forms أ إ آ ٱ → ا, ة → ه, ى → ي, Eastern Arabic / Persian digits → 0-9, drop
     * tatweel, collapse separators. Used for both app labels and the query.
     */
    fun normalize(input: String): String {
        // Fold alef forms before NFD so they don't depend on decomposition.
        val sb0 = StringBuilder(input.length)
        for (ch in input) {
            sb0.append(
                when (ch) {
                    'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    else -> ch
                }
            )
        }
        val decomposed = Normalizer.normalize(sb0, Normalizer.Form.NFD).replace(marks, "")
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed.lowercase(Locale.ROOT)) {
            when (ch) {
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                'ـ' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(separators, " ").trim()
    }

    /**
     * Acronym forms, '|'-separated: word initials ("Google Maps" → "gm", "WhatsApp Business"
     * → "wb") and, when any word has camel-case humps, a hump-expanded form ("YouTube" → "yt",
     * "WhatsApp Business" → "wab", "YouTube Music" → "ytm"). Words come from the normalised
     * label (separators collapsed to single spaces); humps are read from the original label.
     */
    fun initials(label: String, normalized: String): String {
        val plain = StringBuilder()
        normalized.split(' ').forEach { if (it.isNotEmpty()) plain.append(it[0]) }

        val humped = StringBuilder()
        var hasHumps = false
        label.split(separators).forEach { word ->
            if (word.isEmpty()) return@forEach
            val first = normalize(word[0].toString())
            if (first.isEmpty()) return@forEach
            humped.append(first[0])
            for (i in 1 until word.length) {
                if (word[i].isUpperCase() && word[i - 1].isLowerCase()) {
                    humped.append(word[i].lowercaseChar())
                    hasHumps = true
                }
            }
        }
        return if (hasHumps && humped.toString() != plain.toString()) "$plain|$humped" else plain.toString()
    }

    /** True if [q] starts any of the acronym forms built by [initials]. */
    private fun initialsMatch(initials: String, q: String): Boolean =
        initials.startsWith(q) || initials.contains("|$q")

    fun section(label: String): Char {
        val c = label.trimStart().firstOrNull()?.uppercaseChar() ?: return '#'
        return if (c in 'A'..'Z') c else '#'
    }

    // Match tiers, best first. Auto-launch only trusts STRONG and better.
    const val EXACT = 0
    const val PREFIX = 1
    const val WORD_PREFIX = 2
    const val INITIALS = 3
    const val CONTAINS = 4
    const val FUZZY = 5
    /** Edit distance 1 (2 for long queries); only when nothing else matched at all. */
    const val TYPO = 6
    const val STRONG = INITIALS

    /**
     * Tier for one label (already normalised [key] + [initials]) against a normalised query;
     * lower is better, -1 means no match. Initials ignore spaces in the query ("r&s" → "rs").
     */
    fun scoreKey(key: String, initials: String, q: String): Int {
        if (q.isEmpty()) return -1
        val compact = if (q.indexOf(' ') >= 0) q.replace(" ", "") else q
        return when {
            key == q -> EXACT
            key.startsWith(q) -> PREFIX
            key.contains(" $q") -> WORD_PREFIX
            compact.length >= 2 && initialsMatch(initials, compact) -> INITIALS
            key.contains(q) -> CONTAINS
            q.length >= 2 && isSubsequence(key, q) -> FUZZY
            else -> -1
        }
    }

    fun score(app: AppEntry, q: String): Int = scoreKey(app.searchKey, app.initials, q)

    /**
     * Ranks [items] (already in alphabetical order) for [rawQuery]: by tier, then by [boost]
     * (higher first), then the incoming order. An empty query returns everything unchanged.
     */
    fun <T> rank(
        items: List<T>,
        rawQuery: String,
        key: (T) -> String,
        initials: (T) -> String,
        boost: (T) -> Int = { 0 },
    ): List<Pair<Int, T>> {
        val q = normalize(rawQuery)
        if (q.isEmpty()) return items.map { -1 to it }
        val scored = ArrayList<Pair<Int, T>>()
        for (item in items) {
            val s = scoreKey(key(item), initials(item), q)
            if (s >= 0) scored.add(s to item)
        }
        // Fuzzy (subsequence) hits are a fallback for typos only: when anything matched
        // properly they are noise ("reel" would also pull in "Microsoft Excel"), and they'd
        // stop auto-launch from ever seeing a single result.
        if (scored.any { it.first < FUZZY }) scored.removeAll { it.first == FUZZY }
        // Typos ("crhome", "instagarm"): a last resort, so they can never crowd real matches.
        if (scored.isEmpty() && q.length >= 4) {
            for (item in items) if (isTypoOf(key(item), q)) scored.add(TYPO to item)
        }
        // Stable sort keeps alphabetical order as the final tie-breaker.
        scored.sortWith(compareBy<Pair<Int, T>> { it.first }.thenByDescending { boost(it.second) })
        return scored
    }

    /**
     * [apps] without the ones in [hidden], except an app whose whole name is typed ("bank app"
     * finds a hidden Bank App; "bank" doesn't), so a hidden app is out of sight but still opens.
     */
    fun visible(apps: List<AppEntry>, hidden: Set<String>, rawQuery: String): List<AppEntry> =
        visible(apps, hidden, rawQuery, { it.key }, { it.searchKey })

    fun <T> visible(items: List<T>, hidden: Set<String>, rawQuery: String, key: (T) -> String, searchKey: (T) -> String): List<T> {
        if (hidden.isEmpty()) return items
        val q = normalize(rawQuery)
        return items.filter { key(it) !in hidden || (q.isNotEmpty() && searchKey(it) == q) }
    }

    /** Apps ranked with their tier; timed into [SearchStats]. */
    fun filterScored(apps: List<AppEntry>, rawQuery: String, launchCounts: Map<String, Int>): List<Pair<Int, AppEntry>> {
        val t0 = System.nanoTime()
        val out = rank(apps, rawQuery, { it.searchKey }, { it.initials }, { launchCounts[it.key] ?: 0 })
        if (rawQuery.isNotEmpty()) SearchStats.record(System.nanoTime() - t0, apps.size)
        return out
    }

    fun filter(apps: List<AppEntry>, rawQuery: String, launchCounts: Map<String, Int>): List<AppEntry> =
        filterScored(apps, rawQuery, launchCounts).map { it.second }

    /**
     * The one app auto-launch may open for [rawQuery]: at least 2 meaningful characters,
     * exactly one match, and that match is strong (exact, prefix, word prefix or initials —
     * never a substring or fuzzy hit). Null otherwise.
     */
    fun <T> uniqueStrongMatch(ranked: List<Pair<Int, T>>, rawQuery: String): T? {
        if (normalize(rawQuery).replace(" ", "").length < 2) return null
        val only = ranked.singleOrNull() ?: return null
        return if (only.first in 0..STRONG) only.second else null
    }

    /**
     * True if [q] is within a small edit distance (insert, delete, substitute, swap adjacent)
     * of the label, one of its words, or the start of either cut to the query's length.
     */
    internal fun isTypoOf(key: String, q: String): Boolean {
        val max = if (q.length >= 7) 2 else 1
        val candidates = ArrayList<String>(6)
        candidates += key
        if (key.length > q.length) candidates += key.substring(0, q.length)
        if (key.indexOf(' ') >= 0) {
            for (w in key.split(' ')) {
                if (w.length < 3) continue
                candidates += w
                if (w.length > q.length) candidates += w.substring(0, q.length)
            }
        }
        return candidates.any { Math.abs(it.length - q.length) <= max && osa(it, q, max) <= max }
    }

    /** Optimal-string-alignment distance, giving up (returns > [cap]) once past [cap]. */
    private fun osa(a: String, b: String, cap: Int): Int {
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > cap) return cap + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    private fun isSubsequence(text: String, q: String): Boolean {
        var i = 0
        for (c in text) {
            if (c == q[i]) {
                i++
                if (i == q.length) return true
            }
        }
        return false
    }
}

/** Search timings, shown in [SYS] → DIAGNOSTICS so latency can be read on the device. */
object SearchStats {
    @Volatile var lastMicros = 0L
        private set
    @Volatile var maxMicros = 0L
        private set
    @Volatile var count = 0
        private set
    @Volatile var appCount = 0
        private set
    private var totalMicros = 0L

    val avgMicros: Long get() = if (count == 0) 0 else totalMicros / count

    @Synchronized
    fun record(nanos: Long, apps: Int) {
        val us = nanos / 1000
        lastMicros = us
        if (us > maxMicros) maxMicros = us
        totalMicros += us
        count++
        appCount = apps
    }

    @Synchronized
    fun reset() {
        lastMicros = 0; maxMicros = 0; count = 0; totalMicros = 0
    }
}
