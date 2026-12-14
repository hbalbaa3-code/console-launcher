package dev.console.launcher.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One phone number of one contact. */
data class PhoneEntry(val name: String, val number: String, val label: String, val primary: Boolean = false) {
    val key: String = Search.normalize(name)
    val initials: String = Search.initials(name, key)
}

/**
 * "call ahmed" / "اتصل احمد" / "call 0100 123 4567", and a bare number typed into the search
 * ("0100 12…") finding whose it is. Matching is pure (unit-tested); reading contacts needs
 * READ_CONTACTS, asked for from an ALLOW row.
 */
object Calls {
    private val phoneChars = Regex("^[+0-9٠-٩()\\-\\s.]{3,}$")

    /** True if [s] is a dialable number rather than a name. */
    fun isNumber(s: String): Boolean = phoneChars.matches(s.trim()) && s.count { it.isDigit() } >= 3

    /** "+20 (100) 123-4567" → "+201001234567"; Arabic-Indic digits become 0-9. */
    fun dialable(s: String): String = buildString {
        for (c in s.trim()) {
            when {
                c == '+' && isEmpty() -> append(c)
                c in '0'..'9' -> append(c)
                c in '٠'..'٩' -> append('0' + (c - '٠'))
            }
        }
    }

    /** Contacts' numbers for a name query, best first (same tiers as app search), at most [limit]. */
    fun match(entries: List<PhoneEntry>, query: String, limit: Int = 6): List<PhoneEntry> =
        matchRanked(entries, query, limit).map { it.second }

    /**
     * Like [match], with each number's match tier (see [Search]). Arabic "اتصل بأحمد" glues
     * the ب ("with") to the name, so the name is tried both ways and the two lists are merged
     * by tier: a weak hit on the whole word ("بلال محمد" for "بأحمد") never beats a prefix hit
     * on the name without ب. On a tie the whole word wins, so a contact really called "بسمة"
     * still comes first.
     */
    fun matchRanked(entries: List<PhoneEntry>, query: String, limit: Int = 6): List<Pair<Int, PhoneEntry>> {
        fun rank(q: String, order: Int) = Search.rank(entries, q, { it.key }, { it.initials })
            .filter { it.first <= Search.FUZZY }
            .map { Triple(it.first, order, it.second) }
        val q = query.trim()
        val both = if (q.length > 2 && q.startsWith("ب")) rank(q, 0) + rank(q.substring(1), 1) else rank(q, 0)
        return both
            .sortedWith(compareBy<Triple<Int, Int, PhoneEntry>> { it.first }.thenBy { it.second }.thenByDescending { it.third.primary })
            .distinctBy { it.third.name + "|" + dialable(it.third.number) }
            .take(limit)
            .map { it.first to it.third }
    }

    /**
     * The number Enter may ring straight away for a name, or null (then Enter only opens the
     * dialer with the best match filled in, and nothing rings until you press call there).
     * Only a strong match (whole name, start of the name, or start of a word) of exactly one
     * contact, and only that contact's single number (or the one marked default).
     */
    fun directTarget(ranked: List<Pair<Int, PhoneEntry>>): PhoneEntry? {
        val strong = ranked.filter { it.first <= Search.WORD_PREFIX }.map { it.second }
        if (strong.isEmpty() || ranked.first().first > Search.WORD_PREFIX) return null
        if (strong.map { it.name }.distinct().size != 1) return null
        val numbers = ranked.map { it.second }.filter { it.name == strong.first().name }
        return numbers.singleOrNull() ?: numbers.singleOrNull { it.primary }
    }

    /**
     * A number complete enough to ring straight away: 8 or more digits (an Egyptian mobile has
     * 11, a landline with its area code 9 or 10). Shorter numbers, half-typed ones included,
     * open the dialer instead.
     */
    fun isFullNumber(s: String): Boolean = isNumber(s) && digits(s).length >= 8

    /** Digits only, no "+": "+20 100-123" → "20100123". */
    fun digits(s: String): String = dialable(s).removePrefix("+")

    /**
     * A query that is a phone number being typed: 3+ digits, only phone punctuation, no
     * decimal point ("90.1" is not one).
     */
    fun isNumberQuery(s: String): Boolean = isNumber(s) && '.' !in s && '٫' !in s

    /**
     * The same number written the ways people write it: "+20 100…", "0020 100…", "0100…".
     * [cc] is the home country calling code ("20" for Egypt), or null if unknown.
     */
    internal fun variants(d: String, cc: String?): Set<String> {
        val out = linkedSetOf(d)
        val intl = if (d.startsWith("00")) d.drop(2) else d
        out += intl
        if (cc != null) {
            if (intl.startsWith(cc) && intl.length > cc.length + 6) out += "0" + intl.drop(cc.length)
            if (d.startsWith("0") && !d.startsWith("00")) out += cc + d.drop(1)
        }
        return out
    }

    /** One spelling per number, so "+20 100 111 2222" and "0100 111 2222" count once. */
    fun canonical(number: String, cc: String?): String {
        val d = digits(number)
        return when {
            number.trim().startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.startsWith("0") && cc != null -> cc + d.drop(1)
            else -> d
        }
    }

    /**
     * Contacts whose number contains the digits typed so far (3 or more), whichever way either
     * is written. Numbers that start with the typed digits come first.
     */
    fun matchNumber(entries: List<PhoneEntry>, typed: String, cc: String?, limit: Int = 5): List<PhoneEntry> {
        val q = digits(typed)
        if (q.length < 3) return emptyList()
        val qs = variants(q, cc)
        return entries.mapNotNull { e ->
            val vs = variants(digits(e.number), cc)
            when {
                vs.any { v -> qs.any { v.startsWith(it) } } -> 0 to e
                vs.any { v -> qs.any { v.contains(it) } } -> 1 to e
                else -> null
            }
        }.sortedBy { it.first }.map { it.second }
            .distinctBy { it.name + "|" + canonical(it.number, cc) }
            .take(limit)
    }

    fun callingCode(iso: String?): String? = when (iso?.lowercase()) {
        "eg" -> "20"; "sa" -> "966"; "ae" -> "971"; "kw" -> "965"; "qa" -> "974"; "bh" -> "973"; "om" -> "968"
        "jo" -> "962"; "lb" -> "961"; "sy" -> "963"; "iq" -> "964"; "ps" -> "970"; "ye" -> "967"; "sd" -> "249"
        "ly" -> "218"; "tn" -> "216"; "dz" -> "213"; "ma" -> "212"; "tr" -> "90"; "gb" -> "44"; "us", "ca" -> "1"
        "de" -> "49"; "fr" -> "33"; "it" -> "39"; "es" -> "34"; "nl" -> "31"; "in" -> "91"; "pk" -> "92"
        "my" -> "60"; "id" -> "62"; "cn" -> "86"; "ru" -> "7"; "au" -> "61"
        else -> null
    }

    /** The phone's home calling code, from the SIM, else the network. Null if unknown. */
    fun homeCallingCode(ctx: Context): String? = runCatching {
        val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
        callingCode(tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso)
    }.getOrNull()

    fun canReadContacts(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun canCall(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Every contact phone number, sorted by name. Empty without permission or on error. */
    suspend fun load(ctx: Context): List<PhoneEntry> = withContext(Dispatchers.IO) {
        if (!canReadContacts(ctx)) return@withContext emptyList()
        runCatching {
            val out = ArrayList<PhoneEntry>()
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.LABEL,
                    ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ),
                null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)?.trim().orEmpty()
                    val number = c.getString(1)?.trim().orEmpty()
                    if (name.isEmpty() || number.isEmpty()) continue
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(ctx.resources, c.getInt(2), c.getString(3)).toString()
                    out += PhoneEntry(name, number, label, primary = c.getInt(4) != 0)
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}
