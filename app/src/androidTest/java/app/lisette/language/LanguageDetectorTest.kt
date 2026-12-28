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

    @Test
    fun recognisesEnglish() = runBlocking {
        LanguageDetector().use {
            val texts = listOf(
                "Please bring your insurance card to the appointment.",
                "Instructions for use",
                "Keep out of the reach of children.",
                "Thank you for your order. We will send it tomorrow.",
            )
            assertEquals(texts, texts.filter { text -> it.detect(text, previous = Language.FRENCH) == Language.ENGLISH })
        }
    }

    /** Everyday mail is full of names and English words, which must not change the voice. */
    @Test
    fun doesNotTakeLocalTextForEnglish() = runBlocking {
        val texts = listOf(
            "PENTOGRAVO Sàrl Route du Jorat 5 1052 Le Mont-sur-Lausanne",
            "Case postale 219 1870 Monthey",
            "Adresse de la gérance : Krisalis fiduciaire Immobilier",
            "Informations importantes",
            "Votre abonnement Internet Premium Family est renouvelé.",
            "Offre spéciale Black Friday : 20 % sur les smartphones",
            "Centre commercial Métropole Lausanne",
            "Migros Cumulus Points Bonus",
            "Date limite de paiement 31.01.2027 Total CHF 120.50",
            "Swisscom AG Contact Center 3050 Bern",
            "Bahnhofstrasse 12 8001 Zürich",
            "Ihr Online Banking Update ist bereit.",
            "The Body Shop Lausanne Bon de réduction",
            "Take Away Pizza Express Livraison gratuite",
            "Swiss Life Select Conseil en prévoyance",
        )
        LanguageDetector().use { detector ->
            val wrong = texts.filter { detector.detect(it, previous = Language.FRENCH) == Language.ENGLISH }
            assertEquals(emptyList<String>(), wrong)
        }
    }
}
