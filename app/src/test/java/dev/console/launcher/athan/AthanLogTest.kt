package dev.console.launcher.athan

import dev.console.launcher.data.Prayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AthanLogTest {
    @Test fun `events round-trip, even with a separator in the text`() {
        val e = AthanLog.Event(1_700_000_000_000L, AthanLog.Kind.SKIPPED, Prayer.FAJR, "PHONE ON SILENT | NOTICE")
        val back = AthanLog.Event.decode(e.encode())!!
        assertEquals(e.at, back.at)
        assertEquals(AthanLog.Kind.SKIPPED, back.kind)
        assertEquals(Prayer.FAJR, back.prayer)
        assertEquals("PHONE ON SILENT / NOTICE", back.detail)
        val noPrayer = AthanLog.Event.decode(AthanLog.Event(1L, AthanLog.Kind.FAILED, null, "X").encode())!!
        assertNull(noPrayer.prayer)
        assertNull(AthanLog.Event.decode("garbage"))
    }

    @Test fun `keeps the newest events only`() {
        var list = emptyList<AthanLog.Event>()
        repeat(50) { list = AthanLog.appended(list, AthanLog.Event(it.toLong(), AthanLog.Kind.ARMED, Prayer.ASR, "")) }
        assertEquals(AthanLog.MAX, list.size)
        assertEquals(49L, list.last().at)
        assertEquals(10L, list.first().at)
    }

    @Test fun `lateness`() {
        assertEquals("ON TIME", AthanLog.lateness(0, 59_000))
        assertEquals("3 MIN LATE", AthanLog.lateness(0, 3 * 60_000 + 5_000))
    }
}
