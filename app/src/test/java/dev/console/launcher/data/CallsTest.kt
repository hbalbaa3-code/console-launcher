package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallsTest {
    @Test fun `call commands in English and Arabic`() {
        assertEquals(Command.Call("ahmed"), Commands.parse("call ahmed"))
        assertEquals(Command.Call("Ahmed Ali"), Commands.parse("Call Ahmed Ali"))
        assertEquals(Command.Call("0100 123 4567"), Commands.parse("call 0100 123 4567"))
        assertEquals(Command.Call("احمد"), Commands.parse("اتصل احمد"))
        assertEquals(Command.Call("بأحمد"), Commands.parse("اتصل بأحمد")) // ب handled when matching
        assertEquals(Command.Call("ماما"), Commands.parse("كلم ماما"))
        assertEquals(Command.Call(""), Commands.parse("call "))
    }

    @Test fun `apps starting with call stay app searches`() {
        assertNull(Commands.parse("call"))
        assertNull(Commands.parse("caller id"))
        assertNull(Commands.parse("calculator"))
    }

    @Test fun `numbers versus names`() {
        assertTrue(Calls.isNumber("0100 123 4567"))
        assertTrue(Calls.isNumber("+20 (100) 123-4567"))
        assertTrue(Calls.isNumber("٠١٠٠١٢٣٤٥٦٧"))
        assertTrue(Calls.isNumber("911"))
        assertFalse(Calls.isNumber("ahmed"))
        assertFalse(Calls.isNumber("12"))
        assertEquals("+201001234567", Calls.dialable("+20 (100) 123-4567"))
        assertEquals("01001234567", Calls.dialable("٠١٠٠١٢٣٤٥٦٧"))
    }

    @Test fun `contacts ranked like apps, Arabic-aware, duplicates merged`() {
        val book = listOf(
            PhoneEntry("Ahmed Ali", "0100 111 2222", "Mobile"),
            PhoneEntry("Ahmed Ali", "01001112222", "Mobile"), // same number, other format
            PhoneEntry("Ahmed Ali", "02 2345 6789", "Work"),
            PhoneEntry("Mahmoud Ahmed", "0111 333 4444", "Mobile"),
            PhoneEntry("أحمد سمير", "0122 555 6666", "Mobile"),
            PhoneEntry("Mom", "0100 999 0000", "Mobile"),
        )
        val ahmed = Calls.match(book, "ahmed")
        assertEquals("Ahmed Ali", ahmed.first().name) // prefix before word prefix
        assertEquals(2, ahmed.count { it.name == "Ahmed Ali" }) // two distinct numbers
        assertEquals("Mahmoud Ahmed", ahmed.last().name)
        assertEquals("أحمد سمير", Calls.match(book, "احمد").first().name)
        assertEquals("أحمد سمير", Calls.match(book, "بأحمد").first().name) // "اتصل بأحمد"
        assertEquals("Mom", Calls.match(book, "mom").single().name)
        assertEquals("Ahmed Ali", Calls.match(book, "aa").first().name) // initials
        assertTrue(Calls.match(book, "zzz").isEmpty())
    }

    @Test fun `typed digits find the contact, however either number is written`() {
        val book = listOf(
            PhoneEntry("Ahmed Ali", "+20 100 111 2222", "Mobile"),
            PhoneEntry("Ahmed Ali", "0100 111 2222", "Mobile"), // same number again
            PhoneEntry("Office", "02 2345 6789", "Work"),
            PhoneEntry("Mom", "0100 999 0000", "Mobile"),
        )
        assertEquals("Ahmed Ali", Calls.matchNumber(book, "0100111", "20").single().name)
        assertEquals("Ahmed Ali", Calls.matchNumber(book, "+20100111", "20").single().name)
        assertEquals("Ahmed Ali", Calls.matchNumber(book, "00201001112222", "20").single().name)
        assertEquals("Office", Calls.matchNumber(book, "2345", "20").single().name) // middle digits
        assertEquals(listOf("Ahmed Ali", "Mom"), Calls.matchNumber(book, "0100", "20").map { it.name })
        assertTrue(Calls.matchNumber(book, "01", "20").isEmpty()) // under 3 digits
        assertTrue(Calls.matchNumber(book, "777", "20").isEmpty())
    }

    @Test fun `number queries`() {
        assertTrue(Calls.isNumberQuery("0100 123"))
        assertTrue(Calls.isNumberQuery("911"))
        assertFalse("FM 90.1 is not a phone number", Calls.isNumberQuery("90.1"))
        assertFalse(Calls.isNumberQuery("12"))
        assertEquals("201001112222", Calls.canonical("0100 111 2222", "20"))
        assertEquals("201001112222", Calls.canonical("+20 100 111 2222", "20"))
        assertEquals("201001112222", Calls.canonical("0020 100 111 2222", "20"))
    }

    @Test fun `a weak whole-word hit never beats the name without the glued ba`() {
        val book = listOf(
            PhoneEntry("بلال محمد", "0100 111 2222", "Mobile"),
            PhoneEntry("أحمد سمير", "0122 555 6666", "Mobile"),
        )
        val ranked = Calls.matchRanked(book, "بأحمد")
        assertEquals("أحمد سمير", ranked.first().second.name)
        assertEquals("أحمد سمير", Calls.directTarget(ranked)?.name)
    }

    @Test fun `Enter rings straight away only for one clear contact with one number`() {
        val book = listOf(
            PhoneEntry("Ahmed Ali", "0100 111 2222", "Mobile"),
            PhoneEntry("Ahmed Ali", "02 2345 6789", "Work"),
            PhoneEntry("Ahmed Samir", "0122 555 6666", "Mobile"),
            PhoneEntry("Mom", "0100 999 0000", "Mobile"),
            PhoneEntry("Sara", "0111 000 1111", "Mobile"),
            PhoneEntry("Sara", "0111 000 2222", "Work", primary = true),
        )
        assertEquals("0100 999 0000", Calls.directTarget(Calls.matchRanked(book, "mom"))?.number)
        assertNull(Calls.directTarget(Calls.matchRanked(book, "ahmed"))) // two people
        assertNull(Calls.directTarget(Calls.matchRanked(book, "ahmed ali"))) // two numbers, no default
        assertEquals("0111 000 2222", Calls.directTarget(Calls.matchRanked(book, "sara"))?.number) // the default
        assertNull(Calls.directTarget(Calls.matchRanked(book, "mm"))) // only a loose match
    }

    @Test fun `only a full number rings straight away`() {
        assertTrue(Calls.isFullNumber("0100 123 4567"))
        assertTrue(Calls.isFullNumber("03 4851234"))
        assertFalse(Calls.isFullNumber("0100"))
        assertFalse(Calls.isFullNumber("122"))
    }
}
