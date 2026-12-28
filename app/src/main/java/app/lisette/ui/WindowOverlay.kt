package app.lisette.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import app.lisette.marker.Marker
import app.lisette.window.Corner
import app.lisette.window.WindowRect
import app.lisette.window.fitCentre
import kotlin.math.hypot

/** Draws the reading window over the preview and, while [editing], lets its corners be dragged. */
class WindowOverlay(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var window = WindowRect.DEFAULT
        set(value) { field = value; invalidate() }
    var editing = false
        set(value) { field = value; dragged = null; invalidate() }

    /** The L to draw inside the window, or null. */
    var marker: Marker? = null
        set(value) { field = value; invalidate() }

    /** Width / height of the upright camera image; null until the camera runs. */
    var imageAspect: Float? = null
        set(value) { field = value; invalidate() }

    private val density = resources.displayMetrics.density
    private val shade = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW }

    private val markerPaint = MarkerPaint(5 * density)

    private var dragged: Corner? = null

    // From finger to corner, so the corner does not jump under the finger when grabbed.
    private var offsetX = 0f
    private var offsetY = 0f

    override fun onDraw(canvas: Canvas) {
        val image = fitCentre(width, height, imageAspect ?: return)
        val left = image.toViewX(window.left)
        val top = image.toViewY(window.top)
        val right = image.toViewX(window.right)
        val bottom = image.toViewY(window.bottom)
        val imageRight = image.left + image.width
        val imageBottom = image.top + image.height
        canvas.drawRect(image.left, image.top, imageRight, top, shade)
        canvas.drawRect(image.left, bottom, imageRight, imageBottom, shade)
        canvas.drawRect(image.left, top, left, bottom, shade)
        canvas.drawRect(right, top, imageRight, bottom, shade)
        canvas.drawRect(left, top, right, bottom, border)
        marker?.let { markerPaint.draw(canvas, it, left, top, right - left) }
        if (editing) {
            for (corner in Corner.entries) {
                canvas.drawCircle(
                    image.toViewX(window.x(corner)), image.toViewY(window.y(corner)), 10 * density, handle,
                )
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // Dragging corners has no click equivalent.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val aspect = imageAspect
        if (!editing || aspect == null) return false
        val image = fitCentre(width, height, aspect)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fun dx(c: Corner) = image.toViewX(window.x(c)) - event.x
                fun dy(c: Corner) = image.toViewY(window.y(c)) - event.y
                dragged = Corner.entries.minBy { hypot(dx(it), dy(it)) }
                    .takeIf { hypot(dx(it), dy(it)) <= GRAB_RADIUS_DP * density }
                    ?.also { offsetX = dx(it); offsetY = dy(it) }
            }
            MotionEvent.ACTION_MOVE -> dragged?.let {
                window = window.withCorner(
                    it, image.toFractionX(event.x + offsetX), image.toFractionY(event.y + offsetY),
                )
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragged = null
        }
        return true
    }

    private companion object {
        const val GRAB_RADIUS_DP = 48
    }
}
