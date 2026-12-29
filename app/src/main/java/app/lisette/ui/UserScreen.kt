package app.lisette.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import kotlin.math.hypot

/**
 * What the reader sees: one text, as large as fits. A touch calls [onTap], which may offer the big
 * buttons, or presses one of those. One finger held still for [holdMs] calls [onHold], and a bar at the bottom fills up meanwhile.
 */
class UserScreen(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    var onHold: () -> Unit = {}
    var holdMs = 3_000L
    var onTap: () -> Unit = {}

    /** Any finger touching or leaving the screen. */
    var onTouched: () -> Unit = {}
    var buttonsMs = 5_000L
    val buttons = ReadingButtons(context)
    private val hideButtons = Runnable { buttons.isVisible = false }
    private var buttonsShownAt = 0L
    private var isTouchValid = false

    private val label = TextView(context).apply {
        setTextColor(Color.YELLOW)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }
    private val holdBar = View(context).apply {
        setBackgroundColor(Color.WHITE)
        pivotX = 0f
        scaleX = 0f
    }
    private val hold = Runnable {
        cancelHold()
        isTouchValid = false
        onHold()
    }
    private val slop = 2 * ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    init {
        setBackgroundColor(Color.BLACK)
        val margin = dp(24f).toInt()
        setPadding(2 * margin, margin, 2 * margin, margin)
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // In the bottom margin, clear of the text.
        clipToPadding = false
        val area = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        area.setMargins(-margin, -margin / 2, -margin, 0)
        addView(buttons, area)
        val bar = LayoutParams(LayoutParams.MATCH_PARENT, dp(8f).toInt(), Gravity.BOTTOM)
        bar.bottomMargin = -dp(16f).toInt()
        addView(holdBar, bar)
    }

    /** Offers the buttons, for good if [stay], else for [buttonsMs]. With neither button, hides them. */
    fun showButtons(first: PauseButton?, repeat: Boolean, stay: Boolean = false) {
        removeCallbacks(hideButtons)
        if (!buttons.isVisible) buttonsShownAt = SystemClock.uptimeMillis()
        buttons.show(first, repeat)
        if (buttons.isVisible && !stay) postDelayed(hideButtons, buttonsMs)
    }

    /** The app's own messages are white; text being read aloud is yellow. */
    var isMessage = false
        set(value) {
            field = value
            label.setTextColor(if (value) Color.WHITE else Color.YELLOW)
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

    @SuppressLint("ClickableViewAccessibility") // The buttons themselves can be clicked.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        onTouched()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isTouchValid = true
                startHold()
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - downX, event.y - downY) > slop) cancelHold()
            MotionEvent.ACTION_UP -> {
                cancelHold()
                if (isTouchValid) onReleased(event)
            }
            else -> { // Cancelled or a second finger.
                cancelHold()
                isTouchValid = false
            }
        }
        return true
    }

    private fun onReleased(event: MotionEvent) {
        if (!buttons.isVisible) {
            if (hypot(event.x - downX, event.y - downY) <= slop) onTap()
        } else if (SystemClock.uptimeMillis() - buttonsShownAt >= DOUBLE_TAP_MS) {
            // A shaky finger may wander, as long as it stays on the button.
            buttons.press(downX - buttons.left, event.x - buttons.left)
        }
    }

    private fun startHold() {
        postDelayed(hold, holdMs)
        // Late enough that a mere touch still shows nothing.
        val delay = holdMs / 6
        holdBar.animate().scaleX(1f).setStartDelay(delay).setDuration(holdMs - delay)
            .setInterpolator(LinearInterpolator())
    }

    private fun cancelHold() {
        removeCallbacks(hold)
        holdBar.animate().cancel()
        holdBar.scaleX = 0f
    }

    override fun onDetachedFromWindow() {
        cancelHold()
        removeCallbacks(hideButtons)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        /** A double tap must not press the button that its first tap brought up. */
        const val DOUBLE_TAP_MS = 400L
        const val MIN_DP = 28f
        const val MAX_DP = 96f
    }
}
