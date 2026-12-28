package app.lisette.ui

import android.Manifest.permission.CAMERA
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import app.lisette.R
import app.lisette.camera.CameraController
import app.lisette.camera.Photo
import app.lisette.camera.describeBackCameras
import app.lisette.databinding.ActivityMainBinding
import app.lisette.language.Language
import app.lisette.motion.Motion
import app.lisette.reader.AutoReader
import app.lisette.reader.Reading
import app.lisette.reader.ReadingState
import app.lisette.settings.Settings
import app.lisette.speech.Speaker
import app.lisette.speech.SpokenSentence
import app.lisette.text.displayPart
import app.lisette.window.WindowRect
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Shows the reader's screen and, behind a 3-second press, the settings. */
class MainActivity : ComponentActivity(), AutoReader.Listener {
    private enum class Screen { USER, SETTINGS, CALIBRATION, DEBUG }

    private lateinit var views: ActivityMainBinding
    private lateinit var camera: CameraController
    private lateinit var speaker: Speaker
    private lateinit var settings: Settings
    private lateinit var reader: AutoReader

    private var screen = Screen.USER

    // Copy of the saved window for the camera thread.
    @Volatile private var window = WindowRect.DEFAULT
    private var cameraStarted = false
    private var cameraReady = false
    private var cameraError: String? = null

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) show(Screen.SETTINGS)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        views = ActivityMainBinding.inflate(layoutInflater)
        setContentView(views.root)
        volumeControlStream = AudioManager.STREAM_MUSIC
        settings = Settings(applicationContext)
        window = settings.window
        camera = CameraController(applicationContext)
        speaker = Speaker(applicationContext, onReady = ::showProblems, onProgress = ::showSpeech)
        reader = AutoReader(applicationContext, lifecycleScope, camera, speaker, settings, listener = this)
        setUpSystemBars()
        setUpButtons()
        show(Screen.USER)
        if (!hasCameraPermission() && savedInstanceState == null) requestCamera.launch(CAMERA)
    }

    override fun onStart() {
        super.onStart()
        updateReader()
    }

    // Runs after the permission dialog and after returning from system settings.
    override fun onResume() {
        super.onResume()
        showProblems()
        if (hasCameraPermission() && !cameraStarted) startCamera()
    }

    override fun onStop() {
        reader.stop()
        super.onStop()
    }

    override fun onDestroy() {
        reader.close()
        speaker.close()
        camera.close()
        super.onDestroy()
    }

    private fun setUpSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false)
        WindowCompat.getInsetsController(getWindow(), views.root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        ViewCompat.setOnApplyWindowInsetsListener(views.work) { view, insets ->
            val notch = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            view.setPadding(notch.left, notch.top, notch.right, notch.bottom)
            insets
        }
    }

    // Dialogs and other apps bring the bars back.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowCompat.getInsetsController(getWindow(), views.root).hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun setUpButtons() {
        views.user.onHold = { show(Screen.SETTINGS) }
        // On the user's screen, Back does nothing.
        onBackPressedDispatcher.addCallback(this) {
            when (screen) {
                Screen.USER -> Unit
                Screen.SETTINGS -> show(Screen.USER)
                Screen.CALIBRATION, Screen.DEBUG -> show(Screen.SETTINGS)
            }
        }
        with(views.settings) {
            SettingsPanel(this, settings)
            close.setOnClickListener { show(Screen.USER) }
            grantCamera.setOnClickListener { askForCamera() }
            installVoices.setOnClickListener { openVoiceInstaller() }
            calibrate.setOnClickListener { show(Screen.CALIBRATION) }
            testFrench.setOnClickListener { testVoice(R.string.sample_french, Language.FRENCH) }
            testGerman.setOnClickListener { testVoice(R.string.sample_german, Language.GERMAN) }
            pin.setOnClickListener { togglePin() }
            openDebug.setOnClickListener { show(Screen.DEBUG) }
        }
        with(views.calibration) {
            save.setOnClickListener {
                settings.window = views.overlay.window
                window = settings.window
                show(Screen.SETTINGS)
            }
            useDefault.setOnClickListener { views.overlay.window = WindowRect.DEFAULT }
            cancel.setOnClickListener { show(Screen.SETTINGS) }
        }
        views.debug.back.setOnClickListener { show(Screen.SETTINGS) }
        views.debug.device.text = describeBackCameras(this)
    }

    /** Leaving calibration shows the saved window again, which drops unsaved changes. */
    private fun show(next: Screen) {
        speaker.stop()
        screen = next
        views.user.isVisible = next == Screen.USER
        views.settings.root.isVisible = next == Screen.SETTINGS
        views.calibration.root.isVisible = next == Screen.CALIBRATION
        views.debug.root.isVisible = next == Screen.DEBUG
        views.overlay.editing = next == Screen.CALIBRATION
        views.overlay.window = settings.window
        // Android saves a picture of each app for the recent-apps list. Not of private letters.
        if (next == Screen.USER) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        updateReader()
        showProblems()
    }

    private fun updateReader() {
        val shouldRun = cameraReady && lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED) &&
            (screen == Screen.USER || screen == Screen.DEBUG)
        reader.stop()
        if (shouldRun) reader.start()
    }

    // Camera

    private fun hasCameraPermission() = checkSelfPermission(CAMERA) == PERMISSION_GRANTED

    private fun askForCamera() {
        if (shouldShowRequestPermissionRationale(CAMERA)) {
            requestCamera.launch(CAMERA)
        } else {
            open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    private fun startCamera() {
        cameraStarted = true
        // Posted: the view needs to be attached for its display rotation to be known.
        views.preview.post {
            lifecycleScope.launch {
                try {
                    views.overlay.imageAspect = camera.start(
                        this@MainActivity, views.preview, window = { window }, onFrame = reader::onFrame,
                    )
                    cameraReady = true
                    cameraError = null
                    updateReader()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    cameraStarted = false
                    cameraError = describe(e)
                }
                showProblems()
            }
        }
    }

    // Reading

    /** [sentence] is null once speech has ended or was stopped. */
    private fun showSpeech(sentence: String?, position: Int) {
        if (sentence == null) {
            reader.onSpeechEnded()
            showProblems()
        } else {
            views.user.text = displayPart(sentence, position)
        }
    }

    override fun onStatus(state: ReadingState, motion: Motion) {
        if (screen != Screen.DEBUG) return
        val name = when (state) {
            ReadingState.MOVING -> R.string.state_moving
            ReadingState.SETTLING -> R.string.state_settling
            ReadingState.CAPTURING -> R.string.state_capturing
            ReadingState.READING -> R.string.state_reading
            ReadingState.DONE -> R.string.state_done
        }
        views.debug.motion.text =
            getString(R.string.motion_status, getString(name), motion.recent.roundToInt(), motion.drift.roundToInt())
    }

    override fun onReading(reading: Reading) {
        if (screen != Screen.DEBUG) return
        val photo = reading.photo
        views.debug.crop.setImageBitmap(thumbnail(photo))
        views.debug.status.text = getString(
            R.string.result_stats,
            photo.bitmap.width,
            photo.bitmap.height,
            getString(if (photo.focused) R.string.focus_ok else R.string.focus_failed),
            photo.focusMs,
            reading.result.lines.size,
            reading.result.medianLineHeight,
            reading.captureMs,
            reading.ocrMs,
        )
        val skipped = if (reading.skippedRows > 0) listOf(getString(R.string.already_read, reading.skippedRows)) else emptyList()
        val read = reading.paragraphs.map { "[${it.language.code}] ${it.text}" }
        views.debug.result.text = (skipped + read).joinToString("\n\n").ifEmpty { getString(R.string.no_text) }
    }

    override fun onCaptureFailed(error: Exception) {
        views.debug.status.text = describe(error)
    }

    /** Small upright copy for the screen. */
    private fun thumbnail(photo: Photo): Bitmap {
        val source = photo.bitmap
        val scale = minOf(1f, THUMBNAIL_PX / maxOf(source.width, source.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(photo.rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    // Problems and settings

    /** Puts anything that needs a helper in the settings and, while silent, on the user's screen. */
    private fun showProblems() {
        val noCamera = !hasCameraPermission()
        val missing = if (speaker.state == Speaker.State.READY) speaker.missingLanguages() else emptyList()
        val problem = when {
            noCamera -> getString(R.string.permission_needed)
            cameraError != null -> cameraError
            speaker.state == Speaker.State.FAILED -> getString(R.string.no_engine)
            missing.isNotEmpty() ->
                getString(R.string.voices_missing, missing.joinToString { it.locale.getDisplayLanguage(Locale.FRENCH) })
            else -> null
        }
        val noVoice = missing.isNotEmpty() || speaker.state == Speaker.State.FAILED
        with(views.settings) {
            this.problem.isVisible = problem != null
            this.problem.text = listOfNotNull(problem, getString(R.string.voices_help).takeIf { noVoice }).joinToString("\n")
            grantCamera.isVisible = noCamera
            installVoices.isVisible = noVoice
            calibrate.isEnabled = cameraReady
            pin.setText(if (isPinned()) R.string.unpin else R.string.pin)
        }
        if (!speaker.isSpeaking) {
            views.user.text = when {
                problem != null -> getString(R.string.hold_for_settings, problem)
                !cameraReady || speaker.state == Speaker.State.STARTING -> getString(R.string.starting)
                else -> getString(R.string.idle)
            }
        }
    }

    private fun testVoice(sample: Int, language: Language) {
        speaker.rate = settings.speechRate
        speaker.speak(listOf(SpokenSentence(getString(sample), language)))
    }

    private fun openVoiceInstaller() {
        if (!open(Speaker.installVoicesIntent())) open(Speaker.settingsIntent())
    }

    /** Pinned apps may not open others, so unpin first. */
    private fun open(intent: Intent): Boolean {
        if (isPinned()) stopLockTask()
        return try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun isPinned() =
        getSystemService(ActivityManager::class.java).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE

    private fun togglePin() {
        if (isPinned()) {
            stopLockTask()
            showProblems()
        } else {
            startLockTask() // Android asks for confirmation.
            show(Screen.USER)
        }
    }

    private fun describe(e: Exception) = getString(R.string.error, e.message ?: e.javaClass.simpleName)

    private companion object {
        const val THUMBNAIL_PX = 1000f
    }
}
