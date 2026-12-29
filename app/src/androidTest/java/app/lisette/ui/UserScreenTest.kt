package app.lisette.ui

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun longWordsAreNotBroken() {
        instrumentation.runOnMainSync {
            val screen = UserScreen(instrumentation.targetContext).apply { layOut() }
            screen.text = "Die Krankenversicherungsgesellschaft antwortet"
            screen.layOut()
            val label = screen.getChildAt(0) as TextView
            val lines = (0 until label.layout.lineCount).map {
                label.text.substring(label.layout.getLineStart(it), label.layout.getLineEnd(it)).trim()
            }
            assertTrue("$lines", lines.any { "Krankenversicherungsgesellschaft" in it })
            assertTrue(label.layout.height <= label.height)
        }
    }

    private fun UserScreen.layOut() {
        measure(
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, 2340, 1080)
    }

    /** Sends touches to a screen in a real window-less view, whose delayed actions run once attached. */
    private fun holds(vararg events: Triple<Int, Float, Long>): Int {
        var held = 0
        lateinit var screen: UserScreen
        val context = instrumentation.targetContext
        val manager = context.getSystemService(android.hardware.display.DisplayManager::class.java)
        val display = manager.createVirtualDisplay("test", 400, 300, 160, null, 0)
        lateinit var presentation: android.app.Presentation
        instrumentation.runOnMainSync {
            presentation = android.app.Presentation(context, display.display)
            screen = UserScreen(context).apply { holdMs = 300; onHold = { held++ } }
            presentation.setContentView(screen)
            presentation.show()
        }
        for ((action, x, wait) in events) {
            instrumentation.runOnMainSync {
                val event = MotionEvent.obtain(0, 0, action, x, 100f, 0)
                screen.dispatchTouchEvent(event)
                event.recycle()
            }
            SystemClock.sleep(wait)
        }
        instrumentation.runOnMainSync { presentation.dismiss() }
        display.release()
        return held
    }

    /** Taps each position in turn on a screen that offers [first] and Repeat when tapped. */
    private fun taps(first: PauseButton?, vararg taps: Pair<Float, Long>): List<String> {
        val pressed = mutableListOf<String>()
        instrumentation.runOnMainSync {
            screenForTaps = UserScreen(instrumentation.targetContext).apply {
                layOut()
                onTap = { pressed += "tap"; showButtons(first, repeat = true); layOut() }
                buttons.onPause = { pressed += "pause" }
                buttons.onRepeat = { pressed += "repeat" }
            }
        }
        for ((x, wait) in taps) {
            instrumentation.runOnMainSync {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(0, 0, action, x, 500f, 0)
                    screenForTaps.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            SystemClock.sleep(wait)
        }
        return pressed
    }

    private lateinit var screenForTaps: UserScreen

    @Test
    fun aTapOffersButtonsAndTheNextPressesOne() {
        val wait = 500L
        assertEquals(listOf("tap", "pause"), taps(PauseButton.PAUSE, 1800f to wait, 500f to 0L))
        assertEquals(listOf("tap", "repeat"), taps(PauseButton.PAUSE, 500f to wait, 1800f to 0L))
        assertEquals("alone, it fills the screen", listOf("tap", "repeat"), taps(null, 500f to wait, 500f to 0L))
        assertEquals("double tap", listOf("tap"), taps(PauseButton.PAUSE, 500f to 50L, 500f to 0L))
    }

    @Test
    fun onlyAStillLongPressOpensSettings() {
        val down = MotionEvent.ACTION_DOWN
        val move = MotionEvent.ACTION_MOVE
        val up = MotionEvent.ACTION_UP
        assertEquals("long press", 1, holds(Triple(down, 100f, 500L), Triple(up, 100f, 0L)))
        assertEquals("tap", 0, holds(Triple(down, 100f, 50L), Triple(up, 100f, 500L)))
        assertEquals("swipe", 0, holds(Triple(down, 100f, 50L), Triple(move, 300f, 500L), Triple(up, 300f, 0L)))
    }
}
