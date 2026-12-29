package app.lisette.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import app.lisette.R

/** What the first button does, if it is there. */
enum class PauseButton { PAUSE, RESUME }

/** Two huge buttons side by side; one alone fills the whole width. */
class ReadingButtons(context: Context) : LinearLayout(context) {
    private inner class BigButton(colour: Int) : LinearLayout(context) {
        private val symbol = ImageView(context)
        private val word = TextView(context).apply {
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(dp(20), dp(56), 2, TypedValue.COMPLEX_UNIT_PX)
        }

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = GradientDrawable().apply { setColor(colour); cornerRadius = dp(24).toFloat() }
            addView(symbol, LayoutParams(dp(144), dp(144)))
            addView(word, LayoutParams(LayoutParams.MATCH_PARENT, dp(80)))
        }

        fun set(image: Int, text: Int) {
            symbol.setImageResource(image)
            word.setText(text)
            contentDescription = word.text
        }
    }

    private val pause = BigButton(Color.YELLOW)
    private val repeat = BigButton(Color.WHITE).apply { set(R.drawable.repeat, R.string.repeat) }

    var onPause: () -> Unit = {}
    var onRepeat: () -> Unit = {}

    init {
        setBackgroundColor(Color.BLACK) // Hides the text between the buttons.
        for (button in listOf(pause, repeat)) {
            addView(button, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        pause.setOnClickListener { onPause() }
        repeat.setOnClickListener { onRepeat() }
        isVisible = false
    }

    fun show(first: PauseButton?, withRepeat: Boolean) {
        when (first) {
            PauseButton.PAUSE -> pause.set(R.drawable.pause, R.string.pause)
            PauseButton.RESUME -> pause.set(R.drawable.resume, R.string.resume)
            null -> Unit
        }
        pause.isVisible = first != null
        repeat.isVisible = withRepeat
        isVisible = first != null || withRepeat
    }

    /** Presses the button that holds both ends of the touch, if any. [downX] and [upX] are positions in this view. */
    fun press(downX: Float, upX: Float) {
        listOf(pause, repeat).find { button ->
            val across = button.left.toFloat()..button.right.toFloat()
            button.isVisible && downX in across && upX in across
        }?.performClick()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
