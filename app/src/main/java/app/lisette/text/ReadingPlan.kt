package app.lisette.text

/** A sentence and the rows it was printed on. */
data class PlannedSentence(val text: String, val rows: Set<Int>)

/** [context] is the whole paragraph, including rows already read, for language detection. */
data class PlannedParagraph(val context: String, val sentences: List<PlannedSentence>)

/** What to say for one photo, leaving out the rows [alreadyRead] or already queued. */
class ReadingPlan(val rows: List<TextRow>, val alreadyRead: Set<Int>) {

    val skippedRows: Int get() = alreadyRead.size

    val paragraphs: List<PlannedParagraph> = groups(rows.indices) { rows[it].start == RowStart.NEW_PARAGRAPH }
        .map { paragraph ->
            // Deliberate line breaks and rows already read both interrupt the running text.
            val chunks = groups(paragraph) { it - 1 in alreadyRead || rows[it].start != RowStart.CONTINUES }
                .map { chunk -> chunk.filter { it !in alreadyRead } }
                .filter { it.isNotEmpty() }
            PlannedParagraph(joinRows(paragraph.map(::row)).text, chunks.flatMap(::sentences))
        }
        .filter { it.sentences.isNotEmpty() }

    private fun sentences(chunk: List<Int>): List<PlannedSentence> {
        // The end of a divided word needs its beginning, even if that was on a row already read.
        val before = chunk.first() - 1
        val divided = before in alreadyRead && rows[chunk.first()].start == RowStart.CONTINUES &&
            endsWithHyphen(rows[before].text)
        val start = if (divided) listOf(IndexedValue(chunk.first(), rows[before].text.substringAfterLast(' '))) else emptyList()
        val joined = joinRows(start + chunk.map(::row))
        return sentenceRanges(joined.text).map { range ->
            PlannedSentence(joined.text.substring(range), range.map { joined.rowOf[it] }.toSet())
        }
    }

    private fun row(index: Int) = IndexedValue(index, rows[index].text)
}

/** Cuts [items] before each one for which [startsNew] holds. */
private fun groups(items: Iterable<Int>, startsNew: (Int) -> Boolean): List<List<Int>> {
    val groups = mutableListOf<MutableList<Int>>()
    for (item in items) {
        if (groups.isEmpty() || startsNew(item)) groups += mutableListOf(item) else groups.last() += item
    }
    return groups
}
