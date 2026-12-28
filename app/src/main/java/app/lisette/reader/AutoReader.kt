package app.lisette.reader

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import app.lisette.R
import app.lisette.camera.CameraController
import app.lisette.camera.Photo
import app.lisette.language.Language
import app.lisette.language.LanguageDetector
import app.lisette.motion.Motion
import app.lisette.motion.MotionDetector
import app.lisette.ocr.OcrResult
import app.lisette.ocr.TextRecognizer
import app.lisette.settings.Settings
import app.lisette.speech.Speaker
import app.lisette.speech.SpokenSentence
import app.lisette.text.ReadingMemory
import app.lisette.text.ReadingPlan
import app.lisette.text.ReadingSession
import app.lisette.text.TextRow
import app.lisette.text.findOverlap
import app.lisette.text.layOutRows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A paragraph as it will be read. */
data class ReadParagraph(val text: String, val language: Language)

/** What one capture produced, for display. [skippedRows] had been read before. */
class Reading(
    val photo: Photo,
    val result: OcrResult,
    val paragraphs: List<ReadParagraph>,
    val skippedRows: Int,
    val captureMs: Long,
    val ocrMs: Long,
)

/** Connects movement, camera, OCR and speech. Main thread only. */
class AutoReader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val camera: CameraController,
    private val speaker: Speaker,
    private val settings: Settings,
    private val listener: Listener,
) : AutoCloseable {
    interface Listener {
        fun onStatus(state: ReadingState, motion: Motion)
        fun onReading(reading: Reading)
        fun onCaptureFailed(error: Exception)
    }

    private val recognizer = TextRecognizer()
    private val languageDetector = LanguageDetector()
    private val detector = MotionDetector()
    private var machine = ReadingStateMachine(settings.reading)
    private val tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME)
    } catch (_: RuntimeException) {
        null // No audio resources left: read without the sound.
    }

    private val memory = ReadingMemory()

    // What is being said; null when silent or for a mere message.
    private var session: ReadingSession? = null
    private var language = settings.defaultLanguage
    private var capture: Job? = null
    private var lastProblemAt = -PROBLEM_INTERVAL_MS

    var isRunning = false
        private set

    fun start() {
        detector.reset()
        machine = ReadingStateMachine(settings.reading)
        language = settings.defaultLanguage
        speaker.rate = settings.speechRate
        isRunning = true
    }

    fun stop() {
        isRunning = false
        capture?.cancel()
        speaker.stop()
    }

    override fun close() {
        stop()
        recognizer.close()
        languageDetector.close()
        tone?.release()
    }

    fun onFrame(cells: FloatArray) {
        // Wait for the voice engine, or the first page would be photographed but not read.
        if (!isRunning || speaker.state == Speaker.State.STARTING) return
        val now = SystemClock.elapsedRealtime()
        val motion = detector.onFrame(now, cells) ?: return
        val before = machine.state
        when (machine.onFrame(now, motion)) {
            ReadingAction.CAPTURE -> capture = scope.launch { captureAndRead() }
            ReadingAction.CANCEL_CAPTURE -> capture?.cancel()
            ReadingAction.SILENCE -> speaker.stop()
            null -> if (before == ReadingState.MOVING && machine.state == ReadingState.SETTLING) {
                detector.markReference()
            }
        }
        listener.onStatus(machine.state, motion)
    }

    /** Call when the speaker falls silent, whether it finished or was stopped. */
    fun onSpeechEnded() {
        session?.let { memory.remember(it.rowsRead(speaker.finishedSentences), SystemClock.elapsedRealtime()) }
        session = null
        machine.onSpeechEnded()
    }

    private suspend fun captureAndRead() {
        try {
            val start = SystemClock.elapsedRealtime()
            val photo = camera.takePhoto(onShutter = ::beep).crop(settings.window)
            val captured = SystemClock.elapsedRealtime()
            val result = recognizer.recognize(photo.bitmap, photo.rotationDegrees)
            val done = SystemClock.elapsedRealtime()

            val rows = layOutRows(result.lines, photo.uprightWidth, photo.uprightHeight)
            val languages = detectLanguages(rows)
            // From here on nothing suspends, so speech cannot end between deciding and queueing.
            val plan = continueOrRestart(rows, photo.focused, languages)
            machine.onCaptureHandled(speaker.isSpeaking)
            listener.onReading(
                Reading(
                    photo,
                    result,
                    plan.paragraphs.map { p ->
                        ReadParagraph(p.sentences.joinToString(" ") { it.text }, languages.getValue(p.context))
                    },
                    plan.skippedRows,
                    captured - start,
                    done - captured,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            machine.onCaptureHandled(speaker.isSpeaking)
            listener.onCaptureFailed(e)
        }
    }

    /** Language of each paragraph, by its full text. */
    private suspend fun detectLanguages(rows: List<TextRow>): Map<String, Language> =
        ReadingPlan(rows, emptySet()).paragraphs.associate { paragraph ->
            language = languageDetector.detect(paragraph.context, previous = language)
            paragraph.context to language
        }

    /** Keeps talking if the window still shows text of the current reading, else starts afresh. */
    private fun continueOrRestart(
        rows: List<TextRow>,
        focused: Boolean,
        languages: Map<String, Language>,
    ): ReadingPlan {
        val texts = rows.map { it.text }
        fun sentences(plan: ReadingPlan) = plan.paragraphs.flatMap { paragraph ->
            paragraph.sentences.map { SpokenSentence(it.text, languages.getValue(paragraph.context)) }
        }

        val current = session
        val overlap = if (current == null) emptySet() else findOverlap(texts, current.rows)
        if (current != null && overlap.isNotEmpty()) {
            val plan = ReadingPlan(rows, overlap)
            current.add(plan)
            speaker.append(sentences(plan))
            return plan
        }

        speaker.stop() // Also commits what was read to memory.
        val plan = ReadingPlan(rows, memory.findRead(texts, SystemClock.elapsedRealtime()))
        if (rows.isEmpty()) {
            speaker.speak(problem(focused))
        } else if (speaker.speak(sentences(plan))) {
            // Otherwise everything visible was already read: stay silent.
            session = ReadingSession().apply { add(plan) }
        }
        return plan
    }

    /** Not over the voice: while it speaks, she need not know about the photo. */
    private fun beep() {
        if (!speaker.isSpeaking) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, TONE_MS)
    }

    /** A short explanation, or nothing if one was given recently. */
    private fun problem(focused: Boolean): List<SpokenSentence> {
        val now = SystemClock.elapsedRealtime()
        if (now - lastProblemAt < PROBLEM_INTERVAL_MS) return emptyList()
        lastProblemAt = now
        val message = context.getString(if (focused) R.string.say_no_text else R.string.say_blurry)
        return listOf(SpokenSentence(message, Language.FRENCH))
    }

    private companion object {
        const val PROBLEM_INTERVAL_MS = 20_000L
        const val TONE_VOLUME = 25 // Of 100, on top of the media volume.
        const val TONE_MS = 80
    }
}
