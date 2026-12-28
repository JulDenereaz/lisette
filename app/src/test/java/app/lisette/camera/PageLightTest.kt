package app.lisette.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLightTest {
    private fun lux(secondsInverse: Int, iso: Float) = estimateLux(1_000_000_000L / secondsInverse, iso, 1.6f)

    @Test fun estimatesFromExposure() = assertEquals(320f, lux(100, 200f)!!, 1f)

    @Test fun onlyDarkPagesNeedTheLamp() {
        assertFalse(needsLamp(lux(100, 100f))) // Daylight indoors.
        assertFalse(needsLamp(lux(50, 400f))) // Desk lamp.
        assertTrue(needsLamp(lux(25, 1600f))) // Dim corner.
    }

    @Test fun unknownLightKeepsTheLampOff() {
        assertNull(estimateLux(0, 100f, 1.6f))
        assertNull(estimateLux(1_000, 0f, 1.6f))
        assertFalse(needsLamp(null))
    }
}
