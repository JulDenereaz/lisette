package app.lisette.ui

import android.Manifest
import android.view.View
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lisette.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    /** Starts for real and walks through the hidden screens. */
    @Test
    fun opensAndLeavesEveryScreen() {
        // Otherwise Android's permission question covers a freshly installed app.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation
            .grantRuntimePermission(instrumentation.targetContext.packageName, Manifest.permission.CAMERA)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun check(user: Boolean) = scenario.onActivity {
                val visible = it.findViewById<View>(R.id.user).visibility == View.VISIBLE
                assertEquals(user, visible)
            }
            fun click(id: Int) = scenario.onActivity { it.findViewById<View>(id).performClick() }

            check(user = true)
            scenario.onActivity { it.findViewById<UserScreen>(R.id.user).onHold() }
            check(user = false)
            click(R.id.openDebug)
            scenario.onActivity { assertTrue(it.findViewById<TextView>(R.id.marker).text.isNotEmpty()) }
            click(R.id.back)
            click(R.id.calibrate)
            click(R.id.cancel)
            click(R.id.close)
            check(user = true)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}
