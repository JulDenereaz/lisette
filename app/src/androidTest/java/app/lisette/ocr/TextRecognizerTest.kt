package app.lisette.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Checks on a device that the bundled model works with no network permission. */
@RunWith(AndroidJUnit4::class)
class TextRecognizerTest {
    private val lines = listOf("Le petit déjeuner est servi à huit heures.", "Die Straße ist heute gesperrt.")

    @Test
    fun readsFrenchAndGerman() = check(page(), 0)

    @Test
    fun appliesRotation() {
        val upright = page()
        val turned = Bitmap.createBitmap(
            upright, 0, 0, upright.width, upright.height, Matrix().apply { postRotate(-90f) }, true,
        )
        check(turned, 90)
    }

    private fun check(bitmap: Bitmap, rotation: Int) = runBlocking {
        TextRecognizer().use { assertEquals(lines, it.recognize(bitmap, rotation).lines.map(OcrLine::text)) }
    }

    private fun page(): Bitmap = Bitmap.createBitmap(1600, 500, Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it).apply { drawColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f }
        lines.forEachIndexed { i, line -> canvas.drawText(line, 60f, 160f + i * 140f, paint) }
    }
}
