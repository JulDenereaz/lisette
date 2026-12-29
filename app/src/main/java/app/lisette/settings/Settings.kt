package app.lisette.settings

import android.content.Context
import android.content.res.Resources
import app.lisette.language.Language
import app.lisette.marker.MarkerColour
import app.lisette.reader.DEFAULT_SENSITIVITY
import app.lisette.reader.ReadingConfig
import app.lisette.reader.moveThresholdFor
import app.lisette.speech.Speaker
import app.lisette.window.WindowRect

/** Settings kept across restarts. Holds no photo or text. */
class Settings(context: Context, name: String = "settings") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    val reading: ReadingConfig
        get() = ReadingConfig().let {
            it.copy(
                stillnessMs = stillnessMs,
                moveThreshold = moveThresholdFor(sensitivity),
                keepSpeakingMs = keepSpeakingMs,
            )
        }

    var stillnessMs: Long
        get() = prefs.getLong("stillness_ms", ReadingConfig().stillnessMs)
        set(value) = prefs.edit().putLong("stillness_ms", value).apply()

    /** 1 (needs a clear movement) to 5 (reacts to small ones). */
    var sensitivity: Int
        get() = prefs.getInt("sensitivity", DEFAULT_SENSITIVITY)
        set(value) = prefs.edit().putInt("sensitivity", value).apply()

    var keepSpeakingMs: Long
        get() = prefs.getLong("keep_speaking_ms", ReadingConfig().keepSpeakingMs)
        set(value) = prefs.edit().putLong("keep_speaking_ms", value).apply()

    var speechRate: Float
        get() = prefs.getFloat("speech_rate", Speaker.DEFAULT_RATE)
        set(value) = prefs.edit().putFloat("speech_rate", value).apply()

    var lampWhenDark: Boolean
        get() = prefs.getBoolean("lamp_when_dark", true)
        set(value) = prefs.edit().putBoolean("lamp_when_dark", value).apply()

    /** Whether touching the reader's screen offers Pause and Repeat. */
    var touchButtons: Boolean
        get() = prefs.getBoolean("touch_buttons", true)
        set(value) = prefs.edit().putBoolean("touch_buttons", value).apply()

    /** Language of the screens and spoken messages. At first the phone's, if available. */
    var appLanguage: Language
        get() = fromCode(prefs.getString("app_language", null))
            ?: fromCode(Resources.getSystem().configuration.locales[0].language)
            ?: Language.ENGLISH
        set(value) = prefs.edit().putString("app_language", value.code).apply()

    private fun fromCode(code: String?) = Language.entries.find { it.code == code }

    /** Null when no marker is used. */
    var markerColour: MarkerColour?
        get() = MarkerColour.entries.find { it.name == prefs.getString("marker_colour", null) }
        set(value) = prefs.edit().putString("marker_colour", value?.name).apply()

    var defaultLanguage: Language
        get() = Language.entries.find { it.code == prefs.getString("default_language", null) } ?: Language.FRENCH
        set(value) = prefs.edit().putString("default_language", value.code).apply()

    var window: WindowRect
        get() = WindowRect(
            prefs.getFloat("window_left", -1f),
            prefs.getFloat("window_top", -1f),
            prefs.getFloat("window_right", -1f),
            prefs.getFloat("window_bottom", -1f),
        ).takeIf { it.isValid } ?: WindowRect.DEFAULT
        set(value) = prefs.edit()
            .putFloat("window_left", value.left)
            .putFloat("window_top", value.top)
            .putFloat("window_right", value.right)
            .putFloat("window_bottom", value.bottom)
            .apply()
}
