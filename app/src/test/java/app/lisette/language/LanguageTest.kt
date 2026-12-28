package app.lisette.language

import app.lisette.language.Language.ENGLISH
import app.lisette.language.Language.FRENCH
import app.lisette.language.Language.GERMAN
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    private val long = "Ein ausreichend langer Absatz"

    @Test fun switchesWhenConfident() =
        assertEquals(GERMAN, chooseLanguage(long, mapOf("de" to 0.95f, "fr" to 0.02f), FRENCH))

    @Test fun switchesToEnglish() =
        assertEquals(ENGLISH, chooseLanguage("A paragraph that is long enough", mapOf("en" to 0.95f, "de" to 0.02f), FRENCH))

    @Test fun namesAndAddressesAreNotEnglish() =
        assertEquals(FRENCH, chooseLanguage("Case postale 219 1870 Monthey", mapOf("en" to 0.9f), FRENCH))

    @Test fun keepsPreviousForShortText() =
        assertEquals(FRENCH, chooseLanguage("12.50 Total", mapOf("de" to 0.99f), FRENCH))

    @Test fun keepsPreviousWhenUncertain() =
        assertEquals(GERMAN, chooseLanguage(long, mapOf("fr" to 0.5f, "de" to 0.4f), GERMAN))

    @Test fun keepsPreviousForOtherLanguagesOrNoResult() {
        assertEquals(GERMAN, chooseLanguage(long, mapOf("it" to 0.9f, "fr" to 0.05f), GERMAN))
        assertEquals(GERMAN, chooseLanguage(long, emptyMap(), GERMAN))
    }
}
