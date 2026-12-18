package dev.console.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bearings checked against published qibla directions for each city. */
class QiblaTest {

    @Test fun cairo() {
        assertEquals(136.1, Qibla.bearing(30.0444, 31.2357), 0.2)
        assertEquals(1287.0, Qibla.distanceKm(30.0444, 31.2357), 5.0)
    }

    @Test fun london() = assertEquals(119.0, Qibla.bearing(51.5074, -0.1278), 0.2)

    @Test fun newYork() = assertEquals(58.5, Qibla.bearing(40.7128, -74.0060), 0.2)

    @Test fun jakartaFacesWestNorthWest() = assertEquals(295.2, Qibla.bearing(-6.2088, 106.8456), 0.2)

    @Test fun atTheKaabaTheDistanceIsZero() = assertEquals(0.0, Qibla.distanceKm(Qibla.KAABA_LAT, Qibla.KAABA_LNG), 0.01)

    @Test fun turnTakesTheShortWayRound() {
        assertEquals(10.0, Qibla.turn(350.0, 0.0), 1e-9)
        assertEquals(-10.0, Qibla.turn(10.0, 0.0), 1e-9)
        assertEquals(180.0, Qibla.turn(0.0, 180.0), 1e-9)
        assertEquals(-90.0, Qibla.turn(226.0, 136.0), 1e-9)
    }

    @Test fun facingAllowsFiveDegrees() {
        assertTrue(Qibla.facing(131.5, 136.0))
        assertTrue(Qibla.facing(141.0, 136.0))
        assertFalse(Qibla.facing(142.0, 136.0))
        assertTrue(Qibla.facing(358.0, 2.0))
    }

    @Test fun roundingForDisplay() {
        assertEquals(287, Qibla.roundedKm(287.4))
        assertEquals(1290, Qibla.roundedKm(1287.2))
        assertEquals(10310, Qibla.roundedKm(10306.3))
    }

    @Test
    fun trueNorthAddsTheDeclination() {
        // Alexandria: magnetic north about 5° east of true north, so a magnetic 130° is a true 135°.
        assertEquals(135.0, Qibla.trueHeading(130.0, 5.0), 1e-9)
        // West declination, and wrapping past 0° and 360°.
        assertEquals(357.0, Qibla.trueHeading(2.0, -5.0), 1e-9)
        assertEquals(3.0, Qibla.trueHeading(358.0, 5.0), 1e-9)
        assertEquals(10.0, Qibla.trueHeading(-170.0, 180.0), 1e-9)
    }
}
