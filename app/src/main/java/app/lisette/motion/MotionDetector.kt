package app.lisette.motion

import app.lisette.window.PixelRect
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How much the picture changed, 0 for identical and around 100 for unrelated pages.
 * [recent] compares with a moment ago. [drift] compares with the marked reference frame, wherever
 * they match best within a couple of millimetres, so a nudged stand does not count as moved.
 */
data class Motion(val recent: Float, val drift: Float)

/**
 * Compares small grey images. Cells and smoothing cover a few square millimetres of paper, so sensor
 * noise and slight blur from autofocus average out. Brightness and contrast are normalised, so exposure
 * changes do not count as movement.
 *
 * With [noticeSmallObjects], a marker moved over a resting page counts too, although most of the
 * picture stays the same.
 */
class MotionDetector(
    private val noticeSmallObjects: Boolean = false,
    private val columns: Int = GRID_COLUMNS,
    private val rows: Int = GRID_ROWS,
) {
    private class Frame(val time: Long, val cells: FloatArray)

    private val history = ArrayDeque<Frame>()
    private var reference: FloatArray? = null

    /** Returns null until there is enough history to compare with. */
    fun onFrame(timeMs: Long, cells: FloatArray): Motion? {
        val frame = Frame(timeMs, normalise(smooth(cells)))
        // Keep exactly one frame older than the comparison interval, at the front.
        while (history.size >= 2 && timeMs - history[1].time >= COMPARE_MS) history.removeFirst()
        val earlier = history.firstOrNull()?.takeIf { timeMs - it.time >= COMPARE_MS }
        history.addLast(frame)
        if (earlier == null) return null
        return Motion(
            recent = difference(frame.cells, earlier.cells),
            drift = reference?.let { bestDifference(frame.cells, it) } ?: 0f,
        )
    }

    /** Later drift is measured from the latest frame. */
    fun markReference() {
        reference = history.lastOrNull()?.cells
    }

    fun reset() {
        history.clear()
        reference = null
    }

    /** Average over the neighbouring cells, so that a shift by a fraction of a cell changes little. */
    private fun smooth(cells: FloatArray) = FloatArray(cells.size) { i ->
        val x = i % columns
        val y = i / columns
        var sum = 0f
        var count = 0
        for (ny in max(0, y - 2)..minOf(rows - 1, y + 2)) {
            for (nx in max(0, x - 1)..minOf(columns - 1, x + 1)) {
                sum += cells[ny * columns + nx]
                count++
            }
        }
        sum / count
    }

    private fun normalise(cells: FloatArray): FloatArray {
        val mean = cells.average().toFloat()
        var squares = 0f
        for (cell in cells) squares += (cell - mean) * (cell - mean)
        // The floor keeps the noise of a blank sheet from being blown up into movement.
        val spread = max(sqrt(squares / cells.size), MIN_SPREAD)
        return FloatArray(cells.size) { (cells[it] - mean) / spread }
    }

    private fun bestDifference(a: FloatArray, b: FloatArray): Float {
        var best = Float.MAX_VALUE
        var bestDx = 0
        var bestDy = 0
        for (dy in -MAX_SHIFT_Y..MAX_SHIFT_Y) for (dx in -MAX_SHIFT_X..MAX_SHIFT_X) {
            val difference = difference(a, b, dx, dy)
            if (difference < best) { best = difference; bestDx = dx; bestDy = dy }
        }
        return if (noticeSmallObjects) max(best, LOCAL_WEIGHT * localDifference(a, b, bestDx, bestDy)) else best
    }

    /** Mean difference of the few blocks that changed most. */
    private fun localDifference(a: FloatArray, b: FloatArray, dx: Int, dy: Int): Float {
        val sums = FloatArray((columns / BLOCK) * (rows / BLOCK))
        for (y in max(0, -dy) until minOf(rows, rows - dy)) {
            for (x in max(0, -dx) until minOf(columns, columns - dx)) {
                val block = y / BLOCK * (columns / BLOCK) + x / BLOCK
                sums[block] += abs(a[y * columns + x] - b[(y + dy) * columns + x + dx])
            }
        }
        sums.sortDescending()
        return 100f * sums.take(CHANGED_BLOCKS).sum() / (CHANGED_BLOCKS * BLOCK * BLOCK)
    }

    /** Mean difference where [b], shifted by whole cells, overlaps [a]. */
    private fun difference(a: FloatArray, b: FloatArray, dx: Int = 0, dy: Int = 0): Float {
        var sum = 0f
        for (y in max(0, -dy) until minOf(rows, rows - dy)) {
            for (x in max(0, -dx) until minOf(columns, columns - dx)) {
                sum += abs(a[y * columns + x] - b[(y + dy) * columns + x + dx])
            }
        }
        return 100f * sum / ((rows - abs(dy)) * (columns - abs(dx)))
    }

    private companion object {
        const val COMPARE_MS = 200L
        const val MIN_SPREAD = 6f

        // Blocks of about 15 x 7 mm. A nudged page changes all of them a little, a marker a few a lot.
        const val BLOCK = 12
        const val CHANGED_BLOCKS = 5
        const val LOCAL_WEIGHT = 0.5f

        // In cells: about 2.5 mm each way.
        const val MAX_SHIFT_X = 2
        const val MAX_SHIFT_Y = 4
    }
}

// Rows are finer than columns because lines of text change fastest from top to bottom.
const val GRID_COLUMNS = 144
const val GRID_ROWS = 96

/** Averages the brightness (0..255) of [area] into a [columns] x [rows] grid. */
fun sampleGrid(
    luma: ByteBuffer,
    rowStride: Int,
    area: PixelRect,
    columns: Int = GRID_COLUMNS,
    rows: Int = GRID_ROWS,
): FloatArray {
    val source = luma.duplicate()
    val line = ByteArray(area.width)
    val sums = IntArray(columns * rows)
    val counts = IntArray(columns * rows)
    for (y in 0 until area.height) {
        source.position((area.top + y) * rowStride + area.left)
        source.get(line)
        val rowStart = y * rows / area.height * columns
        for (x in line.indices) {
            val cell = rowStart + x * columns / area.width
            sums[cell] += line[x].toInt() and 0xFF
            counts[cell]++
        }
    }
    return FloatArray(sums.size) { if (counts[it] == 0) 0f else sums[it].toFloat() / counts[it] }
}
