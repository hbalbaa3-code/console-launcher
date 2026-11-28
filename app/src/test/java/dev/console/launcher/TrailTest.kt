package dev.console.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TrailTest {
    private val at = LocalDateTime.of(2026, 11, 13, 7, 5, 9)

    @Test fun formatsTimeThenAction() = assertEquals("11-13 07:05:09  open drawer", Trail.line(at, "open drawer"))

    @Test fun staysOnOneLine() {
        val l = Trail.line(at, "a\nb\tc")
        assertFalse(l.contains('\n')); assertFalse(l.contains('\t'))
        assertTrue(l.endsWith("a b c"))
    }

    @Test fun capsLongActions() = assertEquals(16 + 120, Trail.line(at, "x".repeat(500)).length)
}
