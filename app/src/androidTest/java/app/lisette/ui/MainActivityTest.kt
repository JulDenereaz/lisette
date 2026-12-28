package app.lisette.ui

import android.Manifest
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lisette.R
import app.lisette.language.Language
import app.lisette.settings.Settings
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @Test
    fun opensInTheChosenLanguage() {
        val settings = Settings(InstrumentationRegistry.getInstrumentation().targetContext)
        val before = settings.appLanguage
        val expected = mapOf(
            Language.FRENCH to "Placez du texte sous l’appareil",
            Language.GERMAN to "Legen Sie einen Text unter das Gerät",
            Language.ENGLISH to "Place some text under the device",
        )
        try {
            for ((language, text) in expected) {
                settings.appLanguage = language
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { assertEquals(text, it.getString(R.string.idle)) }
                }
            }
        } finally {
            settings.appLanguage = before
        }
    }

    @Test
    fun switchesLanguageAndStaysInTheSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = Settings(context)
        val before = settings.appLanguage
        try {
            settings.appLanguage = Language.FRENCH
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun closeText() = AtomicReference("").also { text ->
                    scenario.onActivity { text.set(it.findViewById<TextView>(R.id.close).text.toString()) }
                }.get()
                scenario.onActivity { it.findViewById<UserScreen>(R.id.user).onHold() }
                assertEquals("Fermer les réglages", closeText())
                for ((button, text) in listOf(R.id.appGerman to "Einstellungen schliessen", R.id.appEnglish to "Close settings")) {
                    scenario.onActivity { it.findViewById<View>(button).performClick() }
                    // The screen restarts in its own time.
                    val limit = SystemClock.elapsedRealtime() + 5_000
                    while (closeText() != text && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(100)
                    assertEquals(text, closeText())
                    scenario.onActivity { assertEquals(View.GONE, it.findViewById<View>(R.id.user).visibility) }
                }
            }
        } finally {
            settings.appLanguage = before
        }
    }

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
