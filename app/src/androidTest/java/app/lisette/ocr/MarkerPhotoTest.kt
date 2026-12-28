package app.lisette.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.lisette.camera.Photo
import app.lisette.marker.MarkerColour
import app.lisette.marker.PixelImage
import app.lisette.marker.findMarker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkerPhotoTest {
    /** Real OCR on a page with a tilted L around its second and third lines. */
    @Test
    fun readsOnlyTheUnderlinedLines() = runBlocking {
        val bitmap = Bitmap.createBitmap(2400, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE); rotate(3f, 1200f, 400f) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 60f }
        val lines = listOf("Avant le repère.", "Le début du paragraphe", "et sa dernière ligne.", "Après le repère.")
        lines.forEachIndexed { i, line -> canvas.drawText(line, 400f, 160f + i * 170f, text) }
        val green = Paint().apply { color = Color.rgb(47, 168, 79) }
        canvas.drawRect(260f, 230f, 360f, 620f, green)
        canvas.drawRect(260f, 530f, 1700f, 620f, green)

        val photo = Photo(bitmap, 0, focused = true)
        val small = photo.thumbnail(400)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val start = System.nanoTime()
        val marker = findMarker(PixelImage(small.width, small.height, pixels), MarkerColour.GREEN)!!
        val millis = (System.nanoTime() - start) / 1_000_000
        val found = TextRecognizer().use { it.recognize(bitmap, 0).lines }
        assertEquals(lines.subList(1, 3), marker.select(found, photo.uprightWidth).map { it.text })
        assertTrue("$millis ms", millis < 500)
    }
}
