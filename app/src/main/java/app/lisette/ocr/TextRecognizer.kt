package app.lisette.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** On-device Latin OCR using the model bundled in the APK. */
class TextRecognizer : AutoCloseable {
    private val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** [rotationDegrees] is the clockwise rotation that makes [bitmap] upright. */
    suspend fun recognize(bitmap: Bitmap, rotationDegrees: Int): OcrResult {
        val text = suspendCancellableCoroutine { cont ->
            client.process(InputImage.fromBitmap(bitmap, rotationDegrees))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        return OcrResult(
            text.textBlocks.map { block ->
                OcrParagraph(
                    block.lines.map { line ->
                        OcrLine(
                            text = line.text,
                            corners = line.cornerPoints.orEmpty().map { OcrPoint(it.x, it.y) },
                            height = line.boundingBox?.height() ?: 0,
                        )
                    },
                )
            },
        )
    }

    override fun close() = client.close()
}
