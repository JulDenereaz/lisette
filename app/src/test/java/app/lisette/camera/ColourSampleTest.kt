package app.lisette.camera

import app.lisette.marker.MarkerColour
import app.lisette.window.WindowRect
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class ColourSampleTest {
    /** A grey 80 x 60 frame whose top left quarter is green, with padded rows and interleaved U and V. */
    private fun greenCorner(rotation: Int): List<Boolean> {
        val luma = ByteArray(96 * 60) { 120 }
        val chroma = ByteArray(96 * 30) { 128.toByte() }
        for (y in 0 until 15) for (x in 0 until 20) {
            chroma[y * 96 + 2 * x] = 90
            chroma[y * 96 + 2 * x + 1] = 80
        }
        val image = sampleColour(
            Plane(ByteBuffer.wrap(luma), 96, 1),
            Plane(ByteBuffer.wrap(chroma), 96, 2),
            Plane(ByteBuffer.wrap(chroma, 1, chroma.size - 1).slice(), 96, 2),
            80, 60, rotation, WindowRect(0f, 0f, 1f, 1f), maxWidth = 40,
        )
        assertEquals(40, image.width)
        fun green(x: Int, y: Int) = MarkerColour.GREEN.matches(image.argb[y * image.width + x])
        val right = image.width - 3
        val bottom = image.height - 3
        return listOf(green(2, 2), green(right, 2), green(right, bottom), green(2, bottom))
    }

    /** Corners are listed clockwise, so each quarter turn moves the green one a place on. */
    @Test fun keepsColourAndTurnsUpright() {
        for ((place, rotation) in listOf(0, 90, 180, 270).withIndex()) {
            assertEquals("$rotation", List(4) { it == place }, greenCorner(rotation))
        }
    }
}
