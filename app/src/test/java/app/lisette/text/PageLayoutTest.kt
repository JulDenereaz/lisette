package app.lisette.text

import app.lisette.ocr.OcrLine
import app.lisette.ocr.OcrPoint
import app.lisette.text.RowStart.CONTINUES
import app.lisette.text.RowStart.NEW_LINE
import app.lisette.text.RowStart.NEW_PARAGRAPH
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

class PageLayoutTest {
    private val width = 2400
    private val height = 1000

    /** Letters are 20 px wide; [degrees] tilts the whole page around the window's centre. */
    private fun line(text: String, x: Int, y: Int, h: Int = 40, degrees: Double = 0.0): OcrLine {
        val a = Math.toRadians(degrees)
        fun turn(px: Int, py: Int): OcrPoint {
            val dx = px - width / 2.0
            val dy = py - height / 2.0
            return OcrPoint(
                (width / 2 + dx * cos(a) - dy * sin(a)).roundToInt(),
                (height / 2 + dx * sin(a) + dy * cos(a)).roundToInt(),
            )
        }
        val right = x + text.length * h / 2
        return OcrLine(text, listOf(turn(x, y), turn(right, y), turn(right, y + h), turn(x, y + h)), h)
    }

    private fun texts(vararg lines: OcrLine) = layOutRows(lines.toList(), width, height).map { it.text }
    private fun starts(vararg lines: OcrLine) = layOutRows(lines.toList(), width, height).map { it.start }

    @Test fun dropsLinesCutAtTopAndBottom() = assertEquals(
        listOf("entière"),
        texts(line("coupée en haut", 100, 0), line("entière", 100, 400), line("coupée en bas", 100, 961)),
    )

    @Test fun dropsLineCutOnlyAtOneEndByTilt() = assertEquals(
        listOf("milieu de la page"),
        texts(line("x".repeat(100), 200, 25, degrees = 2.0), line("milieu de la page", 200, 500, degrees = 2.0)),
    )

    @Test fun dropsScrapsAtTheSideButKeepsLongLines() = assertEquals(
        listOf("Une longue ligne qui sort de la fenêtre"),
        texts(line("ser", 0, 200), line("Une longue ligne qui sort de la fenêtre", 0, 400)),
    )

    @Test fun ordersTiltedRowsAndTheirPieces() {
        // At 3 degrees the right piece of a row sits lower than the left piece of the next one.
        val pieces = listOf(300, 360, 420).flatMap { y ->
            listOf(line("gauche $y du texte", 200, y, degrees = 3.0), line("droite $y du texte", 1700, y, degrees = 3.0))
        }
        assertEquals(
            listOf(300, 360, 420).map { "gauche $it du texte droite $it du texte" },
            texts(*pieces.shuffled(java.util.Random(1)).toTypedArray()),
        )
    }

    @Test fun readsColumnsOneAfterTheOtherBelowATitle() {
        val left = (1..4).map { line("gauche $it " + "a".repeat(30), 100, 200 + it * 60) }
        val right = (1..4).map { line("droite $it " + "b".repeat(30), 1300, 200 + it * 60) }
        val title = line("Un titre qui traverse toute la page ".repeat(3).trim(), 100, 100)
        val result = texts(*(left + right + title).toTypedArray())
        assertEquals(listOf("Un titre", "gauche 1", "gauche 2", "gauche 3", "gauche 4", "droite 1", "droite 2", "droite 3", "droite 4"),
            result.map { it.take(8) })
    }

    @Test fun keepsPricesOnTheRowOfTheirLabel() {
        val labels = listOf("Pain", "Beurre", "Confiture", "Total")
        val prices = listOf("3.20", "4.10", "5.00", "12.30")
        val lines = labels.mapIndexed { i, t -> line(t, 100, 200 + i * 60) } + prices.mapIndexed { i, t -> line(t, 1800, 200 + i * 60) }
        assertEquals(listOf("Pain 3.20", "Beurre 4.10", "Confiture 5.00", "Total 12.30"), texts(*lines.toTypedArray()))
    }

    @Test fun tellsWrappedTextFromDeliberateBreaks() {
        assertEquals(
            listOf(NEW_PARAGRAPH, CONTINUES, CONTINUES, NEW_PARAGRAPH, CONTINUES),
            starts(
                line("a".repeat(98), 100, 100), line("b".repeat(95), 100, 160), line("fin.", 100, 220),
                line("c".repeat(97), 100, 340), line("d".repeat(50), 100, 400),
            ),
        )
        assertEquals(
            listOf(NEW_PARAGRAPH, NEW_LINE, NEW_LINE),
            starts(line("Madame Rose Exemple-Dupont", 100, 100), line("Rue 5", 100, 160), line("1000 Lausanne", 100, 220)),
        )
    }

    @Test fun titleInLargerPrintIsItsOwnParagraph() = assertEquals(
        listOf(NEW_PARAGRAPH, NEW_PARAGRAPH),
        starts(line("GRAND TITRE", 100, 100, h = 80), line("Texte normal", 100, 200)),
    )

    @Test fun nothingGivesNothing() = assertEquals(emptyList<String>(), texts())
}
