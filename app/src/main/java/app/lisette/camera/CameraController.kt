package app.lisette.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.camera2.interop.applyCamera2InteropAsync
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.ResolutionInfo
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.lifecycle.LifecycleOwner
import app.lisette.marker.PixelImage
import app.lisette.motion.sampleGrid
import app.lisette.window.WindowRect
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A photo held in memory only. Rotate by [rotationDegrees] clockwise to make it upright. */
class Photo(
    val bitmap: Bitmap,
    val rotationDegrees: Int,
    val focused: Boolean,
    val focusMs: Long = 0,
    /** Estimated light on the page without the lamp, if known. */
    val lux: Float? = null,
    val lampUsed: Boolean = false,
) {

    val uprightWidth: Int get() = if (rotationDegrees % 180 == 0) bitmap.width else bitmap.height
    val uprightHeight: Int get() = if (rotationDegrees % 180 == 0) bitmap.height else bitmap.width

    /** Small upright copy, at most [maxWidth] pixels wide. */
    fun thumbnail(maxWidth: Int): Bitmap {
        val scale = minOf(1f, maxWidth.toFloat() / uprightWidth)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** Only the part inside [window], at full resolution and with the same rotation. */
    fun crop(window: WindowRect): Photo {
        val area = window.beforeRotation(rotationDegrees).toPixels(bitmap.width, bitmap.height)
        val cropped = Bitmap.createBitmap(bitmap, area.left, area.top, area.width, area.height)
        return Photo(cropped, rotationDegrees, focused, focusMs, lux, lampUsed)
    }
}

/** Owns the preview, the motion frames and the high-resolution stills of the main back camera. */
class CameraController(private val context: Context) : AutoCloseable {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var lastFrameAt = 0L
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null

    /** While set, gets a small colour copy of the whole image about three times a second, on the main thread. */
    @Volatile var onPicture: ((PixelImage) -> Unit)? = null
    private var lastPictureAt = 0L

    /** Light on the page, last measured while the lamp was off. */
    @Volatile private var lux: Float? = null
    @Volatile private var lampOn = false
    @Volatile private var lampOffAt = -LAMP_RECOVERY_MS

    /** The lamp changes the picture so much that it would look like movement. */
    private val lampDisturbs: Boolean
        get() = lampOn || SystemClock.elapsedRealtime() - lampOffAt < LAMP_RECOVERY_MS

    private val exposureListener = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult,
        ) {
            if (lampDisturbs) return
            val boost = result.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST) ?: 100
            lux = estimateLux(
                result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return,
                (result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return) * boost / 100f,
                result.get(CaptureResult.LENS_APERTURE) ?: return,
            )
        }
    }

    /**
     * [onFrame] gets a small brightness grid of [window] about ten times a second, on the main
     * thread, except while the lamp is lit. Returns the width / height ratio of the upright image shown in [previewView].
     */
    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun start(
        owner: LifecycleOwner,
        previewView: PreviewView,
        window: () -> WindowRect,
        onFrame: (FloatArray) -> Unit,
    ): Float {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val rotation = previewView.display.rotation

        // Same 4:3 ratio for both, so the preview shows the same field of view as the photo.
        val preview = Preview.Builder()
            .setTargetRotation(rotation)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build(),
            )
            .build()
        val capture = ImageCapture.Builder()
            .setTargetRotation(rotation)
            // Focus is confirmed separately, so the extra waiting of the quality mode gains nothing.
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(ImageCapture.FLASH_MODE_OFF)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            PHOTO_SIZE,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        ),
                    )
                    .build(),
            )
            .build()

        val main = Handler(Looper.getMainLooper())
        val analysis = ImageAnalysis.Builder()
            .setTargetRotation(rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            ANALYSIS_SIZE,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build(),
            )
            .build()
        analysis.setAnalyzer(analysisExecutor) { image ->
            image.use {
                val now = SystemClock.elapsedRealtime()
                if (lampDisturbs || now - lastFrameAt < FRAME_INTERVAL_MS) return@use
                lastFrameAt = now
                val area = window().beforeRotation(it.imageInfo.rotationDegrees).toPixels(it.width, it.height)
                // Plane 0 of YUV_420_888 is brightness, one byte per pixel.
                val cells = sampleGrid(it.planes[0].buffer, it.planes[0].rowStride, area)
                main.post { onFrame(cells) }
                if (onPicture != null && now - lastPictureAt >= PICTURE_INTERVAL_MS) {
                    lastPictureAt = now
                    val (y, u, v) = it.planes.map { p -> Plane(p.buffer, p.rowStride, p.pixelStride) }
                    val picture = sampleColour(
                        y, u, v, it.width, it.height, it.imageInfo.rotationDegrees, WindowRect.FULL, PICTURE_WIDTH,
                    )
                    main.post { onPicture?.invoke(picture) }
                }
            }
        }

        previewView.scaleType = PreviewView.ScaleType.FIT_CENTER
        preview.surfaceProvider = previewView.surfaceProvider

        provider.unbindAll()
        camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
            .also {
                it.cameraControl.setZoomRatio(1f)
                it.cameraControl.applyCamera2InteropAsync { setRepeatingCaptureCallback(Runnable::run, exposureListener) }
            }
        imageCapture = capture

        val previewAspect = uprightAspect(checkNotNull(preview.resolutionInfo))
        val photoAspect = uprightAspect(checkNotNull(capture.resolutionInfo))
        // The window is calibrated on the preview, so a different framing would crop the wrong area.
        check(abs(previewAspect / photoAspect - 1f) < 0.02f) { "preview $previewAspect, photo $photoAspect" }
        return previewAspect
    }

    private fun uprightAspect(info: ResolutionInfo): Float {
        val aspect = info.resolution.width.toFloat() / info.resolution.height
        return if (info.rotationDegrees % 180 == 0) aspect else 1f / aspect
    }

    /**
     * Focuses on the centre, then takes a still. With [lampWhenDark], a dark page is lit meanwhile.
     * Nothing is written to disk.
     */
    suspend fun takePhoto(lampWhenDark: Boolean, onShutter: () -> Unit = {}): Photo {
        val control = checkNotNull(camera).cameraControl
        val capture = checkNotNull(imageCapture)
        try {
            val pageLux = lux
            // Before focusing, which needs light too.
            val lamp = lampWhenDark && needsLamp(pageLux) && lightLamp()
            val start = SystemClock.elapsedRealtime()
            val focused = focusCentre()
            val focusMs = SystemClock.elapsedRealtime() - start
            onShutter()
            val image = capture.takePicture()
            turnOffLamp()
            return withContext(Dispatchers.Default) {
                image.use { Photo(it.toBitmap(), it.imageInfo.rotationDegrees, focused, focusMs, pageLux, lamp) }
            }
        } finally {
            turnOffLamp()
            control.cancelFocusAndMetering()
        }
    }

    override fun close() = analysisExecutor.shutdown()

    /** Returns whether the lamp is lit, once the exposure has had time to adapt. */
    private suspend fun lightLamp(): Boolean {
        val camera = checkNotNull(camera)
        if (!camera.cameraInfo.hasFlashUnit()) return false
        lampOn = true
        try {
            camera.cameraControl.enableTorch(true).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            turnOffLamp()
            return false // For example too hot or used by another app: take the photo without it.
        }
        delay(LAMP_SETTLE_MS)
        return true
    }

    private fun turnOffLamp() {
        if (!lampOn) return
        camera?.cameraControl?.enableTorch(false)
        lampOffAt = SystemClock.elapsedRealtime()
        lampOn = false
    }

    private suspend fun focusCentre(): Boolean {
        val centre = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(0.5f, 0.5f, 0.3f)
        val action = FocusMeteringAction.Builder(centre).disableAutoCancel().build()
        return try {
            withTimeoutOrNull(FOCUS_TIMEOUT_MS) {
                checkNotNull(camera).cameraControl.startFocusAndMetering(action).await().isFocusSuccessful
            } ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // Unsupported or superseded: take the photo anyway and report it as unfocused.
        }
    }

    private companion object {
        // About 20 px per mm at the planned 15 cm: ample for OCR, a quarter of a 40 MP bitmap.
        val PHOTO_SIZE = Size(4000, 3000)
        val ANALYSIS_SIZE = Size(640, 480)
        const val FRAME_INTERVAL_MS = 80L
        const val PICTURE_INTERVAL_MS = 300L
        const val PICTURE_WIDTH = 400
        const val FOCUS_TIMEOUT_MS = 3_000L
        const val LAMP_SETTLE_MS = 500L
        const val LAMP_RECOVERY_MS = 800L
    }
}
