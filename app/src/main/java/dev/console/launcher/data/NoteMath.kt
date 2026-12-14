package dev.console.launcher.data

/**
 * Live maths inside the scratchpad, in the spirit of Apple Notes' Math Notes. Pure and
 * unit-tested; the scratchpad shows [Line.ghost] after each line that has a result.
 *
 * Per line:
 * - `245*18` → `= 4410`. Lines with `+ * × ÷ ^`, `x% of y` or a single `/` are worked out as
 *   you type. Anything else (dates like `2026-10-26`, phone numbers) needs a trailing `=`.
 * - `Paper: 12*450` → a label before `:` is ignored for the maths.
 * - `rate = 450` defines a variable; later lines can use `rate`. `ans` is the previous result.
 * - `0.5 in to mm` converts units, like the drawer calculator.
 * - `sum` / `total` / `المجموع` adds every value since the last blank line or total;
 *   `avg` / `average` / `المتوسط` averages them. Bare numbers (`500`, `Rent: 5000`) count
 *   towards these without showing a result of their own.
 */
object NoteMath {

    class Line(val value: Double, val display: String, val shown: Boolean, val endsWithEquals: Boolean) {
        /** The text drawn after the line: " = 4410", or " 4410" when the line already ends in "=". */
        val ghost: String get() = if (endsWithEquals) " $display" else " = $display"
    }

    private val SUM = setOf("sum", "total", "المجموع", "مجموع", "الاجمالي", "اجمالي", "الإجمالي")
    private val AVG = setOf("avg", "average", "mean", "المتوسط", "متوسط")
    private val ANS = setOf("ans", "prev", "last")

    private val identifier = Regex("[\\p{L}_][\\p{L}\\p{N}_]*")
    private val assignment = Regex("^([\\p{L}_][\\p{L}\\p{N}_]*)\\s*=\\s*(.+)$")
    private val percentOf = Regex("(\\d+(?:[.,]\\d+)?)\\s*%\\s*(?:of|من)\\s*", RegexOption.IGNORE_CASE)
    private val bareNumber = Regex("^[+-]?[0-9٠-٩][0-9٠-٩.,]*$")
    private val strongOp = Regex("[+*×÷^]|[0-9٠-٩)]\\s*[xX]\\s*[0-9٠-٩(]")
    private val timesX = Regex("(?<=[0-9٠-٩)])\\s*[xX×]\\s*(?=[0-9٠-٩(])")
    private val dateLike = Regex("\\d{1,4}\\s*/\\s*\\d{1,2}\\s*/\\s*\\d{1,4}")

    /** One entry per line of [text] (split on '\n'); null where there's nothing to show or count. */
    fun evaluate(text: String): List<Line?> {
        val vars = HashMap<String, Double>()
        val block = ArrayList<Double>()
        var last: Double? = null
        return text.split('\n').map { rawLine ->
            val raw = rawLine.trim()
            if (raw.isEmpty()) {
                block.clear()
                return@map null
            }
            val endsEq = raw.endsWith("=")
            val body = raw.trimEnd('=', ' ').trim()
            if (body.isEmpty()) return@map null
            val expr = stripLabel(body)
            val key = Search.normalize(expr)

            // Totals over the current block.
            if (key in SUM || key in AVG) {
                if (block.isEmpty()) return@map null
                val v = if (key in SUM) block.sum() else block.average()
                block.clear()
                // A total can overflow even when every line is finite (two lines of 1e308).
                if (!v.isFinite()) return@map null
                last = v
                return@map Line(v, Calc.format(v), shown = true, endsWithEquals = endsEq)
            }

            // name = expression
            assignment.matchEntire(expr)?.let { m ->
                val name = m.groupValues[1].lowercase()
                if (name !in SUM && name !in AVG && name != "x") {
                    val v = valueOf(m.groupValues[2], vars, last) ?: return@map null
                    vars[name] = v.first
                    block += v.first
                    last = v.first
                    return@map Line(v.first, v.second, shown = true, endsWithEquals = endsEq)
                }
            }

            val v = valueOf(expr, vars, last) ?: return@map null
            val isBare = bareNumber.matches(expr.replace(" ", ""))
            val shown = !isBare && (endsEq || isClearlyMaths(expr, vars))
            // Only real results and plain numbers feed totals: a date such as 2026-10-26
            // (which would "equal" 1990) is ignored unless the line ends in "=".
            if (!shown && !isBare) return@map null
            block += v.first
            last = v.first
            Line(v.first, v.second, shown = shown, endsWithEquals = endsEq)
        }
    }

    /** "Paper: 12*450" → "12*450"; leaves times like "10:30" alone (no letters before ':'). */
    private fun stripLabel(s: String): String {
        val i = s.lastIndexOf(':')
        if (i <= 0) return s
        val left = s.substring(0, i)
        return if (left.any { it.isLetter() }) s.substring(i + 1).trim() else s
    }

    private fun isClearlyMaths(expr: String, vars: Map<String, Double>): Boolean {
        if (Units.split(expr) != null) return true
        if (percentOf.containsMatchIn(expr) || Commands.rewritePercent(expr) != expr) return true
        if (identifier.findAll(expr).any { it.value.lowercase() in vars || it.value.lowercase() in ANS }) return true
        if (strongOp.containsMatchIn(expr)) return true
        // A single "/" is a division; "26/10/2026" is a date.
        return expr.count { it == '/' } == 1 && !dateLike.containsMatchIn(expr)
    }

    /** (value, display) for an expression with variables and units, or null if it isn't maths. */
    private fun valueOf(expr: String, vars: Map<String, Double>, last: Double?): Pair<Double, String>? {
        // Same percent rules as the search box: "15% of 2000", "2500 + 14%", "2000 x 15%".
        // "5x5": x between numbers is times, before "x5" can be read as a variable name.
        val e = timesX.replace(Commands.rewritePercent(expr), "*")
        Units.split(e)?.let { (num, from, to) ->
            val n = substitute(num, vars, last) ?: return null
            val v = Calc.eval(n)?.let { Units.convert(it, from, to) } ?: return null
            return v to (Calc.format(v) + " " + to.symbol)
        }
        val s = substitute(e, vars, last) ?: return null
        if (s.none { it.isDigit() }) return null
        val v = Calc.eval(s) ?: return null
        return v to Calc.format(v)
    }

    /** Replaces variable names with their values; null if an unknown word remains. */
    private fun substitute(expr: String, vars: Map<String, Double>, last: Double?): String? {
        var unknown = false
        val out = identifier.replace(expr) { m ->
            val name = m.value.lowercase()
            val afterDigit = m.range.first > 0 && expr[m.range.first - 1].let { it.isDigit() || it == '.' }
            when {
                // "257k", "2.5M", "1bn": a multiplier on the number, not a variable.
                afterDigit && Calc.suffixLength(expr, m.range.first) == m.value.length -> m.value
                name in vars -> "(" + vars.getValue(name).toBigDecimalString() + ")"
                name in ANS && last != null -> "(" + last.toBigDecimalString() + ")"
                name == "x" -> m.value // multiplication sign
                else -> { unknown = true; m.value }
            }
        }
        return if (unknown) null else out
    }

    private fun Double.toBigDecimalString(): String = java.math.BigDecimal(this).toPlainString()

    // ---- Ghost text placement (used by the scratchpad's VisualTransformation) ------------

    /** (offset in the original text, inserted text) for every shown result, in order. */
    fun inserts(text: String, lines: List<Line?>): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        var start = 0
        text.split('\n').forEachIndexed { i, l ->
            val end = start + l.length
            lines.getOrNull(i)?.takeIf { it.shown }?.let { out += end to it.ghost }
            start = end + 1
        }
        return out
    }

    /** Cursor position in the original text → position in the text with ghosts inserted. */
    fun toTransformed(offset: Int, inserts: List<Pair<Int, String>>): Int =
        offset + inserts.sumOf { (p, s) -> if (p < offset) s.length else 0 }

    /** Position in the displayed text → original text; positions inside a ghost snap to its line end. */
    fun toOriginal(offset: Int, inserts: List<Pair<Int, String>>, originalLength: Int): Int {
        var shift = 0
        for ((p, s) in inserts) {
            val at = p + shift
            if (offset <= at) return (offset - shift).coerceIn(0, originalLength)
            if (offset <= at + s.length) return p
            shift += s.length
        }
        return (offset - shift).coerceIn(0, originalLength)
    }
}
