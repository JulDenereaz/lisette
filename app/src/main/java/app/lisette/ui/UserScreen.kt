package app.lisette.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.hypot

/**
 * What the reader sees: one text, as large as fits. Swallows every touch; only one finger held
 * still for [holdMs] calls [onHold].
 */
class UserScreen(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    var onHold: () -> Unit = {}
    var holdMs = 3_000L

    private val label = TextView(context).apply {
        setTextColor(Color.YELLOW)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }
    private val hold = Runnable { onHold() }
    private val slop = 2 * ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    init {
        setBackgroundColor(Color.BLACK)
        val margin = dp(24f).toInt()
        setPadding(2 * margin, margin, 2 * margin, margin)
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    var text: CharSequence
        get() = label.text
        set(value) {
            if (value.toString() == label.text.toString()) return
            label.text = value
            fitText()
        }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post(::fitText)
    }

    /** Automatic sizing breaks long words to grow the text, so the longest word sets the limit. */
    private fun fitText() {
        val width = width - paddingLeft - paddingRight
        if (width <= 0) return
        val paint = label.paint.apply { textSize = 100f }
        val longest = label.text.split(' ', '\n').maxOf { paint.measureText(it) }
        val limit = if (longest > 0) 98f * width / longest else dp(MAX_DP)
        val min = dp(MIN_DP).toInt()
        val max = minOf(limit, dp(MAX_DP)).toInt().coerceAtLeast(min + 1)
        label.setAutoSizeTextTypeUniformWithConfiguration(min, max, 2, TypedValue.COMPLEX_UNIT_PX)
    }

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility") // Nothing here may react to a click.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                postDelayed(hold, holdMs)
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - downX, event.y - downY) > slop) removeCallbacks(hold)
            else -> removeCallbacks(hold) // Released, cancelled or a second finger.
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        const val MIN_DP = 28f
        const val MAX_DP = 96f
    }
}
