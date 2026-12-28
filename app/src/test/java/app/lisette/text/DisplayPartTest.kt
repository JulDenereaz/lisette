package app.lisette.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayPartTest {
    private val sentence = "Une personne de notre service vous appellera la semaine prochaine afin de fixer un rendez-vous."

    @Test fun shortSentenceStaysWhole() = assertEquals("Il pleut.", displayPart("Il pleut.", 3))

    @Test fun partsCoverTheSentenceInOrder() {
        val parts = sentence.indices.map { displayPart(sentence, it, 30) }.distinct()
        assertEquals(sentence, parts.joinToString(" "))
        assertTrue(parts.all { it.length <= 30 })
    }

    @Test fun showsTheSpokenWord() {
        for (word in Regex("\\S+").findAll(sentence)) {
            assertTrue(word.value, word.value in displayPart(sentence, word.range.first, 30))
        }
    }

    @Test fun cutsAWordThatIsTooLong() = assertEquals("aaaaa", displayPart("a".repeat(12), 6, 5))
}
