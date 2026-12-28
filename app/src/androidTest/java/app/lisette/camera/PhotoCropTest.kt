package app.lisette.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lisette.ocr.TextRecognizer
import app.lisette.window.WindowRect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoCropTest {
    /** Only the line inside the window is read, whichever way round the sensor delivers the photo. */
    @Test
    fun readsOnlyTheWindowInEveryRotation() = runBlocking {
        val upright = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(upright).apply { drawColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f }
        canvas.drawText("Cette ligne est au-dessus.", 60f, 150f, paint)
        canvas.drawText("Cette ligne est dans la fenêtre.", 60f, 450f, paint)
        canvas.drawText("Cette ligne est en dessous.", 60f, 1000f, paint)
        val window = WindowRect(0f, 0.25f, 1f, 0.5f) // Off-centre, so a flipped mapping fails.

        TextRecognizer().use { recognizer ->
            for (rotation in listOf(0, 90, 180, 270)) {
                val matrix = Matrix().apply { postRotate(-rotation.toFloat()) }
                val delivered = Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, matrix, true)
                val photo = Photo(delivered, rotation, focused = true).crop(window)
                val lines = recognizer.recognize(photo.bitmap, photo.rotationDegrees).lines.map { it.text }
                assertEquals("rotation $rotation", listOf("Cette ligne est dans la fenêtre."), lines)
            }
        }
    }
}
