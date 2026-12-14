package dev.console.launcher.data

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/** A prefix command typed into the search prompt instead of an app name. */
sealed interface Command {
    /**
     * `= 2*(3+4)` or `:c 2*(3+4)`, optionally `= 0.5 in to mm`. [value] is what's shown
     * (with the unit), [copy] what goes to the clipboard (the bare number). Both are null
     * while the expression is incomplete or invalid.
     */
    /** [value] and [copy] are plain ("413601.408 km"); [shown] is for reading ("413,601.41 km"). */
    data class Calc(val expr: String, val value: String?, val copy: String? = value, val shown: String? = value) : Command

    /** `:w query` — search the web in the default browser. */
    data class Web(val query: String) : Command

    /** `:t text` — append a timestamped line to the scratchpad. */
    data class Note(val text: String) : Command

    /** `call ahmed`, `اتصل احمد`, `call 0100…` — a contact name or a number. */
    data class Call(val target: String) : Command

    /** `:` shows what's available; an unknown `:x` does too, naming [unknown]. */
    data class Help(val unknown: String? = null) : Command

    /**
     * `timer 10`, `مؤقت 10`: a timer in the phone's Clock app. [typed] is the text after the
     * word; [seconds] is null while it isn't a usable length yet (empty, 0, over a day).
     */
    data class Timer(val typed: String, val seconds: Int?) : Command

    /**
     * `alarm 7:30 am`, `alarm 19:30`, `منبه 7:30 م`: a one-time alarm in the phone's Clock app.
     * [typed] is the text after the word; [time] is null while it isn't a valid time yet.
     */
    data class Alarm(val typed: String, val time: java.time.LocalTime?) : Command
}

object Commands {
    // Longest/most specific first: "اتصل " (with a space) before the attached "اتصل ب".
    private val callPrefixes = listOf("call ", "dial ", "ring ", "اتصل ", "اتصل ب", "كلم ")

    fun parse(input: String): Command? {
        val t = input.trimStart()
        if (t.isEmpty()) return null
        callTarget(t)?.let { return Command.Call(it) }
        clockCommand(t)?.let { return it }
        if (t[0] == '=') return calc(t.substring(1))
        if (t[0] != ':') return null
        val head = t.drop(1).takeWhile { !it.isWhitespace() }.lowercase(Locale.US)
        val rest = t.drop(1 + head.length).trim()
        return when (head) {
            "c" -> calc(rest)
            "w" -> Command.Web(rest)
            "t" -> Command.Note(rest)
            "" -> Command.Help()
            else -> Command.Help(unknown = head)
        }
    }

    private val arithmetic = Regex("^(?:[0-9٠-٩.,\\s()+\\-*/×÷%^−xX]|(?<=[0-9٠-٩])(?:[bB][nN]|[kKmMbB])(?![a-zA-Z]))+$")
    private val operator = Regex("[+\\-*/×÷%^−xX]")
    // "0100-123-4567" / "+20 100 123 4567" is a phone number and "26/10/2026" a date, not sums.
    private val phoneLike = Regex("^\\+?[0-9٠-٩][0-9٠-٩\\s-]{7,}$")
    private val dateLike = Regex("^[0-9٠-٩]{1,4}\\s*[/.]\\s*[0-9٠-٩]{1,2}\\s*[/.]\\s*[0-9٠-٩]{1,4}$")

    private const val NUM = "([0-9٠-٩]+(?:[.,][0-9٠-٩]+)?)"
    private val percentOf = Regex("$NUM\\s*%\\s*(?:of|من)\\s*", RegexOption.IGNORE_CASE)
    private val plusPercent = Regex("^(.+?)\\s*([+\\-−])\\s*$NUM\\s*%$")
    private val timesPercent = Regex("^(.+?)\\s*[*xX×]\\s*$NUM\\s*%$")

    /**
     * Commands recognised without a prefix: plain arithmetic ("245*18", "5x5", "300/4",
     * "(3+4)/2"), percentages ("2500 + 14%" adds VAT, "15% of 2000", "2000 x 15%") and unit
     * conversions that start with a number ("0.5 in to mm"). A bare number ("9090"), a phone
     * number and a date are not — they stay a search (a number also matches contacts).
     */
    fun implicit(input: String): Command? {
        val t = input.trim()
        if (t.isEmpty() || !(t[0].isDigit() || t[0] == '(' || t[0] == '.')) return null
        if (looksLikePhone(t) || dateLike.matches(t)) return null
        val r = rewritePercent(t)
        val isMath = arithmetic.matches(r) && operator.containsMatchIn(r.drop(1)) && r.any { it.isDigit() }
        if (isMath || Units.split(t) != null) return calc(t)
        return null
    }

    /**
     * 8+ digits with only spaces/dashes between them. A spaced minus ("12000 - 3500") is a
     * subtraction, not a phone number.
     */
    fun looksLikePhone(t: String): Boolean =
        phoneLike.matches(t) && t.count { it.isDigit() } >= 8 && !t.contains(" - ")

    /**
     * Shared by the search box and the scratchpad ([NoteMath]), so the same text gives the
     * same answer in both.
     * "2500 + 14%" → "(2500)*(1+14/100)"; "15% of 2000" → "(15/100)*2000";
     * "2000 x 15%" → "(2000)*(15/100)". Anything else (including "12%5", the remainder) is unchanged.
     */
    fun rewritePercent(t: String): String {
        // In a percentage, "2,5%" means 2.5 (elsewhere a comma is a thousands separator).
        fun pct(g: String) = g.replace(',', '.')
        var s = percentOf.replace(t) { "(" + pct(it.groupValues[1]) + "/100)*" }
        plusPercent.matchEntire(s)?.let { m ->
            val sign = if (m.groupValues[2] == "+") "+" else "-"
            s = "(" + m.groupValues[1] + ")*(1" + sign + pct(m.groupValues[3]) + "/100)"
        }
        timesPercent.matchEntire(s)?.let { m -> s = "(" + m.groupValues[1] + ")*(" + pct(m.groupValues[2]) + "/100)" }
        return s
    }

    /**
     * "call ahmed" → "ahmed", "اتصل بأحمد" → "أحمد". Needs the space after the word, so
     * "caller id" and a bare "call" stay app searches; "call " alone gives an empty target.
     */
    fun callTarget(t: String): String? {
        val lower = t.trimStart().lowercase(Locale.ROOT)
        val p = callPrefixes.firstOrNull { lower.startsWith(it) } ?: return null
        return t.trimStart().substring(p.length).trim()
    }

    // ---- timer / alarm ----------------------------------------------------------------

    private val timerWords = listOf("timer ", "مؤقت ")
    private val alarmWords = listOf("alarm ", "منبه ", "منبّه ")

    /** The longest timer the Clock app takes: 24 hours. */
    const val MAX_TIMER_SECONDS = 24 * 60 * 60

    /**
     * "timer 10" or "alarm 7:30 am". Like "call", the word needs a space after it, and the rest
     * has to be empty or start with a digit, so "timer" and "alarm clock" stay app searches.
     */
    fun clockCommand(t: String): Command? {
        val lower = t.trimStart().lowercase(Locale.ROOT)
        fun rest(words: List<String>): String? {
            val w = words.firstOrNull { lower.startsWith(it) } ?: return null
            val r = digitsToLatin(t.trimStart().substring(w.length).trim())
            return r.takeIf { it.isEmpty() || it[0].isDigit() }
        }
        rest(timerWords)?.let { return Command.Timer(it, timerSeconds(it)) }
        rest(alarmWords)?.let { return Command.Alarm(it, alarmTime(it)) }
        return null
    }

    private val timerPattern = Regex(
        "^(\\d+(?:[.,]\\d+)?)\\s*(s|sec|secs|second|seconds|ث|ثانية|ثوان|ثواني|m|min|mins|minute|minutes|د|دقيقة|دقائق|دقايق|h|hr|hrs|hour|hours|س|ساعة|ساعات)?$",
        RegexOption.IGNORE_CASE,
    )
    private val timerClock = Regex("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?$")

    private fun unitSeconds(unit: String): Int = when (unit.lowercase(Locale.ROOT)) {
        "s", "sec", "secs", "second", "seconds", "ث", "ثانية", "ثوان", "ثواني" -> 1
        "h", "hr", "hrs", "hour", "hours", "س", "ساعة", "ساعات" -> 3600
        else -> 60
    }

    /**
     * "10", "10 min", "1.5" (90 s), "30 s", "2 h", "1:30" (m:ss), "1:00:00" (h:mm:ss), with
     * Arabic digits and the Arabic decimal mark too → seconds; null for 0, over a day, or
     * anything else.
     */
    fun timerSeconds(text: String): Int? {
        val t = digitsToLatin(text.trim()).replace('٫', '.')
        timerClock.matchEntire(t)?.let { c ->
            val a = c.groupValues[1].toInt()
            val b = c.groupValues[2].toInt()
            val third = c.groupValues[3]
            val seconds = if (third.isEmpty()) {
                if (b > 59) return null
                a * 60 + b
            } else {
                val sec = third.toInt()
                if (b > 59 || sec > 59) return null
                a * 3600 + b * 60 + sec
            }
            return seconds.takeIf { it in 1..MAX_TIMER_SECONDS }
        }
        val m = timerPattern.matchEntire(t) ?: return null
        val amount = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val seconds = Math.round(amount * unitSeconds(m.groupValues[2])).toInt()
        return seconds.takeIf { it in 1..MAX_TIMER_SECONDS }
    }

    private val alarmPattern = Regex(
        "^(\\d{1,2})(?:\\s*[:.]\\s*(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.|a|p|ص|م|صباحا|صباحًا|صباحاً|مساء|مساءً|مساءا)?$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * "7:30 am", "7:30pm", "7 am", "07.30 PM", "12:00 am" (midnight), "19:30" (24-hour when no
     * am/pm). Null for anything that isn't a real time ("13:00 pm", "7:75", "25:00").
     */
    fun alarmTime(text: String): java.time.LocalTime? {
        val m = alarmPattern.matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null
        if (min !in 0..59) return null
        val suffix = m.groupValues[3].lowercase(Locale.ROOT)
        val pm = suffix.startsWith("p") || suffix.startsWith("م")
        val am = suffix.startsWith("a") || suffix.startsWith("ص")
        val hour = when {
            am || pm -> {
                if (h !in 1..12) return null
                (h % 12) + if (pm) 12 else 0
            }
            m.groupValues[2].isEmpty() -> return null // "alarm 7" alone: morning or evening?
            else -> h.takeIf { it in 0..23 } ?: return null
        }
        return java.time.LocalTime.of(hour, min)
    }

    private val partialTime = Regex(
        "^(\\d{1,2})(?:\\s*[:.]\\s*(\\d{0,2}))?\\s*(a|am|a\\.|a\\.m|a\\.m\\.|p|pm|p\\.|p\\.m|p\\.m\\.|ص|صب|صبا|صباح|صباحا|صباحًا|صباحاً|م|مس|مسا|مساء|مساءً|مساءا)?$",
    )

    /**
     * True while [text] can still become a time by typing more ("7", "7:3", "7:30 p"), so the
     * drawer shows a grey hint, not a problem, until it really can't ("25", "7:75", "7x").
     */
    fun couldBeTime(text: String): Boolean {
        val t = digitsToLatin(text.trim()).lowercase(Locale.ROOT)
        if (t.isEmpty()) return true
        val m = partialTime.matchEntire(t) ?: return false
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2]
        if (h > 23) return false
        if (min.isNotEmpty() && min[0] > '5') return false
        return true
    }

    private val partialMinutes = Regex(
        "^(\\d+(?:[.,]\\d*)?)\\s*(m|mi|min|mins|minu|minut|minute|minutes|د|دق|دقي|دقيق|دقيقة|دقا|دقائ|دقائق|دقاي|دقايق|s|se|sec|secs|seco|secon|second|seconds|ث|ثا|ثان|ثاني|ثانية|ثوا|ثوان|ثواني|h|ho|hou|hour|hours|hr|hrs|س|سا|ساع|ساعة|ساعا|ساعات)?$",
        RegexOption.IGNORE_CASE,
    )
    private val partialClock = Regex("^\\d{1,2}:(\\d{0,2})(?::\\d{0,2})?$")

    /** True while [text] can still become a timer length by typing more ("1", "1.", "10 mi", "1:3"). */
    fun couldBeMinutes(text: String): Boolean {
        val t = digitsToLatin(text.trim()).replace('٫', '.')
        if (t.isEmpty()) return true
        partialClock.matchEntire(t)?.let { c -> return c.groupValues[1].isEmpty() || c.groupValues[1][0] <= '5' }
        val m = partialMinutes.matchEntire(t) ?: return false
        val v = m.groupValues[1].replace(',', '.').trimEnd('.').toDoubleOrNull() ?: return true
        // A unit still being typed counts as the smallest it could become.
        val unit = m.groupValues[2].lowercase(Locale.ROOT)
        val per = when {
            unit.isEmpty() -> 60
            unit.startsWith("s") || unit.startsWith("ث") -> 1
            unit.startsWith("h") || unit.startsWith("س") -> 3600
            else -> 60
        }
        return v * per <= MAX_TIMER_SECONDS
    }

    /** A timer length the way the Clock app shows it: "10:00", "1:30:00", "0:45". */
    fun clockLength(seconds: Int): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.US, h, m, s) else "%d:%02d".format(Locale.US, m, s)
    }

    /**
     * A timer length in words: "10 MIN", "1 H 30 MIN", "دقيقتين"; odd seconds keep the
     * clock form ("1:30") because "1 MIN 30 S" is longer and no clearer.
     */
    fun timerWords(seconds: Int, arabic: Boolean = dev.console.launcher.i18n.I18n.isArabic): String =
        if (seconds % 60 == 0) dev.console.launcher.i18n.Words.span(seconds / 60, arabic) else clockLength(seconds)

    /** An alarm time in the clock setting: "07:30" in 24-hour, "7:30 AM" (or "7:30 ص") in 12-hour. */
    fun alarmText(at: java.time.LocalTime, h24: Boolean, arabic: Boolean = dev.console.launcher.i18n.I18n.isArabic): String =
        if (h24) at.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        else at.format(java.time.format.DateTimeFormatter.ofPattern("h:mm", Locale.US)) + " " +
            dev.console.launcher.i18n.trAs(arabic, if (at.hour < 12) "AM" else "PM")

    /** Hours and minutes from [now] until an alarm at [at] next rings (later today, or tomorrow). */
    fun untilAlarm(now: java.time.LocalTime, at: java.time.LocalTime): Pair<Int, Int> {
        val nowMin = now.hour * 60 + now.minute
        val atMin = at.hour * 60 + at.minute
        val diff = (atMin - nowMin + 24 * 60 - 1) % (24 * 60) + 1 // 1..1440: the same minute means tomorrow
        return diff / 60 to diff % 60
    }

    private fun digitsToLatin(s: String): String =
        s.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")

    private fun calc(expr: String): Command.Calc {
        val e = expr.trim()
        Units.split(e)?.let { (numExpr, from, to) ->
            val v = Calc.eval(numExpr)?.let { Units.convert(it, from, to) }
            val num = v?.let(Calc::format)
            return Command.Calc(e, num?.let { "$it ${to.symbol}" }, num, v?.let { "${Calc.display(it, conversion = true)} ${to.symbol}" })
        }
        val r = Calc.eval(rewritePercent(e))
        return Command.Calc(e, r?.let(Calc::format), shown = r?.let { Calc.display(it) })
    }
}

/**
 * Unit conversion for the calculator: `<expr> <unit> to|in <unit>` (also "→", "->", "إلى").
 * The number may carry k / M / B ("257k mi to km"). Fifteen kinds: length, area, volume,
 * weight, temperature, pressure, speed, flow, time, energy, power, force, torque, angle, data.
 * Converting across kinds (kg → mm) gives no result. Units are matched exactly first ("kN"
 * force, "kn" knots; "MB" megabyte), then ignoring case, then without a plural "s".
 */
object Units {
    enum class Kind { LENGTH, AREA, VOLUME, WEIGHT, TEMP, PRESSURE, SPEED, FLOW, TIME, ENERGY, POWER, FORCE, TORQUE, ANGLE, DATA }

    /**
     * [factor] converts one of this unit into the kind's base: mm, m², L, g, Pa, m/s, L/s, s,
     * J, W, N, N·m, degree, byte. TEMP is special-cased.
     */
    class UnitDef(val symbol: String, val kind: Kind, val factor: Double)

    private val exact = HashMap<String, UnitDef>()
    private val folded = HashMap<String, UnitDef>()

    private fun add(symbol: String, kind: Kind, factor: Double, vararg names: String) {
        val u = UnitDef(symbol, kind, factor)
        for (n in listOf(symbol) + names) {
            exact[n] = u
            val f = n.lowercase()
            // A name written in lower case on purpose ("kn" knots) beats a folded symbol ("kN").
            if (n == f) folded[f] = u else folded.putIfAbsent(f, u)
        }
    }

    init {
        val L = Kind.LENGTH
        add("mm", L, 1.0, "millimeter", "millimetre", "مم", "ملي", "ملم")
        add("cm", L, 10.0, "centimeter", "centimetre", "سم")
        add("dm", L, 100.0)
        add("m", L, 1000.0, "meter", "metre", "م", "متر")
        add("km", L, 1_000_000.0, "kilometer", "kilometre", "كم", "كيلومتر")
        add("in", L, 25.4, "inch", "inches", "\"", "بوصة", "انش", "إنش")
        add("ft", L, 304.8, "foot", "feet", "'", "قدم")
        add("yd", L, 914.4, "yard")
        add("mi", L, 1_609_344.0, "mile", "ميل")
        add("nmi", L, 1_852_000.0, "nautical mile", "nauticalmile")
        add("mil", L, 0.0254, "mils", "thou")
        add("µm", L, 0.001, "um", "micron", "microns", "μm", "ميكرون")
        add("nanometre", L, 0.000001, "nanometer")

        val A = Kind.AREA
        add("mm²", A, 1e-6, "mm2")
        add("cm²", A, 1e-4, "cm2")
        add("m²", A, 1.0, "m2", "sqm", "م2", "م²")
        add("km²", A, 1e6, "km2")
        add("in²", A, 0.00064516, "in2", "sqin")
        add("ft²", A, 0.09290304, "ft2", "sqft")
        add("yd²", A, 0.83612736, "yd2")
        add("mi²", A, 2_589_988.110336, "mi2")
        add("ha", A, 10_000.0, "hectare", "هكتار")
        add("acre", A, 4046.8564224, "ac")
        add("feddan", A, 4200.83, "فدان")
        add("qirat", A, 175.034583, "kirat", "قيراط")

        val V = Kind.VOLUME
        add("mL", V, 0.001, "ml", "milliliter", "millilitre", "cc", "cm3", "cm³", "مل")
        add("L", V, 1.0, "l", "liter", "litre", "لتر")
        add("m³", V, 1000.0, "m3", "cbm", "م3", "م³")
        add("in³", V, 0.016387064, "in3")
        add("ft³", V, 28.316846592, "ft3", "cuft")
        add("gal", V, 3.785411784, "gallon", "usgal", "جالون")
        add("imp gal", V, 4.54609, "impgal", "ukgal")
        add("qt", V, 0.946352946, "quart")
        add("pt", V, 0.473176473, "pint")
        add("cup", V, 0.2365882365)
        add("fl oz", V, 0.0295735295625, "floz")
        add("tbsp", V, 0.01478676478125, "tablespoon")
        add("tsp", V, 0.00492892159375, "teaspoon")
        add("bbl", V, 158.987294928, "barrel")

        val W = Kind.WEIGHT
        add("mg", W, 0.001)
        add("g", W, 1.0, "gram", "gsm", "جم", "جرام", "غرام")
        add("kg", W, 1000.0, "kgs", "kilo", "kilogram", "كجم", "كيلو", "كغ")
        add("ton", W, 1_000_000.0, "t", "tonne", "طن")
        add("lb", W, 453.59237, "lbs", "pound", "رطل")
        add("oz", W, 28.349523125, "ounce")
        add("st", W, 6350.29318, "stone")
        add("ct", W, 0.2, "carat", "قيراط ذهب")
        add("short ton", W, 907_184.74, "shortton", "uston")
        add("long ton", W, 1_016_046.9088, "longton", "ukton")

        val T = Kind.TEMP
        add("°C", T, 0.0, "c", "degc", "celsius", "مئوية")
        add("°F", T, 0.0, "f", "degf", "fahrenheit")
        add("K", T, 0.0, "kelvin")

        val P = Kind.PRESSURE
        add("Pa", P, 1.0, "pascal")
        add("hPa", P, 100.0)
        add("kPa", P, 1000.0)
        add("MPa", P, 1_000_000.0)
        add("mbar", P, 100.0, "millibar")
        add("bar", P, 100_000.0, "بار")
        add("psi", P, 6894.757293168)
        add("ksi", P, 6_894_757.293168)
        add("atm", P, 101_325.0)
        add("mmHg", P, 133.322387415, "torr")
        add("inHg", P, 3386.389)
        add("kgf/cm²", P, 98_066.5, "kgf/cm2", "kg/cm2", "kg/cm²")
        add("mH₂O", P, 9806.65, "mh2o", "mwc")

        val S = Kind.SPEED
        add("m/s", S, 1.0, "mps")
        add("km/h", S, 1 / 3.6, "kmh", "kph", "kmph", "كم/س")
        add("mph", S, 0.44704)
        add("kn", S, 0.514444444444, "knot", "kt")
        add("ft/s", S, 0.3048, "fps")
        add("m/min", S, 1 / 60.0, "mpm")
        add("ft/min", S, 0.00508, "fpm")

        val Q = Kind.FLOW
        add("L/s", Q, 1.0, "l/s", "lps")
        add("L/min", Q, 1 / 60.0, "l/min", "lpm")
        add("L/h", Q, 1 / 3600.0, "l/h", "lph")
        add("m³/h", Q, 1000 / 3600.0, "m3/h", "cmh")
        add("gpm", Q, 3.785411784 / 60, "gal/min")
        add("cfm", Q, 28.316846592 / 60, "ft3/min")

        val Ti = Kind.TIME
        add("ms", Ti, 0.001, "millisecond")
        add("s", Ti, 1.0, "sec", "second", "ثانية")
        add("min", Ti, 60.0, "minute", "دقيقة")
        add("h", Ti, 3600.0, "hr", "hour", "ساعة")
        add("day", Ti, 86_400.0, "d", "يوم")
        add("week", Ti, 604_800.0, "wk", "أسبوع", "اسبوع")
        add("month", Ti, 2_629_746.0, "mo", "شهر")
        add("year", Ti, 31_556_952.0, "yr", "سنة")

        val E = Kind.ENERGY
        add("J", E, 1.0, "joule")
        add("kJ", E, 1000.0)
        add("MJ", E, 1_000_000.0)
        add("cal", E, 4.184, "calorie")
        add("kcal", E, 4184.0, "kilocalorie", "سعر")
        add("Wh", E, 3600.0)
        add("kWh", E, 3_600_000.0, "kwh")
        add("BTU", E, 1055.05585262, "btu")
        add("therm", E, 105_505_585.262)

        val Pw = Kind.POWER
        add("W", Pw, 1.0, "watt", "وات")
        add("kW", Pw, 1000.0, "kilowatt", "كيلووات")
        add("MW", Pw, 1_000_000.0, "megawatt")
        add("hp", Pw, 745.69987158227, "horsepower", "حصان")
        add("PS", Pw, 735.49875, "cv", "metric hp")
        add("BTU/h", Pw, 0.29307107, "btuh", "btu/hr")
        add("TR", Pw, 3516.8528, "tonref", "ton of refrigeration")

        val F = Kind.FORCE
        add("N", F, 1.0, "newton")
        add("kN", F, 1000.0, "kilonewton")
        add("kgf", F, 9.80665, "kilopond", "kp")
        add("lbf", F, 4.4482216152605)
        add("tf", F, 9806.65, "tonf", "ton-force")

        val Tq = Kind.TORQUE
        add("N·m", Tq, 1.0, "Nm", "nm", "n.m", "n-m", "newton meter", "newtonmeter")
        add("kgf·m", Tq, 9.80665, "kgfm", "kgm", "kgf-m")
        add("lb·ft", Tq, 1.3558179483314, "lbft", "lb-ft", "ftlb", "ft-lb", "ft·lb", "lbf·ft", "lbfft")
        add("lb·in", Tq, 0.1129848290276, "lbin", "lb-in", "inlb", "in-lb")

        val Ag = Kind.ANGLE
        add("°", Ag, 1.0, "deg", "degree", "درجة")
        add("rad", Ag, 57.29577951308232, "radian")
        add("grad", Ag, 0.9, "gon")
        add("arcmin", Ag, 1 / 60.0)
        add("arcsec", Ag, 1 / 3600.0)
        add("turn", Ag, 360.0, "rev", "revolution")

        val D = Kind.DATA
        add("bit", D, 0.125)
        add("B", D, 1.0, "byte")
        add("KB", D, 1e3, "kB")
        add("MB", D, 1e6)
        add("GB", D, 1e9)
        add("TB", D, 1e12)
        add("KiB", D, 1024.0)
        add("MiB", D, 1_048_576.0)
        add("GiB", D, 1_073_741_824.0)
        add("TiB", D, 1_099_511_627_776.0)
        add("Mbit", D, 125_000.0, "mbit", "mb/s")
    }

    /** Exact spelling first, then ignoring case, then without a plural "s" ("miles", "hours"). */
    fun of(name: String): UnitDef? {
        val n = name.trim()
        exact[n]?.let { return it }
        val f = n.lowercase()
        folded[f]?.let { return it }
        if (f.length > 3 && f.endsWith("s")) folded[f.dropLast(1)]?.let { return it }
        if (f.length > 4 && f.endsWith("es")) folded[f.dropLast(2)]?.let { return it }
        return null
    }

    /** Two-word names and "sq ft" / "cubic m" forms, folded to one token before matching. */
    private val multiWord = listOf(
        Regex("""\b(?:fl\.?|fluid)\s+(?:oz|ounces?)\b""", RegexOption.IGNORE_CASE) to "floz",
        Regex("""\b(?:imp|imperial|uk)\s+gal(?:lons?)?\b""", RegexOption.IGNORE_CASE) to "impgal",
        Regex("""\bnautical\s+miles?\b""", RegexOption.IGNORE_CASE) to "nmi",
        Regex("""\b(?:short|us)\s+tons?\b""", RegexOption.IGNORE_CASE) to "shortton",
        Regex("""\b(?:long|uk)\s+tons?\b""", RegexOption.IGNORE_CASE) to "longton",
        Regex("""\bmetric\s+hp\b""", RegexOption.IGNORE_CASE) to "PS",
        Regex("""\b(?:lbs?|pounds?)[\s-]*(?:ft|feet|foot)\b""", RegexOption.IGNORE_CASE) to "lbft",
        Regex("""\b(?:ft|foot)[\s-]*(?:lbs?|pounds?)\b""", RegexOption.IGNORE_CASE) to "lbft",
        Regex("""\bnewton[\s-]*met(?:er|re)s?\b""", RegexOption.IGNORE_CASE) to "Nm",
        Regex("""\b(?:km|kilomet(?:er|re)s?)\s+(?:per|an?|/)\s*(?:h|hr|hour)\b""", RegexOption.IGNORE_CASE) to "kmh",
        Regex("""\bmiles?\s+per\s+hour\b""", RegexOption.IGNORE_CASE) to "mph",
        Regex("""\b(?:sq\.?|square)\s+([a-z]{1,2})\b""", RegexOption.IGNORE_CASE) to "$1²",
        Regex("""\b(?:cu\.?|cubic)\s+([a-z]{1,2})\b""", RegexOption.IGNORE_CASE) to "$1³",
        Regex("""(?<=\S)\s+(?:sq|square)\b""", RegexOption.IGNORE_CASE) to "²",
        Regex("""متر\s+مربع""") to "م2",
        Regex("""متر\s+مكعب""") to "م3",
    )

    // A unit starts with a letter (or ° " '), may hold / · - ² ³, and a 2 or 3 only at its end
    // or before a "/" ("m2", "m3/h"), so "2x3m" still reads as 2×3 metres.
    private const val UNIT = """[a-zA-Zµμ°"'\u0600-\u06FF][a-zA-Zµμ°"'\u0600-\u06FF/·²³₂\-]*(?:[23](?:/[a-zA-Z]+)?)?"""
    // "<expr> <unit> to|in|-> <unit>"; the unit right after the number may be glued to it ("5mm").
    private val pattern = Regex("""^(.*?)\s*($UNIT)\s+(?:to|in|into|->|→|إلى|الى|لـ?)\s+($UNIT)\s*$""")

    /** Splits a conversion into (number expression, from, to), or null if it isn't one. */
    fun split(text: String): Triple<String, UnitDef, UnitDef>? {
        var t = text
        for ((re, to) in multiWord) t = re.replace(t, to)
        val m = pattern.matchEntire(t) ?: return null
        val (expr, a, b) = m.destructured
        if (expr.isBlank()) return null
        val from = of(a) ?: return null
        val to = of(b) ?: return null
        return Triple(expr, from, to)
    }

    fun convert(v: Double, from: UnitDef, to: UnitDef): Double? {
        if (from.kind != to.kind) return null
        if (from.kind != Kind.TEMP) return v * from.factor / to.factor
        val celsius = when (from.symbol) {
            "°F" -> (v - 32) * 5 / 9
            "K" -> v - 273.15
            else -> v
        }
        return when (to.symbol) {
            "°F" -> celsius * 9 / 5 + 32
            "K" -> celsius + 273.15
            else -> celsius
        }
    }
}

/**
 * Small arithmetic evaluator: + − * / % (remainder) ^ and parentheses. Lenient while typing:
 * thousands commas, × ÷ x, Arabic-Indic digits and unclosed trailing parentheses are accepted.
 */
object Calc {
    fun eval(src: String): Double? {
        val s = buildString {
            for (c in src) {
                when (c) {
                    ',', '_' -> {}
                    '×', 'x', 'X' -> append('*')
                    '÷' -> append('/')
                    '−' -> append('-')
                    '٫' -> append('.')
                    in '٠'..'٩' -> append('0' + (c - '٠'))
                    else -> append(c)
                }
            }
        }
        if (s.isBlank()) return null
        return runCatching { Parser(s).run() }.getOrNull()?.takeIf { it.isFinite() }
    }

    fun format(v: Double): String {
        if (v == 0.0) return "0"
        // BigDecimal throws on these; a crash here while Home draws would repeat on every open.
        if (v.isNaN()) return "?"
        if (v.isInfinite()) return if (v > 0) "∞" else "-∞"
        val bd = BigDecimal(v).round(MathContext(12)).stripTrailingZeros()
        return if (bd.abs() >= BigDecimal("1e15")) "%.6e".format(Locale.US, v) else bd.toPlainString()
    }

    /**
     * The answer for reading: thousands grouped (413,601.408). A unit conversion is also rounded
     * to what a measurement means: 2 decimals from 100 up (295.02 lb·ft), 4 from 1, else 6
     * significant digits. Copying still takes [format]'s plain, full number.
     */
    fun display(v: Double, conversion: Boolean = false): String {
        if (v == 0.0 || v.isNaN() || v.isInfinite() || kotlin.math.abs(v) >= 1e15) return format(v)
        val a = kotlin.math.abs(v)
        var bd = BigDecimal(v).round(MathContext(12))
        if (conversion) bd = when {
            a >= 100 -> bd.setScale(2, java.math.RoundingMode.HALF_UP)
            a >= 1 -> bd.setScale(4, java.math.RoundingMode.HALF_UP)
            else -> bd.round(MathContext(6))
        }
        val plain = bd.stripTrailingZeros().toPlainString()
        val neg = plain.startsWith("-")
        val body = plain.removePrefix("-")
        val whole = body.substringBefore('.')
        val frac = body.substringAfter('.', "")
        val grouped = whole.reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + grouped + (if (frac.isNotEmpty()) ".$frac" else "")
    }

    /**
     * Length of a k / M / B / bn multiplier at [at] in [s] (right after a number), or 0. It
     * must not run into more letters, so "5km" or "3 kg" is never read as thousands.
     */
    fun suffixLength(s: CharSequence, at: Int): Int {
        if (at >= s.length) return 0
        val n = when {
            s.length >= at + 2 && s.substring(at, at + 2).equals("bn", ignoreCase = true) -> 2
            s[at] in "kKmMbB" -> 1
            else -> return 0
        }
        val next = s.getOrNull(at + n)
        return if (next != null && next.isLetter()) 0 else n
    }

    fun suffixFactor(sfx: String): Double = when (sfx.lowercase()) {
        "k" -> 1e3
        "m" -> 1e6
        else -> 1e9
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun run(): Double {
            val v = expr()
            if (peek() != null) fail()
            return v
        }

        private fun fail(): Nothing = throw IllegalArgumentException("bad expression")

        private fun peek(): Char? {
            while (i < s.length && s[i].isWhitespace()) i++
            return s.getOrNull(i)
        }

        private fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { i++; v += term() }
                    '-' -> { i++; v -= term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                when (peek()) {
                    '*' -> { i++; v *= unary() }
                    '/' -> { i++; val d = unary(); if (d == 0.0) fail(); v /= d }
                    '%' -> { i++; val d = unary(); if (d == 0.0) fail(); v %= d }
                    else -> return v
                }
            }
        }

        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> power()
        }

        private fun power(): Double {
            val base = primary()
            return if (peek() == '^') { i++; Math.pow(base, unary()) } else base
        }

        private fun primary(): Double {
            return when (peek()) {
                '(' -> {
                    i++
                    val v = expr()
                    when (peek()) {
                        ')' -> i++
                        null -> {} // still typing: treat as closed
                        else -> fail()
                    }
                    v
                }
                null -> fail()
                else -> number()
            }
        }

        private fun number(): Double {
            val start = i
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) i++
            if (start == i) fail()
            val v = s.substring(start, i).toDoubleOrNull() ?: fail()
            return v * suffix()
        }

        /** "257k" = 257000, "2.5M" = 2,500,000, "1.2B" / "1.2bn" = 1.2 billion. */
        private fun suffix(): Double {
            val n = Calc.suffixLength(s, i)
            if (n == 0) return 1.0
            val f = Calc.suffixFactor(s.substring(i, i + n))
            i += n
            return f
        }
    }
}
