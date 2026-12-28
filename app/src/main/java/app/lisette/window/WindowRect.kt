package app.lisette.window

import kotlin.math.roundToInt

enum class Corner(val isLeft: Boolean, val isTop: Boolean) {
    TOP_LEFT(true, true),
    TOP_RIGHT(false, true),
    BOTTOM_LEFT(true, false),
    BOTTOM_RIGHT(false, false),
}

/** Whole pixels; [right] and [bottom] are exclusive. */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * The stand's window as fractions (0..1) of the upright camera image. Preview and photo cover
 * the same field of view, so the same fractions apply to both, whatever their resolutions.
 */
data class WindowRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {

    val isValid: Boolean
        get() = left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right - left >= MIN_SIZE - EPSILON && bottom - top >= MIN_SIZE - EPSILON

    fun x(corner: Corner): Float = if (corner.isLeft) left else right
    fun y(corner: Corner): Float = if (corner.isTop) top else bottom

    /** Moves one corner, staying inside the image and never collapsing or flipping. */
    fun withCorner(corner: Corner, x: Float, y: Float): WindowRect = copy(
        left = if (corner.isLeft) x.coerceIn(0f, right - MIN_SIZE) else left,
        right = if (corner.isLeft) right else x.coerceIn(left + MIN_SIZE, 1f),
        top = if (corner.isTop) y.coerceIn(0f, bottom - MIN_SIZE) else top,
        bottom = if (corner.isTop) bottom else y.coerceIn(top + MIN_SIZE, 1f),
    )

    /**
     * The same area in an image that is not upright yet, where [rotationDegrees] is the
     * clockwise rotation that would make it upright.
     */
    fun beforeRotation(rotationDegrees: Int): WindowRect = when (rotationDegrees) {
        0 -> this
        90 -> WindowRect(top, 1f - right, bottom, 1f - left)
        180 -> WindowRect(1f - right, 1f - bottom, 1f - left, 1f - top)
        270 -> WindowRect(1f - bottom, left, 1f - top, right)
        else -> throw IllegalArgumentException("Rotation $rotationDegrees")
    }

    fun toPixels(width: Int, height: Int) = PixelRect(
        left = (left * width).roundToInt().coerceIn(0, width - 1),
        top = (top * height).roundToInt().coerceIn(0, height - 1),
        right = (right * width).roundToInt().coerceIn(1, width),
        bottom = (bottom * height).roundToInt().coerceIn(1, height),
    )

    companion object {
        private const val MIN_SIZE = 0.1f
        private const val EPSILON = 1e-4f

        /** The whole image. */
        val FULL = WindowRect(0f, 0f, 1f, 1f)

        // Planned stand: 18 x 6 cm window, seen in a 19.7 x 14.8 cm field from 15 cm above.
        val DEFAULT = centred(widthFraction = 18f / 19.7f, heightFraction = 6f / 14.8f)

        private fun centred(widthFraction: Float, heightFraction: Float) = WindowRect(
            (1f - widthFraction) / 2f,
            (1f - heightFraction) / 2f,
            (1f + widthFraction) / 2f,
            (1f + heightFraction) / 2f,
        )
    }
}

/** Where an image of the given width/height [aspect] lands when fitted and centred in a view. */
data class FittedImage(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun toViewX(fraction: Float): Float = left + fraction * width
    fun toViewY(fraction: Float): Float = top + fraction * height
    fun toFractionX(viewX: Float): Float = (viewX - left) / width
    fun toFractionY(viewY: Float): Float = (viewY - top) / height
}

fun fitCentre(viewWidth: Int, viewHeight: Int, aspect: Float): FittedImage {
    val width = minOf(viewWidth.toFloat(), viewHeight * aspect)
    val height = width / aspect
    return FittedImage((viewWidth - width) / 2f, (viewHeight - height) / 2f, width, height)
}
