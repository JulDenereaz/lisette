package app.lisette.motion

import app.lisette.reader.ReadingConfig
import app.lisette.window.PixelRect
import java.nio.ByteBuffer
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses a drawn page at the real scale: 640 px for 19.7 cm, so about 3.2 px per mm. */
class MotionDetectorTest {
    private val config = ReadingConfig()
    private val width = 640
    private val height = 480
    private val area = PixelRect(28, 140, 612, 340)

    /** Letters of about 2 mm in words of random length, on lines 5 mm apart. */
    private val page = Array(1200) { FloatArray(1200) { 200f } }.also { page ->
        val random = Random(1)
        for (line in 0 until 1200 step 16) {
            var x = random.nextInt(40)
            val end = 1200 - random.nextInt(300)
            while (x < end) {
                val word = 2 + random.nextInt(9)
                repeat(word) {
                    for (dy in 4 until 11) for (dx in 0 until 5) {
                        if (x + dx < 1200 && random.nextInt(100) < 45) page[line + dy][x + dx] = 50f
                    }
                    x += 6
                }
                x += 6
            }
        }
    }

    private fun frame(dx: Int = 0, dy: Int = 0, gain: Float = 1f, offset: Float = 0f, seed: Int = 0): FloatArray {
        val random = Random(seed)
        val bytes = ByteArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val value = page[y + 200 + dy][x + 200 + dx] * gain + offset + random.nextInt(-8, 9)
            bytes[y * width + x] = value.toInt().coerceIn(0, 255).toByte()
        }
        return sampleGrid(ByteBuffer.wrap(bytes), width, area)
    }

    private fun drift(to: FloatArray, from: FloatArray = frame()): Float {
        val detector = MotionDetector()
        detector.onFrame(0, from)
        detector.markReference()
        return detector.onFrame(300, to)!!.drift
    }

    private fun assertStill(score: Float) = assertTrue("$score", score < config.stillThreshold)
    private fun assertMoved(score: Float) = assertTrue("$score", score > config.moveThreshold)

    @Test fun noiseIsStill() = assertStill(drift(frame(seed = 1)))
    @Test fun exposureChangeIsStill() = assertStill(drift(frame(gain = 0.7f, offset = 20f, seed = 1)))

    @Test fun nudgeOfTwoMillimetresDoesNotStopSpeech() {
        val scores = (-6..6).flatMap { listOf(drift(frame(dx = it, seed = 1)), drift(frame(dy = it, seed = 1))) }
        println("nudges $scores")
        val worst = scores.max()
        assertTrue("$worst", worst < config.moveThreshold)
    }

    @Test fun movingToTheNextLinesIsMovement() {
        val scores = (1..5).map { drift(frame(dy = 16 * it, seed = 1)) } + drift(frame(dx = 32, seed = 1))
        println("moves $scores")
        scores.forEach(::assertMoved)
    }
    /** The page with an L of 110 x 40 mm and 8 mm wide, its corner at ([x], [y]) in the area. */
    private fun withMarker(x: Int, y: Int, dx: Int = 0, dy: Int = 0, seed: Int = 0): FloatArray {
        val random = Random(seed)
        val bytes = ByteArray(width * height)
        for (py in 0 until height) for (px in 0 until width) {
            val mx = px + dx - area.left - x
            val my = area.top + y - py - dy
            val onMarker = mx in 0..350 && my in 0..26 || mx in 0..26 && my in 0..128
            val value = (if (onMarker) 125f else page[py + 200 + dy][px + 200 + dx]) + random.nextInt(-8, 9)
            bytes[py * width + px] = value.toInt().toByte()
        }
        return sampleGrid(ByteBuffer.wrap(bytes), width, area)
    }

    private fun markerDrift(to: FloatArray, from: FloatArray): Float {
        val detector = MotionDetector(noticeSmallObjects = true)
        detector.onFrame(0, from)
        detector.markReference()
        return detector.onFrame(300, to)!!.drift
    }

    @Test fun markerMovedByALineIsMovementButNudgesAreNot() {
        val start = withMarker(60, 150)
        val moves = listOf(withMarker(60, 166, seed = 1), withMarker(60, 134, seed = 1), withMarker(80, 150, seed = 1), frame(seed = 1))
            .map { markerDrift(it, start) }
        val nudges = (-6..6).flatMap {
            listOf(
                markerDrift(withMarker(60, 150, dx = it, seed = 1), start), markerDrift(withMarker(60, 150, dy = it, seed = 1), start),
                markerDrift(frame(dx = it, seed = 1), frame()), markerDrift(frame(dy = it, seed = 1), frame()),
            )
        }
        println("marker moves $moves")
        println("marker nudges max ${nudges.max()} still ${markerDrift(withMarker(60, 150, seed = 1), start)}")
        moves.forEach(::assertMoved)
        assertTrue("${nudges.max()}", nudges.max() < config.moveThreshold)
    }

    @Test fun blankSheetIsStill() {
        val random = Random(3)
        fun blank() = FloatArray(GRID_COLUMNS * GRID_ROWS) { 180f + random.nextFloat() }
        assertStill(drift(blank(), blank()))
    }

    @Test fun recentComparesWithAMomentAgo() {
        val detector = MotionDetector()
        assertNull(detector.onFrame(0, frame()))
        assertNull(detector.onFrame(100, frame()))
        assertMoved(detector.onFrame(200, frame(dy = 40))!!.recent)
        assertStill(detector.onFrame(450, frame(dy = 40, seed = 1))!!.recent)
    }

    @Test fun samplesOnlyTheAreaAndSkipsRowPadding() {
        // 4 x 2 image with a row stride of 6; the area is its right half.
        val luma = byteArrayOf(9, 9, 10, 20, 99, 99, 9, 9, 30, -56, 99, 99)
        val grid = sampleGrid(ByteBuffer.wrap(luma), 6, PixelRect(2, 0, 4, 2), columns = 2, rows = 2)
        assertArrayEquals(floatArrayOf(10f, 20f, 30f, 200f), grid, 0f)
        assertEquals(4, grid.size)
    }
}
