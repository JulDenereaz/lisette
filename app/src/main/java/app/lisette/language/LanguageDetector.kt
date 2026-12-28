package app.lisette.language

import com.google.mlkit.nl.languageid.LanguageIdentification
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** French/German detection using the model bundled in the APK. */
class LanguageDetector : AutoCloseable {
    private val client = LanguageIdentification.getClient()

    /** Never fails: a detector error keeps [previous], so the text is still read. */
    suspend fun detect(text: String, previous: Language): Language {
        val confidences = suspendCancellableCoroutine { cont ->
            client.identifyPossibleLanguages(text)
                .addOnSuccessListener { found ->
                    cont.resume(found.associate { it.languageTag to it.confidence })
                }
                .addOnFailureListener { cont.resume(emptyMap()) }
        }
        return chooseLanguage(text, confidences, previous)
    }

    override fun close() = client.close()
}
