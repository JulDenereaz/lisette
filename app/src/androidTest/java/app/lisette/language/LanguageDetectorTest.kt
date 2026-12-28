package app.lisette.language

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguageDetectorTest {
    @Test
    fun tellsFrenchFromGerman() = runBlocking {
        LanguageDetector().use {
            val german = "Bitte bringen Sie Ihre Versicherungskarte zum Termin mit."
            val french = "Veuillez apporter votre carte d’assurance au rendez-vous."
            assertEquals(Language.GERMAN, it.detect(german, previous = Language.FRENCH))
            assertEquals(Language.FRENCH, it.detect(french, previous = Language.GERMAN))
        }
    }
}
