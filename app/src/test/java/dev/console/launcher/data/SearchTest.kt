package dev.console.launcher.data

import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ranking suite: each case states the expected *top* result (and sometimes the runner-up),
 * not merely that the app appears somewhere. Labels mirror a real phone's drawer.
 */
class SearchTest {

    private data class App(val label: String) {
        val key = Search.normalize(label)
        val initials = Search.initials(label, key)
    }

    private val collator = Collator.getInstance(Locale.US).apply { strength = Collator.PRIMARY }

    private val apps: List<App> = listOf(
        "WhatsApp", "WhatsApp Business", "Google Maps", "Gmail", "Google", "Chrome", "Camera",
        "Calculator", "Calendar", "Clock", "Contacts", "YouTube", "YouTube Music", "Samsung Notes",
        "Samsung Health", "Settings", "Messages", "Messenger", "Phone", "Phone Clone", "Play Store",
        "Spotify", "Telegram", "Instagram", "Facebook", "Microsoft Teams", "Microsoft Outlook",
        "Microsoft Excel", "Google Drive", "Google Photos", "Gallery", "My Files", "Reel & Sheet",
        "Uber", "Careem", "Radio 9090", "LinkedIn", "PayPal",
        "أذكار المسلم", "القرآن الكريم", "الأهلي موبايل", "مصحف المدينة",
    ).map(::App).sortedWith(compareBy(collator) { it.label })

    private fun ranked(q: String) = Search.rank(apps, q, { it.key }, { it.initials })
    private fun labels(q: String) = ranked(q).map { it.second.label }
    private fun top(q: String) = labels(q).firstOrNull()

    private fun assertTop(q: String, expected: String) =
        assertEquals("top result for \"$q\" (got ${labels(q).take(4)})", expected, top(q))

    // ---- Normaliser -------------------------------------------------------------------

    @Test fun `normalize lowercases and collapses separators to single spaces`() {
        assertEquals("reel sheet", Search.normalize("Reel & Sheet"))
        assertEquals("my files", Search.normalize("  My   Files "))
        assertEquals("a b c", Search.normalize("a-b_c"))
    }

    @Test fun `normalize folds Arabic letter forms and harakat`() {
        assertEquals("اذكار", Search.normalize("أذكار"))
        assertEquals("القران", Search.normalize("القرآن"))
        assertEquals(Search.normalize("مدرسه"), Search.normalize("مدرسة"))
        assertEquals(Search.normalize("مصطفي"), Search.normalize("مصطفى"))
        assertEquals("محمد", Search.normalize("مُحَمَّد"))
        assertEquals("الله", Search.normalize("ٱلله"))
    }

    @Test fun `normalize maps Eastern Arabic and Persian digits`() {
        assertEquals("9090", Search.normalize("٩٠٩٠"))
        assertEquals("123", Search.normalize("۱۲۳"))
    }

    @Test fun `initials cover words and camel-case humps`() {
        fun ini(l: String) = Search.initials(l, Search.normalize(l))
        assertEquals("gm", ini("Google Maps"))
        assertEquals("wb|wab", ini("WhatsApp Business"))
        assertEquals("y|yt", ini("YouTube"))
        assertEquals("ym|ytm", ini("YouTube Music"))
        assertEquals("p|pp", ini("PayPal"))
    }

    // ---- Ranking ----------------------------------------------------------------------

    @Test fun `exact and prefix`() {
        assertTop("chrome", "Chrome")
        assertTop("Chrome", "Chrome")
        assertTop("chr", "Chrome")
        assertTop("phone", "Phone") // exact beats the longer "Phone Clone"
        assertTop("cal", "Calculator") // two prefixes: alphabetical
        assertEquals(listOf("Calculator", "Calendar"), labels("cal").take(2))
    }

    @Test fun `word prefix`() {
        assertTop("maps", "Google Maps")
        assertTop("teams", "Microsoft Teams")
        assertTop("notes", "Samsung Notes")
    }

    @Test fun `initials and acronyms`() {
        assertTop("wb", "WhatsApp Business")
        assertTop("wab", "WhatsApp Business")
        assertTop("yt", "YouTube")
        assertTop("ytm", "YouTube Music")
        assertTop("mt", "Microsoft Teams")
        assertTop("r&s", "Reel & Sheet")
        assertTop("rs", "Reel & Sheet")
    }

    @Test fun `prefix outranks initials`() {
        // "gm" is a prefix of Gmail and the initials of Google Maps: prefix wins, maps next.
        assertEquals(listOf("Gmail", "Google Maps"), labels("gm").take(2))
        // "wa": both WhatsApps by humps; the plain one first.
        assertEquals(listOf("WhatsApp", "WhatsApp Business"), labels("wa").take(2))
    }

    @Test fun `substring and fuzzy`() {
        assertTop("gram", "Instagram") // substring; Telegram also, alphabetical after
        assertTrue(labels("gram").containsAll(listOf("Instagram", "Telegram")))
        assertTop("watsapp", "WhatsApp")
        assertTop("spfy", "Spotify")
    }

    @Test fun `fuzzy hits only appear when nothing matched properly`() {
        // "reel" is also a subsequence of "microsoft excel"; that must not show up.
        assertEquals(listOf("Reel & Sheet"), labels("reel"))
        // With no proper match, fuzzy still rescues a typo.
        assertEquals("WhatsApp", top("watsapp"))
    }

    @Test fun `typos are a last resort`() {
        assertTop("crhome", "Chrome") // swapped letters
        assertTop("instagarm", "Instagram")
        assertTop("whatsapt", "WhatsApp")
        assertTop("gmial", "Gmail")
        assertTop("crhom", "Chrome") // typo while still typing
        assertTrue(ranked("xqzvw").isEmpty())
        // Never mixed into real matches: "cal" has prefix hits, so no typo tier at all.
        assertTrue(ranked("cal").all { it.first < Search.FUZZY })
        // A typo-only single result never auto-launches.
        assertNull(Search.uniqueStrongMatch(ranked("crhome"), "crhome"))
    }

    @Test fun `Arabic queries`() {
        assertTop("اذكار", "أذكار المسلم")
        assertTop("القران", "القرآن الكريم")
        assertTop("الاهلي", "الأهلي موبايل")
        assertTop("مصحف", "مصحف المدينة")
    }

    @Test fun `Eastern Arabic digits find Latin-digit labels`() {
        assertTop("٩٠٩٠", "Radio 9090")
    }

    @Test fun `empty, punctuation-only and no-match queries`() {
        assertEquals(apps.size, ranked("").size)
        assertEquals(apps.size, ranked("  ").size)
        assertEquals(apps.size, ranked("...").size)
        assertTrue(ranked("xyzqv").isEmpty())
    }

    @Test fun `boost reorders within a tier but never across tiers`() {
        val r = Search.rank(apps, "cal", { it.key }, { it.initials }, { if (it.label == "Calendar") 10 else 0 })
        assertEquals("Calendar", r.first().second.label)
        val g = Search.rank(apps, "gm", { it.key }, { it.initials }, { if (it.label == "Google Maps") 99 else 0 })
        assertEquals("Gmail", g.first().second.label) // prefix tier still first
    }

    // ---- Auto-launch eligibility --------------------------------------------------------

    @Test fun `auto-launch needs one strong match of two or more characters`() {
        fun target(q: String) = Search.uniqueStrongMatch(ranked(q), q)?.label
        assertEquals("Spotify", target("spot"))
        assertEquals("Uber", target("uber"))
        assertNull("\"ub\" also hits YouTube by substring", target("ub"))
        assertNull("single letter", target("u"))
        assertNull("several prefix matches", target("cal"))
        assertNull("fuzzy-only single match must not launch", target("spfy"))
        assertNull("no match", target("zzzz"))
        assertEquals("Reel & Sheet", target("reel"))
    }

    // ---- Hidden apps ------------------------------------------------------------------

    private fun visible(hidden: Set<String>, q: String) =
        Search.visible(apps, hidden, q, { it.label }, { it.key }).map { it.label }

    @Test fun `a hidden app is out of the list and of partial matches`() {
        val hidden = setOf("Spotify")
        assertTrue("Spotify" !in visible(hidden, ""))
        assertTrue("Spotify" !in visible(hidden, "spot"))
        assertEquals(apps.size - 1, visible(hidden, "").size)
    }

    @Test fun `typing a hidden app's whole name still finds it`() {
        assertTrue("Spotify" in visible(setOf("Spotify"), "spotify"))
        assertTrue("Spotify" in visible(setOf("Spotify"), "  SPOTIFY "))
        assertTrue("القرآن الكريم" in visible(setOf("القرآن الكريم"), "القران الكريم"))
    }

    @Test fun `nothing hidden leaves the list as it is`() {
        assertEquals(apps.map { it.label }, visible(emptySet(), "x"))
    }
}
