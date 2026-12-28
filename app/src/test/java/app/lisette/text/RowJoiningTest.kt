package app.lisette.text

import org.junit.Assert.assertEquals
import org.junit.Test

class RowJoiningTest {
    private fun check(expected: String, vararg rows: String) {
        val joined = joinRows(rows.withIndex().toList())
        assertEquals(expected, joined.text)
        assertEquals(joined.text.length, joined.rowOf.size)
    }

    @Test fun joinsWithSpaces() = check("Le chat dort.", "Le chat", " dort. ")

    @Test fun rejoinsDividedWords() {
        check("un exemple simple", "un exem-", "ple simple")
        check("die Versicherung zahlt", "die Versiche-", "rung zahlt")
        check("sous-développé", "sous-dévelop-", "pé")
    }

    @Test fun keepsRealHyphens() {
        check("peut-être", "peut-", "être")
        check("Que fais-tu là ?", "Que fais-", "tu là ?")
        check("c'est-à-dire", "c'est-à-", "dire")
        check("Yverdon-les-Bains", "Yverdon-les-", "Bains")
        check("de 1990-1995", "de 1990-", "1995")
        check("un porte-clés neuf", "un porte-clés", "neuf")
    }

    @Test fun keepsSuspendedGermanHyphenAndDashes() {
        check("Haus- und Gartenarbeit", "Haus-", "und Gartenarbeit")
        check("Il vient - enfin", "Il vient -", "enfin")
    }

    @Test fun knowsTheSourceRow() {
        val joined = joinRows(listOf(IndexedValue(3, "exem-"), IndexedValue(4, "ple")))
        assertEquals(listOf(3, 3, 3, 3, 4, 4, 4), joined.rowOf.toList())
    }
}
