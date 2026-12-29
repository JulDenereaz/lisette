package app.lisette.ui

import android.widget.SeekBar
import android.widget.TextView
import app.lisette.R
import app.lisette.databinding.PanelSettingsBinding
import app.lisette.language.Language
import app.lisette.marker.MarkerColour
import app.lisette.settings.Settings
import kotlin.math.roundToInt

/** Connects the sliders and choices to the saved settings. Changes are saved at once. */
class SettingsPanel(
    private val views: PanelSettingsBinding,
    private val settings: Settings,
    onAppLanguageChanged: () -> Unit,
) {

    init {
        val context = views.root.context
        slider(views.rate, views.rateLabel, 0.5f, 1.5f, 0.05f, settings.speechRate, { settings.speechRate = it }) {
            context.getString(R.string.setting_rate, (it * 100).roundToInt())
        }
        slider(
            views.stillness, views.stillnessLabel, 0.5f, 3f, 0.25f, settings.stillnessMs / 1000f,
            { settings.stillnessMs = (it * 1000).toLong() },
        ) { context.getString(R.string.setting_stillness, String.format(settings.appLanguage.locale, "%.2f", it)) }
        slider(
            views.sensitivity, views.sensitivityLabel, 1f, 5f, 1f, settings.sensitivity.toFloat(),
            { settings.sensitivity = it.roundToInt() },
        ) { context.getString(R.string.setting_sensitivity, it.roundToInt()) }
        slider(
            views.keepSpeaking, views.keepSpeakingLabel, 0f, 8f, 1f, settings.keepSpeakingMs / 1000f,
            { settings.keepSpeakingMs = (it * 1000).toLong() },
        ) { context.getString(R.string.setting_keep_speaking, it.roundToInt()) }

        views.lamp.isChecked = settings.lampWhenDark
        views.lamp.setOnCheckedChangeListener { _, checked -> settings.lampWhenDark = checked }

        views.touchButtons.isChecked = settings.touchButtons
        views.touchButtons.setOnCheckedChangeListener { _, checked -> settings.touchButtons = checked }

        val markers = mapOf(
            R.id.markerNone to null,
            R.id.markerGreen to MarkerColour.GREEN,
            R.id.markerBlue to MarkerColour.BLUE,
            R.id.markerMagenta to MarkerColour.MAGENTA,
            R.id.markerRed to MarkerColour.RED,
        )
        views.markers.check(markers.entries.first { it.value == settings.markerColour }.key)
        views.markers.setOnCheckedChangeListener { _, id -> settings.markerColour = markers[id] }

        val appLanguages = mapOf(
            R.id.appFrench to Language.FRENCH,
            R.id.appGerman to Language.GERMAN,
            R.id.appEnglish to Language.ENGLISH,
        )
        views.appLanguages.check(appLanguages.entries.first { it.value == settings.appLanguage }.key)
        views.appLanguages.setOnCheckedChangeListener { _, id ->
            val chosen = appLanguages[id]
            // Android also calls this while restoring the screen.
            if (chosen != null && chosen != settings.appLanguage) {
                settings.appLanguage = chosen
                onAppLanguageChanged()
            }
        }

        val languages = mapOf(
            R.id.french to Language.FRENCH,
            R.id.german to Language.GERMAN,
            R.id.english to Language.ENGLISH,
        )
        views.languages.check(languages.entries.first { it.value == settings.defaultLanguage }.key)
        views.languages.setOnCheckedChangeListener { _, id ->
            languages[id]?.let { settings.defaultLanguage = it }
        }
    }

    private fun slider(
        bar: SeekBar, label: TextView, min: Float, max: Float, step: Float, initial: Float,
        save: (Float) -> Unit, describe: (Float) -> String,
    ) {
        bar.max = ((max - min) / step).roundToInt()
        bar.progress = ((initial - min) / step).roundToInt()
        label.text = describe(min + bar.progress * step)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                val value = min + progress * step
                label.text = describe(value)
                if (fromUser) save(value)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }
}
