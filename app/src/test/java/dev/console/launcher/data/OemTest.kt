package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OemTest {
    @Test
    fun samsungAndPixelHaveNoAutostartLine() {
        assertNull(Oem.autostartBrand("samsung", "samsung"))
        assertNull(Oem.autostartBrand("Google", "google"))
        assertNull(Oem.autostartBrand("motorola", "motorola"))
    }

    @Test
    fun makersWithAnAutostartSwitch() {
        assertEquals(Oem.Brand.XIAOMI, Oem.autostartBrand("Xiaomi", "Redmi"))
        assertEquals(Oem.Brand.XIAOMI, Oem.autostartBrand("Xiaomi", "POCO"))
        assertEquals(Oem.Brand.OPPO, Oem.autostartBrand("realme", "realme"))
        assertEquals(Oem.Brand.OPPO, Oem.autostartBrand("OnePlus", "OnePlus"))
        assertEquals(Oem.Brand.VIVO, Oem.autostartBrand("vivo", "iQOO"))
        assertEquals(Oem.Brand.HUAWEI, Oem.autostartBrand("HUAWEI", "HUAWEI"))
        assertEquals(Oem.Brand.HONOR, Oem.autostartBrand("HONOR", "HONOR"))
    }

    @Test
    fun everyBrandHasAScreen() {
        Oem.Brand.entries.forEach { assertTrue(it.name, Oem.autostartScreens(it).isNotEmpty()) }
    }
}
