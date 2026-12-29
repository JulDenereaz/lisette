package app.lisette.ui

import android.Manifest.permission.CAMERA
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_HOME_SETTINGS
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
import app.lisette.camera.describeBackCameras
import app.lisette.databinding.ActivityMainBinding
import app.lisette.language.Language
import app.lisette.marker.PixelImage
import app.lisette.marker.lookForMarker
import app.lisette.motion.Motion
import app.lisette.reader.AutoReader
import app.lisette.reader.Reading
import app.lisette.reader.ReadingState
import app.lisette.settings.HomeScreen
import app.lisette.settings.Settings
import app.lisette.speech.Speaker
import app.lisette.speech.SpokenSentence
import app.lisette.text.displayPart
import app.lisette.window.WindowRect
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shows the reader's screen and, behind a 3-second press, the settings. */
class MainActivity : ComponentActivity(), AutoReader.Listener {
    private enum class Screen {
        USER, SETTINGS, CALIBRATION, DEBUG;

        /** Whether the L is drawn live over the camera picture. */
        val showsMarker get() = this == SETTINGS || this == DEBUG
    }

    private lateinit var views: ActivityMainBinding
    private lateinit var camera: CameraController
    private lateinit var speaker: Speaker
    private lateinit var settings: Settings
    private lateinit var reader: AutoReader

    private var screen = Screen.USER
    private var markerSearch: Job? = null

    // Copy of the saved window for the camera thread.
    @Volatile private var window = WindowRect.DEFAULT
    private var cameraStarted = false
    private var cameraReady = false
    private var cameraError: String? = null

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) show(Screen.SETTINGS)
        }

    override fun attachBaseContext(base: Context) {
        val config = Configuration(base.resources.configuration)
        config.setLocale(Settings(base).appLanguage.locale)
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The home screen and the app icon each open one of their own. Two would fight over the camera.
        running?.get()?.finishAndRemoveTask()
        running = WeakReference(this)
        views = ActivityMainBinding.inflate(layoutInflater)
        setContentView(views.root)
        volumeControlStream = AudioManager.STREAM_MUSIC
        settings = Settings(applicationContext)
        window = settings.window
        camera = CameraController(applicationContext)
        speaker = Speaker(applicationContext, onReady = ::showProblems, onProgress = ::showSpeech)
        reader = AutoReader(this, lifecycleScope, camera, speaker, settings, listener = this)
        setUpSystemBars()
        setUpButtons()
        show(if (savedInstanceState?.getBoolean(KEY_IN_SETTINGS) == true) Screen.SETTINGS else Screen.USER)
        if (!hasCameraPermission() && savedInstanceState == null) requestCamera.launch(CAMERA)
    }

    /** As the home screen, the Home button leads back to reading. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) && screen != Screen.USER) show(Screen.USER)
    }

    override fun onStart() {
        super.onStart()
        updateReader()
    }

    // Changing the app's language restarts the screen: stay in the settings. Never after other restarts.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IN_SETTINGS, isChangingConfigurations && screen == Screen.SETTINGS)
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
        if (running?.get() === this) running = null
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
        with(views.user) {
            onHold = { show(Screen.SETTINGS) }
            onTouched = reader::onTouch
            onTap = { if (settings.touchButtons) offerButtons() }
            buttons.onPause = {
                if (speaker.isPaused) {
                    speaker.resume()
                    hideButtons()
                } else {
                    speaker.pause()
                    offerButtons()
                }
            }
            buttons.onRepeat = {
                hideButtons()
                reader.repeat()
            }
        }
        // On the user's screen, Back does nothing.
        onBackPressedDispatcher.addCallback(this) {
            when (screen) {
                Screen.USER -> Unit
                Screen.SETTINGS -> show(Screen.USER)
                Screen.CALIBRATION, Screen.DEBUG -> show(Screen.SETTINGS)
            }
        }
        with(views.settings) {
            SettingsPanel(this, settings, onAppLanguageChanged = ::recreate)
            close.setOnClickListener { show(Screen.USER) }
            grantCamera.setOnClickListener { askForCamera() }
            installVoices.setOnClickListener { openVoiceInstaller() }
            calibrate.setOnClickListener { show(Screen.CALIBRATION) }
            testFrench.setOnClickListener { testVoice(R.string.sample_french, Language.FRENCH) }
            testGerman.setOnClickListener { testVoice(R.string.sample_german, Language.GERMAN) }
            testEnglish.setOnClickListener { testVoice(R.string.sample_english, Language.ENGLISH) }
            val home = HomeScreen(applicationContext)
            homeScreen.isChecked = home.isOffered
            homeScreen.setOnCheckedChangeListener { _, checked ->
                if (checked != home.isOffered) { // Android also calls this while restoring the screen.
                    home.isOffered = checked
                    if (checked) open(Intent(ACTION_HOME_SETTINGS))
                }
            }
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
        views.settings.version.text =
            getString(R.string.version, packageManager.getPackageInfo(packageName, 0).versionName)
        views.debug.device.text = describeBackCameras(this)
    }

    /** Leaving calibration shows the saved window again, which drops unsaved changes. */
    private fun show(next: Screen) {
        speaker.stop()
        // Problems are at the top. Coming back from another panel keeps the place.
        if (screen == Screen.USER) views.settings.scroll.scrollTo(0, 0)
        screen = next
        views.user.isVisible = next == Screen.USER
        views.settings.root.isVisible = next == Screen.SETTINGS
        views.calibration.root.isVisible = next == Screen.CALIBRATION
        views.debug.root.isVisible = next == Screen.DEBUG
        views.overlay.editing = next == Screen.CALIBRATION
        views.overlay.window = settings.window
        views.overlay.marker = null
        camera.onPicture = if (next.showsMarker) ::watchMarker else null
        if (settings.markerColour == null) {
            showMarkerState(R.string.marker_live_off, Color.LTGRAY)
        } else {
            showMarkerState(R.string.marker_live_searching, Color.LTGRAY)
        }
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

    /** While paused they stay, so that the way back is always in sight. */
    private fun offerButtons() {
        val first = when {
            !reader.isReading -> null
            speaker.isPaused -> PauseButton.RESUME
            else -> PauseButton.PAUSE
        }
        views.user.showButtons(first, reader.canRepeat, stay = speaker.isPaused)
    }

    private fun hideButtons() = views.user.showButtons(null, repeat = false)

    /** [sentence] is null once speech has ended or was stopped. */
    private fun showSpeech(sentence: String?, position: Int) {
        if (sentence == null) {
            reader.onSpeechEnded()
            hideButtons() // Rather than change them under her finger.
            showProblems()
        } else {
            views.user.isMessage = false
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
        views.debug.crop.setImageBitmap(thumbnail(reading))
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
        val light = photo.lux?.let {
            listOf(getString(if (photo.lampUsed) R.string.light_lamp else R.string.light_no_lamp, it.roundToInt()))
        }.orEmpty()
        val marker = when {
            settings.markerColour == null -> emptyList()
            reading.marker == null -> listOf(getString(R.string.marker_missing))
            else -> listOf(getString(R.string.marker_found, Math.toDegrees(reading.marker.angle).roundToInt()))
        }
        val read = reading.paragraphs.map { "[${it.language.code}] ${it.text}" }
        views.debug.result.text = (light + marker + skipped + read.ifEmpty { listOf(getString(R.string.no_text)) })
            .joinToString("\n\n")
    }

    /** The photographed area, with the L drawn where it was found. */
    private fun thumbnail(reading: Reading): Bitmap {
        val small = reading.photo.thumbnail(THUMBNAIL_PX)
        val marker = reading.marker ?: return small
        return small.copy(Bitmap.Config.ARGB_8888, true).also {
            MarkerPaint(it.width / 100f).draw(Canvas(it), marker, 0f, 0f, it.width.toFloat())
        }
    }

    /** Live check in the settings and the technical view; reading itself looks for the marker in the photo. */
    private fun watchMarker(picture: PixelImage) {
        if (markerSearch?.isActive == true) return
        val colour = settings.markerColour
        if (colour == null) {
            views.overlay.marker = null // Just switched off in the settings.
            return
        }
        markerSearch = lifecycleScope.launch {
            val search = withContext(Dispatchers.Default) { lookForMarker(picture, colour) }
            if (!screen.showsMarker) return@launch
            views.overlay.marker = search.marker?.inside(window, picture.width.toFloat() / picture.height)
            when {
                search.marker != null -> showMarkerState(R.string.marker_live_found, Color.GREEN)
                search.colourSeen -> showMarkerState(R.string.marker_live_shape, ORANGE)
                else -> showMarkerState(R.string.marker_live_missing, ORANGE)
            }
        }
    }

    private fun showMarkerState(text: Int, colour: Int) {
        views.debug.marker.setText(text)
        views.debug.marker.setTextColor(colour)
    }

    override fun onCaptureFailed(error: Exception) {
        views.debug.status.text = describe(error)
    }

    // Problems and settings

    /** Puts anything that needs a helper in the settings and, while silent, on the user's screen. */
    private fun showProblems() {
        val noCamera = !hasCameraPermission()
        val (missing, missingOptional) =
            (if (speaker.state == Speaker.State.READY) speaker.missingLanguages() else emptyList()).partition { it.required }
        val problem = when {
            noCamera -> getString(R.string.permission_needed)
            cameraError != null -> cameraError
            speaker.state == Speaker.State.FAILED -> getString(R.string.no_engine)
            missing.isNotEmpty() ->
                getString(R.string.voices_missing, missing.joinToString { it.locale.getDisplayLanguage(settings.appLanguage.locale) })
            else -> null
        }
        val noVoice = missing.isNotEmpty() || speaker.state == Speaker.State.FAILED
        with(views.settings) {
            val notes = listOfNotNull(
                problem,
                getString(R.string.voices_help).takeIf { noVoice },
                getString(R.string.english_missing).takeIf { missingOptional.isNotEmpty() },
            )
            this.problem.isVisible = notes.isNotEmpty()
            this.problem.text = notes.joinToString("\n")
            grantCamera.isVisible = noCamera
            installVoices.isVisible = noVoice || missingOptional.isNotEmpty()
            calibrate.isEnabled = cameraReady
            pin.setText(if (isPinned()) R.string.unpin else R.string.pin)
        }
        if (!speaker.isSpeaking) {
            views.user.isMessage = true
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
        var running: WeakReference<MainActivity>? = null
        const val THUMBNAIL_PX = 1000
        const val KEY_IN_SETTINGS = "in_settings"
        val ORANGE = Color.rgb(255, 152, 0)
    }
}
