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
import app.lisette.marker.Marker
import app.lisette.marker.PixelImage
import app.lisette.marker.findMarker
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
import app.lisette.text.readsMoreThan
import app.lisette.window.WindowRect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A paragraph as it will be read. */
data class ReadParagraph(val text: String, val language: Language)

/** What one capture produced, for display. [skippedRows] had been read before. */
class Reading(
    val photo: Photo,
    val result: OcrResult,
    val marker: Marker?,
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
    private var detector = MotionDetector()
    private var machine = ReadingStateMachine(settings.reading)
    private val tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME)
    } catch (_: RuntimeException) {
        null // No audio resources left: read without the sound.
    }

    private val memory = ReadingMemory()

    // What is being said; null when silent or for a mere message.
    private var session: ReadingSession? = null
    // The text in the last photo that had any, complete, for saying it again.
    private var latest: ReadingPlan? = null
    private var latestSentences = emptyList<SpokenSentence>()
    // Where the marker lay in the last photo.
    private var lastMarker: Marker? = null
    private var language = settings.defaultLanguage
    private var capture: Job? = null
    private var lastProblemAt = -PROBLEM_INTERVAL_MS

    var isRunning = false
        private set

    fun start() {
        detector = MotionDetector(noticeSmallObjects = settings.markerColour != null)
        lastMarker = null
        machine = ReadingStateMachine(settings.reading)
        language = settings.defaultLanguage
        speaker.rate = settings.speechRate
        isRunning = true
    }

    fun stop() {
        isRunning = false
        capture?.cancel()
        speaker.stop()
        latest = null
        latestSentences = emptyList()
    }

    /** Whether a text, not just a message, is being read or paused. */
    val isReading: Boolean get() = session != null && speaker.isSpeaking
    val canRepeat: Boolean get() = latest != null

    /** Says the text under the phone again, from its beginning. */
    fun repeat() {
        val plan = latest ?: return
        speaker.stop()
        if (!speaker.speak(latestSentences)) return
        session = ReadingSession().apply { add(plan) }
        machine.onRepeat(SystemClock.elapsedRealtime())
    }

    /** Call for every touch of the screen, as it may shake the stand. */
    fun onTouch() = machine.onTouch(SystemClock.elapsedRealtime())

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
            val window = settings.window
            val whole = camera.takePhoto(settings.lampWhenDark, onShutter = ::beep)
            val photo = whole.crop(window)
            val captured = SystemClock.elapsedRealtime()
            val (result, marker) = coroutineScope {
                val marker = async(Dispatchers.Default) { findMarker(whole, window) }
                recognizer.recognize(photo.bitmap, photo.rotationDegrees) to marker.await()
            }
            val done = SystemClock.elapsedRealtime()

            val lines = marker?.select(result.lines, photo.uprightWidth) ?: result.lines
            val rows = layOutRows(lines, photo.uprightWidth, photo.uprightHeight)
            val languages = detectLanguages(rows)
            // From here on nothing suspends, so speech cannot end between deciding and queueing.
            val plan = continueOrRestart(rows, marker, photo.focused, languages)
            machine.onCaptureHandled(speaker.isSpeaking)
            listener.onReading(
                Reading(
                    photo,
                    result,
                    marker,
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

    /** Searches the [whole] photo, as the L may stick out of the [window], but answers relative to that. */
    private fun findMarker(whole: Photo, window: WindowRect): Marker? {
        val colour = settings.markerColour ?: return null
        val small = whole.thumbnail(MARKER_SEARCH_PX)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        return findMarker(PixelImage(small.width, small.height, pixels), colour)
            ?.inside(window, small.width.toFloat() / small.height)
    }

    /** Keeps talking if the window still shows text of the current reading, else starts afresh. */
    private fun continueOrRestart(
        rows: List<TextRow>,
        marker: Marker?,
        focused: Boolean,
        languages: Map<String, Language>,
    ): ReadingPlan {
        val texts = rows.map { it.text }
        fun sentences(plan: ReadingPlan) = plan.paragraphs.flatMap { paragraph ->
            paragraph.sentences.map { SpokenSentence(it.text, languages.getValue(paragraph.context)) }
        }

        if (rows.isNotEmpty()) {
            latest = ReadingPlan(rows, emptySet()).also { latestSentences = sentences(it) }
        }

        val markerMoved = marker != null && marker.hasMovedFrom(lastMarker)
        val markerAppeared = marker != null && lastMarker == null
        lastMarker = marker

        val current = session
        val overlap = if (current == null) emptySet() else findOverlap(texts, current.rows)
        // Laying the L on a page that is already being read limits the reading to what it encloses.
        val tooMuch = current != null && markerMoved &&
            readsMoreThan(texts, current.rows, anywhere = markerAppeared)
        if (current != null && overlap.isNotEmpty() && !tooMuch) {
            val plan = ReadingPlan(rows, overlap)
            current.add(plan)
            speaker.append(sentences(plan))
            return plan
        }

        speaker.stop() // Also commits what was read to memory.
        val markerResting = marker != null && !markerMoved
        val read = memory.findRead(texts, SystemClock.elapsedRealtime(), evenLongAgo = markerResting)
        // Pointing at text that was read before is a request to hear it again.
        val again = markerMoved && read.size == rows.size
        val plan = ReadingPlan(rows, if (again) emptySet() else read)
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
        return listOf(SpokenSentence(message, settings.appLanguage))
    }

    private companion object {
        const val MARKER_SEARCH_PX = 400
        const val PROBLEM_INTERVAL_MS = 20_000L
        const val TONE_VOLUME = 25 // Of 100, on top of the media volume.
        const val TONE_MS = 80
    }
}
