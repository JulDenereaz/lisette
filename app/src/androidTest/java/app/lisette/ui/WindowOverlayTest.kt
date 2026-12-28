package app.lisette.ui

import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lisette.settings.Settings
import app.lisette.window.WindowRect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WindowOverlayTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val start = WindowRect(0.25f, 0.25f, 0.75f, 0.75f)

    /** The view is 1000 x 600 px with a 4:3 image, so the image is 800 px wide from x = 100. */
    private fun dragTopLeft(editing: Boolean): WindowRect {
        lateinit var overlay: WindowOverlay
        instrumentation.runOnMainSync {
            overlay = WindowOverlay(instrumentation.targetContext).apply {
                layout(0, 0, 1000, 600)
                imageAspect = 4f / 3f
                window = start
                this.editing = editing
            }
            // The corner is at (300, 150). Grab it 10 px off, then move by (-80, +60).
            touch(overlay, MotionEvent.ACTION_DOWN, 310f, 160f)
            touch(overlay, MotionEvent.ACTION_MOVE, 230f, 220f)
            touch(overlay, MotionEvent.ACTION_UP, 230f, 220f)
        }
        return overlay.window
    }

    private fun touch(overlay: WindowOverlay, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        overlay.dispatchTouchEvent(event)
        event.recycle()
    }

    @Test
    fun dragsCornerWithoutJump() {
        val window = dragTopLeft(editing = true)
        assertEquals(0.15f, window.left, 1e-3f)
        assertEquals(0.35f, window.top, 1e-3f)
        assertEquals(0.75f, window.right, 0f)
        assertEquals(0.75f, window.bottom, 0f)
    }

    @Test
    fun ignoresTouchesOutsideCalibration() = assertEquals(start, dragTopLeft(editing = false))

    @Test
    fun savedWindowSurvivesRestart() {
        val context = instrumentation.targetContext
        try {
            assertEquals(WindowRect.DEFAULT, Settings(context, "test").window)
            Settings(context, "test").window = start
            assertEquals(start, Settings(context, "test").window)
        } finally {
            context.deleteSharedPreferences("test")
        }
    }
}
