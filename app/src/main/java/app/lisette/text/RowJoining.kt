package app.lisette.text

/** Rows joined into running text; [rowOf] gives the source row of each character. */
class JoinedText(val text: String, val rowOf: IntArray)

/**
 * Joins wrapped [rows] (index to text). Words divided at the end of a row become whole again;
 * hyphens that belong to the word stay.
 */
fun joinRows(rows: List<IndexedValue<String>>): JoinedText {
    val text = StringBuilder()
    val rowOf = mutableListOf<Int>()
    for ((index, raw) in rows) {
        val row = raw.replace(SPACES, " ").trim()
        if (row.isEmpty()) continue
        if (text.isNotEmpty()) {
            when (hyphenBetween(text, row)) {
                Hyphen.NONE, Hyphen.SUSPENDED -> { text.append(' '); rowOf += index }
                Hyphen.REAL -> Unit
                Hyphen.DIVISION -> { text.setLength(text.length - 1); rowOf.removeAt(rowOf.lastIndex) }
            }
        }
        text.append(row)
        repeat(row.length) { rowOf += index }
    }
    return JoinedText(text.toString(), rowOf.toIntArray())
}

/** Whether [row] ends in a letter or digit directly followed by a hyphen. */
fun endsWithHyphen(row: CharSequence): Boolean =
    row.length >= 2 && row.last() in HYPHENS && row[row.length - 2].isLetterOrDigit()

private enum class Hyphen { NONE, DIVISION, REAL, SUSPENDED }

private fun hyphenBetween(before: CharSequence, after: String): Hyphen {
    if (!endsWithHyphen(before)) return Hyphen.NONE
    val head = before.dropLast(1).takeLastWhile { !it.isWhitespace() }.toString().lowercase()
    val lastPart = head.takeLastWhile { it.isLetterOrDigit() }
    val tail = after.takeWhile { it.isLetterOrDigit() }
    return when {
        tail.lowercase() in SUSPENDING -> Hyphen.SUSPENDED // "Haus- und Gartenarbeit"
        tail.isEmpty() || !tail[0].isLowerCase() -> Hyphen.REAL // "Yverdon-les-|Bains", "1990-|1995"
        lastPart.last().isDigit() -> Hyphen.REAL
        lastPart in COMPOUND_STARTS || tail in COMPOUND_ENDS -> Hyphen.REAL
        head.endsWith("-à") -> Hyphen.REAL // "c'est-à-|dire", "vis-à-|vis"
        else -> Hyphen.DIVISION
    }
}

private val SPACES = Regex("\\s+")
private const val HYPHENS = "-\u00AD\u2010\u2011¬"
private val SUSPENDING = setOf("und", "oder", "bzw", "bis", "sowie")

// Common French compounds. Anything else before a lowercase letter is taken as a divided word.
private val COMPOUND_STARTS = setOf(
    "peut", "rendez", "après", "avant", "grand", "grands", "demi", "celui", "celle", "ceux", "celles", "vice",
    "dix", "vingt", "trente", "quarante", "cinquante", "soixante", "quatre", "week", "est", "là",
)
private val COMPOUND_ENDS = setOf(
    "je", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles", "moi", "toi", "lui", "leur", "le", "la", "les",
    "y", "en", "t", "ce", "ci", "là", "même", "mêmes",
)
