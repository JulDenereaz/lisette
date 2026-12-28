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
