package app.lisette.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.lisette.marker.Marker

/** Draws a detected L in cyan with a black edge, so it shows on any background. */
class MarkerPaint(private val thickness: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** The searched picture lies at ([left], [top]) and is [width] wide. */
    fun draw(canvas: Canvas, marker: Marker, left: Float, top: Float, width: Float) {
        val path = Path()
        marker.outline.forEachIndexed { i, (x, y) ->
            if (i == 0) path.moveTo(left + x * width, top + y * width) else path.lineTo(left + x * width, top + y * width)
        }
        canvas.drawPath(path, paint.apply { color = Color.BLACK; strokeWidth = 1.8f * thickness })
        canvas.drawPath(path, paint.apply { color = Color.CYAN; strokeWidth = thickness })
    }
}
