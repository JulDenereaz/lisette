package app.lisette.text

import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationTest {
    private fun check(expected: String, text: String) = assertEquals(expected, forSpeech(text))

    @Test fun unknownCapitalsBecomeAWord() = check("Lumigravo Sàrl", "LUMIGRAVO Sàrl")
    @Test fun handlesAccentsHyphensAndApostrophes() =
        check("L'Événement à Yverdon-LES-Bains", "L'ÉVÉNEMENT à YVERDON-LES-BAINS")
    @Test fun keepsShortAcronymsAndUnpronounceableOnes() = check("La TVA, l'AVS et HTTP", "La TVA, l'AVS et HTTP")
    @Test fun keepsCodesAndNormalText() = check("Réf. ABCDE123, Lausanne", "Réf. ABCDE123, Lausanne")
}
