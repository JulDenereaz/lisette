package app.lisette.text

/**
 * One uninterrupted stretch of speech, which may grow as the stand slides down the page. Knows all
 * rows said or waiting to be said, including those that have left the window.
 */
class ReadingSession {
    /** A row and the sentences, numbered over the whole session, that say it. */
    private class Row(val text: String, val sentences: Set<Int>)

    private val known = ArrayDeque<Row>()
    private var sentenceCount = 0

    val rows: List<String> get() = known.map { it.text }

    /** Adds a window whose sentences are queued for speech after the earlier ones. */
    fun add(plan: ReadingPlan) {
        val sentences = plan.paragraphs.flatMap { it.sentences }
        val planned = plan.rows.indices
            .filter { known.isEmpty() || it !in plan.alreadyRead }
            .map { index ->
                val saying = sentences.indices.filter { index in sentences[it].rows }
                index to Row(plan.rows[index].text, saying.map { it + sentenceCount }.toSet())
            }
        // Keep the order of the page: rows found above the known ones go first.
        val firstKnown = plan.alreadyRead.minOrNull() ?: 0
        val (above, below) = planned.partition { (index, _) -> known.isNotEmpty() && index < firstKnown }
        above.asReversed().forEach { (_, row) -> known.addFirst(row) }
        below.forEach { (_, row) -> known.addLast(row) }
        sentenceCount += sentences.size
    }

    /** Rows completely said once the first [finishedSentences] of the session were spoken. */
    fun rowsRead(finishedSentences: Int): List<String> =
        known.filter { row -> row.sentences.all { it < finishedSentences } }.map { it.text }
}
