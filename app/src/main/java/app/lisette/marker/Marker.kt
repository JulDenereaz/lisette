package app.lisette.marker

import app.lisette.ocr.OcrLine
import app.lisette.ocr.OcrPoint
import app.lisette.window.WindowRect
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Colours the L-shaped marker can have, as hue ranges in degrees. */
enum class MarkerColour(private val from: Float, private val to: Float) {
    GREEN(85f, 170f),
    BLUE(190f, 255f),

    /** Also covers bright pink. */
    MAGENTA(285f, 350f),
    RED(345f, 15f);

    /** Whether a pixel has this hue and at least [minSaturation], from 0 (grey) to 1. */
    fun matches(argb: Int, minSaturation: Float = SATURATIONS.first()): Boolean {
        val r = argb shr 16 and 0xFF
        val g = argb shr 8 and 0xFF
        val b = argb and 0xFF
        val high = max(r, max(g, b))
        val chroma = high - min(r, min(g, b))
        // Paper, ink, shadow or a pale tint. The stronger the colour, the darker it may be.
        if (high * minSaturation < 14 || chroma < minSaturation * high) return false
        val hue = 60f * when (high) {
            r -> (g - b).toFloat() / chroma + if (g < b) 6 else 0
            g -> (b - r).toFloat() / chroma + 2
            else -> (r - g).toFloat() / chroma + 4
        }
        return if (from < to) hue in from..to else hue >= from || hue <= to
    }
}

/** A small upright colour picture. */
class PixelImage(val width: Int, val height: Int, val argb: IntArray)

/**
 * An L lying on the page: a vertical arm left of the text and a horizontal arm underlining it.
 * Everything is in fractions of the picture's width, measured along the L's own axes, which are
 * turned by [angle] radians. The enclosed text lies right of [left], between [top] and [bottom].
 */
data class Marker(val angle: Double, val left: Float, val top: Float, val right: Float, val bottom: Float) {

    /** Top of the vertical arm, corner and end of the horizontal arm, as x to y in the picture. */
    val outline: List<Pair<Float, Float>>
        get() = listOf(left to top, left to bottom, right to bottom)
            .map { (x, y) -> turn(x, y, -angle).let { it.x to it.y } }

    /** The same L, found in a whole picture of width / height [aspect], in fractions of [window]. */
    fun inside(window: WindowRect, aspect: Float): Marker {
        val origin = turn(window.left, window.top / aspect, angle)
        val scale = window.right - window.left
        return Marker(
            angle,
            left = (left - origin.x) / scale,
            top = (top - origin.y) / scale,
            right = (right - origin.x) / scale,
            bottom = (bottom - origin.y) / scale,
        )
    }

    /** Whether the L lies elsewhere than [other]; about 3 mm in an 18 cm window. */
    fun hasMovedFrom(other: Marker?): Boolean =
        other == null || hypot(left - other.left, bottom - other.bottom) > 0.017f

    /** The [lines] inside the L, found in a picture [width] pixels wide. */
    fun select(lines: List<OcrLine>, width: Int): List<OcrLine> {
        val after = lines.map { it to centre(it, width) }.filter { (_, c) -> c.x > left && c.y < bottom }
        val inside = after.filter { (_, c) -> c.y > top }.map { it.first }
        if (inside.isNotEmpty()) return inside
        // A very short arm still means the line just above the underline.
        val (lowest, centre) = after.maxByOrNull { (_, c) -> c.y } ?: return emptyList()
        return if (bottom - centre.y < 1.5f * lowest.height / width) listOf(lowest) else emptyList()
    }

    private fun centre(line: OcrLine, width: Int): Turned {
        val x = line.corners.map(OcrPoint::x).average().toFloat() / width
        val y = line.corners.map(OcrPoint::y).average().toFloat() / width
        return turn(x, y, angle)
    }
}

/** Finds an L of the given [colour], or null. Logos, stamps and frames do not have its shape. */
fun findMarker(image: PixelImage, colour: MarkerColour): Marker? = lookForMarker(image, colour).marker

/** [colourSeen] without a [marker] means that something has the colour but not the shape. */
class MarkerSearch(val marker: Marker?, val colourSeen: Boolean)

fun lookForMarker(image: PixelImage, colour: MarkerColour): MarkerSearch {
    var best: Fit? = null
    var colourSeen = false
    for (saturation in SATURATIONS) {
        val blobs = blobs(image, colour, saturation)
        if (blobs.isNotEmpty()) colourSeen = true
        val fit = blobs.firstNotNullOfOrNull { fitL(it, image.width) } ?: continue
        if (fit.quality > (best?.quality ?: 0f)) best = fit
        if (fit.quality >= CLEAR_QUALITY) break
    }
    return MarkerSearch(best?.toMarker(image.width), colourSeen)
}

/**
 * From weak to strong. In uneven light the camera tints paper and table in the marker's colour, and
 * only a stricter limit separates them from it. A pale or dimly lit marker needs a weak one.
 */
private val SATURATIONS = listOf(0.35f, 0.5f, 0.65f)

/** An L this clear needs no further search. */
private const val CLEAR_QUALITY = 0.97f

private class Turned(val x: Float, val y: Float)

/** Coordinates along axes turned by [angle]. */
private fun turn(x: Float, y: Float, angle: Double): Turned {
    val c = cos(angle).toFloat()
    val s = sin(angle).toFloat()
    return Turned(x * c + y * s, y * c - x * s)
}

/** Connected areas of the colour, as pixel indexes, largest first. */
private fun blobs(image: PixelImage, colour: MarkerColour, minSaturation: Float): List<IntArray> {
    val open = BooleanArray(image.argb.size) { colour.matches(image.argb[it], minSaturation) }
    val minSize = image.width * image.width / 400
    val found = mutableListOf<IntArray>()
    val stack = IntArray(open.size)
    for (seed in open.indices) {
        if (!open[seed]) continue
        // The stack keeps every visited pixel: those before `next` are done.
        var count = 1
        var next = 0
        stack[0] = seed
        open[seed] = false
        while (next < count) {
            val i = stack[next++]
            val x = i % image.width
            fun visit(j: Int) {
                if (j in open.indices && open[j]) { open[j] = false; stack[count++] = j }
            }
            if (x > 0) visit(i - 1)
            if (x < image.width - 1) visit(i + 1)
            visit(i - image.width)
            visit(i + image.width)
        }
        if (count >= minSize) found += stack.copyOf(count)
    }
    return found.sortedByDescending { it.size }.take(3)
}

private fun fitL(blob: IntArray, width: Int): Fit? {
    var best: Fit? = null
    for (degrees in -20..20) {
        val fit = Fit(blob, width, Math.toRadians(degrees.toDouble()))
        if (fit.quality > (best?.quality ?: 0f)) best = fit
    }
    val l = best ?: return null
    val isL = l.quality >= 0.85f && l.thickness >= 3f &&
        l.right - l.left >= 4 * l.thickness && l.bottom - l.top >= 2 * l.thickness &&
        l.right - l.left >= 0.12f * width
    return l.takeIf { isL }
}

/** How well a [blob] matches an L turned by [angle], in pixels. */
private class Fit(blob: IntArray, width: Int, val angle: Double) {
    val left: Float
    val right: Float
    val top: Float
    val bottom: Float
    val thickness: Float

    /** Share of the blob that lies on the two arms. */
    val quality: Float

    init {
        // A sample is enough for the shape, and keeps this fast on an old phone.
        val step = blob.size / 1500 + 1
        val points = blob.indices.step(step).map { blob[it] }.map { turn((it % width).toFloat(), (it / width).toFloat(), angle) }
        // Ignore a few stray pixels at each end.
        val xs = points.map { it.x }.sorted()
        val ys = points.map { it.y }.sorted()
        val stray = points.size / 500
        left = xs[stray]
        right = xs[xs.lastIndex - stray]
        top = ys[stray]
        bottom = ys[ys.lastIndex - stray]
        // The area of an L is t * (w + h - t).
        val sum = right - left + bottom - top
        thickness = (sum - sqrt(max(0f, sum * sum - 4f * blob.size))) / 2
        val reach = thickness * 1.15f + 1
        quality = points.count { abs(it.x - left) <= reach || abs(it.y - bottom) <= reach }.toFloat() / points.size
    }

    fun toMarker(width: Int) = Marker(
        angle = angle,
        left = (left + thickness / 2) / width,
        top = top / width,
        right = right / width,
        bottom = (bottom - thickness / 2) / width,
    )
}
