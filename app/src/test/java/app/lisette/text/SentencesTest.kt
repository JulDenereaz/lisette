package app.lisette.text

import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {
    private fun check(text: String, vararg expected: String) = assertEquals(expected.toList(), splitSentences(text))

    @Test fun splitsFrench() =
        check("Il pleut. Où vas-tu ? Chez moi !", "Il pleut.", "Où vas-tu ?", "Chez moi !")

    @Test fun splitsGerman() = check("Es regnet. Über uns ist es grau.", "Es regnet.", "Über uns ist es grau.")

    @Test fun keepsTitlesAndInitials() =
        check("M. Dupont et Mme. Weber voient le Dr. Roux. Ils partent.", "M. Dupont et Mme. Weber voient le Dr. Roux.", "Ils partent.")

    @Test fun keepsGermanAbbreviationsAndDates() =
        check("Am 3. Januar kommt z. B. Hans, z.B. Eva. Schön.", "Am 3. Januar kommt z. B. Hans, z.B. Eva.", "Schön.")

    @Test fun keepsEnglishTitles() =
        check("Mr. Smith met Mrs. Jones. They left.", "Mr. Smith met Mrs. Jones.", "They left.")

    @Test fun splitsAfterYear() = check("Né en 1998. Il vit ici.", "Né en 1998.", "Il vit ici.")

    @Test fun keepsDecimalsAndLowercaseContinuation() =
        check("Cela coûte 3.50 francs... peut-être plus.", "Cela coûte 3.50 francs... peut-être plus.")

    @Test fun keepsClosingQuoteWithItsSentence() =
        check("« Viens ! » Elle sort. „Komm!“ Er geht.", "« Viens ! »", "Elle sort.", "„Komm!“ Er geht.")

    @Test fun normalisesLineBreaksAndIgnoresBlank() {
        check("Une\nphrase  longue", "Une phrase longue")
        check("  ")
    }

    @Test fun cutsEndlessTextAtSpacesWithoutLosingWords() {
        val text = "mot ".repeat(500).trim()
        val parts = splitSentences(text)
        assertEquals(text, parts.joinToString(" "))
        assertEquals(true, parts.all { it.length <= 600 })
    }
}
