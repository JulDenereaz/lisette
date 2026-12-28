package app.lisette.text

import app.lisette.text.RowStart.CONTINUES
import app.lisette.text.RowStart.NEW_LINE
import app.lisette.text.RowStart.NEW_PARAGRAPH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The plan and the memory working together, as when the stand slides over a page. */
class ContinuedReadingTest {
    private val page = listOf(
        "Madame, nous vous remercions de votre lettre du mois",
        "dernier. Nous avons bien reçu votre demande et nous",
        "allons la traiter rapidement. Une personne de notre",
        "service vous appellera la semaine prochaine afin de",
        "fixer un rendez-vous. Merci de préparer votre carte",
        "d'assurance ainsi que vos derniers documents. Notre",
        "bureau est ouvert du lundi au vendredi. Le samedi il",
        "reste fermé. Avec nos meilleures salutations.",
    )
    private val memory = ReadingMemory()

    private fun plan(rows: List<String>, now: Long): ReadingPlan {
        val textRows = rows.mapIndexed { i, text -> TextRow(text, if (i == 0) NEW_PARAGRAPH else CONTINUES) }
        return ReadingPlan(textRows, memory.findRead(rows, now))
    }

    private fun ReadingPlan.sentences() = paragraphs.flatMap { it.sentences }.map { it.text }

    /** Speaks everything, or only the first [sentences], then remembers. */
    private fun read(rows: List<String>, now: Long, sentences: Int = Int.MAX_VALUE): String {
        val plan = plan(rows, now)
        val said = plan.sentences().take(sentences)
        memory.remember(ReadingSession().apply { add(plan) }.rowsRead(said.size), now)
        return said.joinToString(" ")
    }

    @Test fun slidingDownContinuesWithoutRepeatOrGap() {
        val said = listOf(read(page.subList(0, 4), 0), read(page.subList(2, 6), 5_000), read(page.subList(4, 8), 10_000))
        assertEquals(page.joinToString(" "), said.joinToString(" "))
    }

    /** Slides while speaking: each window joins the same session. Returns everything queued. */
    private fun slideThrough(session: ReadingSession, vararg windows: List<String>): List<String> =
        windows.flatMap { rows ->
            val textRows = rows.mapIndexed { i, text -> TextRow(text, if (i == 0) NEW_PARAGRAPH else CONTINUES) }
            val plan = ReadingPlan(textRows, findOverlap(rows, session.rows))
            session.add(plan)
            plan.sentences()
        }

    @Test fun slidingWhileSpeakingQueuesEachRowOnce() {
        val session = ReadingSession()
        val queued = slideThrough(session, page.subList(0, 4), page.subList(1, 5), page.subList(3, 8), page.subList(3, 8))
        assertEquals(page.joinToString(" "), queued.joinToString(" "))
        assertEquals(page, session.rows)
        assertEquals(page, session.rowsRead(queued.size))
    }

    @Test fun silencedSessionRemembersOnlyWhatWasSaid() {
        val session = ReadingSession()
        slideThrough(session, page.subList(0, 4), page.subList(2, 6))
        // Said: the two sentences ending in rows 1 and 2, not the one running on through row 3.
        memory.remember(session.rowsRead(2), 0)
        assertEquals(page.subList(2, 6).joinToString(" "), read(page.subList(1, 6), 5_000))
    }

    @Test fun slidingUpWhileSpeakingKeepsThePageInOrder() {
        val session = ReadingSession()
        slideThrough(session, page.subList(3, 6), page.subList(1, 5))
        assertEquals(page.subList(1, 6), session.rows)
    }

    @Test fun noticesWhenMoreIsBeingReadThanPointedAt() {
        // The marker is laid down while the whole page is being read.
        assertTrue(readsMoreThan(page.subList(0, 4), page, anywhere = true))
        assertTrue(readsMoreThan(page.subList(4, 8), page, anywhere = true))
        assertFalse(readsMoreThan(page, page, anywhere = true))
        // Sliding down with the marker: rows that left at the top may still be said.
        assertFalse(readsMoreThan(page.subList(2, 7), page.subList(0, 5), anywhere = false))
        // The marker moves up: the rows now below it may not.
        assertTrue(readsMoreThan(page.subList(0, 3), page.subList(0, 5), anywhere = false))
    }

    @Test fun anotherTextDoesNotOverlap() =
        assertEquals(emptySet<Int>(), findOverlap(listOf("Eine ganz andere Seite mit anderem Text"), page))

    @Test fun toleratesMisreadLetters() {
        read(page.subList(0, 4), 0)
        val blurred = page.subList(2, 6).toMutableList()
        blurred[0] = blurred[0].replace("rapidement", "rapldernent")
        blurred[1] = blurred[1].replace("prochaine", "prochalne")
        assertEquals(page.subList(4, 6).joinToString(" "), read(blurred, 5_000))
    }

    @Test fun samePositionIsNotReadAgain() {
        read(page, 0)
        assertEquals("", read(page, 5_000))
    }

    @Test fun readsAgainAfterHalfAMinute() {
        read(page, 0)
        assertEquals(page.joinToString(" "), read(page, 31_000))
    }

    @Test fun canRecogniseOldTextOnRequest() {
        read(page, 0)
        assertEquals(page.indices.toSet(), memory.findRead(page, 600_000, evenLongAgo = true))
    }

    @Test fun anotherPageIsReadInFull() {
        read(page, 0)
        val other = listOf("Sehr geehrte Damen und Herren, wir danken Ihnen", "für Ihren Brief und melden uns bald.")
        assertEquals(other.joinToString(" "), read(other, 5_000))
    }

    @Test fun interruptedSentenceIsReadAgain() {
        // Only the first sentence is finished; it ends in the middle of row 1.
        read(page.subList(0, 4), 0, sentences = 1)
        assertEquals(page.subList(1, 5).joinToString(" "), read(page.subList(1, 5), 5_000))
    }

    @Test fun interruptedBeforeAnythingWasSaidKeepsEarlierMemory() {
        read(page.subList(0, 4), 0)
        read(listOf("Tout autre chose qui passe sous la fenêtre"), 3_000, sentences = 0)
        assertEquals(page.subList(4, 6).joinToString(" "), read(page.subList(2, 6), 6_000))
    }

    @Test fun slidingUpReadsOnlyTheNewRowsAbove() {
        read(page.subList(3, 8), 0)
        assertEquals(page.subList(0, 3).joinToString(" "), read(page.subList(0, 6), 5_000))
    }

    @Test fun shortCommonRowsDoNotHideNewText() {
        read(listOf("Total", "CHF 20.00", "Merci"), 0)
        val next = listOf("Total", "CHF 35.00", "Merci")
        assertEquals(next.joinToString(" "), read(next, 5_000))
    }

    @Test fun rowsDifferingOnlyByAnAmountAreBothRead() {
        read(listOf("Facture du mois de janvier 120.00"), 0)
        val next = listOf("Facture du mois de janvier 150.00")
        assertEquals(next.single(), read(next, 5_000))
    }

    @Test fun wordDividedAcrossPositionsIsSaidWhole() {
        read(listOf("Voici une première ligne avec un exem-"), 0)
        val next = listOf("Voici une première ligne avec un exem-", "ple très simple.")
        assertEquals("exemple très simple.", read(next, 5_000))
    }

    @Test fun deliberateBreaksSeparateSentencesButShareTheLanguageContext() {
        val rows = listOf(TextRow("Route du Lac 5", NEW_PARAGRAPH), TextRow("1000 Lausanne", NEW_LINE))
        val plan = ReadingPlan(rows, emptySet())
        assertEquals(listOf("Route du Lac 5", "1000 Lausanne"), plan.sentences())
        assertEquals("Route du Lac 5 1000 Lausanne", plan.paragraphs.single().context)
    }
}
