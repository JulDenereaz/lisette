package app.lisette.camera

import app.lisette.marker.PixelImage
import app.lisette.window.WindowRect
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** One plane of a YUV_420_888 camera frame. */
class Plane(val buffer: ByteBuffer, val rowStride: Int, val pixelStride: Int) {
    fun at(x: Int, y: Int): Int = buffer.get(y * rowStride + x * pixelStride).toInt() and 0xFF
}

/** Small upright colour copy of [window] from a [width] x [height] frame, at most [maxWidth] wide. */
fun sampleColour(
    luma: Plane, u: Plane, v: Plane, width: Int, height: Int,
    rotationDegrees: Int, window: WindowRect, maxWidth: Int,
): PixelImage {
    val area = window.beforeRotation(rotationDegrees).toPixels(width, height)
    val sideways = rotationDegrees % 180 != 0
    val uprightWidth = if (sideways) area.height else area.width
    val uprightHeight = if (sideways) area.width else area.height
    val outWidth = minOf(maxWidth, uprightWidth)
    val outHeight = (uprightHeight * outWidth.toFloat() / uprightWidth).roundToInt().coerceAtLeast(1)
    return PixelImage(outWidth, outHeight, IntArray(outWidth * outHeight) { i ->
        val fx = (i % outWidth + 0.5f) / outWidth
        val fy = (i / outWidth + 0.5f) / outHeight
        val (sx, sy) = when (rotationDegrees) {
            90 -> fy to 1 - fx
            180 -> 1 - fx to 1 - fy
            270 -> 1 - fy to fx
            else -> fx to fy
        }
        val x = area.left + (sx * area.width).toInt().coerceIn(0, area.width - 1)
        val y = area.top + (sy * area.height).toInt().coerceIn(0, area.height - 1)
        toArgb(luma.at(x, y), u.at(x / 2, y / 2) - 128, v.at(x / 2, y / 2) - 128)
    })
}

private fun toArgb(y: Int, u: Int, v: Int): Int {
    fun channel(value: Float) = value.roundToInt().coerceIn(0, 255)
    val r = channel(y + 1.402f * v)
    val g = channel(y - 0.344f * u - 0.714f * v)
    val b = channel(y + 1.772f * u)
    return 0xFF shl 24 or (r shl 16) or (g shl 8) or b
}
