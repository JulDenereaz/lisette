package app.lisette.speech

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import app.lisette.language.Language
import app.lisette.text.forSpeech

data class SpokenSentence(val text: String, val language: Language)

/**
 * Reads sentences with offline voices only. Use from the main thread; callbacks arrive there too.
 * [onReady] runs once the engine has started or failed; [onProgress] gets the sentence and the
 * position of the word being spoken, then null when speech ends or is stopped.
 */
class Speaker(
    context: Context,
    private val onReady: () -> Unit,
    private val onProgress: (sentence: String?, position: Int) -> Unit,
) : AutoCloseable {
    enum class State { STARTING, READY, FAILED }

    var state = State.STARTING
        private set

    /** Also true while paused: the reading is not over. */
    var isSpeaking = false
        private set
    var isPaused = false
        private set

    /** How many sentences of the latest reading were spoken to the end. */
    var finishedSentences = 0
        private set
    var rate = DEFAULT_RATE

    private val main = Handler(Looper.getMainLooper())
    private var queue = emptyList<SpokenSentence>()

    // Part of each utterance id, so late callbacks from a stopped reading are ignored.
    private var session = 0

    private val tts: TextToSpeech = TextToSpeech(
        context,
        { status -> main.post { onInit(status) } },
        // Huawei phones also ship their own engine, which may otherwise be picked.
        GOOGLE_ENGINE.takeIf { isInstalled(context, it) },
    )

    fun missingLanguages(): List<Language> = Language.entries.filter { offlineVoice(it) == null }

    /** Replaces whatever is being read. Returns false if nothing will be said. */
    fun speak(sentences: List<SpokenSentence>): Boolean {
        stop()
        queue = emptyList()
        finishedSentences = 0
        return append(sentences)
    }

    /** Adds to the current reading without interrupting it, or starts one. */
    fun append(sentences: List<SpokenSentence>): Boolean {
        if (state != State.READY || sentences.isEmpty()) return isSpeaking
        val start = queue.size
        queue = queue + sentences
        // While paused, they wait with the others.
        return isPaused || sayFrom(start)
    }

    /** Falls silent but keeps the rest of the reading for [resume]. */
    fun pause() {
        if (!isSpeaking || isPaused) return
        isPaused = true
        session++
        tts.stop()
    }

    /** Goes on from the start of the interrupted sentence. */
    fun resume() {
        if (!isPaused) return
        isPaused = false
        sayFrom(finishedSentences)
    }

    /** Hands the queue from sentence [start] to the engine. Returns false if that failed. */
    private fun sayFrom(start: Int): Boolean {
        val voices = Language.entries.associateWith(::offlineVoice)
        // With one voice missing, reading with the wrong accent beats staying silent.
        val fallback = voices.values.firstNotNullOfOrNull { it }
        if (fallback == null) {
            stop()
            return false
        }
        isSpeaking = true
        tts.setSpeechRate(rate)
        for (i in start..queue.lastIndex) {
            val sentence = queue[i]
            tts.voice = voices[sentence.language] ?: fallback
            if (tts.speak(forSpeech(sentence.text), TextToSpeech.QUEUE_ADD, null, "$session:$i") != TextToSpeech.SUCCESS) {
                stop()
                return false
            }
        }
        return true
    }

    fun stop() {
        session++
        tts.stop()
        finish()
    }

    override fun close() {
        session++
        main.removeCallbacksAndMessages(null)
        tts.stop()
        tts.shutdown()
    }

    private fun finish() {
        if (!isSpeaking) return
        isSpeaking = false
        isPaused = false
        queue = emptyList()
        onProgress(null, 0)
    }

    private fun onInit(status: Int) {
        state = if (status == TextToSpeech.SUCCESS) State.READY else State.FAILED
        if (state == State.READY) {
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            tts.setOnUtteranceProgressListener(Progress())
        }
        onReady()
    }

    private fun offlineVoice(language: Language): Voice? =
        tts.voices.orEmpty()
            .filter {
                it.locale.language == language.code &&
                    !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }
            .sortedBy { it.name } // Stable choice between equals.
            .maxWithOrNull(compareBy({ it.locale.country == language.locale.country }, { it.quality }))

    private inner class Progress : UtteranceProgressListener() {
        override fun onStart(id: String) = onMain(id) { onProgress(queue[it].text, 0) }

        // forSpeech() keeps the length, so positions also hold for the original sentence.
        override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) =
            onMain(id) { onProgress(queue[it].text, start) }
        override fun onDone(id: String) = onMain(id) {
            finishedSentences = it + 1
            if (it == queue.lastIndex) finish()
        }

        @Deprecated("Required by the base class")
        override fun onError(id: String) = onDone(id)
        override fun onError(id: String, errorCode: Int) = onDone(id)

        private fun onMain(id: String, action: (Int) -> Unit) {
            val (itsSession, index) = id.split(':').map(String::toInt)
            main.post { if (itsSession == session && isSpeaking) action(index) }
        }
    }

    companion object {
        const val DEFAULT_RATE = 0.85f
        private const val GOOGLE_ENGINE = "com.google.android.tts"

        /** Google's voice download screen. */
        fun installVoicesIntent(): Intent =
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(GOOGLE_ENGINE)

        /** System speech settings. Not in the public SDK, but stable across Android versions. */
        fun settingsIntent() = Intent("com.android.settings.TTS_SETTINGS")

        private fun isInstalled(context: Context, engine: String): Boolean =
            context.packageManager
                .queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
                .any { it.serviceInfo.packageName == engine }
    }
}
