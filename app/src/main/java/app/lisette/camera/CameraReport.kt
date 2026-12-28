package app.lisette.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraManager
import android.os.Build
import app.lisette.R
import java.util.Locale

/** Describes the back cameras this phone exposes, to check lens choice and closest focus. */
fun describeBackCameras(context: Context): String {
    val manager = context.getSystemService(CameraManager::class.java)
    val cameras = manager.cameraIdList
        .map { it to manager.getCameraCharacteristics(it) }
        .filter { (_, c) -> c[C.LENS_FACING] == C.LENS_FACING_BACK }
        .map { (id, c) ->
            val focal = c[C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.joinToString("/") ?: "?"
            val sensor = c[C.SENSOR_INFO_PHYSICAL_SIZE]?.width ?: 0f
            val equivalent = c[C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull()
                ?.takeIf { sensor > 0f }?.let { (it * 36f / sensor).toInt() }
            // Diopters: 1 / distance in metres. 0 means fixed focus.
            val dioptres = c[C.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f
            val nearest =
                if (dioptres > 0f) String.format(Locale.ROOT, "%.1f cm", 100f / dioptres) else "?"
            val pixels = c[C.SENSOR_INFO_PIXEL_ARRAY_SIZE]
            context.getString(R.string.camera_line, id, focal, equivalent?.toString() ?: "?", pixels.toString(), nearest)
        }
    val device = "${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    return (listOf(device) + cameras).joinToString("\n")
}
