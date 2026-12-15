package dev.console.launcher.ui

import dev.console.launcher.data.BatteryReading
import dev.console.launcher.data.NetKind
import dev.console.launcher.data.NetReading
import dev.console.launcher.data.StorageReading
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandAndStatusTest {

    @Test fun `app rows flip only when the thumb is away from where reading starts`() {
        assertTrue(thumbFlip(handRight = true, readingRtl = false, thumbList = true)) // English, right hand
        assertFalse(thumbFlip(handRight = true, readingRtl = true, thumbList = true)) // Arabic, right hand
        assertTrue(thumbFlip(handRight = false, readingRtl = true, thumbList = true)) // Arabic, left hand
        assertFalse(thumbFlip(handRight = false, readingRtl = false, thumbList = true))
        assertFalse(thumbFlip(handRight = true, readingRtl = false, thumbList = false))
    }

    private val fine = BatteryReading(percent = 80, charging = false, full = false)
    private val roomy = StorageReading(freeBytes = 60_000_000_000L, totalBytes = 128_000_000_000L)
    private val online = NetReading(NetKind.WIFI, validated = true, metered = false)

    @Test fun `the quiet status line shows nothing while all is well`() {
        listOf("power", "storage", "network").forEach { assertFalse(it, statusNeedsYou(it, fine, roomy, online)) }
    }

    @Test fun `the quiet status line shows what needs you`() {
        assertTrue(statusNeedsYou("power", fine.copy(percent = LOW_BATTERY), roomy, online))
        assertFalse(statusNeedsYou("power", fine.copy(percent = 10, charging = true), roomy, online))
        assertTrue(statusNeedsYou("storage", fine, StorageReading(1_000_000_000L, 128_000_000_000L), online))
        assertTrue(statusNeedsYou("network", fine, roomy, NetReading(NetKind.NONE, validated = false, metered = false)))
        assertTrue(statusNeedsYou("network", fine, roomy, online.copy(validated = false)))
    }

    @Test fun `readings not in yet need nothing`() {
        listOf("power", "storage", "network").forEach { assertFalse(it, statusNeedsYou(it, null, null, null)) }
    }
}
