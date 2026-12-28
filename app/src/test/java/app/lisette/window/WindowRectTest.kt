package app.lisette.window

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowRectTest {
    private val window = WindowRect(0.1f, 0.2f, 0.5f, 0.8f)

    private fun assertClose(expected: WindowRect, actual: WindowRect) {
        for (corner in Corner.entries) {
            assertEquals(expected.x(corner), actual.x(corner), 1e-5f)
            assertEquals(expected.y(corner), actual.y(corner), 1e-5f)
        }
    }

    @Test fun defaultIsValid() = assertTrue(WindowRect.DEFAULT.isValid)

    @Test fun missingSettingsAreInvalid() = assertFalse(WindowRect(-1f, -1f, -1f, -1f).isValid)

    @Test fun movesOnlyTheDraggedCorner() =
        assertClose(WindowRect(0.1f, 0.3f, 0.6f, 0.8f), window.withCorner(Corner.TOP_RIGHT, 0.6f, 0.3f))

    @Test fun cornerStaysInsideAndNeverCrosses() {
        assertClose(WindowRect(0f, 0f, 0.5f, 0.8f), window.withCorner(Corner.TOP_LEFT, -3f, -3f))
        for (corner in Corner.entries) for (x in listOf(-1f, 0f, 1f, 2f)) for (y in listOf(-1f, 0f, 1f, 2f)) {
            assertTrue("$corner $x $y", window.withCorner(corner, x, y).isValid)
        }
    }

    @Test fun mapsBackThroughRotation() {
        assertClose(WindowRect(0.2f, 0.5f, 0.8f, 0.9f), window.beforeRotation(90))
        assertClose(WindowRect(0.5f, 0.2f, 0.9f, 0.8f), window.beforeRotation(180))
        assertClose(WindowRect(0.2f, 0.1f, 0.8f, 0.5f), window.beforeRotation(270))
        assertClose(window, window.beforeRotation(90).beforeRotation(270))
    }

    @Test fun convertsToPixels() =
        assertEquals(PixelRect(400, 600, 2000, 2400), window.toPixels(4000, 3000))

    @Test fun fitsImageWithSideOrTopBars() {
        assertEquals(FittedImage(100f, 0f, 400f, 300f), fitCentre(600, 300, 4f / 3f))
        assertEquals(FittedImage(0f, 50f, 400f, 300f), fitCentre(400, 400, 4f / 3f))
    }

    @Test fun viewCoordinatesRoundTrip() {
        val image = fitCentre(600, 300, 4f / 3f)
        assertEquals(300f, image.toViewX(0.5f), 1e-3f)
        assertEquals(0.25f, image.toFractionX(image.toViewX(0.25f)), 1e-5f)
        assertEquals(0.25f, image.toFractionY(image.toViewY(0.25f)), 1e-5f)
    }
}
